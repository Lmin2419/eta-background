package io.github.mangi.eta.ui.ask

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShotHint38Test {
    @Test fun enteringAndDismissingPartwayShareTheSamePose() {
        val frames = (0..15).map { shotHintPose(it / 15f) }
        assertEquals(0f, frames.first().alpha, 0f)
        assertEquals(ShotHintPose(1f, 1f), frames.last())
        frames.zipWithNext().forEach { (a, b) ->
            assertTrue(a.alpha < b.alpha && a.scale < b.scale)
        }
        val exit = (8 downTo 0).map { shotHintPose(frames[8].alpha * it / 8f) }
        assertEquals(frames[8], exit.first())
        assertEquals(frames.first(), exit.last())
        assertTrue(exit.zipWithNext().all { (a, b) -> b.alpha < a.alpha && b.scale < a.scale })
    }
}
