package io.github.mangi.eta.agent.device.adb

import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * 和官方 adb（platform-tools）对拍：官方客户端能和我们扮演的手机配对 / 连接，说明两端的协议细节和 AOSP 一致。
 * 默认跳过；本地设 `PANG_ADB_INTEROP=/path/to/adb` 并加 `--no-configuration-cache` 运行（否则测试进程拿不到这个环境变量）。用临时 HOME 和随机 adb server 端口，不碰真实环境。
 */
class AdbHostInteropTest {
    private val adb: String? = System.getenv("PANG_ADB_INTEROP")

    @Test
    fun officialAdbPairsWithOurServerSide() {
        assumeTrue("set PANG_ADB_INTEROP to run", adb != null && File(adb).canExecute())
        withAdbHome { run ->
            FakePairingServer("135790").use { server ->
                val out = run(listOf("pair", "127.0.0.1:${server.port}", "135790"))
                server.await()
                assertNull(server.error)
                assertTrue(out, out.contains("Successfully paired"))
                assertTrue(out, out.contains("adb-FAKE0001-pang"))
                val pub = File(System.getProperty("pang.adbhome"), ".android/adbkey.pub").readText().trim()
                assertEquals(pub.substringBefore(' '), server.clientPeerInfo!!.trim().substringBefore(' '))
            }
        }
    }

    @Test
    fun officialAdbKeygenMatchesOurPublicKeyEncoding() {
        assumeTrue("set PANG_ADB_INTEROP to run", adb != null && File(adb).canExecute())
        withAdbHome { run ->
            val home = File(System.getProperty("pang.adbhome"))
            val keyFile = File(home, "k")
            run(listOf("keygen", keyFile.path))
            // adb keygen 写的是 PEM 格式的 PKCS#8 私钥；用它推出公钥，按我们的编码和 adb 自己写的 .pub 比。
            val pem = keyFile.readText().lines().filterNot { it.startsWith("-----") }.joinToString("")
            val key = AdbKey.fromPkcs8(java.util.Base64.getDecoder().decode(pem))
            val theirs = File(home, "k.pub").readText().trim().substringBefore(' ')
            assertEquals(theirs, key.adbPublicKey("x").substringBefore(' '))
        }
    }

    @Test
    fun officialAdbConnectsAndRunsShellAgainstOurDeviceSide() {
        assumeTrue("set PANG_ADB_INTEROP to run", adb != null && File(adb).canExecute())
        withAdbHome { run ->
            FakeConnectServer(null) { cmd ->
                AdbConnection.ShellResult(3, "out:$cmd\n", "err\n")
            }.use { server ->
                val serial = "127.0.0.1:${server.port}"
                val connected = run(listOf("connect", serial))
                assertTrue(connected, connected.contains("connected to"))
                val (code, out) = runWithExit(run, listOf("-s", serial, "shell", "echo", "hi"))
                assertNull(server.error)
                assertTrue(out, out.contains("out:echo hi"))
                assertTrue(out, out.contains("err"))
                assertEquals(3, code)
                assertTrue(server.hostBanner!!, server.hostBanner!!.startsWith("host::"))
            }
        }
    }

    private var lastExit = 0

    private fun runWithExit(run: (List<String>) -> String, args: List<String>): Pair<Int, String> {
        val out = run(args)
        return lastExit to out
    }

    private fun withAdbHome(block: (run: (List<String>) -> String) -> Unit) {
        val home = Files.createTempDirectory("pang-adb").toFile()
        System.setProperty("pang.adbhome", home.path)
        val port = java.net.ServerSocket(0).use { it.localPort }.toString()
        val run: (List<String>) -> String = { args ->
            val p = ProcessBuilder(listOf(adb!!) + args).redirectErrorStream(true).apply {
                environment()["HOME"] = home.path
                environment()["ANDROID_USER_HOME"] = File(home, ".android").path
                environment()["ANDROID_ADB_SERVER_PORT"] = port
            }.start()
            p.outputStream.close()
            val text = p.inputStream.bufferedReader().readText()
            check(p.waitFor(60, TimeUnit.SECONDS)) { "adb ${args.first()} hung" }
            lastExit = p.exitValue()
            text
        }
        try {
            block(run)
        } finally {
            runCatching { run(listOf("kill-server")) }
            home.deleteRecursively()
        }
    }
}
