package io.github.mangi.eta.ui.components

import io.github.mangi.eta.ui.markdown.RevealCadence
import io.github.mangi.eta.ui.markdown.smoothRevealSpeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import androidx.compose.ui.geometry.Offset

class ChatCadence37Test {
    @Test fun sendStartsAtTextAndFollowsTheImeToTheNewDestination() {
        val origin = Offset(18f, 500f)
        val target = Offset(200f, 160f)
        val shifted = Offset(200f, 300f)
        assertEquals(origin, target + sentTextDelta(origin, target, 1f))
        assertEquals(Offset(109f, 400f), shifted + sentTextDelta(origin, shifted, .5f))
        assertEquals(shifted, shifted + sentTextDelta(origin, shifted, 0f))
    }

    @Test fun onePacketHasOnePaceAndNextBurstCanAccelerate() {
        val pulse = RevealCadence()
        val frame = 1f / 60f
        for (remaining in 120 downTo 10 step 10) {
            assertEquals(600f, smoothRevealSpeed(pulse.paceFor(remaining.toFloat(), frame)), .01f)
        }
        assertTrue(pulse.paceFor(300f, frame) in 121f..299f)
        assertEquals(0f, pulse.paceFor(0f, frame), 0f)
        assertEquals(36f, smoothRevealSpeed(pulse.paceFor(1f, frame)), 0f)
    }

    @Test fun oversizedCodeBlockDoesNotTeleportAndReaderCanDetachAndReturn() {
        val distance = hiddenTailDistance(-120, 8200, 760, 1f)
        assertEquals(7320f, distance, 0f)
        assertTrue(smoothBottomFollowStep(distance, 1f / 60, 1f) in 1f..12.1f)
        assertTrue(hiddenTailDistance(100, 30, 130, 1f) > 0)
        val detached = resolveKeepBottomAnchored(true, true, false)
        assertEquals(false, detached)
        assertEquals(BottomFollowDecision(), resolveBottomFollowDecision(detached, 7, null, 760, 6))
        assertTrue(resolveKeepBottomAnchored(detached, false, true))
    }
}
