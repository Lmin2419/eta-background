package io.github.mangi.eta.agent.device.adb

import android.os.Build
import io.github.mangi.eta.core.compat.AppLanguage
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.IBinder
import io.github.mangi.eta.R
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.ui.screens.permissions.grantSummary
import io.github.mangi.eta.ui.screens.permissions.wirelessAdbProblemText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 内置无线调试的前台服务（31.1c）：在系统「无线调试」页开着配对弹窗时，PANG 在后台找配对端口，
 * 找到后用一条可直接回复的通知收 6 位配对码（不用离开设置页，也不用分屏），配上后接着一键补齐，最后留一条结果通知。
 * 只由用户在权限页点按钮启动；10 分钟没配上自己结束。
 */
class WirelessAdbService : Service() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watchJob: Job? = null
    private var workJob: Job? = null
    private var timeoutJob: Job? = null
    private var foreground = false
    private var current: Notification? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel(this)
        // 每次被 startForegroundService 拉起都要先进前台（沿用当前那条通知，不把输码按钮冲掉）。
        promote(current ?: build(getString(R.string.wireless_adb_notif_working), null, silent = true))
        when (intent?.action) {
            ACTION_PAIR -> startPairing()
            ACTION_CODE -> submitCode(
                RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_CODE)?.toString()
                    ?: intent.getStringExtra(EXTRA_CODE),
            )
            ACTION_GRANT -> startWork { grant() }
            ACTION_STOP -> {
                WirelessAdb.update { it.copy(phase = WirelessAdb.Phase.IDLE, pairingPort = null) }
                end(null)
            }
            else -> end(null)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        val phase = WirelessAdb.state.value.phase
        if (phase != WirelessAdb.Phase.DONE && phase != WirelessAdb.Phase.FAILED) {
            WirelessAdb.update { it.copy(phase = WirelessAdb.Phase.IDLE, pairingPort = null) }
        }
        super.onDestroy()
    }

    private fun startPairing() {
        WirelessAdb.update { it.copy(phase = WirelessAdb.Phase.SEARCHING, pairingPort = null, problem = null) }
        notifySearching(null)
        watchJob?.cancel()
        watchJob = scope.launch {
            AdbMdns.watch(this@WirelessAdbService, AdbMdns.PAIRING).collect { port ->
                if (WirelessAdb.state.value.busy) return@collect
                WirelessAdb.update {
                    it.copy(pairingPort = port, phase = if (port != null) WirelessAdb.Phase.CODE_NEEDED else WirelessAdb.Phase.SEARCHING)
                }
                if (port != null) notifyCodeNeeded(null) else notifySearching(null)
            }
        }
        timeoutJob?.cancel()
        timeoutJob = scope.launch {
            delay(PAIRING_WINDOW_MS)
            val phase = WirelessAdb.state.value.phase
            if (phase == WirelessAdb.Phase.SEARCHING || phase == WirelessAdb.Phase.CODE_NEEDED) {
                fail(WirelessAdb.Problem.PAIRING_TIMEOUT)
            }
        }
    }

    private fun submitCode(raw: String?) {
        val code = raw?.filter(Char::isDigit).orEmpty()
        val port = WirelessAdb.state.value.pairingPort
        when {
            WirelessAdb.state.value.busy -> return
            port == null -> {
                notifySearching(getString(R.string.wireless_adb_notif_no_port))
                return
            }
            code.length != 6 -> {
                notifyCodeNeeded(getString(R.string.wireless_adb_notif_bad_code))
                return
            }
        }
        startWork {
            post(build(getString(R.string.wireless_adb_notif_pairing), null, silent = true))
            when (val problem = WirelessAdb.pair(this@WirelessAdbService, port!!, code)) {
                null -> {
                    watchJob?.cancel()
                    timeoutJob?.cancel()
                    grant()
                }
                WirelessAdb.Problem.WRONG_CODE -> {
                    // 手机那边这次配对已作废；接着等新的配对弹窗。
                    WirelessAdb.update { it.copy(phase = WirelessAdb.Phase.SEARCHING) }
                    notifySearching(wirelessAdbProblemText(resources, problem))
                }
                else -> fail(problem)
            }
        }
    }

    private suspend fun grant() {
        post(build(getString(R.string.wireless_adb_notif_granting), null, silent = true))
        when (val outcome = WirelessAdb.grantAll(this)) {
            is AdbGrantRunner.Outcome.Done -> end(
                build(getString(R.string.wireless_adb_notif_done), grantSummary(resources, outcome.results), silent = false, final = true),
            )
            is AdbGrantRunner.Outcome.Failed -> fail(outcome.problem)
        }
    }

    internal fun startWork(block: suspend () -> Unit) {
        if (workJob?.isActive == true) return
        workJob = scope.launch {
            runCatching { block() }.onFailure {
                // 点了「取消」或服务被收掉：不是失败，不改状态、也不再弹通知。
                if (!isActive) throw it
                AndroidAgentLogger.warn("Wireless ADB work failed: ${it.javaClass.simpleName}")
                fail(WirelessAdb.Problem.FAILED)
            }
        }
    }

    private fun fail(problem: WirelessAdb.Problem) {
        WirelessAdb.update { it.copy(phase = WirelessAdb.Phase.FAILED, problem = problem, pairingPort = null) }
        end(build(getString(R.string.wireless_adb_notif_failed), wirelessAdbProblemText(resources, problem), silent = false, final = true))
    }

    private fun notifySearching(note: String?) = post(
        build(getString(R.string.wireless_adb_notif_searching), note ?: getString(R.string.wireless_adb_notif_searching_text), silent = note == null),
    )

    private fun notifyCodeNeeded(note: String?) {
        val reply = PendingIntent.getForegroundService(
            this, REQUEST_CODE_INPUT,
            Intent(this, WirelessAdbService::class.java).setAction(ACTION_CODE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        val input = RemoteInput.Builder(KEY_CODE).setLabel(getString(R.string.wireless_adb_code_label)).build()
        val action = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_notification), getString(R.string.wireless_adb_notif_enter_code), reply,
        ).addRemoteInput(input).setAllowGeneratedReplies(false).build()
        post(build(getString(R.string.wireless_adb_notif_code_needed), note ?: getString(R.string.wireless_adb_notif_code_needed_text),
            silent = false, extra = action))
    }

    private fun build(title: String, text: String?, silent: Boolean, final: Boolean = false, extra: Notification.Action? = null): Notification {
        // 过程中的状态走安静的渠道；要你输码、出结果时换到能弹横幅的渠道。
        val builder = Notification.Builder(this, if (silent) CHANNEL_PROGRESS else CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setOnlyAlertOnce(silent)
            .setShowWhen(final)
            .setCategory(if (final) Notification.CATEGORY_STATUS else Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(openApp())
        if (text != null) builder.setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
        if (extra != null) builder.addAction(extra)
        if (final) {
            builder.setAutoCancel(true)
        } else {
            builder.setOngoing(true)
            builder.addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_notification), getString(R.string.wireless_adb_notif_cancel),
                    PendingIntent.getService(this, REQUEST_STOP, Intent(this, WirelessAdbService::class.java).setAction(ACTION_STOP),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
                ).build(),
            )
        }
        return builder.build()
    }

    private fun openApp(): PendingIntent? = packageManager.getLaunchIntentForPackage(packageName)?.let {
        PendingIntent.getActivity(this, REQUEST_OPEN, it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun promote(notification: Notification) {
        runCatching {
            if (Build.VERSION.SDK_INT >= 34)
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(NOTIFICATION_ID, notification)
        }
            .onSuccess { foreground = true }
            .onFailure { AndroidAgentLogger.warn("Wireless ADB service could not go foreground: ${it.javaClass.simpleName}") }
    }

    private fun post(notification: Notification) {
        current = notification
        runCatching { getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification) }
    }

    /** 结束：有结果就留一条可划掉的结果通知，没有就连通知一起收走。 */
    private fun end(result: Notification?) {
        watchJob?.cancel()
        timeoutJob?.cancel()
        if (result != null) {
            post(result)
            if (foreground) stopForeground(STOP_FOREGROUND_DETACH)
        } else if (foreground) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
        foreground = false
        stopSelf()
    }

    companion object {
        const val CHANNEL = "wireless_adb"
        const val CHANNEL_PROGRESS = "wireless_adb_progress"
        private const val NOTIFICATION_ID = 0x31C
        private const val REQUEST_CODE_INPUT = 0x31C1
        private const val REQUEST_STOP = 0x31C2
        private const val REQUEST_OPEN = 0x31C3
        private const val PAIRING_WINDOW_MS = 10 * 60 * 1000L
        const val ACTION_PAIR = "io.github.mangi.eta.wirelessadb.PAIR"
        const val ACTION_CODE = "io.github.mangi.eta.wirelessadb.CODE"
        const val ACTION_GRANT = "io.github.mangi.eta.wirelessadb.GRANT"
        const val ACTION_STOP = "io.github.mangi.eta.wirelessadb.STOP"
        const val KEY_CODE = "pairing_code"
        const val EXTRA_CODE = "pairing_code"

        fun ensureChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            // 高优先级：在系统设置页里也能弹出横幅，直接在横幅上输码；不响铃。
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.wireless_adb_channel), NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                },
            )
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_PROGRESS, context.getString(R.string.wireless_adb_channel_progress), NotificationManager.IMPORTANCE_LOW)
                    .apply { setShowBadge(false) },
            )
        }

        fun start(context: Context, action: String, code: String? = null): Boolean = runCatching {
            val intent = Intent(context, WirelessAdbService::class.java).setAction(action)
            if (code != null) intent.putExtra(EXTRA_CODE, code)
            context.startForegroundService(intent)
            true
        }.getOrElse {
            AndroidAgentLogger.warn("Wireless ADB service not started: ${it.javaClass.simpleName}")
            false
        }
    }
}
