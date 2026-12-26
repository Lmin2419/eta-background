package io.github.mangi.eta.assistant

import android.content.Context
import android.provider.Settings
import io.github.mangi.eta.agent.device.DeviceToolContract

internal enum class VolumeResult { ASK, SET, FAILED }

internal object VolumeShortcut {
    private const val KEY = "accessibility_shortcut_target_service"
    private const val BUTTON = "accessibility_button_targets"
    private const val SERVICE = "io.github.mangi.eta.agent.accessibility.AgentAccessibilityService"
    private const val TARGET = "io.github.mangi.eta.agent.voice.WakeShortcutActivity"
    private val targetList = Regex("[A-Za-z0-9_.$/:+-]{0,4096}")

    fun serviceSelected(context: Context): Boolean = runCatching {
        listOf(KEY, BUTTON).any { name ->
            Settings.Secure.getString(context.contentResolver, name).orEmpty().split(':')
                .any { it == "${context.packageName}/$SERVICE" }
        }
    }.getOrDefault(false)

    suspend fun add(context: Context, replace: Boolean) = powerChannel(context, wirelessOnly = true) {
        addTo(it, context.packageName, DeviceToolContract.appUserId(context), replace)
    }

    /** Edit only the volume shortcut list. Do not change enabled services or force a button on screen. */
    internal fun addTo(channel: AssistantChannel, pkg: String, user: Int, replace: Boolean): VolumeResult {
        require(user >= 0 && pkg.matches(Regex("[a-zA-Z0-9_.]+")))
        fun read(command: String) = channel.run(command, ByteArray(0), false).trim()
        val get = "settings --user $user get secure $KEY"
        val old = read(get)
        if (!targetList.matches(old)) return VolumeResult.FAILED
        val original = old.takeUnless { it == "null" }.orEmpty().split(':').filter(String::isNotEmpty)
        val service = "$pkg/$SERVICE"
        val target = "$pkg/$TARGET"
        if (service in original && !replace) return VolumeResult.ASK
        val next = original.filterNot { it == service }.toMutableList()
        if (target !in next) next.add(target)
        val destinations = next.joinToString(":")
        if (destinations == old) return VolumeResult.SET
        val put = "settings --user $user put secure $KEY '$destinations'"
        return if (read("[ \"$($get)\" = '$old' ] && $put && $get") == destinations) VolumeResult.SET else VolumeResult.FAILED
    }
}
