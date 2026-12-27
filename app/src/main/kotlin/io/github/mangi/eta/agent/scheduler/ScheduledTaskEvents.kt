package io.github.mangi.eta.agent.scheduler

import androidx.core.content.IntentCompat
import io.github.mangi.eta.core.catchUnlessCancelled
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import androidx.core.content.edit
import io.github.mangi.eta.core.safeLogType
import kotlinx.coroutines.CancellationException
import android.service.notification.StatusBarNotification
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.safety.ActionSafetySettings
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.data.model.ScheduledTask
import io.github.mangi.eta.data.model.ScheduledTaskTriggerKind
import io.github.mangi.eta.data.repository.ScheduledTaskRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 判断一条通知是不是「新到的」（C6）：服务连上时已经在通知栏里的先记下来不算；同一条通知更新内容但发布时间没变（进度、
 * 计数刷新）不算；同一个 key 发布时间变新了（例如同一个聊天又来了新消息）算一次新到。纯逻辑，方便测。
 */
internal class NotificationArrivals {
    private val lastPosted = HashMap<String, Long>()

    @Synchronized fun seed(entries: Collection<Pair<String, Long>>) {
        entries.forEach { (key, posted) -> lastPosted[key] = maxOf(posted, lastPosted[key] ?: 0L) }
    }

    @Synchronized fun isArrival(key: String, postTime: Long): Boolean {
        val previous = lastPosted[key]
        if (previous != null && postTime <= previous) return false
        lastPosted[key] = postTime
        if (lastPosted.size > 2_000) lastPosted.keys.take(500).forEach(lastPosted::remove)
        return true
    }

    @Synchronized fun clear() = lastPosted.clear()
}

/**
 * C6 事件触发：连上指定 Wi-Fi、指定应用来新通知时运行定时任务里设好的事。
 *
 * - **去重**：每次事件生成确定的运行 ID（Wi-Fi 用这次连接的网络句柄，通知用 key + 发布时间），
 *   运行记录的开始写入同一个 ID 只能成功一次；再加每个任务的冷却时间挡住抖动和连发。
 * - **不回放**：通知服务重连时先把当前通知记下来；Wi-Fi 只认「新的一次连接」（网络句柄变了）。
 * - **隐私**：「放心交给 AI」里受保护的应用（银行、支付等）的通知不会触发任务，也不会把内容交给 AI。
 */
internal object ScheduledTaskEvents {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val arrivals = NotificationArrivals()
    private const val PREFS = "eta_scheduled_events"
    private const val KEY_LAST_WIFI = "last_wifi_network"
    private const val CONTEXT_CHARS = 300

    // ---- 通知 ----

    /** 通知监听服务连上时：已经在通知栏里的都不算新到。 */
    fun onListenerConnected(active: Array<StatusBarNotification>?) {
        arrivals.clear()
        arrivals.seed(active.orEmpty().map { it.key to it.postTime })
    }

