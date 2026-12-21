package io.github.mangi.eta.assistant

import org.robolectric.RuntimeEnvironment
import io.github.mangi.eta.agent.device.ShellGrants
import io.github.mangi.eta.agent.device.adb.AdbConnection
import io.github.mangi.eta.agent.device.adb.AdbGrantRunner
import io.github.mangi.eta.agent.device.adb.AdbKey
import io.github.mangi.eta.agent.device.adb.FakeConnectServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 长按电源键配置走内置无线调试：请求从 ADB 标准输入进 app_process 小工具，结果照旧按标记行解析。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdbAssistantChannelTest {
    private val key = AdbKey.generate()

    private class Session(private val adb: AdbConnection) : AdbGrantRunner.ShellSession {
        override fun run(command: String, stdin: ByteArray?, timeoutMs: Int): ShellGrants.ShellOutput =
            adb.shell(command, timeoutMs, stdin).let { ShellGrants.ShellOutput(it.exitCode, it.stdout, it.stderr) }
        override fun close() = adb.close()
    }

    @Test
    fun requestGoesThroughStdinAndReplyIsParsed() {
        var seen: JSONObject? = null
        FakeConnectServer(key, readsStdin = { it.contains("NativeAssistantRootMain") }, stdinHandler = { _, data ->
            seen = JSONObject(data.toString(Charsets.UTF_8))
            AdbConnection.ShellResult(0, "log line\n${NativeAssistantRootMain.MARKER}{\"ok\":true,\"user\":0}\n", "")
        }) { AdbConnection.ShellResult(0, "", "") }.use { server ->
            Session(AdbConnection.connect("127.0.0.1", server.port, key)).use { session ->
                val device = NativeAssistantRootDevice(RuntimeEnvironment.getApplication(), AdbAssistantChannel(session))
                val reply = device.call(JSONObject().put("operation", "read"))
                assertTrue(reply.getBoolean("ok"))
                assertEquals("read", seen!!.getString("operation"))
                assertEquals(1, seen!!.getInt("version"))
            }
            // 命令行里只有启动小工具，没有请求内容。
            val command = server.commands.single()
            assertTrue(command, command.startsWith("CLASSPATH=") && command.endsWith("NativeAssistantRootMain"))
        }
    }

    @Test
    fun systemIdentityIsRefusedOverAdbAndHelperErrorsSurface() {
        val session = object : AdbGrantRunner.ShellSession {
            var ran = 0
            override fun run(command: String, stdin: ByteArray?, timeoutMs: Int): ShellGrants.ShellOutput {
                ran++
                return ShellGrants.ShellOutput(124, "", "")
            }
            override fun close() = Unit
        }
        val channel = AdbAssistantChannel(session)
        try {
            channel.run("x", ByteArray(0), asSystem = true)
            fail("system identity must need Root")
        } catch (e: AssistantSetupFailure) {
            assertEquals("COLOROS_ROOT_REQUIRED", e.code)
        }
        assertEquals(0, session.ran)
        try {
            channel.run("x", ByteArray(0), asSystem = false)
            fail("helper deadline must surface")
        } catch (e: AssistantSetupFailure) {
            assertEquals("COMMAND_TIMEOUT", e.code)
        }
    }
}
