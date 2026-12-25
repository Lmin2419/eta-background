package io.github.mangi.eta.agent.voice

import io.github.mangi.eta.agent.voice.VoiceConversation.Access
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class VoiceMicrophone38Test {
    @Test fun lockScreenExceptionIsOnlyForAnExplicitTapOnAVisiblePanel() {
        for (bits in 0 until 64) {
            val visible = bits and 1 != 0
            val awake = bits and 2 != 0
            val locked = bits and 4 != 0
            val call = bits and 8 != 0
            val recording = bits and 16 != 0
            val manual = bits and 32 != 0
            val access = VoiceConversation.access(visible, awake, locked, call, recording, manual)
            when {
                !awake || !visible -> assertEquals(Access.Closed, access)
                locked && !manual -> assertEquals(Access.Closed, access)
                call || recording -> assertEquals(Access.Busy, access)
                else -> assertEquals(Access.Allowed, access)
            }
        }
    }

    @Test fun detectorClosesBeforeTheSystemReportsRelease() = runBlocking {
        val pending = ArrayDeque(listOf(Access.Busy, Access.Busy, Access.Busy, Access.Allowed))
        var elapsed = 0L
        val access = VoiceConversation.awaitMicrophone({ pending.removeFirst() }) { elapsed += it }
        assertEquals(Access.Allowed, access)
        assertEquals(120L, elapsed)
        assertTrue(pending.isEmpty())
    }

    @Test fun genuineContentionTimesOutAndClosingThePanelAbortsImmediately() = runBlocking {
        var elapsed = 0L
        assertEquals(Access.Busy, VoiceConversation.awaitMicrophone({ Access.Busy }) { elapsed += it })
        assertEquals(400L, elapsed)
        var closed = false
        assertEquals(Access.Closed, VoiceConversation.awaitMicrophone({
            if (closed) Access.Closed else Access.Busy
        }) {
            assertFalse(closed)
            closed = true
        })
        assertEquals(Access.Allowed, VoiceConversation.awaitMicrophone({ Access.Allowed }) { fail("no delay when free") })
    }
}
