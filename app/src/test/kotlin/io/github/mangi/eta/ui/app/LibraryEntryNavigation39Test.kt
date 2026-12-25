package io.github.mangi.eta.ui.app

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import io.github.mangi.eta.data.library.LibraryEntry
import io.github.mangi.eta.data.library.LibraryKind
import io.github.mangi.eta.data.library.LibraryReference
import io.github.mangi.eta.data.library.LibraryState
import io.github.mangi.eta.ui.app.hub.GlobalSearchSources
import io.github.mangi.eta.ui.app.hub.SettingsSearchScreen
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.navigation.AgentNavigator
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.navigation.AppRoutePresentation
import io.github.mangi.eta.ui.navigation.presentation
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.nav.core.navBackStackOf

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LibraryEntryNavigation39Test {
    @Test fun resultOpensItsExactLocalEntryRatherThanSendingOrCreatingConversation() {
        DeviceModeScreens.initEnvironment()
        val entries = listOf(
            LibraryEntry("conversation-1", LibraryKind.CHART, "工作室本周进度", 2, listOf(LibraryReference("message-1", 0, 0))),
            LibraryEntry("conversation-2", LibraryKind.TABLE, "工作室上周进度", 3, listOf(LibraryReference("message-2", 0, 0))),
        )
        var started = 0
        var cancelled = 0
        val stream = flow {
            started++
            try {
                emit(LibraryState(entries, scanning = false))
                awaitCancellation()
            } finally { cancelled++ }
        }
        val opened = mutableListOf<AppRoute>()
        val touchedOther = mutableListOf<String>()
        val sources = GlobalSearchSources(
            refresh = {}, conversations = { emptyList() }, commands = { emptyList() },
            openChat = { touchedOther += it }, draft = { touchedOther += it.key },
            creations = stream,
            openCreation = { entry, query -> opened += AppRoute.ArtifactLibrary(query, entry.id) },
        )
        val shot = DeviceModeScreens.capture("library39-search", deviceMode = false, act = { panel ->
            panel.type("工作室")
            assertEquals(1, started)
            assertTrue("工作室本周进度" in panel.texts())
            assertTrue("工作室上周进度" in panel.texts())
            panel.type("本周")
            assertEquals("Re-use one local index stream while typing", 1, started)
            assertTrue("工作室本周进度" in panel.texts())
            assertFalse("工作室上周进度" in panel.texts())
            panel.capture("library39/search-result")
            panel.tap("工作室本周进度")
            assertEquals(listOf(AppRoute.ArtifactLibrary("本周", entries.first().id)), opened)
            assertTrue(touchedOther.isEmpty())
            panel.type("")
            assertEquals("Clearing search cancels index scan", 1, cancelled)
        }) {
            DeviceModeScreens.SettingsProviders { SettingsSearchScreen({}, {}, sources) }
        }
        assertEquals(0, shot.result)
        shot.bitmap.recycle()
    }

    @Test fun sidebarAndSearchRoutesArePagesAndReturnDirectlyHomeForOriginalConversation() {
        val sidebar = AppRoute.ArtifactLibrary()
        val searchResult = AppRoute.ArtifactLibrary("本周", "fixture:message-1:0")
        val json = Json { ignoreUnknownKeys = true }
        assertEquals(searchResult, json.decodeFromString<AppRoute>(json.encodeToString<AppRoute>(searchResult)))
        assertEquals(AppRoutePresentation.Page, sidebar.presentation)
        val stack = navBackStackOf(AppRoute.Home)
        val windows = navBackStackOf(AppRoute.SettingsSearch)
        val navigator = AgentNavigator(stack, windows)
        navigator.push(searchResult)
        assertTrue(navigator.windowClosing)
        navigator.onWindowClosed()
        assertEquals(searchResult, navigator.current())
        navigator.popToHome()
        assertEquals(AppRoute.Home, navigator.current())
        assertTrue(windows.isEmpty())
        navigator.push(sidebar)
        assertEquals(sidebar, navigator.current())
        assertTrue(navigator.pop())
        assertEquals(AppRoute.Home, navigator.current())
    }

    private fun Stage3TestPanel.texts() = nodes().flatMap { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    }
    private fun Stage3TestPanel.type(text: String) {
        val field = nodes().single { it.config.contains(SemanticsActions.SetText) }
        assertTrue(field.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(text)))
        advance(12)
    }
    private fun Stage3TestPanel.tap(text: String) {
        val target = nodes().first { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } &&
                generateSequence(node) { it.parent }.any { it.config.contains(SemanticsActions.OnClick) }
        }
        click(target)
        advance(15)
    }
}
