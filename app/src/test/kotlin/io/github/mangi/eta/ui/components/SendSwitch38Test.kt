package io.github.mangi.eta.ui.components

import android.app.Application
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.theme.EtaMotion
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS-w180dp-h240dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SendSwitch38Test {
    @Test fun light() = capture(false, false)
    @Test fun dark() = capture(true, false)
    @Test fun reduced() = capture(false, true)

    private fun capture(night: Boolean, reduced: Boolean) {
        assertEquals(120, EtaMotion.SendSwitchMillis)
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var action by mutableStateOf(ComposerAction.Send)
        val events = mutableListOf<String>()
        val panel = Stage3TestPanel(host.get(), dark = night, reduceMotion = reduced, blur = false) {
            Box(Modifier.fillMaxSize().background(EtaTheme.colors.canvas), contentAlignment = Alignment.Center) {
                ComposerActionButton(action, action.name, "hold", { events += action.name },
                    {}, {}, { events += "hold" })
            }
        }
        try {
            panel.advance(16)
            fun button() = panel.nodes().single { it.config.getOrNull(SemanticsProperties.Role) == Role.Button }
            val bounds = button().boundsInRoot
            val x = bounds.center.x.toInt()
            val top = (bounds.center.y - bounds.height * .27f).toInt()
            val bottom = (bounds.center.y + bounds.height * .27f).toInt()
            val start = panel.bitmap().also { panel.draw(it) }
            val frame = panel.bitmap()
            val end = panel.bitmap()
            try {
                var sawTop = false
                var sawBottom = false
                val folder = if (reduced) "reduced" else if (night) "dark" else "light"
                repeat(16) { i ->
                    if (i == 2) action = ComposerAction.Stop
                    panel.advance()
                    panel.capture("send38/$folder/${i.toString().padStart(2, '0')}")
                    panel.draw(frame)
                    assertEquals(bounds, button().boundsInRoot)
                    fun changed(y: Int) = abs(Color.red(frame.getPixel(x, y)) - Color.red(start.getPixel(x, y))) > 35
                    sawTop = sawTop || changed(top)
                    sawBottom = sawBottom || changed(bottom)
                    if (i == 4) {
                        val controls = button().config
                        assertEquals(listOf("Stop"), controls[SemanticsProperties.ContentDescription])
                        assertTrue(controls[SemanticsActions.OnClick].action!!.invoke())
                        assertEquals(listOf("Stop"), events)
                    }
                    if (i == 12) panel.draw(end)
                }
                assertEquals(!reduced, sawTop)
                assertEquals(!reduced, sawBottom)
                assertFalse(start.sameAs(end))
                assertTrue(frame.sameAs(end))
                action = ComposerAction.Send
                panel.advance(4)
                action = ComposerAction.Stop
                panel.advance(3)
                action = ComposerAction.Queue
                panel.advance(16)
                panel.draw(frame)
                assertTrue("Interrupted switch left a mark", start.sameAs(frame))
                action = ComposerAction.Stop
                panel.advance(4)
                action = ComposerAction.Microphone
                panel.advance(50)
                panel.draw(frame)
                assertFalse(start.sameAs(frame))
                assertFalse(end.sameAs(frame))
                assertTrue(button().config[SemanticsActions.OnLongClick].action!!.invoke())
                assertEquals(listOf("Stop", "hold"), events)
                action = ComposerAction.Send
                panel.advance(50)
                panel.draw(frame)
                assertTrue(start.sameAs(frame))
            } finally {
                start.recycle()
                frame.recycle()
                end.recycle()
            }
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
