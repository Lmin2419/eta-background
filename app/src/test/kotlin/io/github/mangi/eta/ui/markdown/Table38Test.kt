package io.github.mangi.eta.ui.markdown

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w250dp-h1000dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Table38Test {
    @Test fun fillShortRowsAndLeaveScrollingSpaceForWideValues() {
        assertEquals(332, tableColumnWidths(intArrayOf(40, 72, 84), 332, 72, 260).sum())
        val wide = tableColumnWidths(intArrayOf(320, 120, 240), 210, 72, 260)
        assertTrue(wide[0] <= 84)
        assertTrue(wide.sum() > 210)
        assertTrue(listOf("123", "¥89", "7.5%", "-42.9", "120kg", "2,100元").all(::numericCell))
        assertFalse(numericCell("6 号线"))
    }

    // 固定 36×16 像素采样，同一张窄表分别覆盖原密度和外屏密度。
    @Config(qualifiers = "zh-rCN-w320dp-h1000dp-mdpi")
    @Test fun shortOverflowKeepsPriceInkAndLosesOnlyTheHintAtTheEnd() {
        checkShortOverflow(320, 6f, "price")
    }

    @Test fun shortOverflowKeepsPriceInkAndLosesOnlyTheHintOnCoverScreen() {
        checkShortOverflow(250, 4f, "price-cover")
    }

    private fun checkShortOverflow(windowDp: Int, expectedOverflow: Float, prefix: String) {
        // 应用按最小 320dp 排版，列宽、视口、边距分别取整，不能把溢出 dp 直接换算为 px。
        val scale = windowDp / 320f
        val viewport = (210 * scale).roundToInt()
        val padding = (12 * scale).roundToInt()
        assertEquals(expectedOverflow, (3 * (72 * scale).roundToInt() - viewport).toFloat(), 0f)
        DeviceModeScreens.initEnvironment()
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val source = """
            | 型号 | 重量 | 价格 |
            | --- | ---: | ---: |
            | A | 185g | ¥99 |
            | B | 365g | ¥219 |
        """.trimIndent()
        for (night in listOf(false, true)) {
            val panel = Stage3TestPanel(activity.get(), dark = night, blur = false) {
                val style = rememberMarkdownStyle(MarkdownTone.Answer)
                val document = remember(style) { staticMarkdownDocumentCache.parse(source, style.inline) }
                // 三列各 72dp，210dp 的视口只差 6dp，就像实图中价格靠右的情况。
                MarkdownContent(document, style, Modifier.width(210.dp).background(EtaTheme.colors.canvas))
            }
            panel.advance(12)
            val bitmap = panel.bitmap()
            try {
                val scroll = panel.nodes().single { it.config.contains(SemanticsProperties.HorizontalScrollAxisRange) }
                val axis = scroll.config[SemanticsProperties.HorizontalScrollAxisRange]
                assertEquals(viewport, scroll.size.width)
                assertEquals(expectedOverflow, axis.maxValue(), 0f)
                val price = panel.nodes().single {
                    it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { item -> item.text == "¥219" }
                }
                val right = scroll.positionInRoot.x.toInt() + scroll.size.width
                val y = price.positionInRoot.y.toInt() + price.size.height / 2
                fun pricePixels(): IntArray {
                    panel.draw(bitmap)
                    val end = right - padding + (axis.maxValue() - axis.value()).toInt()
                    return IntArray(36 * 16).also { bitmap.getPixels(it, 0, 36, end - 36, y - 8, 36, 16) }
                }
                val start = pricePixels()
                assertTrue(start.distinct().size > 1)
                val edge = bitmap.getPixel(right - 1, y)
                panel.capture("$prefix-start38-$night")
                assertTrue(scroll.config[SemanticsActions.ScrollBy].action!!(axis.maxValue(), 0f))
                panel.advance(45)
                assertEquals(axis.maxValue(), axis.value(), 0f)
                panel.capture("$prefix-end38-$night")
                assertArrayEquals(start, pricePixels())
                assertNotEquals(edge, bitmap.getPixel(right - 1, y))
            } finally {
                bitmap.recycle()
                panel.close()
            }
        }
        activity.pause().stop().destroy()
    }

    @Test fun firstColumnStaysPutAndExpandingDoesNotMoveTheCodeHeader() {
        DeviceModeScreens.initEnvironment()
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val source = """
            | 线路 | 出发 | 换乘 | 票价 | 到达 |
            | --- | --- | --- | --- | --- |
            | 直达 | 08:30 | 0 | 120元 | 10:00 |
            | 转车 | 08:00 | 1 | 95元 | 11:10 |

            ~~~kotlin
        """.trimIndent() + "\n" + (1..23).joinToString("\n") { "val count$it = $it // $it" } + "\n~~~"
        for (night in listOf(false, true)) {
            val panel = Stage3TestPanel(activity.get(), dark = night, blur = false, reduceMotion = false) {
                val style = rememberMarkdownStyle(MarkdownTone.Answer)
                val document = remember(style) { staticMarkdownDocumentCache.parse(source, style.inline) }
                MarkdownContent(document, style, Modifier.fillMaxSize().background(EtaTheme.colors.canvas).padding(16.dp))
            }
            try {
                fun text(value: String) = panel.nodes().single {
                    it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { item -> item.text == value }
                }
                panel.advance(12)
                panel.capture("table38-$night")
                val first = text("直达").positionInRoot.x
                val moving = text("08:30").positionInRoot.x
                val scroll = panel.nodes().first { it.config.contains(SemanticsProperties.HorizontalScrollAxisRange) }
                assertTrue(scroll.config[SemanticsActions.ScrollBy].action!!(95f, 0f))
                panel.advance(45)
                assertEquals(first, text("直达").positionInRoot.x, 1f)
                assertTrue(text("08:30").positionInRoot.x < moving)
                panel.capture("scrolled38-$night")
                val header = text("kotlin").positionInRoot.y
                panel.click(text(activity.get().getString(R.string.speech_expand)))
                panel.advance(35)
                panel.capture("expanded38-$night")
                assertEquals(header, text("kotlin").positionInRoot.y, 1f)
                assertNotNull(text(activity.get().getString(R.string.speech_collapse)))
            } finally {
                panel.close()
            }
        }
        activity.pause().stop().destroy()
    }
}
