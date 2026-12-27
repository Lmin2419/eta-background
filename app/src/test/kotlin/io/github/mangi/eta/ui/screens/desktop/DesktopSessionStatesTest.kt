package io.github.mangi.eta.ui.screens.desktop

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.remote.DesktopBridgeClient
import io.github.mangi.eta.agent.remote.DesktopSessionRow
import io.github.mangi.eta.agent.remote.DesktopSessionsState
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.app.ScreenFault
import io.github.mangi.eta.ui.app.auditScreen
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.flushMainLooperAfterTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h850dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DesktopSessionStatesTest {
    @Test fun firstFetchFailureReplacesLoadingAndRetryKeepsLastSyncVisible() {
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val context = host.get()
        val connected = DesktopBridgeClient.State.Connected("Workshop", "0.4", 12)
        val link = mutableStateOf<DesktopBridgeClient.State>(connected)
        val sessions = mutableStateOf(DesktopSessionsState(loading = true))
        var refresh = 0
        var reconnect = 0
        val panel = Stage3TestPanel(context, fontScale = 1.3f, blur = false) {
            DesktopSessionsContent(true, link.value, sessions.value, emptyList(), false, {}, {}, {}, {},
                onRetry = { reconnect++ }, onRefresh = { refresh++ })
        }
        val loading = context.getString(R.string.desktop_loading)
        val empty = context.getString(R.string.desktop_no_sessions)
        val failed = context.getString(R.string.conversation_retry_earlier_messages)
        fun node(text: String) = panel.nodes().firstOrNull {
            text in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() ||
                it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { label -> label.text == text }
        }
        fun checkState(label: String, vararg absent: String) {
            panel.advance(35)
            val audit = auditScreen(panel.root(), false, emptyList())
            assertTrue("$label missing: ${audit.readingOrder}", node(label) != null)
            absent.forEach { assertFalse("$it still visible", node(it) != null) }
            assertTrue(audit.issues.toString(), audit.issues.none {
                it.fault == ScreenFault.TextOverlap || it.fault == ScreenFault.ControlOverlap ||
                    it.fault == ScreenFault.UnnamedControl || it.fault == ScreenFault.DuplicateName
            })
        }
        try {
            checkState(loading, failed, empty)
            sessions.value = DesktopSessionsState(error = "fixture error")
            checkState(failed, loading, empty, "fixture error")
            panel.click(requireNotNull(node(failed)))
            assertEquals(1, refresh)
            assertEquals(0, reconnect)
            sessions.value = DesktopSessionsState(loaded = true)
            checkState(empty, failed, loading)
            val rows = List(400) { i ->
                DesktopSessionRow("sample-$i", "report-$i-" + "long-name-".repeat(30) + ".txt",
                    (400 - i).toLong(), false, false, true, null, null, false, null, false)
            }
            sessions.value = DesktopSessionsState(rows = rows, loaded = true, cached = true)
            link.value = DesktopBridgeClient.State.Idle
            checkState(context.getString(R.string.desktop_offline_hint), failed, loading, empty)
            assertTrue(node(rows.first().title!!) != null)
            panel.click(requireNotNull(node(context.getString(R.string.desktop_retry))))
            assertEquals(1, reconnect)
            link.value = connected
            sessions.value = sessions.value.copy(error = "fixture error")
            checkState(failed, loading, empty, context.getString(R.string.desktop_offline_hint))
            assertTrue(node(rows.first().title!!) != null)
        } finally {
            panel.close()
            host.pause().stop().destroy()
            flushMainLooperAfterTest()
        }
    }
}
