package io.github.mangi.eta.agent.poker

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import io.github.mangi.eta.R
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.compat.AppLanguage
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** 打牌期间的前台服务：退到后台、切去别的应用都照样打，通知里能直接停。 */
internal class PokerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var game: Job? = null
    private var awake: PowerManager.WakeLock? = null

    override fun attachBaseContext(base: Context) = super.attachBaseContext(AppLanguage.wrap(base))

    override fun onCreate() {
        super.onCreate()
        instance = this
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.poker_title), NotificationManager.IMPORTANCE_LOW))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            val notification = notification(this, PokerSession.state.value.score)
            if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(NOTIFICATION_ID, notification)
        } catch (failure: RuntimeException) {
            // 没有前台服务照样能打，只是退到后台后可能被系统收走。
            AndroidAgentLogger.warn("poker foreground rejected: type=${failure.safeLogType()}")
        }
        if (game == null) {
            awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Eta:Poker")
                .apply { setReferenceCounted(false); acquire(LONGEST_MS) }
            scope.launch {
                PokerSession.state.map { it.score.hands to it.score.stack }.distinctUntilChanged().collect {
                    getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(this@PokerService, PokerSession.state.value.score))
                }
            }
            game = scope.launch { PokerSession.play(applicationContext) }.also { it.invokeOnCompletion { stopSelf() } }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        scope.cancel()
        awake?.let { if (it.isHeld) it.release() }
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        internal const val CHANNEL_ID = "eta_poker"
        internal const val NOTIFICATION_ID = 21_991
        internal const val ACTION_STOP = "io.github.mangi.eta.action.STOP_POKER"
        private const val LONGEST_MS = 6 * 60 * 60 * 1000L
        @Volatile private var instance: PokerService? = null

        fun start(context: Context): Boolean = try {
            context.applicationContext.startForegroundService(Intent(context, PokerService::class.java))
            true
        } catch (failure: RuntimeException) {
            AndroidAgentLogger.warn("poker service rejected: type=${failure.safeLogType()}")
            false
        }

        fun stop() { instance?.let { service -> service.game?.cancel() ?: service.stopSelf() } }

        internal fun notification(context: Context, score: PokerScore): Notification {
            val open = PendingIntent.getActivity(context, NOTIFICATION_ID,
                Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_POKER)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val stop = PendingIntent.getBroadcast(context, NOTIFICATION_ID,
                Intent(context, PokerStopReceiver::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            return Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.poker_notice_title))
                .setContentText(if (score.stack == null) context.getString(R.string.poker_opening)
                    else context.getString(R.string.poker_notice_text, score.hands, score.stack))
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(Notification.Action.Builder(null, context.getString(R.string.poker_stop), stop).build())
                .build()
        }
    }
}

/** 通知里的「停止」；不导出，只接受本应用的 PendingIntent。 */
internal class PokerStopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { if (intent.action == PokerService.ACTION_STOP) PokerSession.stop() }
}
