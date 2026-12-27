package io.github.mangi.eta.assistant

import io.github.mangi.eta.agent.device.HarmonyContainer
import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.util.AtomicFile
import androidx.core.content.edit
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.DeviceToolContract
import io.github.mangi.eta.agent.device.adb.AdbGrantRunner
import io.github.mangi.eta.agent.device.adb.WirelessAdb
import io.github.mangi.eta.agent.runtime.StartupGuard
import io.github.mangi.eta.agent.voice.AssistantRoleHelper
import io.github.mangi.eta.config.Prefs
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Missing or unreadable consent can never start a listener. STOP means cleanup only. */
internal enum class WatchChoice { OFF, START, STOP }

internal class WatchConsent(private val file: AtomicFile) {
    fun read(): WatchChoice = try {
        when (readAssistantAtomic(file).decodeToString()) {
            "start" -> WatchChoice.START
            "stop" -> WatchChoice.STOP
            else -> WatchChoice.OFF
        }
    } catch (_: Exception) {
        WatchChoice.OFF
    }

    fun write(value: WatchChoice): Boolean = runCatching {
        if (value == WatchChoice.OFF) {
            file.delete()
            !file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()
        } else {
            val out = file.startWrite()
            try {
                out.write((if (value == WatchChoice.START) "start" else "stop").toByteArray())
                file.finishWrite(out)
                read() == value
            } catch (e: Exception) {
                file.failWrite(out)
                throw e
            }
        }
    }.getOrDefault(false)
}

internal object PowerWatch {
    private const val WIFI = "io.github.mangi.eta.POWER_SHORTCUT_WIFI"
    private const val RETRY = "io.github.mangi.eta.POWER_SHORTCUT_RETRY"
    private const val WORK = "pang.power.watch.restore"
    private const val NOTICE = 42105
    private const val NOTIFIED = "power_shortcut_notified"
    private val gate = Mutex()

    private fun consent(context: Context) =
        WatchConsent(AtomicFile(File(context.noBackupFilesDir, "power_shortcut")))

    fun enabled(context: Context): Boolean = consent(context).read() != WatchChoice.OFF

    // Read independently from :voice at each long press. A pending stop must also work
    // when the user has lost Wi-Fi and cannot send a shell command to clean up yet.
    fun permitted(context: Context): Boolean = !HarmonyContainer.active(context) && consent(context).read() == WatchChoice.START

    fun pendingStop(context: Context): Boolean = consent(context).read() == WatchChoice.STOP

    /** Clicking off persists a stop intent even if the PC-free ADB connection has gone away. */
    suspend fun setEnabled(context: Context, enabled: Boolean): Boolean =
        withContext(Dispatchers.IO + NonCancellable) {
            gate.withLock {
                val app = context.applicationContext
                val choice = consent(app)
                if (!enabled && choice.read() == WatchChoice.OFF) return@withLock true
                if (enabled && choice.read() == WatchChoice.STOP) return@withLock false
                if (enabled && !canStart(app)) return@withLock false
                val explicitStart = enabled && choice.read() == WatchChoice.OFF
                if (!enabled && !choice.write(WatchChoice.STOP)) return@withLock false
                val result = applyChoice(app, choice, enabled, explicitStart)
                if (result) clearReminder(app)
                result
            }
        }

    private fun canStart(app: Context) = !StartupGuard.safeMode && !HarmonyContainer.active(app) && Prefs.builtinAdbPaired() &&
        app.packageName == "io.github.mangi.etax" && WirelessAdb.precheck(app) == null &&
        runCatching { AssistantRoleHelper.queryStatus(app).isDefaultAssistant }.getOrDefault(false)

