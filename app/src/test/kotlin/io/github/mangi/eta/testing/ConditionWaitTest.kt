package io.github.mangi.eta.testing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ConditionWaitTest {
    @Test fun anAlreadyReadyResultNeverAdvancesTheUi() {
        assertTrue(awaitFor(0, { true }) { error("Already ready") })
        assertFalse(awaitFor(0, { false }) { error("Deadline reached") })
    }

    @Test fun stopsOnTheFirstFrameThatMatches() {
        var frames = 0
        assertTrue(awaitFor(1_000, { frames == 2 }) { frames++ })
        assertEquals(2, frames)
    }

    @Test fun interruptDoesNotTurnIntoASuccessfulWait() {
        try {
            Thread.currentThread().interrupt()
            assertThrows(InterruptedException::class.java) { awaitFor(1_000, { false }) }
        } finally {
            Thread.interrupted()
        }
    }
}
