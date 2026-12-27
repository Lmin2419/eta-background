package io.github.mangi.eta.ui.app

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import io.github.mangi.eta.R
import io.github.mangi.eta.data.library.LibraryEntry
import io.github.mangi.eta.data.library.LibraryKind
import io.github.mangi.eta.data.library.LibraryReference
import io.github.mangi.eta.data.library.LibraryState
import io.github.mangi.eta.data.repository.ConversationSearchRepository.Title
import io.github.mangi.eta.ui.app.hub.GlobalResults
import io.github.mangi.eta.ui.app.hub.GlobalSearchSources
import io.github.mangi.eta.ui.app.hub.SearchGroup
import io.github.mangi.eta.ui.app.hub.SearchRow
import io.github.mangi.eta.ui.app.hub.SettingsSearchScreen
import io.github.mangi.eta.ui.components.Stage3TestPanel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlobalSearchEmptyTest {
    @Test fun noFalseGlobalEmptyUntilEverySourceHasCompletedSuccessfully() {
        val empty = GlobalResults(emptyList(), complete = true, failed = false)
        assertTrue(empty.permitsEmptyState)
        assertFalse(empty.copy(complete = false).permitsEmptyState)
        assertFalse(empty.copy(creationsComplete = false).permitsEmptyState)
        assertFalse(empty.copy(failed = true).permitsEmptyState)
        assertFalse(empty.copy(creationsFailed = true).permitsEmptyState)
        for (label in listOf(R.string.search_chats, R.string.search_tasks, R.string.search_skills, R.string.artifact_library_title)) {
            assertFalse(empty.copy(groups = listOf(SearchGroup(label, listOf(SearchRow("fixture", "Synthetic") {})))).permitsEmptyState)
        }
    }

    @Test fun creationChatAndSettingsMatchesNeverShowEmptyArtworkButTotalEmptyDoes() {
        DeviceModeScreens.initEnvironment()
        val app = RuntimeEnvironment.getApplication()
        val creation = LibraryEntry("fixture", LibraryKind.CHART, "工作室本周进度", 2,
            listOf(LibraryReference("message-1", 0, 0)))
        val creations = MutableStateFlow(LibraryState(listOf(creation), scanning = false))
        val sources = GlobalSearchSources(
            refresh = {}, conversations = { query ->
                listOf(Title("chat-fixture", "甲乙丙虚构聊天")).filter { it.text.contains(query) }
            }, commands = { emptyList() }, creations = creations,
            openChat = { error("Unexpected opening") }, draft = { error("Unexpected drafting") },
            openCreation = { _, _ -> error("Unexpected opening") },
        )
        val shot = DeviceModeScreens.capture("global-empty39-total", deviceMode = false, act = { panel ->
            val emptyTitle = app.getString(R.string.hub_settings_search_empty)
            val clearTitle = app.getString(R.string.eta_clear_search)
            fun assertMatch(query: String, match: String, settings: Boolean) {
                panel.type(query)
                val texts = panel.texts()
                assertTrue("$query: expected $match", match in texts)
                assertFalse("$query: false empty artwork", emptyTitle in texts)
                assertFalse("$query: unrelated clear control", clearTitle in texts)
                if (!settings) assertFalse("$query: orphan category", app.getString(R.string.search_settings_group) in texts)
            }
            assertMatch("本周", creation.title, false)
            panel.capture("library39/search-result-round2")
            assertMatch("甲乙丙", "甲乙丙虚构聊天", false)
            assertMatch("外观与主题", app.getString(R.string.appearance_title), true)
            creations.value = LibraryState(scanning = true)
            panel.type("ZZZ-no-synthetic-fixture")
            assertFalse(emptyTitle in panel.texts())
            creations.value = LibraryState(scanning = false)
            panel.advance(15)
            assertTrue(emptyTitle in panel.texts())
            assertTrue(clearTitle in panel.texts())
        }) {
            DeviceModeScreens.SettingsProviders { SettingsSearchScreen({}, {}, sources) }
        }
        assertEquals(0, shot.result)
        shot.bitmap.recycle()
    }

    @Test
    @Config(qualifiers = "zh-rCN-w250dp-h680dp-mdpi")
    fun librarySearchHintIsDiscoverableAtLargeFontWithoutChangingSettingsOnlyHint() {
        DeviceModeScreens.initEnvironment()
        val app = RuntimeEnvironment.getApplication()
        val globalHint = app.getString(R.string.artifact_library_global_search_hint)
        val originalHint = app.getString(R.string.hub_settings_search_hint)
        val sources = GlobalSearchSources(
            refresh = {}, conversations = { emptyList() }, commands = { emptyList() },
            openChat = {}, draft = {}, creations = MutableStateFlow(LibraryState(scanning = false)),
        )
        for ((tag, provider, expected) in listOf(
            Triple("library", sources, globalHint), Triple("settings-only", null, originalHint),
        )) {
            val shot = DeviceModeScreens.capture("global-empty39-hint-$tag-cover200", fontScale = 2f,
                deviceMode = false, act = { panel ->
                    panel.capture("library39/search-hint-$tag-cover200")
                    val field = panel.nodes().single { it.config.contains(SemanticsActions.SetText) }
                    assertTrue(field.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains(expected))
                    assertTrue(expected in panel.texts())
                    val spoken = auditScreen(panel.root(), dark = false, systemAreas = emptyList())
                    assertEquals(spoken.readingOrder.toString(), 1, spoken.readingOrder.count { it == expected })
                    assertFalse(spoken.issues.any { it.fault == ScreenFault.DuplicateName && it.label == expected })
                    assertFalse(spoken.issues.toString(), spoken.issues.any {
                        it.label == expected && (it.fault == ScreenFault.Orphan || it.fault == ScreenFault.Clipped)
                    })
                }) {
                DeviceModeScreens.SettingsProviders { SettingsSearchScreen({}, {}, provider) }
            }
            assertEquals(0, shot.result)
            shot.bitmap.recycle()
        }
    }

    private fun Stage3TestPanel.texts() = nodes().flatMap { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    }
    private fun Stage3TestPanel.type(text: String) {
        val field = nodes().single { it.config.contains(SemanticsActions.SetText) }
        assertTrue(field.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(text)))
        advance(12)
    }
}