    fun onNotificationPosted(context: Context, sbn: StatusBarNotification) {
        val app = context.applicationContext
        if (sbn.packageName == app.packageName) return
        val notification = sbn.notification
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (notification.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        if (!arrivals.isArrival(sbn.key, sbn.postTime)) return
        val extras = notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val key = sbn.key
        val posted = sbn.postTime
        val pkg = sbn.packageName
        scope.launch { dispatchNotification(app, pkg, key, posted, title, text) }
    }

    internal suspend fun dispatchNotification(context: Context, pkg: String, key: String, postTime: Long, title: String, text: String) {
        ActionSafetySettings.init(context)
        if (ActionSafetySettings.snapshot().isProtected(pkg)) return
        val tasks = catchUnlessCancelled { ScheduledTaskRepository.allTasks(context) }.getOrElse { return }
            .filter { it.enabled && it.schedule.kind == ScheduledTaskTriggerKind.NOTIFICATION && it.schedule.notificationPackage == pkg }
        if (tasks.isEmpty()) return
        for (task in tasks) {
            val label = task.schedule.notificationAppLabel.ifBlank { pkg }
            val body = listOf(title, text).filter { it.isNotBlank() }.joinToString(" — ").take(CONTEXT_CHARS)
            val note = context.getString(R.string.scheduled_event_notification_context, label, body)
            ScheduledTaskRunner.triggerEvent(context, task, "notif-${task.id}-${key.hashCode().toUInt()}-$postTime", note)
        }
    }

    // ---- Wi-Fi ----

    /** 网络名称：去掉引号；系统拿不到时（没有定位权限、定位关闭）返回 null，不当成匹配。 */
    fun normalizeSsid(raw: String?): String? {
        val trimmed = raw?.trim()?.removeSurrounding("\"").orEmpty()
        return trimmed.takeIf { it.isNotEmpty() && it != WifiManager.UNKNOWN_SSID.removeSurrounding("\"") && it != "<unknown ssid>" }
    }

    /** 当前连着的 Wi-Fi 名称（编辑页「填入当前 Wi-Fi」也用）。 */
    @Suppress("DEPRECATION")
    fun currentSsid(context: Context, network: Network? = null): String? {
        val app = context.applicationContext
        val connectivity = app.getSystemService(ConnectivityManager::class.java)
        val target = network ?: connectivity?.activeNetwork
        val info = target?.let { connectivity?.getNetworkCapabilities(it)?.transportInfo } as? WifiInfo
        normalizeSsid(info?.ssid)?.let { return it }
        return normalizeSsid(app.getSystemService(WifiManager::class.java)?.connectionInfo?.ssid)
    }

    /** 新的一次 Wi-Fi 连接（[handle] 每次连接不同）：同一次连接的重复回调只处理一次。 */
    suspend fun onWifiAvailable(context: Context, ssid: String?, handle: Long) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getLong(KEY_LAST_WIFI, Long.MIN_VALUE) == handle) return
        prefs.edit { putLong(KEY_LAST_WIFI, handle) }
        val name = normalizeSsid(ssid) ?: run {
            AndroidAgentLogger.info("Wi-Fi event without a readable network name")
            return
        }
        val tasks = catchUnlessCancelled { ScheduledTaskRepository.allTasks(app) }.getOrElse { return }
            .filter { it.enabled && it.schedule.kind == ScheduledTaskTriggerKind.WIFI && normalizeSsid(it.schedule.wifiSsid) == name }
        for (task in tasks) {
            ScheduledTaskRunner.triggerEvent(app, task, "wifi-${task.id}-$handle",
                app.getString(R.string.scheduled_event_wifi_context, name))
        }
    }

    private fun wifiIntent(context: Context): PendingIntent {
        val intent = Intent(context, ScheduledTaskWifiReceiver::class.java).setAction(ScheduledTaskWifiReceiver.ACTION)
        // 系统要往里塞网络信息，必须可变。
        return PendingIntent.getBroadcast(context, 0x5cf1, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
    }

    /**
     * 有启用的 Wi-Fi 任务就向系统登记「连上 Wi-Fi 时叫我」（PendingIntent 形式，App 被杀也会送达；重启后由开机广播再登记），
     * 没有就撤掉。保存、删除任务和开机、启动时调用。
     */
    suspend fun syncWifiWatch(context: Context, seedCurrent: Boolean = false) {
        val app = context.applicationContext
        // 数据库暂不可读时保留已有监听，不能把读取失败当作「没有任务」并撤掉登记。
        val wanted = try {
            ScheduledTaskRepository.allTasks(app).any { it.enabled && it.schedule.kind == ScheduledTaskTriggerKind.WIFI }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            AndroidAgentLogger.warn("Wi-Fi task lookup failed: type=${failure.safeLogType()}")
            return
        }
        val connectivity = app.getSystemService(ConnectivityManager::class.java) ?: return
        // 刚保存任务时手机已经连着 Wi-Fi：这次连接不算「连上」，等下一次连上再触发（登记时系统会立刻回报当前网络）。
        if (wanted && seedCurrent) {
            connectivity.activeNetwork?.takeIf {
                connectivity.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }?.let { network ->
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putLong(KEY_LAST_WIFI, network.networkHandle) }
            }
        }
        val pending = wifiIntent(app)
        catchUnlessCancelled {
            if (wanted) {
                val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
                connectivity.registerNetworkCallback(request, pending)
            } else {
                connectivity.unregisterNetworkCallback(pending)
            }
        }.onFailure { AndroidAgentLogger.warn("Wi-Fi watch update failed: ${it.javaClass.simpleName}") }
    }

    fun syncWifiWatchAsync(context: Context, seedCurrent: Boolean = false) {
        val app = context.applicationContext
        scope.launch { syncWifiWatch(app, seedCurrent) }
    }

    /** 「两次至少间隔」的显示：整小时写小时，否则写分钟。 */
    fun cooldownText(context: Context, minutes: Int): String =
        if (minutes >= 60 && minutes % 60 == 0) context.getString(R.string.scheduled_cooldown_hours, minutes / 60)
        else context.getString(R.string.scheduled_cooldown_minutes, minutes)

    /** 列表、详情里描述事件触发的那一行。 */
    fun describe(context: Context, task: ScheduledTask): String? = when (task.schedule.kind) {
        ScheduledTaskTriggerKind.WIFI -> context.getString(R.string.scheduled_schedule_wifi, task.schedule.wifiSsid)
        ScheduledTaskTriggerKind.NOTIFICATION -> context.getString(R.string.scheduled_schedule_notification,
            task.schedule.notificationAppLabel.ifBlank { task.schedule.notificationPackage })
        else -> null
    }
}

/** 系统在连上 Wi-Fi 时送来的广播（[ScheduledTaskEvents.syncWifiWatch] 登记的）。 */
class ScheduledTaskWifiReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val network = IntentCompat.getParcelableExtra(intent, ConnectivityManager.EXTRA_NETWORK, Network::class.java) ?: return
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ScheduledTaskEvents.onWifiAvailable(app, ScheduledTaskEvents.currentSsid(app, network), network.networkHandle)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION = "io.github.mangi.eta.action.SCHEDULED_WIFI_EVENT"
    }
}
