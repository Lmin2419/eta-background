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

    /** 厂商助理和电源菜单可能只是一个窗口，不会留下打开页面的记录。 */
    @Test fun aWindowThatTakesFocusAfterThePressCounts() {
        val other = testProbe("W 9.999 test.launcher\n" + press + "W 11.999 test.vendor.voice\nW 12.999 test.pang\nW 19.999 test.later")
        assertEquals(PowerFinding.OTHER, other.finding)
        assertEquals(listOf("test.vendor.voice"), other.components)
        assertEquals(PowerFinding.MENU, testProbe("MENU\n" + press + "W 11.999 test.launcher").finding)
        assertEquals(listOf("test.vendor/.Voice"), testProbe(press + "A 10.70 test.vendor/.Voice\nW 11.999 test.vendor").components)
        assertTrue(testProbe(press + "W 11.999 some title").components.isEmpty())
    }

    /** 真的把脚本跑一遍：系统命令换成假的，菜单只露面一会儿就被关掉。 */
    @Test fun theSampleScriptSeesAMenuThatWasClosedBeforeTheEnd() {
        val bin = java.nio.file.Files.createTempDirectory("pang-power").toFile()
        fun tool(name: String, body: String) = java.io.File(bin, name).apply { writeText("#!/bin/sh\n$body\n"); setExecutable(true) }
        tool("getevent", """[ "$1" = -pl ] && { echo '    KEY (0001): KEY_POWER'; exit 0; }
            echo '[    10.100000] EV_KEY       KEY_POWER            DOWN'
            echo '[    10.900000] EV_KEY       KEY_POWER            UP'; sleep 9""")
        tool("logcat", "exit 0")
        tool("dumpsys", """echo "$2" >> $bin/calls
            n=$(grep -c displays $bin/calls)
            if [ "$2" = displays ]; then
              case "${'$'}n" in
                1) echo '  mCurrentFocus=Window{a1 u0 test.pang/test.pang.Main}';;
                2) echo '  mCurrentFocus=Window{b2 u0 ActionsDialog}';;
                *) echo '  mCurrentFocus=Window{c3 u0 Private title}';;
              esac
            else
              printf '  Window #1 Window{a1 u0 x}:\n    mOwnerUid=1 package=test.pang appop=NONE\n'
              printf '  Window #2 Window{c3 u0 Private title}:\n    mDisplayId=0\n    mOwnerUid=2 package=test.vendor appop=NONE\n'
            fi""")
        try {
            val process = ProcessBuilder("sh", "-c", PowerSample.listen.replace("+ 12))", "+ 4))").replace("timeout 12", "timeout 4"))
                .apply { environment()["PATH"] = bin.path + ":" + environment()["PATH"] }.start()
            val out = process.inputStream.bufferedReader().readText()
            val lines = out.lines().map { it.trim() }
            assertTrue(out, "INPUT" in lines && "MENU" in lines && lines.last { it.isNotEmpty() } == "END")
            assertTrue(out, lines.any { Regex("""W \d+\.999 test\.vendor""").matches(it) })
            assertFalse(out, "Private" in out)
            assertEquals(out, PowerFinding.MENU, PowerSample.finish(PowerReport(), out, "test.pang", null, false).finding)
        } finally { bin.deleteRecursively() }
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
