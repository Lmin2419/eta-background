package io.github.mangi.eta.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VisibleClockTest {
    @Test fun timersShareOneWakeupAndStopWhenOffscreenOrWhenTheActivityStops() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var reads = 0
        val clock = VisibleClock(controller.get().lifecycleScope) {
            reads++
            TimeSample(reads * 1_000L, reads * 1_000L + 100)
        }
        val visible = mutableStateOf(false)
        val readings = LongArray(8)
        val panel = Stage3TestPanel(controller.get()) {
            if (visible.value) repeat(readings.size) { index ->
                val sample = clock.now()
                SideEffect { readings[index] = sample.elapsedMs }
            }
        }
        try {
            panel.advance(80)
            assertEquals(0, reads)
            visible.value = true
            panel.advance(10)
            assertEquals(1, reads)
            assertTrue(readings.all { it == 1_000L })
            panel.advance(65)
            assertEquals(2, reads)
            assertTrue(readings.all { it == 2_000L })
            visible.value = false
            panel.advance(160)
            assertEquals(2, reads)
            visible.value = true
            panel.advance(10)
            assertEquals(3, reads)
            controller.pause().stop()
            panel.advance(160)
            assertEquals(3, reads)
        } finally {
            panel.close()
            controller.destroy()
        }
    }
}
