package io.github.mangi.eta.ui.components

import android.app.Application
import android.graphics.Color as Pixel
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.theme.EtaMotion
import io.github.mangi.eta.ui.theme.EtaTheme
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.basic.Text
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w360dp-h320dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FirstWord38Test {
    @Test fun noOverlapInEitherDirection() {
        assertEquals(80, EtaMotion.FirstWordFadeMillis)
        for (i in (0..1000) + (1000 downTo 0)) {
            val progress = i / 1000f
            val mark = 1f - firstWordMarkFade(progress)
            val text = firstWordTextAlpha(progress)
            assertTrue(mark == 0f || text == 0f)
        }
        assertEquals(0f, firstWordMarkFade(0f), 0f)
        assertEquals(1f, firstWordTextAlpha(1f), 0f)
        assertTrue(firstWordTextAlpha(.6f) > 0f)
        assertTrue(firstWordTextAlpha(.8f) < 1f)
    }

    @Test fun light() = render(false, false)
    @Test fun dark() = render(true, false)
    @Test fun reduced() = render(false, true)

    private fun render(night: Boolean, reduced: Boolean) {
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var waiting by mutableStateOf(true)
        val panel = Stage3TestPanel(host.get(), dark = night, reduceMotion = reduced, blur = false) {
            Box(Modifier.fillMaxSize().background(EtaTheme.colors.canvas).padding(20.dp)) {
                FirstWord(waiting) {
                    Text("两趟高铁可选。", color = EtaTheme.colors.textPrimary, style = EtaTheme.type.body)
                }
            }
        }
        try {
            panel.advance(8)
            val bitmap = panel.bitmap()
            try {
                fun ink(): Int {
                    panel.draw(bitmap)
                    val base = Pixel.red(bitmap.getPixel(0, 0))
                    // 只量正文右半段，避开左侧 22dp 的脚印。
                    var level = 0
                    for (x in 56..160) for (y in 16..72) {
                        level = maxOf(level, abs(Pixel.red(bitmap.getPixel(x, y)) - base))
                    }
                    return level
                }
                waiting = false
                panel.advance(2)
                val full = ink()
                assertTrue(full > 100)
                waiting = true
                panel.advance(28)
                val levels = (0..15).map { frame ->
                    if (frame == 2) waiting = false
                    panel.advance()
                    val folder = if (reduced) "reduced" else if (night) "dark" else "light"
                    panel.capture("first38/$folder/${frame.toString().padStart(2, '0')}")
                    ink()
                }
                assertEquals(0, levels.first())
                assertEquals(full, levels.last())
                if (reduced) assertEquals(full, levels[3])
                else assertTrue("No intermediate text frame: $levels", levels.any { it in 5 until full - 5 })

                waiting = true
                panel.advance(28)
                waiting = false
                panel.advance(4)
                waiting = true
                panel.advance(3)
                assertEquals(0, ink())
                waiting = false
                panel.advance(15)
                assertEquals(full, ink())
            } finally { bitmap.recycle() }
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
