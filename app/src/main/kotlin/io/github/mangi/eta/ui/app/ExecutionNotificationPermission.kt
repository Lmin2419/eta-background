package io.github.mangi.eta.ui.app

import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import io.github.mangi.eta.agent.scheduler.ScheduledTaskHealthChecker
import androidx.core.content.edit
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/** 在用户启动后台任务时首次询问；拒绝通知不阻止任务，后续可从权限页手动设置。 */
@Composable
internal fun rememberExecutionNotificationRequest(): () -> Unit {
    val context = LocalContext.current
    val preferences = remember(context.applicationContext) {
        context.applicationContext.getSharedPreferences("eta_execution_notifications", Context.MODE_PRIVATE)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    return {
        if (Build.VERSION.SDK_INT < 33) {
            if (!context.getSystemService(NotificationManager::class.java).areNotificationsEnabled() &&
                !preferences.getBoolean("shown_system_notifications", false)) {
                HarmonySettings.explain(context, "notifications")
                val opened = runCatching {
                    context.startActivity(ScheduledTaskHealthChecker.notificationSettingsIntent(context))
                }.recoverCatching {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                if (opened.isSuccess) preferences.edit { putBoolean("shown_system_notifications", true) }
            }
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !preferences.getBoolean("requested", false)
        ) {
            preferences.edit { putBoolean("requested", true) }
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
