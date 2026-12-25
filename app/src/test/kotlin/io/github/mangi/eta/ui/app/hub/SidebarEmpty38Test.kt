package io.github.mangi.eta.ui.app.hub

import android.app.Application
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h840dp-mdpi")
class SidebarEmpty38Test {
    @Test fun doubled() = checkHistory("font200", 2f)
    @Test @Config(qualifiers = "zh-rCN-w250dp-h714dp-mdpi")
    fun cover() = checkHistory("cover", 1f)

    private fun checkHistory(suffix: String, scale: Float) {
        DeviceModeScreens.initEnvironment()
        val app = RuntimeEnvironment.getApplication()
        var calls = 0
        val state = ConversationPaneUiState(emptyList(), null, "")
        val chat = ChatHubActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
        val side = PangSidebarActions({}, { calls++ }, {}, {}, {},
            listOf(PangSidebarEntry(EtaSymbols.Settings, app.getString(R.string.route_settings), null) {}))
        DeviceModeScreens.capture("sidebar-empty38-$suffix", fontScale = scale, deviceMode = false, act = { panel ->
            fun rows(id: Int) = panel.nodes().filter { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == app.getString(id) }
            }
            assertTrue(rows(R.string.history_recent).isEmpty())
            val history = rows(R.string.sidebar_view_all).single()
            val button = generateSequence(history) { it.parent }.first { it.config.contains(SemanticsActions.OnClick) }
            assertEquals(Role.Button, button.config[SemanticsProperties.Role])
            assertTrue(button.boundsInRoot.height >= 44f)
            assertTrue(button.boundsInRoot.bottom <= rows(R.string.sidebar_more).single().boundsInRoot.top)
            panel.click(history)
            assertEquals(1, calls)
        }) {
            PangDrawer(open = true, onOpenChange = {}, gestureEnabled = true, drawer = { PangSidebar(state, chat, side) }) {}
        }.bitmap.recycle()
    }
}
