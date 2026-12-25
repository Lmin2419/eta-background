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

    private class Output : SpeechAudioOutput {
        var frame = 0L
        var pauses = 0
        var resumes = 0
        var closed = false
        var canPause = true
        override fun pauseForSpeech(): Boolean {
            if (closed || !canPause) return false
            pauses++
            return true
        }
        override fun resumeAfterSpeech() { if (!closed) resumes++ }
        override fun position() = frame
        override fun write(bytes: ByteArray) = Unit
        override fun finish() = Unit
        override fun drained() = closed
        override fun close() { closed = true }
    }

    private fun start(output: Output): VoicePauseProbe {
        val probe = VoicePauseProbe(output)
        repeat(40) { assertFalse(probe.observe(.24f) { 100 }) }
        output.frame = 1L
        repeat(15) { assertFalse(probe.observe(.21f) { 100 }) }
        assertEquals(0, output.pauses)
        return probe
    }

    @Test fun firstEchoBurstsSteadyTonesAndDecayResumeTheOriginalTrack() {
        for (sample in listOf(listOf(.0f, .0f, .0f, .0f), List(4) { .14f }, listOf(.2f, .14f, .09f, .03f))) {
            val output = Output()
            val probe = start(output)
            repeat(3) { assertFalse(probe.observe(.15f) { 100 }) }
            assertEquals(1, output.pauses)
            repeat(2) { assertFalse(probe.observe(.20f) { 95 }) }
            sample.forEach { assertFalse(probe.observe(it) { 100 }) }
            assertEquals(1, output.resumes)
            assertFalse(output.closed)
            assertEquals(1L, output.position())
            repeat(10) { assertFalse(probe.observe(.2f) { 100 }) }
            assertEquals(1, output.pauses)
            probe.close()
            assertEquals(1, output.resumes)
        }
    }

    @Test fun energyAloneAndAnUnavailablePauseNeverStopSpeech() {
        val output = Output()
        val probe = start(output)
        repeat(60) { assertFalse(probe.observe(.3f) { 0 }) }
        output.canPause = false
        repeat(60) { assertFalse(probe.observe(.18f) { 100 }) }
        assertEquals(0, output.pauses)
        assertFalse(output.closed)
    }

    @Test fun sustainedVoicedFramesAreConfirmedAfterPausingAndWaitingForEcho() {
        repeat(20) {
            val output = Output()
            val probe = start(output)
            repeat(3) { assertFalse(probe.observe(.21f) { 100 }) }
            assertEquals(1, output.pauses)
            repeat(2) { assertFalse(probe.observe(.0f) { 0 }) }
            repeat(3) { assertFalse(probe.observe(.13f) { 105 }) }
            assertTrue(probe.observe(.16f) { 96 })
            output.close()
            probe.close()
            assertEquals(0, output.resumes)
        }
    }

    @Test fun cancelDuringPauseRestoresOnlyThisTrackAndNextWordsStayADraftWhileRunning() {
        val output = Output()
        val probe = start(output)
        repeat(3) { assertFalse(probe.observe(.24f) { 90 }) }
        probe.close()
        probe.close()
        assertEquals(1, output.resumes)
        for (text in listOf("好了", "确定", "换个时间", "stop", "没事了")) {
            assertEquals(VoiceConversation.Reply.TapRequired, VoiceConversation.reply(text, interruptedRun = true))
        }
    }
}
