package io.github.mangi.eta.agent.tool

import android.app.Application
import io.github.mangi.eta.agent.device.ShellGrants
import io.github.mangi.eta.agent.device.adb.AdbGrantRunner
import io.github.mangi.eta.agent.device.adb.WirelessAdb
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 没有 Root 时经内置无线调试直接切系统开关：一条连接里读、切、读回；没连上时说清楚没改动。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ShellSwitchesTest {
    private class Shell : AdbGrantRunner.ShellSession {
        var night = false
        val commands = mutableListOf<String>()
        override fun run(command: String, stdin: ByteArray?, timeoutMs: Int): ShellGrants.ShellOutput {
            commands += command
            if (command == "cmd uimode night yes") night = true
            if (command == "cmd uimode night no") night = false
            return ShellGrants.ShellOutput(0, "Night mode: ${if (night) "yes" else "no"}\n")
        }
        override fun close() = Unit
    }

    private val context get() = RuntimeEnvironment.getApplication()
    private val args = JSONObject().put("target", "dark_mode").put("enabled", true)

    @Test fun switchesAndReadsBackOverOneConnection() {
        val shell = Shell()
        var opened = 0
        val json = JSONObject(ShellSwitches.set(context, null, args) { block -> opened++; AdbGrantRunner.Opened.Ok(block(shell)) })
        assertTrue(json.toString(), json.getBoolean("ok"))
        assertTrue(shell.night)
        assertEquals(1, opened)
        assertEquals(listOf("cmd uimode night", "cmd uimode night yes", "cmd uimode night"), shell.commands)
    }

    @Test fun saysNothingChangedWhenItCannotConnect() {
        val json = JSONObject(ShellSwitches.set(context, null, args) { AdbGrantRunner.Opened.Failed(WirelessAdb.Problem.NO_WIFI) })
        assertFalse(json.getBoolean("ok"))
        assertEquals("SHELL_UNAVAILABLE", json.getString("code"))
        assertTrue(json.getString("message").contains("没有改动"))
    }

    @Test fun droppedConnectionIsUnconfirmedNotFailed() {
        val json = JSONObject(ShellSwitches.set(context, null, args) { throw java.io.IOException("closed") })
        assertEquals("STATE_CHANGE_UNCONFIRMED", json.getString("code"))
    }
}
