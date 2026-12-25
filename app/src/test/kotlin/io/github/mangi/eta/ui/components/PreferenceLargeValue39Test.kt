package io.github.mangi.eta.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import io.github.mangi.eta.ui.theme.EtaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.basic.DropdownItem

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PreferenceLargeValue39Test {
    @Test fun largeLight() = render("light", false)
    @Test fun largeDark() = render("dark", true)
    @Test @Config(qualifiers = "zh-rCN-w250dp-h896dp-mdpi")
    fun largeCover() = render("cover", false)

    private fun render(name: String, dark: Boolean) {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val title = "运行期间保持屏幕常亮"
        val value = "前台和对话时保持屏幕常亮"
        val summary = "仅用于合成测试，不更改真实设置"
        val panel = Stage3TestPanel(host.get(), dark = dark, fontScale = 2f, blur = false) {
            Column(Modifier.fillMaxSize().background(EtaTheme.colors.groupedCanvas)) {
                EtaDropdownPreference(title, listOf(DropdownItem(text = value)), 0,
                    summary = summary, modifier = Modifier.background(EtaTheme.colors.surface),
                    onSelectedIndexChange = {})
            }
        }
        try {
            panel.advance(40)
            // Retain the actual rendered failure as evidence too, not just successful frames.
            panel.capture("settings39/dropdown-font200-$name")
            fun text(label: String) = panel.nodes().single { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
            }
            val heading = text(title)
            val selected = text(value)
            assertEquals("title and full value share the left edge", heading.boundsInRoot.left, selected.boundsInRoot.left, 1f)
            assertTrue("value belongs on a row below the title", selected.boundsInRoot.top >= heading.boundsInRoot.bottom - 1f)
            assertTrue("original summary remains below the selected value", text(summary).boundsInRoot.top >= selected.boundsInRoot.bottom - 1f)
            val layouts = mutableListOf<TextLayoutResult>()
            assertTrue(selected.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
            val layout = layouts.single()
            val geometry = "size=${layout.size}, paragraph=${layout.multiParagraph.width}x${layout.multiParagraph.height}, " +
                "constraints=${layout.layoutInput.constraints}, lines=${layout.lineCount}, " +
                "overflowWidth=${layout.didOverflowWidth}, overflowHeight=${layout.didOverflowHeight}"
            println("settings39 $name: $geometry")
            assertFalse("full value wraps, never truncates ($geometry)", layout.hasVisualOverflow)
            assertTrue((0 until layout.lineCount).none(layout::isLineEllipsized))
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
