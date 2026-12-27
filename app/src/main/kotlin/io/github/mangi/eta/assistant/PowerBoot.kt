package io.github.mangi.eta.assistant

import android.os.Bundle
import io.github.mangi.eta.core.compat.AppLanguage
import io.github.mangi.eta.agent.device.HarmonyContainer
import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.work.*
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.DeviceToolContract
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.agent.voice.AssistantRoleHelper

internal const val AUTO_REPAIR = "check_shortcut_at_boot"
internal fun Context.powerPrefs() = getSharedPreferences("native_assistant", Context.MODE_PRIVATE)

internal enum class BootPlan { Skip, RepairedOrIntact, Repair, Review }

internal fun bootPlan(
    base: AssistantBackup, shortcut: HyperPowerBackup, user: Int, device: String,
    held: Boolean, action: String?, verifiedSettings: Boolean,
): BootPlan {
    if (base.device != device || shortcut.device != device || base.original.userId != user ||
        shortcut.original.user != user || base.profile.name != "HYPEROS" ||
        base.appliedAt == null || shortcut.appliedAt == null) return BootPlan.Skip
    if (!held || !verifiedSettings) return BootPlan.Review
    if (action == HyperPowerContract.ASSISTANT_ACTION) return BootPlan.RepairedOrIntact
    // HyperPowerContract documents the stock voice shortcut. Never reclaim another action.
    return if (shortcut.attempted && base.confirmedAt != null &&
        shortcut.original.action == "launch_voice_assistant" && action == shortcut.original.action
    ) BootPlan.Repair else BootPlan.Review
}

class PowerBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (HarmonyContainer.active(context)) return
        PowerWatch.onBroadcast(context, intent.action)
        if (intent.action != Intent.ACTION_BOOT_COMPLETED || !HyperPowerBackupFile.exists(context) ||
            !context.powerPrefs().getBoolean(AUTO_REPAIR, true)) return
        WorkManager.getInstance(context).enqueueUniqueWork("pang.power.boot", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequest.Builder(PowerBootWorker::class.java).build())
    }
}

class PowerBootWorker(app: Context, params: WorkerParameters) : Worker(app, params) {
    override fun doWork(): Result {
        val app = applicationContext
        if (HarmonyContainer.active(app) || !app.powerPrefs().getBoolean(AUTO_REPAIR, true) || !HyperPowerBackupFile.exists(app) ||
            PowerKeyAdapterSettings.detected() != PowerKeyAdapter.HYPEROS) return Result.success()
        val result = runCatching { NativeAssistantSettings.exclusive { reconcile(app) } }.getOrNull()
        if (result == null || result == BootPlan.Review) runCatching { notifyUser(app) }
        return Result.success()
    }

    private fun reconcile(app: Context): BootPlan {
        val base = NativeAssistantBackupFile(app).load() ?: return BootPlan.Skip
        val backup = HyperPowerBackupFile(app).load() ?: return BootPlan.Skip
        val user = DeviceToolContract.appUserId(app)
        val deviceId = PowerKeyAdapterSettings.deviceId()
        val resolver = app.contentResolver
        RootAccess.awaitOrRetryIfPreviouslyGranted(app)
        val root = RootAccess.isGranted
        val device = HyperPowerRootDevice(app)
        fun read() = if (root) device.read().also { check(it.user == user) }.action
            else Settings.System.getString(resolver, HyperPowerContract.KEY)
        fun plan(): BootPlan {
            val settings = AssistantSetting.entries.associateWith {
                if (it == AssistantSetting.LONG_PRESS) Settings.Global.getString(resolver, it.key)
                else Settings.Secure.getString(resolver, it.key)
            }
            val voice = app.packageName + "/io.github.mangi.eta.agent.voice.EtaVoiceInteractionService"
            val verified = settings[AssistantSetting.ASSISTANT] == voice && settings[AssistantSetting.VOICE] == voice &&
                settings[AssistantSetting.LONG_PRESS] == base.profile.longPress &&
                (base.profile.recognizer == null || settings[AssistantSetting.RECOGNIZER] == base.profile.recognizer)
            return bootPlan(base, backup, user, deviceId, AssistantRoleHelper.queryStatus(app).isDefaultAssistant, read(), verified)
        }
        val decision = plan()
        if (decision != BootPlan.Repair) return decision
        if (EtaApp.serviceInstance != null || !Settings.canDrawOverlays(app) ||
            !app.powerPrefs().getBoolean(AUTO_REPAIR, true)) return BootPlan.Review
        if (root) device.changeAction(backup.original.action, HyperPowerContract.ASSISTANT_ACTION)
        else {
            // SettingsProvider.mutateSystemSetting also checks vendor policy. Permission alone is not proof.
            if (app.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED ||
                plan() != BootPlan.Repair || !Settings.System.putString(resolver, HyperPowerContract.KEY,
                    HyperPowerContract.ASSISTANT_ACTION)) return BootPlan.Review
        }
        return if (plan() == BootPlan.RepairedOrIntact) BootPlan.RepairedOrIntact else BootPlan.Review
    }

    private fun notifyUser(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (!manager.areNotificationsEnabled()) return
        val title = context.getString(R.string.native_assistant_title)
        val channel = "power-key-review"
        manager.createNotificationChannel(NotificationChannel(channel, title, NotificationManager.IMPORTANCE_DEFAULT))
        val next = PendingIntent.getActivity(context, 3762, Intent(context, ReviewPowerActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager.notify(3762, Notification.Builder(context, channel).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title).setContentText(context.getString(R.string.power_assistant_attention))
            .setContentIntent(next).setAutoCancel(true).build())
    }
}

/** Explicit user review. Never open ADB, request root or apply a role from the notification. */
class ReviewPowerActivity : Activity() {
    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(base)
        AppLanguage.configuration(base)?.let(::applyOverrideConfiguration)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AlertDialog.Builder(this).setTitle(R.string.native_assistant_title)
            .setMessage(R.string.power_assistant_attention)
            .setPositiveButton(R.string.power_assistant_assistant) { _, _ -> AssistantRoleHelper.openSystemSettings(this) }
            .setNeutralButton(R.string.power_assistant_settings) { _, _ -> openSideKey(this) }
            .setOnDismissListener { finish() }.show()
    }
}