    private suspend fun applyChoice(
        app: Context, choice: WatchConsent, start: Boolean, explicitStart: Boolean = false,
    ): Boolean {
        if (start && !canStart(app)) return false
        if (WirelessAdb.precheck(app) != null) return false
        return try {
            val opened = WirelessAdb.withShell(app, keepWirelessOn = start) { session ->
                val deploy = PowerWatchDeploy(session, DeviceToolContract.appUserId(app),
                    app.assets.open("eta-engine/power.sh").use { it.readBytes() })
                if (!start) return@withShell deploy.stop() && choice.write(WatchChoice.OFF)
                // A crash after launch but before status confirmation must lead to cleanup,
                // not to a silent enablement or an invisible, unmanageable process.
                if (explicitStart && !choice.write(WatchChoice.STOP)) return@withShell false
                val expected = if (explicitStart) WatchChoice.STOP else WatchChoice.START
                val ready = deploy.start(app.assets.open("vdrive.dex").use { it.readBytes() }) {
                    choice.read() == expected && canStart(app)
                }
                if (ready && (!explicitStart || choice.write(WatchChoice.START))) true else {
                    if (explicitStart && deploy.stop()) choice.write(WatchChoice.OFF)
                    false
                }
            }
            opened is AdbGrantRunner.Opened.Ok && opened.value
        } catch (_: Exception) {
            false
        }
    }

    // Register a one-shot Wi-Fi callback only after boot/update and only while opted in.
    // Use an explicit immutable PendingIntent. No SSID, network handle or extras are needed.
    private fun intent(app: Context, action: String) = PendingIntent.getBroadcast(
        app, NOTICE, Intent(app, PowerBootReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun onBroadcast(context: Context, action: String?) {
        if (action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, WIFI, RETRY)) return
        val app = context.applicationContext
        if (HarmonyContainer.active(app) || !enabled(app)) return
        val cm = app.getSystemService(ConnectivityManager::class.java)
        if (action != WIFI && !WirelessAdb.onWifi(app)) {
            val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
            if (runCatching { cm.registerNetworkCallback(request, intent(app, WIFI)) }.isFailure) remindOnce(app)
            return
        }
        runCatching { cm.unregisterNetworkCallback(intent(app, WIFI)) }.getOrNull()
        WorkManager.getInstance(app).enqueueUniqueWork(WORK, ExistingWorkPolicy.KEEP,
            OneTimeWorkRequest.Builder(PowerWatchWorker::class.java).build())
    }

    suspend fun recover(app: Context) = gate.withLock {
        val choice = consent(app)
        val state = choice.read()
        if (state == WatchChoice.OFF || StartupGuard.safeMode || HarmonyContainer.active(app)) return@withLock
        if (applyChoice(app, choice, state == WatchChoice.START)) clearReminder(app) else remindOnce(app)
    }

    private fun clearReminder(app: Context) {
        app.powerPrefs().edit { remove(NOTIFIED) }
        runCatching { app.getSystemService(NotificationManager::class.java).cancel(NOTICE) }.getOrNull()
        runCatching { app.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(intent(app, WIFI)) }.getOrNull()
    }

    private fun remindOnce(app: Context) {
        if (!enabled(app) || app.powerPrefs().getBoolean(NOTIFIED, false)) return
        if (Build.VERSION.SDK_INT >= 33 && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED) return
        val manager = app.getSystemService(NotificationManager::class.java) ?: return
        if (!manager.areNotificationsEnabled()) return
        val title = app.getString(R.string.native_assistant_title)
        val channel = "power-key-review"
        runCatching {
            manager.createNotificationChannel(NotificationChannel(channel, title, NotificationManager.IMPORTANCE_DEFAULT))
            manager.notify(NOTICE, Notification.Builder(app, channel).setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title).setContentText(app.getString(R.string.power_watch_reconnect))
                .setContentIntent(intent(app, RETRY)).setOnlyAlertOnce(true).setAutoCancel(true).build())
            app.powerPrefs().edit { putBoolean(NOTIFIED, true) }
        }.getOrNull()
    }
}

class PowerWatchWorker(app: Context, params: WorkerParameters) : Worker(app, params) {
    override fun doWork(): Result {
        runBlocking { PowerWatch.recover(applicationContext) }
        return Result.success()
    }
}
