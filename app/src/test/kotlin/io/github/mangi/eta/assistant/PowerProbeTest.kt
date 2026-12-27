package io.github.mangi.eta.assistant

import org.junit.Assert.*
import org.junit.Test

class PowerProbeTest {
    private val press = "K 10.123456 DOWN\nK 10.923456 UP\n"
    private fun testProbe(events: String?, check: VoiceCheck = VoiceCheck.READY, visible: Long? = null,
                          call: Boolean = false): PowerReport {
        val fake = object : AssistantChannel {
            override val viaAdb = true
            override fun run(command: String, input: ByteArray, asSystem: Boolean): String {
                assertFalse(asSystem)
                if (events == null) throw AssistantSetupFailure("COMMAND_RESULT_UNKNOWN")
                return "INPUT\n$events\nEND"
            }
        }
        var calls = 0
        return PowerProbeRun(fake, "test.pang", { PowerReadback(true, true, "5", true) },
            { check }, { ++calls > 1 && call }, { visible }).run {}
    }

    @Test fun serviceStartedIsNotAVisibleWindowOrAnExplicitDenial() {
        assertEquals(VoiceCheck.NO_FRAME, checkOverlayStage(true, WakeStage.SERVICE))
        assertEquals(VoiceCheck.BLOCKED, checkOverlayStage(true, WakeStage.BLOCKED))
        assertEquals(VoiceCheck.NO_OVERLAY, checkOverlayStage(false, WakeStage.SERVICE))
        assertEquals(VoiceCheck.NO_SERVICE, checkOverlayStage(true, WakeStage.SESSION))
        assertEquals(VoiceCheck.NO_SESSION, checkOverlayStage(true, null))
        assertEquals(VoiceCheck.READY, checkOverlayStage(true, WakeStage.VISIBLE))
        assertEquals(PowerFinding.OK, testProbe(press, VoiceCheck.DENIED, visible = 10600).finding)
    }

    @Test fun physicalEvidenceAndDirectCommandAreIndependent() {
        assertEquals(PowerFinding.APP, testProbe(press, VoiceCheck.NO_SESSION).finding)
        assertEquals(PowerFinding.MENU, testProbe(press + "MENU").finding)
        assertEquals(PowerFinding.NOTHING, testProbe(press, visible = 9123).finding)
        assertEquals(PowerFinding.OK, testProbe(press, visible = 10600).finding)
        val other = testProbe(press + "A 10.700 test.other/.Assistant")
        assertEquals(PowerFinding.OTHER, other.finding)
        assertEquals(800L, other.held)
        assertEquals(listOf("test.other/.Assistant"), other.components)
    }

    @Test fun interruptionIsNeverAnAssistantFailureOrSuccess() {
        assertEquals(PowerFinding.LOST, testProbe(null).finding)
        assertEquals(PowerFinding.CALL, testProbe(press, call = true).finding)
        assertEquals(PowerFinding.NO_PRESS, testProbe("", visible = 10500).finding)
        assertEquals(PowerFinding.SHORT, testProbe("K 10.00 DOWN").finding)
        assertEquals(PowerFinding.MULTIPLE, testProbe(press + press).finding)
        assertEquals(PowerFinding.UNREADABLE, PowerSample.finish(PowerReport(), "END", "test.pang", null, false).finding)
    }

    @Test fun onlyInWindowValidatedNamesSurvive() {
        val output = testProbe(press + """A 9.90 app.other/.Launch
            |A 10.50 test.pang/.Assistant
            |A 10.70 fake/.Launch?arg=value
            |A 10.70 app.other/.Settings token
            |A 19.10 app.other/.Later
            |title.example
            |A 10.70 app.other/.Allowed""".trimMargin())
        assertEquals(listOf("app.other/.Allowed"), output.components)
        assertFalse(output.toString().contains("token"))
    }

    @Test fun realtimeKernelAndUptimeEvidenceShareOneWindow() {
        val sample = "K 1700000010.100 DOWN\nK 1700000010.900 UP\nA 10.50 app.other/.Wake\nEND"
        val result = PowerSample.finish(PowerReport(), sample, "test.pang", 10500L, false, 1700000000000L)
        assertEquals(PowerFinding.OK, result.finding)
        assertEquals(listOf("app.other/.Wake"), result.components)
        assertEquals(800L, result.held)
    }

    @Test fun settingsCannotClaimAnotherUsersAssistant() {
        val snapshot = AssistantSnapshot(0, listOf("example"), mapOf(AssistantSetting.LONG_PRESS to "sensitive"))
        assertEquals(PowerReadback(false, false, "—", false), PowerReadback.from(snapshot, "test.pang", false))
    }
}
