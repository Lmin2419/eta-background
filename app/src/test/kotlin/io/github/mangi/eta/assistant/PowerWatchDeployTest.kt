package io.github.mangi.eta.assistant

import io.github.mangi.eta.agent.device.ShellGrants.ShellOutput
import io.github.mangi.eta.agent.device.adb.AdbGrantRunner
import org.junit.Assert.*
import org.junit.Test

class PowerWatchDeployTest {
    private val dex = byteArrayOf(11, 44, 101, -1)
    private val controller = "local script".toByteArray()

    private class Shell(
        val corrupt: Boolean = false,
        val installed: Boolean = false,
        val different: Boolean = false,
        val status: String = "running 42",
    ) : AdbGrantRunner.ShellSession {
        val actions = mutableListOf<String>()
        val bytes = mutableListOf<ByteArray>()
        var stopped = false
        override fun run(command: String, stdin: ByteArray?, timeoutMs: Int): ShellOutput {
            assertFalse(command.contains("su "))
            assertTrue(command.contains("/data/local/tmp/eta-key-12"))
            fun result(ok: Boolean) = ShellOutput(if (ok) 0 else 1)
            when {
                stdin != null -> {
                    assertTrue(command.contains("sha256sum"))
                    assertTrue(command.contains("2000:400"))
                    bytes += stdin
                    return result(!corrupt || "dex.tmp" !in command)
                }
                command.startsWith("[ ! -e") -> return result(stopped)
                command.startsWith("[ -e") -> return result(installed)
                command.startsWith("[ ! -L") -> return result(installed && !different)
                "sh /data/local/tmp/eta-key-12/power.sh " in command -> {
                    assertTrue("sha256sum" in command && "2000:700" in command)
                    val action = command.substringAfterLast(' ')
                    actions += action
                    if (action == "stop") stopped = true
                    return ShellOutput(0, if (action == "status") status else "running 42\n")
                }
                else -> return result(command.startsWith("umask 077;"))
            }
        }
        override fun close() = Unit
    }

    @Test fun firstInstallNeedsVerifiedFilesAndLiveMatchingPid() {
        val shell = Shell()
        assertTrue(PowerWatchDeploy(shell, 12, controller).start(dex) { true })
        assertEquals(listOf("start", "status"), shell.actions)
        assertArrayEquals(controller, shell.bytes[0])
        assertArrayEquals(dex, shell.bytes[1])
        assertFalse(PowerWatchDeploy(Shell(status = "running 41"), 12, controller).start(dex) { true })
    }

    @Test fun transferErrorOrWithdrawnConsentDoesNotStart() {
        val failed = Shell(corrupt = true)
        assertFalse(PowerWatchDeploy(failed, 12, controller).start(dex) { true })
        assertTrue(failed.actions.isEmpty())
        val cancelled = Shell()
        assertFalse(PowerWatchDeploy(cancelled, 12, controller).start(dex) { false })
        assertTrue(cancelled.actions.isEmpty())
    }

    @Test fun upgradeStopsOnlyForChangedPayloadAndStopVerifiesRemoval() {
        val old = Shell(installed = true, different = true)
        assertTrue(PowerWatchDeploy(old, 12, controller).start(dex) { true })
        assertEquals(listOf("stop", "start", "status"), old.actions)
        val same = Shell(installed = true)
        val deploy = PowerWatchDeploy(same, 12, controller)
        assertTrue(deploy.start(dex) { true })
        assertEquals(listOf("start", "status"), same.actions)
        assertTrue(deploy.stop())
        assertTrue(deploy.stop())
        assertEquals(listOf("start", "status", "stop"), same.actions)
    }
}
