package io.github.mangi.eta.assistant

import io.github.mangi.eta.agent.device.adb.AdbGrantRunner
import java.security.MessageDigest

/** The APK is authoritative. Never run a shell script left by an older installation. */
internal class PowerWatchDeploy(
    private val shell: AdbGrantRunner.ShellSession,
    user: Int,
    private val controller: ByteArray,
) {
    private val directory = "/data/local/tmp/eta-key-$user"
    private val privateDir = "[ \"\$(id -u)\" = 2000 ] && [ ! -L $directory ] && " +
        "[ \"\$(stat -c %u:%a $directory)\" = 2000:700 ]"

    init {
        require(user in 0..99_999 && controller.isNotEmpty())
    }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it) }

    private fun matches(path: String, bytes: ByteArray): String =
        "[ ! -L $path ] && [ \"\$(stat -c %u:%a $path)\" = 2000:400 ] && " +
            "[ \"\$(sha256sum $path | cut -d' ' -f1)\" = \"${sha256(bytes)}\" ]"

    private fun put(name: String, temp: String, bytes: ByteArray): Boolean {
        val path = "$directory/$temp"
        val command = "umask 077; $privateDir && rm -f $path && cat > $path && chmod 400 $path && " +
            "${matches(path, bytes)} && mv -f $path $directory/$name"
        return shell.run(command, bytes, timeoutMs = 30_000).exitCode == 0
    }

    private fun prepare(): Boolean {
        val command = "umask 077; [ \"\$(id -u)\" = 2000 ] && " +
            "{ [ -d $directory ] || mkdir -m 700 $directory; } && $privateDir"
        return shell.run(command).exitCode == 0 && put("power.sh", "script.tmp", controller)
    }

    private fun control(action: String) = shell.run(
        "$privateDir && ${matches("$directory/power.sh", controller)} && sh $directory/power.sh $action",
        timeoutMs = 25_000,
    )

    fun stop(): Boolean {
        if (shell.run("[ ! -e $directory ] && [ ! -L $directory ]").exitCode == 0) return true
        return prepare() && control("stop").exitCode == 0 &&
            shell.run("[ ! -e $directory ] && [ ! -L $directory ]").exitCode == 0
    }

    fun start(dex: ByteArray, beforeLaunch: () -> Boolean): Boolean {
        if (dex.isEmpty() || !prepare()) return false
        val current = "$directory/vdrive.dex"
        if (shell.run(matches(current, dex)).exitCode != 0) {
            // Do not replace a live process's dex in place. Stop the verified identity
            // using the current controller, then put back the private directory.
            if (shell.run("[ -e $current ] || [ -e $directory/watch.pid ]").exitCode == 0 &&
                (control("stop").exitCode != 0 || !prepare())) return false
            if (!put("vdrive.dex", "dex.tmp", dex)) return false
        }
        if (!beforeLaunch()) return false
        val started = control("start")
        if (started.exitCode != 0 || !Regex("running [1-9][0-9]*").matches(started.stdout.trim())) return false
        val status = control("status")
        return status.exitCode == 0 && status.stdout.trim() == started.stdout.trim()
    }
}
