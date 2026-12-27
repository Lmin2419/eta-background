package io.github.mangi.eta.agent.device.adb

import android.content.Context
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.agent.device.RootAccessStatus
import io.github.mangi.eta.config.Prefs
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking

/**
 * 31.1d 免 Root 后台屏（实验）：经 PANG 内置的无线调试，以 shell 身份（uid 2000）部署并启动后台引擎。
 *
 * shell 读不到 App 私有目录，所以引擎文件先经 ADB 标准输入写进 [INCOMING]，核对 sha256 后交给
 * 和 Root 同一份 `install_vdrive.sh`（停旧、原子替换、启动核验、失败回滚都由它负责）。
 * 引擎是 adbd 的子进程：重启手机、或无线调试和 USB 调试都关掉时会被系统停掉，所以部署时打开的无线调试不关回去。
 * 有 Root 时照旧走 Root。
 */
object EngineAdbDeploy {
    const val INCOMING = "/data/local/tmp/eta-incoming"
    // The shared on-device installer times out each step. This outer transport
    // limit also leaves room for a verified stop and restore after a failure.
    private const val INSTALL_TIMEOUT_MS = 87_000
    private const val WRITE_TIMEOUT_MS = 30_000
    private val NAME = Regex("[a-z][a-z_]*\\.[a-z]+")

    /** [exitCode] 和 [output] 是安装脚本的；连不上 ADB 时 [problem] 为 `ADB_<原因>`，[exitCode] 为 -1。 */
    class Result(@JvmField val exitCode: Int, @JvmField val output: String, @JvmField val problem: String?)

    /** 用户打开了实验开关、配对过内置无线调试、且这次没有拿到 Root。 */
    @JvmStatic
    fun preferred(): Boolean = enabled() && RootAccess.state.value.status != RootAccessStatus.GRANTED

    @JvmStatic
    fun enabled(): Boolean = Prefs.shellEngineEnabled() && Prefs.builtinAdbPaired()

    /** 在后台线程调用（会阻塞到部署结束，最长约 2 分钟）。 */
    @JvmStatic
    fun deployBlocking(context: Context, stage: File, names: Array<String>): Result {
        val payload = names.map { name ->
            require(NAME.matches(name)) { "bad payload name" }
            name to File(stage, name).readBytes()
        }
        val opened = runBlocking {
            WirelessAdb.withShell(context, keepWirelessOn = true) { session -> deployOver(session, payload) }
        }
        return when (opened) {
            is AdbGrantRunner.Opened.Ok -> opened.value
            is AdbGrantRunner.Opened.Failed -> Result(-1, opened.detail, "ADB_" + opened.problem.name)
        }
    }

    internal fun deployOver(session: AdbGrantRunner.ShellSession, payload: List<Pair<String, ByteArray>>): Result {
        val prepared = session.run(PREPARE)
        if (prepared.exitCode != 0) return Result(prepared.exitCode, prepared.stdout + prepared.stderr, null)
        for ((name, bytes) in payload) {
            val written = session.run("umask 077; cat > $INCOMING/$name && chmod 600 $INCOMING/$name", bytes, WRITE_TIMEOUT_MS)
            if (written.exitCode != 0) return transferFailed(session, written.stdout + written.stderr)
        }
        val listed = session.run("cd $INCOMING && sha256sum " + payload.joinToString(" ") { it.first })
        val seen = listed.stdout.lineSequence().mapNotNull { line ->
            val parts = line.trim().split(Regex("\\s+"), limit = 2)
            if (parts.size == 2) parts[1].removePrefix("*") to parts[0].lowercase() else null
        }.toMap()
        if (listed.exitCode != 0 || payload.any { (name, bytes) -> seen[name] != sha256(bytes) }) {
            return transferFailed(session, listed.stdout + listed.stderr)
        }
        val installed = session.run(
            "sh $INCOMING/install_vdrive.sh $INCOMING; status=\$?; rm -rf $INCOMING; exit \$status",
            timeoutMs = INSTALL_TIMEOUT_MS,
        )
        return Result(installed.exitCode, installed.stdout + installed.stderr, null)
    }

    private fun transferFailed(session: AdbGrantRunner.ShellSession, detail: String): Result {
        runCatching { session.run("rm -rf $INCOMING") }
        return Result(1, "ETA_ENGINE_ERROR=ADB_TRANSFER_FAILED\n" + detail.take(512), null)
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /**
     * 只认 shell 身份。以前用 Root 部署过时 /data/local/tmp/eta 归 root，shell 删不掉也改不了，
     * 只能整个挪开（不删，留着以后有 Root 时清理）再重新部署。
     */
    internal val PREPARE = """[ "$(id -u)" = 2000 ] || { echo ETA_ENGINE_ERROR=NOT_SHELL; exit 97; }
D=/data/local/tmp/eta
if [ -e "${'$'}D" ] && [ "$(stat -c %u "${'$'}D")" != 2000 ]; then
  old="${'$'}D.root-old"; [ -e "${'$'}old" ] && old="${'$'}D.root-old.$(date +%s)"
  mv "${'$'}D" "${'$'}old" 2>/dev/null || { echo ETA_ENGINE_ERROR=ROOT_OWNED; exit 9; }
  echo 'moved the root-owned engine directory aside'
fi
rm -rf $INCOMING && mkdir -m 700 $INCOMING"""
}
