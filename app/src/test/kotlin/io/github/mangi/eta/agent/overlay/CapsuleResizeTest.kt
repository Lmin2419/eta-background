package io.github.mangi.eta.agent.overlay

import android.app.Application
import android.os.Looper
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CapsuleResizeTest {
    private var width = 300
    private val updates = mutableListOf<IntSize>()
    private val frame = CapsuleFrame(size = { IntSize(width, 72) }, apply = { updates += it })
    private fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test fun aStreamOfUpdatesCannotKeepAnInvisibleWindowOpen() {
        frame.start()
        frame.tuck(true)
        repeat(6) { advance(90); frame.fit() }
        assertEquals(listOf(IntSize(300, 1)), updates)
        frame.tuck(false)
        assertEquals(IntSize(300, 72), frame.current)
        repeat(6) { width -= 10; frame.fit(); advance(90) }
        assertEquals(IntSize(250, 72), frame.current)
        advance(500)
        assertEquals(IntSize(240, 72), frame.current)
    }

    @Test fun reverseAndDetachInvalidateTheDelayedResize() {
        frame.start()
        frame.tuck(true)
        advance(100)
        frame.tuck(false)
        advance(500)
        frame.tuck(true)
        frame.stop()
        advance(600)
        assertEquals(emptyList<IntSize>(), updates)
    }
}
