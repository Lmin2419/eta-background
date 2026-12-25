package io.github.mangi.eta.ui.artifact

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import io.github.mangi.eta.R
import org.junit.Assert.assertEquals
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.theme.EtaTheme
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w380dp-h680dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChartScenes38Test {
    @Test fun day() = render(false, 1f)
    @Test fun night() = render(true, 1f)
    @Test fun large() = render(false, 2f)
    @Test @Config(qualifiers = "zh-rCN-w250dp-h640dp-mdpi")
    fun narrow() = render(true, 1f, "cover")

    @Test
    @Config(qualifiers = "zh-rCN-w250dp-h640dp-mdpi")
    fun wideValueKeepsItsLabelAtLargeFontScale() {
        io.github.mangi.eta.ui.app.DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val label = "非常长的中文分类名称"
        val value = "123456789012345"
        val panel = Stage3TestPanel(host.get(), true, 2f) {
            Column(Modifier.fillMaxSize().background(EtaTheme.colors.canvas).padding(16.dp)) {
                ChartPreview(Chart(ChartKind.BAR, "本周", listOf(Mark(label, value.toDouble()))))
            }
        }
        try {
            fun text(label: String) = panel.nodes().single { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
            }
            fun assertSeparate(label: String) {
                val name = text(label)
                val number = text(value)
                assertTrue(name.boundsInRoot.width > 0f)
                assertTrue(name.boundsInRoot.bottom <= number.boundsInRoot.top)
                val layouts = mutableListOf<TextLayoutResult>()
                assertTrue(number.config[SemanticsActions.GetTextLayoutResult].action!!(layouts))
                assertEquals(value, layouts.single().layoutInput.text.text)
            }
            panel.advance(4)
            assertSeparate(label)
            panel.capture("charts38/cover-large-value/BAR")
            panel.click(text(host.get().getString(R.string.artifact_view_table)))
            panel.advance(4)
            assertSeparate("1. $label")
            panel.capture("charts38/cover-large-value/TABLE")
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }

    private fun render(dark: Boolean, scale: Float, mode: String = if (dark) "dark" else "light-$scale") {
        io.github.mangi.eta.ui.app.DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var kind by mutableStateOf(ChartKind.BAR)
        val points = listOf(Mark("周一", 12.0), Mark("周二", 7.0), Mark("周三", 15.0), Mark("周四", 6.0))
        val panel = Stage3TestPanel(host.get(), dark, scale) {
            Column(Modifier.fillMaxSize().background(EtaTheme.colors.canvas).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ChartPreview(Chart(kind, "本周", if (kind == ChartKind.NUMBER) points.take(1) else points))
            }
        }
        try {
            fun text(label: String) = panel.nodes().single { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
            }
            fun baseline(label: String): Float {
                val node = text(label)
                val layouts = mutableListOf<TextLayoutResult>()
                assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action!!(layouts))
                return node.positionInRoot.y + layouts.single().firstBaseline
            }
            ChartKind.entries.forEach {
                kind = it
                panel.advance(4)
                assertTrue(panel.nodes().isNotEmpty())
                panel.capture("charts38/$mode/$it")
                if (it == ChartKind.BAR) {
                    panel.click(text(host.get().getString(R.string.artifact_view_table)))
                    panel.advance(4)
                    assertEquals(baseline("1. 周一"), baseline("12"), 1f)
                    assertEquals(baseline("4. 周四"), baseline("6"), 1f)
                    panel.capture("charts38/$mode/TABLE")
                    panel.click(text(host.get().getString(R.string.artifact_view_chart)))
                    panel.advance(4)
                }
                if (it == ChartKind.NUMBER) assertTrue(text("12").size.height > text("周一").size.height)
            }
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
