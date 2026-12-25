package io.github.mangi.eta.agent.voice

import org.junit.Assert.*
import org.junit.Test

class VoiceInterrupt38Test {
    @Test fun twentyInterruptionsNeedSustainedSpeechAndFireOnlyOnce() {
        repeat(20) {
            val gate = VoiceInterruptGate()
            repeat(50) { assertFalse(gate.accept(.01f)) }
            assertFalse(gate.accept(.15f))
            assertFalse(gate.accept(.12f))
            assertFalse(gate.accept(.005f))
            val fired = List(12) { gate.accept(.14f) }
            assertEquals(1, fired.count { it })
            assertTrue((fired.indexOf(true) + 1) * 20 < 200)
        }
    }
}
