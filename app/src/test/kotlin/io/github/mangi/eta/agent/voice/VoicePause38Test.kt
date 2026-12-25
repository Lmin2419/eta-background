package io.github.mangi.eta.agent.voice

import org.junit.Assert.*
import org.junit.Test

class VoicePause38Test {
    @Test fun noTimerStartsBeforeSpeechAndManualModeNeverFinishes() {
        assertFalse(VoicePause(2000).complete(9000))
        val manual = VoicePause(0)
        manual.update(10, .9f, "好的。")
        assertFalse(manual.complete(30000))
    }

    @Test fun partialCorrectionAndNewSpeechExtendThePause() {
        val pause = VoicePause(2000)
        pause.update(0, .8f, "明天还有")
        assertFalse(pause.complete(2500))
        pause.update(2500, 0f, "明天还有会吗？")
        assertFalse(pause.complete(3699))
        assertTrue(pause.complete(3700))
        pause.update(3800, .7f, "明天还有会吗？")
        assertFalse(pause.complete(4000))
        assertTrue(pause.duration("I need to") > pause.duration("Do I need to go?"))
    }
}
