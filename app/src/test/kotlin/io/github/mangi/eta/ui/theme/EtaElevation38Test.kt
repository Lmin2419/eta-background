package io.github.mangi.eta.ui.theme

import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EtaElevation38Test {
    @Test fun threeLevelsAndOneFloatingSurface() {
        assertEquals(3, EtaElevation.entries.size)
        assertEquals(EtaElevation.E2, EtaElevation.E3)
        val night = darkEtaColors()
        val levels = EtaElevation.entries.map { night.fillAt(it).luminance() }
        assertTrue(levels.zipWithNext().all { (a, b) -> b > a })
        val light = lightEtaColors()
        assertTrue(light.shadowNear.red > light.shadowNear.blue)
        assertTrue(light.shadowFar.alpha < light.shadowNear.alpha)
        assertTrue(night.surfaceEdge.alpha < light.surfaceEdge.alpha)
    }
}
