package io.github.mangi.eta.assistant

import android.content.Context
import android.util.AtomicFile
import io.github.mangi.eta.agent.device.DeviceToolContract
import io.github.mangi.eta.config.Prefs
import java.io.File
import org.json.JSONObject

/** Keep only the exact pair the user explicitly accepted. Never change a permission or role. */
internal data class LearnedPowerSwitch(val name: String, val original: String, val off: String) {
    val table get() = name.substringBefore('.')
    val key get() = name.substringAfter('.')
    val writable get() = table in tables && PowerComparison.isRelevant(key) &&
        !protected.containsMatchIn(key) && key !in AssistantSetting.entries.map { it.key } &&
        original != off && safeValue(original) && safeValue(off)
    fun display(): String = if (writable) "$name   $original → $off → $original" else name

    companion object {
        val tables = listOf("global", "system", "secure")
        private val protected = Regex("accessibility|debug|lock|security|permission|account|auth|admin|sos|emergency|factory|reset|install|passwd|password|privacy|encrypt|biometric|device_id|developer|adb|pin_|token|keyguard|volume|shutdown|reboot", RegexOption.IGNORE_CASE)
        private val value = Regex("[0-9]{1,4}|[A-Za-z]{1,16}")
        private fun safeValue(v: String) = v != "null" && value.matches(v)

        fun candidates(on: PowerComparison, off: PowerComparison, again: PowerComparison): List<LearnedPowerSwitch> =
            on.entries.mapNotNull { (name, start) ->
                if (name.substringBefore('.') in on.unavailable + off.unavailable + again.unavailable ||
                    !PowerComparison.isRelevant(name.substringAfter('.')) || start != again.entries[name]) return@mapNotNull null
                val changed = off.entries[name] ?: return@mapNotNull null
                if (changed == start) null else LearnedPowerSwitch(name, start, changed)
            }.sortedBy { it.name }
    }
}

private fun AssistantChannel.command(command: String) = run(command, ByteArray(0), false).trim()

internal object PowerLearning {
    suspend fun read(context: Context): PowerComparison {
        if (!Prefs.builtinAdbPaired()) return PowerComparison.read(context)
        val user = DeviceToolContract.appUserId(context)
        return powerChannel(context, wirelessOnly = true) { channel ->
            val entries = mutableMapOf<String, String>()
            val unavailable = mutableSetOf<String>()
            for (table in LearnedPowerSwitch.tables) {
                val output = channel.command(
                    "settings --user $user list $table | grep -iE '^[a-z0-9_]*(power|assist|voice|key|jovi)[a-z0-9_]*=' " +
                        "| grep -ivE '^[^=]*(token|password|secret|account|private|credential|api_key|ssid|android_id|[0-9]{6})' " +
                        "| grep -E '=([0-9]{1,4}|[A-Za-z]{1,16})$' || true")
                for (row in output.lineSequence()) {
                    val key = row.substringBefore('=')
                    if (PowerComparison.isRelevant(key)) entries["$table.$key"] = row.substringAfter('=')
                }
                if (entries.none { it.key.startsWith("$table.") }) unavailable += table
            }
            PowerComparison(entries, unavailable)
        }
    }

    private fun file(app: Context) = AtomicFile(File(app.noBackupFilesDir, "power_switch.json"))
    fun exists(app: Context) = file(app).let { it.baseFile.exists() || File(it.baseFile.path + ".bak").exists() }

    private fun load(app: Context): LearnedPowerSwitch {
        val json = JSONObject(readAssistantAtomic(file(app)).toString(Charsets.UTF_8))
        check(json.getInt("user") == DeviceToolContract.appUserId(app) &&
            json.getString("device") == PowerKeyAdapterSettings.deviceId())
        return LearnedPowerSwitch(json.getString("name"), json.getString("on"), json.getString("off"))
            .also { check(it.writable) }
    }

    internal fun change(channel: AssistantChannel, user: Int, item: LearnedPowerSwitch, restore: Boolean) {
        require(item.writable && user >= 0)
        val from = if (restore) item.off else item.original
        val to = if (restore) item.original else item.off
        val get = "settings --user $user get ${item.table} ${item.key}"
        val put = "settings --user $user put ${item.table} ${item.key} $to"
        val current = channel.command(get)
        if (restore && current == to) return
        check(current == from)
        // Repeat the precondition in the same shell as the write. Do not reclaim other user choices.
        check(channel.command("[ \"$($get)\" = '$from' ] && $put && $get") == to)
    }

    suspend fun apply(app: Context, matches: List<LearnedPowerSwitch>) =
        powerChannel(app, wirelessOnly = true) { channel ->
            NativeAssistantSettings.exclusive {
                val item = matches.single()
                val user = DeviceToolContract.appUserId(app)
                check(!exists(app) && item.writable && NativeAssistantBackupFile(app).load()?.appliedAt != null)
                check(channel.command("settings --user $user get ${item.table} ${item.key}") == item.original)
                writeAtomic(file(app), JSONObject().put("name", item.name).put("on", item.original)
                    .put("off", item.off).put("device", PowerKeyAdapterSettings.deviceId()).put("user", user))
                check(load(app) == item)
                try {
                    change(channel, user, item, false)
                } catch (failure: Exception) {
                    runCatching { restore(app, channel) }
                    throw failure
                }
                true
            } == true
        }

    fun restore(app: Context, channel: AssistantChannel) {
        if (!exists(app)) return
        change(channel, DeviceToolContract.appUserId(app), load(app), true)
        file(app).delete()
        check(!exists(app))
    }
}
