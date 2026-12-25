package io.github.mangi.eta.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.data.model.AppearanceThemeMode
import io.github.mangi.eta.ui.theme.EtaMotion
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.EtaThemeShift
import io.github.mangi.eta.ui.theme.darkEtaColors
import io.github.mangi.eta.ui.theme.lightEtaColors
import io.github.mangi.eta.ui.theme.toward
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w360dp-h600dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EtaThemeShift38Test {
    @Test fun paletteBlendsContentAndBackgroundWithExactEndpoints() {
        val a = lightEtaColors()
        val b = darkEtaColors()
        assertEquals(a, a.toward(b, 0f))
        assertEquals(b, a.toward(b, 1f))
        val mid = a.toward(b, .5f)
        for (edge in listOf(a, b)) {
            assertNotEquals(edge.canvas, mid.canvas)
            assertNotEquals(edge.textPrimary, mid.textPrimary)
            assertNotEquals(edge.surfaceRaised, mid.surfaceRaised)
            assertNotEquals(edge.primaryButton, mid.primaryButton)
        }
        assertEquals(240, EtaMotion().themeFade)
        assertEquals(380, EtaMotion().long)
    }

    @Test fun systemFadeAndCircularClipKeepOneListAndDraft() {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var dark by mutableStateOf(false)
        var frame by mutableStateOf<ImageBitmap?>(null)
        var amount by mutableFloatStateOf(0f)
        lateinit var list: LazyListState
        lateinit var editor: TextFieldState
        val shift = EtaThemeShift()
        val panel = Stage3TestPanel(host.get(), reduceMotion = false) {
            val palette = shift.palette(if (dark) darkEtaColors() else lightEtaColors(),
                AppearanceThemeMode.SYSTEM, EtaMotion())
            val old = frame
            val mask = if (old != null) Modifier.revealThemePage(old, Offset(8f, 8f)) { amount } else Modifier
            EtaTheme(palette, EtaMotion()) {
                val position = rememberLazyListState(5, 3)
                val field = rememberTextFieldState(initialText = "未发出的草稿")
                SideEffect { list = position; editor = field }
                Box(mask.fillMaxSize().background(EtaTheme.colors.canvas).padding(24.dp)) {
                    LazyColumn(state = position) {
                        items(100) { index ->
                            val style = EtaTheme.type.rowTitle.copy(color = EtaTheme.colors.textPrimary)
                            if (index == 6) BasicTextField(state = field, textStyle = style)
                            else BasicText("任务 $index", style = style)
                        }
                    }
                }
            }
        }
        try {
            panel.advance(10)
            val firstList = list
            val firstEditor = editor
            val white = lightEtaColors().canvas.toArgb()
            val black = darkEtaColors().canvas.toArgb()
            val work = panel.bitmap()
            dark = true
            panel.advance(6)
            panel.draw(work)
            assertNotEquals(white, work.getPixel(8, 8))
            assertNotEquals(black, work.getPixel(8, 8))
            panel.capture("theme38/fade")
            panel.advance(25)
            panel.draw(work)
            assertEquals(black, work.getPixel(8, 8))
            // 用当前测试窗口刚画的深色帧喂给同一裁绘函数，软件画布不依赖硬件图层读回。
            frame = work.asImageBitmap()
            shift.pending = EtaThemeShift.Selection(AppearanceThemeMode.SYSTEM, reveal = true)
            dark = false
            panel.advance(3)
            val result = panel.bitmap()
            for (p in listOf(0f, .25f, .5f, .75f, 1f)) {
                amount = p
                panel.advance()
                panel.draw(result)
                assertEquals(if (p == 0f) black else white, result.getPixel(8, 8))
                assertEquals(if (p == 1f) white else black, result.getPixel(result.width - 8, result.height - 8))
                panel.capture("theme38/reveal-${(p * 100).toInt()}")
                assertSame(firstList, list)
                assertSame(firstEditor, editor)
                assertEquals("未发出的草稿", editor.text.toString())
                assertEquals(5, list.firstVisibleItemIndex)
                assertEquals(3, list.firstVisibleItemScrollOffset)
            }
            frame = null
            panel.advance(2)
            work.recycle()
            result.recycle()
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
