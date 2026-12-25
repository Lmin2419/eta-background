package io.github.mangi.eta.agent.operate

import io.github.mangi.eta.agent.model.AgentModelClient
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Test

/** Geometry-only synthetic checks. No screenshot, device input or platform permission. */
class OfflineGeometry39Test {
    @Test fun normalizedCoordinatesStayInSyntheticPortraitLandscapeAndBackgroundBounds() {
        val image = AgentModelClient.ModelImage("fixture", "image/png", 0)
        for ((width, height) in listOf(1080 to 2400, 720 to 1520, 2400 to 1080, 600 to 1100)) {
            val side = maxOf(width, height)
            val across = side / width.toFloat()
            val down = side / height.toFloat()
            val sent = ScreenPicture.Sent(image, across, down)
            for ((x, y) in listOf(0 to 0, 120 to 250, 500 to 500, 840 to 730, 999 to 999)) {
                val paddedX = (x / across).roundToInt()
                val paddedY = (y / down).roundToInt()
                val actual = checkNotNull(sent.toScreen(paddedX, paddedY))
                // Input is quantized to 0..999; do not claim subpixel/device hit precision.
                assertTrue("$width x $height $x: ${actual.first}", abs(actual.first - x) <= 2)
                assertTrue("$width x $height $y: ${actual.second}", abs(actual.second - y) <= 2)
            }
            if (width < height) assertNull(sent.toScreen(999, 500))
            if (height < width) assertNull(sent.toScreen(500, 999))
        }
    }
}
