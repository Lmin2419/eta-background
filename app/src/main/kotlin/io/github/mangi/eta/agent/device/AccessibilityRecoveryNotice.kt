package io.github.mangi.eta.agent.device

import io.github.mangi.eta.assistant.VolumeShortcut
import android.Manifest
import android.app.Notification
import androidx.core.content.edit
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService

/** 只有确实连上过才提醒。划掉通知也不重复发，直到服务真的再次连上。 */
internal object AccessibilityRecoveryNotice {
    private const val SETTINGS = "accessibility_recovery"
    private const val EXPECTED = "connected_before_loss"
    private const val CHANNEL = "accessibility-review"
    private const val NOTICE = 4283

    @Synchronized
    fun connected(context: Context) {
        if (Build.VERSION.SDK_INT >= 33 && !VendorSettings.isVivo()) return
        context.getSharedPreferences(SETTINGS, 0).edit { putBoolean(EXPECTED, true) }
        context.getSystemService(NotificationManager::class.java)?.cancel(NOTICE)
    }

    @Synchronized
    fun lost(context: Context) {
        if (AgentAccessibilityService.isAvailable()) return
        val prefs = context.getSharedPreferences(SETTINGS, 0)
        if (!prefs.getBoolean(EXPECTED, false)) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (!manager.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val title = context.getString(R.string.device_accessibility_lost_title)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, title, NotificationManager.IMPORTANCE_LOW))
        val review = PendingIntent.getActivity(context, NOTICE, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val message = context.getString(if (VolumeShortcut.serviceSelected(context))
            R.string.power_vol_lost else R.string.device_accessibility_lost)
        manager.notify(NOTICE, Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title).setContentText(message)
            .setStyle(Notification.BigTextStyle().bigText(message))
            .setVisibility(Notification.VISIBILITY_PRIVATE).setOnlyAlertOnce(true)
            .setContentIntent(review).setAutoCancel(true).build())
        prefs.edit { putBoolean(EXPECTED, false) }
    }
}
