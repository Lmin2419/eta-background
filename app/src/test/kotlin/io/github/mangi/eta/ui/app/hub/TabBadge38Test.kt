package io.github.mangi.eta.ui.app.hub

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.flushMainLooperAfterTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w250dp-h640dp-xhdpi")
class TabBadge38Test {
    @Test fun light() = verify(false, 1f)
    @Test fun darkDoubleText() = verify(true, 2f)

    private fun verify(dark: Boolean, scale: Float) {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val count = mutableIntStateOf(0)
        val panel = Stage3TestPanel(host.get(), dark, fontScale = scale) {
            PangTabBar(HubBar.tabs(HubBar.defaults()), HubTab.Chat, {}, HubBadges(tasks = count.intValue), null)
        }
        fun icon() = panel.nodes().single {
            it.config.getOrNull(SemanticsProperties.TestTag) == "tab-ink-Tasks"
        }.boundsInRoot
        try {
            panel.advance(4)
            val initial = icon()
            val digitWidths = mutableSetOf<Int>()
            for (value in listOf(1, 8, 9, 10)) {
                count.intValue = value
                panel.advance(3)
                val label = if (value > 9) "9+" else value.toString()
                assertEquals("Icon shifted at $label", initial, icon())
                val layouts = mutableListOf<TextLayoutResult>()
                panel.nodes().forEach { it.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts) }
                val text = layouts.single { it.layoutInput.text.text == label }
                assertEquals("tnum", text.layoutInput.style.fontFeatureSettings)
                assertFalse(text.hasVisualOverflow)
                if (value < 10) digitWidths += text.size.width
                panel.capture("tab-badge/$scale-$value")
            }
            assertEquals("1, 8 and 9 should have equal widths", 1, digitWidths.size)
        } finally {
            panel.close()
            host.pause().stop().destroy()
            flushMainLooperAfterTest()
        }
    }
}
