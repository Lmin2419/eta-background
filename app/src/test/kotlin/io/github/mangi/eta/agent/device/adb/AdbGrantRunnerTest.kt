package io.github.mangi.eta.agent.device.adb

import io.github.mangi.eta.agent.device.ShellGrants
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 内置无线调试补齐的流程：无线调试关着时临时打开、用完一定关回去；没配对、没开都要给出对的原因。 */
class AdbGrantRunnerTest {
    private val steps = listOf(
        ShellGrants.Step("overlay", listOf("appops set 'p' SYSTEM_ALERT_WINDOW allow")),
        ShellGrants.Step("secure_settings", listOf("pm grant 'p' android.permission.WRITE_SECURE_SETTINGS")),
    )

    private class Switch(var on: Boolean, private val writable: Boolean = true) : AdbGrantRunner.WirelessSwitch {
        val writes = mutableListOf<Boolean>()
        override fun isOn() = on
        override fun set(on: Boolean): Boolean {
            writes += on
            if (writable) this.on = on
            return writable
        }
    }

    private class Session(val ran: MutableList<String>) : AdbGrantRunner.ShellSession {
        var closed = false
        override fun run(command: String, stdin: ByteArray?, timeoutMs: Int): ShellGrants.ShellOutput {
            ran += command
            return ShellGrants.ShellOutput(0)
        }
        override fun close() { closed = true }
    }

    @Test
    fun portAlreadyOpenRunsEverythingWithoutTouchingTheSwitch() = runBlocking {
        val ran = mutableListOf<String>()
        val switch = Switch(on = true)
        var session: Session? = null
        val outcome = AdbGrantRunner({ 37123 }, { port -> assertEquals(37123, port); Session(ran).also { session = it } }, switch).run(steps)
        assertEquals(listOf(true, true), (outcome as AdbGrantRunner.Outcome.Done).results.map { it.ok })
        assertEquals(2, ran.size)
        assertTrue(session!!.closed)
        assertTrue(switch.writes.isEmpty())
    }

    @Test
    fun offAndWithoutSecureSettingsAsksTheUserToTurnItOn() = runBlocking {
        var opened = false
        val outcome = AdbGrantRunner({ null }, { opened = true; Session(mutableListOf()) }, wirelessSwitch = null).run(steps)
        assertEquals(AdbGrantRunner.Outcome.Failed(WirelessAdb.Problem.WIRELESS_DEBUGGING_OFF), outcome)
        assertTrue(!opened)
    }

    @Test
    fun turnsWirelessDebuggingOnForTheRunAndBackOff() = runBlocking {
        val switch = Switch(on = false)
        val lookups = mutableListOf<Long>()
        val outcome = AdbGrantRunner(
            findPort = { timeout -> lookups += timeout; if (switch.on) 40001 else null },
            open = { Session(mutableListOf()) },
            wirelessSwitch = switch,
        ).run(steps)
        assertTrue(outcome is AdbGrantRunner.Outcome.Done)
        assertEquals(listOf(true, false), switch.writes)
        assertEquals(listOf(AdbGrantRunner.QUICK_LOOK_MS, AdbGrantRunner.SLOW_LOOK_MS), lookups)
    }

    @Test
    fun engineDeploymentLeavesWirelessDebuggingOnSoAdbdKeepsTheEngineAlive() = runBlocking {
        val switch = Switch(on = false)
        val opened = AdbGrantRunner(
            findPort = { if (switch.on) 40001 else null },
            open = { Session(mutableListOf()) },
            wirelessSwitch = switch,
        ).use(keepWirelessOn = true) { "deployed" }
        assertEquals(AdbGrantRunner.Opened.Ok("deployed"), opened)
        assertEquals(listOf(true), switch.writes)
        assertTrue(switch.on)
    }

    @Test
    fun revokedPairingIsReportedAndTheSwitchIsStillRestored() = runBlocking {
        val switch = Switch(on = false)
        val outcome = AdbGrantRunner(
            findPort = { if (switch.on) 40001 else null },
            open = { throw AdbException(AdbException.Kind.NOT_PAIRED, "tls: certificate_unknown") },
            wirelessSwitch = switch,
        ).run(steps)
        assertEquals(WirelessAdb.Problem.NOT_PAIRED, (outcome as AdbGrantRunner.Outcome.Failed).problem)
        assertEquals(listOf(true, false), switch.writes)
    }

    @Test
    fun onButNoPortIsAPortProblemAndLeavesTheSwitchAlone() = runBlocking {
        val switch = Switch(on = true)
        val outcome = AdbGrantRunner({ null }, { Session(mutableListOf()) }, switch).run(steps)
        assertEquals(AdbGrantRunner.Outcome.Failed(WirelessAdb.Problem.PORT_NOT_FOUND), outcome)
        assertTrue(switch.writes.isEmpty())
    }

    @Test
    fun switchThatRefusesToTurnOnIsReportedAsOff() = runBlocking {
        val switch = Switch(on = false, writable = false)
        val outcome = AdbGrantRunner({ null }, { Session(mutableListOf()) }, switch).run(steps)
        assertEquals(AdbGrantRunner.Outcome.Failed(WirelessAdb.Problem.WIRELESS_DEBUGGING_OFF), outcome)
        assertEquals(listOf(true), switch.writes)
    }
}
