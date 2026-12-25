package io.github.mangi.eta.ui.app.hub

import androidx.compose.ui.unit.Density
import io.github.mangi.eta.ui.app.compactWindowDensity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeTouch38Test {
    @Test fun narrowWindowKeepsPhysicalTapTargetAndLeavesRoomForModel() {
        val platform = Density(3.25f, fontScale = 2f)
        for (width in listOf(210, 250, 275, 300, 319, 320, 411)) {
            val layout = compactWindowDensity(platform, (width * platform.density).toInt())
            val size = homeTouchSize(platform.density, layout.density).value
            val touchDp = size * layout.density / platform.density
            assertTrue("$width", touchDp >= 43.999f)
            assertTrue("$width", 3 * size + 32 <= width * platform.density / layout.density)
            if (width >= 320) assertEquals(48f, size, 0f)
        }
    }
}
