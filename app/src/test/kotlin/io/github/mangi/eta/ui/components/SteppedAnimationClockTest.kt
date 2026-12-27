package io.github.mangi.eta.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SteppedAnimationClockTest {
    @Test
    fun pulseBreathesBetweenBoundsAndBack() {
        assertEquals(0.55f, pulseAlpha(0f, minAlpha = 0.55f), 0.001f)
        assertEquals(1f, pulseAlpha(0.5f, minAlpha = 0.55f), 0.001f)
        assertEquals(pulseAlpha(0.25f, 0.55f), pulseAlpha(0.75f, 0.55f), 0.001f)
        assertTrue(pulseAlpha(0.999f, 0.55f) < 0.56f)
        assertEquals(0.85f, pulseAlpha(0.5f, minAlpha = 0.36f, maxAlpha = 0.85f), 0.001f)
    }

    @Test
    fun phaseStaysInUnitRangeEvenForNegativeTime() {
        assertEquals(0.25f, steppedPhase(400_000_000L, periodMs = 1_600), 0.0001f)
        assertEquals(0.75f, steppedPhase(-400_000_000L, periodMs = 1_600), 0.0001f)
    }

    @Test
    fun decorativeTicksFollowWallFramesEvenWhenSystemAnimationSpeedChanges() {
        for (hz in listOf(24, 60, 90, 120)) {
            for (scale in listOf(0.5f, 1f, 2f)) {
                val clock = SteppedAnimationClock()
                val count = (1..5 * hz).count { frame ->
                    val before = clock.timeNanos
                    val delta = frame * 1_000_000_000L / hz - (frame - 1) * 1_000_000_000L / hz
                    clock.advance(delta, scale)
                    before != clock.timeNanos
                }
                assertEquals("hz=$hz scale=$scale", minOf(hz, 30) * 5, count)
                assertEquals(5_000_000_000.0 / scale, clock.frameNanos!!.toDouble(), 1_000.0)
            }
        }
    }
}
