package io.github.mangi.eta.agent.device.adb

import io.github.mangi.eta.agent.device.ShellGrants
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 31.1d：经内置无线调试部署引擎——文件走标准输入、核对 sha256、交给同一份安装脚本、最后清掉暂存目录。 */
class EngineAdbDeployTest {
    private val payload = listOf(
        "vdrive.dex" to ByteArray(200_000) { (it * 31).toByte() },
        "vdrive.version" to "20261221-e55-shell-identity".toByteArray(),
        "engine.token" to "ab".repeat(32).toByteArray(),
    )

    /** 假的 shell：记下每条命令和写进去的文件，sha256sum 按实际收到的字节算。 */
    private class Shell(
        val prepare: ShellGrants.ShellOutput = ShellGrants.ShellOutput(0),
        val install: ShellGrants.ShellOutput = ShellGrants.ShellOutput(0, "engine install verified\n"),
        val corrupt: String? = null,
    ) : AdbGrantRunner.ShellSession {
        val commands = mutableListOf<String>()
        val files = linkedMapOf<String, ByteArray>()
        override fun run(command: String, stdin: ByteArray?, timeoutMs: Int): ShellGrants.ShellOutput {
            commands += command
            return when {
                command == EngineAdbDeploy.PREPARE -> prepare
                command.startsWith("umask 077; cat > ") -> {
                    val name = command.substringAfter("${EngineAdbDeploy.INCOMING}/").substringBefore(" ")
                    files[name] = if (name == corrupt) byteArrayOf(1) else stdin!!
                    ShellGrants.ShellOutput(0)
                }
                command.contains("sha256sum") -> ShellGrants.ShellOutput(0, files.entries.joinToString("") { (name, bytes) ->
                    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) } + "  $name\n"
                })
                command.contains("install_vdrive.sh") -> {
                    assertTrue(timeoutMs >= 60_000)
                    install
                }
                else -> ShellGrants.ShellOutput(0)
            }
        }
        override fun close() = Unit
    }

    @Test
    fun writesEveryFileThroughStdinVerifiesItAndRunsTheSharedInstaller() {
        val shell = Shell()
        val result = EngineAdbDeploy.deployOver(shell, payload)
        assertEquals(0, result.exitCode)
        assertNull(result.problem)
        assertEquals(payload.map { it.first }, shell.files.keys.toList())
        payload.forEach { (name, bytes) -> assertTrue(name, bytes.contentEquals(shell.files[name])) }
        assertEquals(EngineAdbDeploy.PREPARE, shell.commands.first())
        val install = shell.commands.last()
        assertTrue(install.startsWith("sh ${EngineAdbDeploy.INCOMING}/install_vdrive.sh ${EngineAdbDeploy.INCOMING};"))
        assertTrue("incoming files are removed even when install fails", install.contains("rm -rf ${EngineAdbDeploy.INCOMING}"))
    }

    @Test
    fun aCorruptedTransferNeverReachesTheInstaller() {
        val shell = Shell(corrupt = "vdrive.dex")
        val result = EngineAdbDeploy.deployOver(shell, payload)
        assertEquals(1, result.exitCode)
        assertTrue(result.output.startsWith("ETA_ENGINE_ERROR=ADB_TRANSFER_FAILED"))
        assertFalse(shell.commands.any { it.contains("install_vdrive.sh") })
        assertEquals("rm -rf ${EngineAdbDeploy.INCOMING}", shell.commands.last())
    }

    @Test
    fun preparationFailureIsPassedThroughForTheEngineToExplain() {
        val shell = Shell(prepare = ShellGrants.ShellOutput(9, "ETA_ENGINE_ERROR=ROOT_OWNED\n"))
        val result = EngineAdbDeploy.deployOver(shell, payload)
        assertEquals(9, result.exitCode)
        assertTrue(result.output.contains("ROOT_OWNED"))
        assertEquals(1, shell.commands.size)
    }

    @Test
    fun installerFailureKeepsItsOutput() {
        val shell = Shell(install = ShellGrants.ShellOutput(5, "ETA_ENGINE_ERROR=STOP_FAILED\n"))
        val result = EngineAdbDeploy.deployOver(shell, payload)
        assertEquals(5, result.exitCode)
        assertTrue(result.output.contains("STOP_FAILED"))
    }

    @Test
    fun prepareOnlyAcceptsShellAndMovesARootOwnedDirectoryAsideInsteadOfDeletingIt() {
        val script = EngineAdbDeploy.PREPARE
        assertTrue(script.startsWith("[ \"$(id -u)\" = 2000 ]"))
        assertTrue(script.contains("mv \"\$D\" \"\$old\""))
        assertFalse(script.contains("rm -rf \"\$D\""))
        assertTrue(script.contains("mkdir -m 700 ${EngineAdbDeploy.INCOMING}"))
    }
}
