package io.github.mangi.eta.assistant

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.Settings
import io.github.mangi.eta.agent.voice.AssistantRoleHelper

internal data class GuideChecks(val assistant: Boolean, val overlay: Boolean, val longPress: String?) {
    // AOSP PhoneWindowManager.LONG_PRESS_POWER_ASSISTANT. Never infer a real press from this.
    val mapped get() = assistant && longPress == AssistantProfile.STANDARD.longPress

    companion object {
        fun read(context: Context) = GuideChecks(
            runCatching { AssistantRoleHelper.queryStatus(context).isDefaultAssistant }.getOrDefault(false),
            Settings.canDrawOverlays(context),
            runCatching { Settings.Global.getString(context.contentResolver, AssistantSetting.LONG_PRESS.key) }.getOrNull(),
        )
    }
}

/** One UI does not promise a public side-key intent. Use only a published, exported Settings screen. */
internal fun openSideKey(context: Context) {
    val pm = context.packageManager
    val settings = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val target = runCatching {
        val pkg = settings.resolveActivity(pm)?.packageName ?: return@runCatching null
        pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES).activities.orEmpty().firstOrNull {
            it.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0 && it.exported && it.enabled &&
                it.name.substringAfterLast('.').substringAfterLast('$').lowercase() in setOf(
                    "sidekeysettings", "sidekeysettingsactivity", "sidebuttonsettings", "sidebuttonsettingsactivity",
                )
        }
    }.getOrNull()
    if (target != null && runCatching {
            context.startActivity(Intent().setClassName(target.packageName, target.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess) return
    runCatching { context.startActivity(settings) }
}
