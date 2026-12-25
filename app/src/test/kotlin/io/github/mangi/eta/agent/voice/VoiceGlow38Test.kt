package io.github.mangi.eta.agent.voice

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.theme.EtaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w384dp-h600dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VoiceGlow38Test {
    @Test fun light() = render(false)
    @Test fun dark() = render(true)

    private fun render(dark: Boolean) {
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var tick = 0
        val times = mutableListOf<Long>()
        var level by mutableFloatStateOf(0f)
        val panel = Stage3TestPanel(host.get(), dark = dark, reduceMotion = false) {
            Box(Modifier.fillMaxSize().background(EtaTheme.colors.canvas))
            EtaAssistantGlow(true, { tick++ }, Modifier.drawWithContent {
                val begin = System.nanoTime()
                drawContent()
                times += System.nanoTime() - begin
            }, level = { level }, panelHeight = { 140 })
        }
        val mode = if (dark) "dark" else "light"
        try {
            panel.advance(1)
            val b = panel.bitmap()
            repeat(80) { i ->
                if (i >= 48) level = (i % 12) / 12f
                panel.advance(1)
                panel.draw(b)
                if (i < 32 && i % 2 == 0) panel.capture("power5/$mode-Wake-${(i / 2).toString().padStart(2, '0')}")
            }
            val sorted = times.sorted()
            println("power5 $mode count=${times.size} p50=${sorted[times.size / 2]} " +
                "p95=${sorted[(times.size * 95) / 100]} max=${sorted.last()}")
            assertEquals(1, tick)
            level = 0f
            panel.advance(60)
            panel.draw(b)
            panel.advance(40)
            val end = panel.bitmap()
            panel.draw(end)
            assertTrue(b.sameAs(end))
            end.recycle()
            b.recycle()
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
