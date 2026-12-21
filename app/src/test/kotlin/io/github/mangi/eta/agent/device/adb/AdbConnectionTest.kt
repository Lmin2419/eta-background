package io.github.mangi.eta.agent.device.adb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** 内置无线调试连接：配对过的钥匙能跑命令、分开 stdout / stderr、拿到退出码；没配对的钥匙要报「没配对」。 */
class AdbConnectionTest {
    private val key = AdbKey.generate()

    @Test
    fun runsShellCommandsAndKeepsStreamsApart() {
        FakeConnectServer(key) { cmd ->
            when (cmd) {
                "pm grant x y" -> AdbConnection.ShellResult(0, "", "")
                "boom" -> AdbConnection.ShellResult(255, "half", "Exception occurred while executing 'grant'")
                else -> AdbConnection.ShellResult(0, "x".repeat(70_000), "")
            }
        }.use { server ->
            AdbConnection.connect("127.0.0.1", server.port, key).use { adb ->
                assertTrue(adb.deviceBanner, adb.deviceBanner.startsWith("device::"))
                assertEquals(AdbConnection.ShellResult(0, "", ""), adb.shell("pm grant x y"))
                val boom = adb.shell("boom")
                assertEquals(255, boom.exitCode)
                assertEquals("half", boom.stdout)
                assertTrue(boom.stderr.startsWith("Exception"))
                assertEquals(70_000, adb.shell("big").stdout.length)
            }
            assertEquals(listOf("pm grant x y", "boom", "big"), server.commands.toList())
            assertEquals(AdbConnection.HOST_BANNER, server.hostBanner)
        }
    }

    @Test
    fun stdinIsSentInChunksThenClosed() {
        val payload = ByteArray(150_000) { (it % 251).toByte() }
        var received: ByteArray? = null
        FakeConnectServer(key, readsStdin = { it.startsWith("cat") }, stdinHandler = { cmd, data ->
            received = data
            AdbConnection.ShellResult(0, "$cmd:${data.size}", "")
        }) { AdbConnection.ShellResult(0, "plain", "") }.use { server ->
            AdbConnection.connect("127.0.0.1", server.port, key).use { adb ->
                assertEquals("cat > f:150000", adb.shell("cat > f", stdin = payload).stdout)
                assertTrue(received!!.contentEquals(payload))
                // 空输入也要关掉标准输入，命令才会结束。
                assertEquals("cat -:0", adb.shell("cat -", stdin = ByteArray(0)).stdout)
                // 不带输入的命令照旧。
                assertEquals("plain", adb.shell("id").stdout)
            }
        }
    }

    @Test
    fun unknownKeyIsNotPaired() {
        FakeConnectServer(AdbKey.generate()) { AdbConnection.ShellResult(0, "", "") }.use { server ->
            try {
                AdbConnection.connect("127.0.0.1", server.port, key).use { it.shell("id") }
                fail("should not connect")
            } catch (e: AdbException) {
                assertEquals(e.message, AdbException.Kind.NOT_PAIRED, e.kind)
            }
        }
    }

    @Test
    fun closedPortIsUnreachable() {
        val port = java.net.ServerSocket(0).use { it.localPort }
        try {
            AdbConnection.connect("127.0.0.1", port, key, timeoutMs = 2_000)
            fail("should not connect")
        } catch (e: AdbException) {
            assertEquals(AdbException.Kind.UNREACHABLE, e.kind)
        }
    }

    @Test
    fun shellPacketsSplitAcrossWritesAreJoined() {
        val reader = AdbConnection.ShellV2Reader()
        val seen = mutableListOf<Pair<Int, String>>()
        val all = AdbConnection.shellPacket(1, "hello".toByteArray()) + AdbConnection.shellPacket(3, byteArrayOf(7))
        all.forEach { b -> reader.feed(byteArrayOf(b)) { id, data -> seen += id to data.joinToString(",") } }
        assertEquals(listOf(1 to "104,101,108,108,111", 3 to "7"), seen)
    }
}
