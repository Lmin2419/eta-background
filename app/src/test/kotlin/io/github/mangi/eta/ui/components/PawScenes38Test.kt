package io.github.mangi.eta.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.theme.EtaTheme
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.basic.Text

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w384dp-h264dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PawScenes38Test {
    @Test fun day() = render(false)
    @Test fun night() = render(true)

    private fun render(dark: Boolean) {
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var sample by mutableStateOf<PawMood?>(null)
        val moods = PawMood.entries
        val names = listOf("待机", "听", "想", "动手", "做成", "卡住")
        val panel = Stage3TestPanel(host.get(), dark, reduceMotion = false) {
            Box(Modifier.fillMaxSize().background(EtaTheme.colors.canvas), contentAlignment = Alignment.Center) {
                val now = sample
                if (now != null) EtaPawPair(now, size = 80.dp)
                else Column {
                    moods.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            row.forEach { mood ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    EtaPawPair(mood, size = 72.dp, animate = false)
                                    Text(names[mood.ordinal], style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
        val variant = if (dark) "dark" else "light"
        try {
            panel.advance(30)
            panel.capture("paw38/$variant/all")
            val first = panel.bitmap()
            panel.draw(first)
            panel.advance(12)
            val still = panel.bitmap()
            panel.draw(still)
            assertTrue(first.sameAs(still))
            first.recycle()
            still.recycle()
            var turns = 0
            for (from in moods) for (to in moods.drop(from.ordinal + 1)) {
                sample = from
                panel.advance(42)
                sample = to
                repeat(16) { i ->
                    panel.advance(if (i % 2 == 0) 1 else 2)
                    panel.capture("paw38/$variant/$from-$to-${i.toString().padStart(2, '0')}")
                }
                turns++
            }
            assertEquals(15, turns)
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
