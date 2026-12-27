package io.github.mangi.eta.agent.device

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import io.github.mangi.eta.agent.accessibility.DisplayCaptureDelay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DisplayCapture42Test {
    @Test fun masksClipEdgesAndLeaveTheOriginalContentAlone() {
        val bitmap = Bitmap.createBitmap(200, 400, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.YELLOW)
        val frame = DisplayOverlay(listOf(Rect(50, -5, 150, 45)), edge = 12)
        val masks = frame.masks(200, 400)
        val sanitized = frame.mask(bitmap, masks)
        assertEquals(Rect(50, 0, 150, 45), masks.first())
        for ((x, y) in listOf(75 to 44, 1 to 100, 100 to 399, 199 to 101, 25 to 2)) {
            assertEquals(DisplayOverlay.FILL, sanitized.getPixel(x, y))
        }
        assertEquals(Color.YELLOW, sanitized.getPixel(100, 200))
        assertFalse(frame.isBlack(sanitized))
        sanitized.recycle()
    }

    @Test fun statusBarAndOwnWindowCannotTurnProtectedContentIntoAnImage() {
        val bitmap = Bitmap.createBitmap(200, 400, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLACK)
        val frame = DisplayOverlay(listOf(Rect(60, 120, 180, 200)), edge = 10)
        val covered = frame.mask(bitmap, frame.masks(200, 400))
        covered.setPixel(80, 7, Color.YELLOW)
        assertTrue(frame.isBlack(covered))
        covered.recycle()
    }

    @Test fun throttleWaitsForQuotaAndRetriesTheSystemRejectionOnlyOnce() {
        for ((sdk, gap) in listOf(30 to 1001L, 31 to 334L, 33 to 334L)) {
            var now = 0L
            val throttle = DisplayCaptureDelay(sdk, { now }, { now += it })
            var calls = 0
            throttle.capture { ++calls == 1 }
            assertEquals(2, calls)
            assertEquals(gap, now)
            now += 105
            throttle.capture { calls++; false }
            assertEquals(3, calls)
            assertEquals(2 * gap, now)
            throttle.capture { calls++; true }
            assertEquals(5, calls)
        }
    }

    @Test fun exclusionsAndUnknownApplicationWindowsBlockBothShellAndAccessibility() {
        val excluded = setOf("covered.app")
        assertFalse(DisplayCapture.allowed("covered.app", true, excluded))
        assertFalse(DisplayCapture.allowed(null, true, excluded))
        assertTrue(DisplayCapture.allowed("other.app", true, excluded))
    }
}
