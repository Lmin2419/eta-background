package io.github.mangi.eta.agent.runtime

import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.content.res.Configuration
import android.provider.Settings
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import io.github.mangi.eta.agent.safety.CriticalActionKind
import io.github.mangi.eta.agent.safety.CriticalActionLedger
import io.github.mangi.eta.agent.tool.PlanTool
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.compat.AppLanguage
import java.util.Collections
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.core.compat.UnlockActionActivity
import androidx.compose.ui.graphics.toArgb
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import android.app.Service
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Icon
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.Display
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.overlay.AgentOverlayStatus
import io.github.mangi.eta.agent.overlay.localizedText
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.ui.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong

/** A task keeps its notification identity from admission through completion. */
internal data class TaskNotificationState(
    val runId: String,
    val conversationId: String?,
    val title: String,
    val status: AgentOverlayStatus,
    val streamPreview: String = "",
    val paused: Boolean = false,
    val completed: Boolean = false,
    val targetPackage: String? = null,
    val runtimeAuthoritative: Boolean = false,
    val replyFailed: Boolean = false,
    // Presentation timestamps populated only in taskSnapshots; never stored in cards or sent to runtime.
    val firstPublishedAtElapsedMs: Long? = null,
    val completedAtElapsedMs: Long? = null,
    val completedAtMillis: Long? = null,
    val step: Int? = null, // Read-only display step; never drives runtime progress.
    val plan: PlanTool.Progress? = null,
)

/** One execution service; each task owns one card, including its final state. */
internal class AgentExecutionService : Service() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    private val stopQueue = ExecutionStopQueue { failure ->
        AndroidAgentLogger.warn("Execution task stop failed: type=${failure.safeLogType()}")
    }
    private val owner = ownerSequence.incrementAndGet()
    private var foregroundActive = false
    private var lastStartId = 0
    private var foregroundId = 0
    @Volatile private var startRejected = false
    private val replyConnections = mutableMapOf<String, NotificationReplyConnection>()

    /**
     * 小米 MIX Flip 这类小折叠合上时，内屏熄灭、外屏亮起锁屏，但系统不一定发「息屏」广播，
     * 卡片还是完整内容，外屏锁屏就只能拿公开版拼按钮（按钮文字被抹掉）。显示器一有变化就看一眼
     * 是否已锁定，键盘锁可能晚一点上锁，所以隔一会儿再看一次。这里只负责「变成锁定」，解锁仍以 USER_PRESENT 为准。
     */
    private val lockCheck = Runnable {
        if (isKeyguardLocked() || !getSystemService(PowerManager::class.java).isInteractive) updateLockScreenRedaction(true)
    }
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = scheduleLockCheck()
        override fun onDisplayRemoved(displayId: Int) = scheduleLockCheck()
        override fun onDisplayChanged(displayId: Int) = scheduleLockCheck()
    }
    private val lateLockCheck = Runnable { lockCheck.run() }

    private fun scheduleLockCheck() {
        if (lockScreenRedacted) return
        mainHandler.removeCallbacks(lockCheck)
        mainHandler.removeCallbacks(lateLockCheck)
        mainHandler.postDelayed(lockCheck, 300)
        mainHandler.postDelayed(lateLockCheck, 1_500)
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        // 排队中的刷新属于上一个服务实例：它被系统回收时那条延时刷新可能根本没跑，标记却留着，
        // 新服务的刷新就永远排不上（卡片撤了、前台那条却不跟着变）。新服务从干净状态开始。
        mainHandler.removeCallbacks(refresh)
        refreshPending = false
        leases.attachOwner(owner)
        ensureChannel(this)
        syncLockReceiver(this)
        runCatching { getSystemService(DisplayManager::class.java).registerDisplayListener(displayListener, mainHandler) }
        ensureForeground()
    }

    private fun isKeyguardLocked(): Boolean = getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun updateLockScreenRedaction(redacted: Boolean) {
        if (lockScreenRedacted == redacted) return
        lockScreenRedacted = redacted
        // 卡片内容没变也要重发：清掉「已发出」的记录，所有卡片按新的显示方式重发一遍。
        posted.clear()
        if (foregroundActive) refreshNotification() else publishCards(this)
    }

    private fun ensureForeground() {
        if (foregroundActive || startRejected) return
        leases.attachOwner(owner)
        try { postForegroundNotification() }
        catch (failure: RuntimeException) {
            startRejected = true
            AndroidAgentLogger.warn("Execution service foreground failed: type=${failure.safeLogType()}")
            stopTasks(startFailed = true)
        }
    }

    private fun postForegroundNotification() {
        refreshLiveOwner()
        val task = cards.values.firstOrNull { !it.completed && !it.paused && it.status != AgentOverlayStatus.Queued }
            ?: cards.values.firstOrNull { !it.completed } ?: cards.values.lastOrNull()
        val id = task?.let { idFor(it.runId) } ?: NOTIFICATION_ID
        if (!foregroundActive || foregroundId != id || task == null || posted[id] != task) {
            val card = notification(this, task, id)
            val oldId = foregroundId
            if (foregroundActive && oldId == id && endsLive(id, card)) {
                // 2026121802：前台这条自己从实况（上岛）变成已完成、暂停或排队时，以前是原地更新，澎湃 OS 不收
                // 被原地改回的岛，旧的「思考中」一直挂着；手机这边已经没有任务，电脑任务的「N 个运行中」胶囊就挂上去，
                // 两条叠在一起，锁屏通知也不显示了。先脱离前台、撤掉，再用同一个编号重新进前台（一个任务仍然只有一条通知）。
                stopForeground(STOP_FOREGROUND_DETACH)
                foregroundActive = false
                getSystemService(NotificationManager::class.java).cancel(id)
                posted.remove(id)
                liveReposts++
            }
            if (foregroundActive && oldId != id) {
                // Detach first so Android cannot cancel the old card during ownership transfer.
                stopForeground(STOP_FOREGROUND_DETACH)
                foregroundActive = false
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(id, card, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else startForeground(id, card)
            foregroundActive = true
            foregroundId = id
            markLive(id, card)
            if (task != null) posted[id] = task
            if (task != null) checkLiveUpdate(this, task, id)
            // Refresh the detached card in place with its final state.
            if (oldId != id) {
                val oldPosted = posted.remove(oldId)
                val oldOwner = cards.values.firstOrNull { notificationIds[it.runId] == oldId }
                // 没有卡片认领的旧编号直接撤掉；认领它的卡片已经完成而旧通知还是实况（流体云）时也先撤掉，
                // 由下面的 publishCards 重新发一条普通的「已完成」（见 [mustRepostFresh]）。
                if (oldId != 0 && (oldOwner == null || mustRepostFresh(oldPosted, oldOwner) || oldId in liveIds)) {
                    getSystemService(NotificationManager::class.java).cancel(oldId)
                    if (liveIds.remove(oldId) && oldOwner != null) liveReposts++
                }
            }
        }
        publishCards(this, exceptId = id)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        if (intent?.action == ACTION_REPLY) {
            receiveReply(intent)
        } else if (intent?.action in RUN_ACTIONS) {
            intent?.getStringExtra(EXTRA_RUN_ID)?.let { runId ->
                // 运行早已结束（或运行时服务已退出）却还挂着的卡片：暂停、停止都不会有人处理，
                // 以前就一直卡在「运行中」。这种情况直接收掉这张卡片。
                if (AgentRuntimeService.hasActiveRun(runId)) {
                    AgentRuntimeService.dispatchNotificationAction(intent.action.orEmpty(), runId)
                } else retireStaleCard(this, runId, intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0))
            }
            refreshNotification()
        } else if (intent?.action == ACTION_STOP) stopTasks()
        else { ensureForeground(); refreshNotification() }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        val current = instance === this
        if (current) instance = null
        syncLockReceiver(this)
        runCatching { getSystemService(DisplayManager::class.java).unregisterDisplayListener(displayListener) }
        mainHandler.removeCallbacks(lockCheck)
        mainHandler.removeCallbacks(lateLockCheck)
        replyConnections.values.toList().forEach { it.close() }
        stopQueue.close(leases.drainOwner(owner))
        // A run acquired after stopSelf belongs to the next service, just like its surviving lease.
        if (current) cards.values.filter { !it.completed && !leases.contains("run:${it.runId}") }
            .map { it.runId }.forEach { removeCard(this, it) }
        super.onDestroy()
    }

    private fun receiveReply(intent: Intent) {
        val runId = intent.getStringExtra(EXTRA_RUN_ID).orEmpty()
        val conversationId = intent.getStringExtra(EXTRA_CONVERSATION_ID).orEmpty()
        val text = intent.getStringExtra(EXTRA_FIXED_REPLY)?.trim()?.takeIf(String::isNotEmpty)
            ?: RemoteInput.getResultsFromIntent(intent)?.getCharSequence(REPLY_TEXT)?.toString()?.trim().orEmpty()
        if (runId.isBlank() || conversationId.isBlank() || text.isBlank() || runId in replyConnections || runId in repliedRuns) {
            refreshNotification(); return
        }
        val original = cards[runId] ?: TaskNotificationState(runId, conversationId,
            getString(R.string.background_continue_instruction), AgentOverlayStatus.ResultReady, completed = true)
        if (!original.completed || original.conversationId != conversationId) { refreshNotification(); return }
        cards[runId] = original.copy(replyFailed = false)
        publishTaskSnapshots()
        if (runId !in notificationIds) notificationIds[runId] = intent.getIntExtra(EXTRA_NOTIFICATION_ID, idFor(runId))
        val leaseId = "notification-reply:$runId"
        val connection = NotificationReplyConnection(this, runId, conversationId, text) { accepted ->
            replyConnections.remove(runId)
            if (accepted) {
                repliedRuns.add(runId)
                while (repliedRuns.size > 32) repliedRuns.remove(repliedRuns.first())
                removeCard(this, runId)
            } else {
                // Reply admission can fail independently of the completed task. Use the latest
                // result and leave a dismissed or reclaimed notification dismissed.
                cards[runId]?.takeIf { it.completed && it.conversationId == conversationId }?.let {
                    cards[runId] = it.copy(replyFailed = true)
                    publishTaskSnapshots()
                    if (instance == null) publishCards(this, completedOnly = true)
                }
            }
            release(leaseId)
        }
        replyConnections[runId] = connection
        // A notification reply is a user gesture. Hold the existing FGS only until Runtime admits it.
        leases.acquire(leaseId, allowBoundFallback = true, onStop = { mainHandler.post { connection.close() } })
        if (original.replyFailed) refreshNotification()
        connection.start()
    }

    private fun stopTasks(startFailed: Boolean = false) {
        stopQueue.submit(leases.drain(startFailed)) {
            mainHandler.post { if (instance === this) refreshNotification() }
        }
    }

    private fun refreshNotification() {
        if (leases.closeOwnerIfIdle(owner)) {
            if (foregroundActive) {
                foregroundActive = false
                // 前台这条通知现在属于一张已完成的卡就留着；没有卡片认领它（任务已结束、卡片被撤掉），
                // 留下来就成了永远停在「生成回答中」的陈旧卡片，所以连通知一起撤掉。
                // 认领它的卡片已完成、但前台这条还是实况（流体云）时也撤掉，随后 publishCards 重新发「已完成」：
                // ColorOS 不会收起被原地改回普通的实况通知，旧的「生成回答中」会一直挂着，要手动点停止。
                val owner = cards.values.firstOrNull { notificationIds[it.runId] == foregroundId }
                val keep = owner?.completed == true && !mustRepostFresh(posted[foregroundId], owner) && foregroundId !in liveIds
                stopForeground(if (keep) STOP_FOREGROUND_DETACH else STOP_FOREGROUND_REMOVE)
                if (!keep) liveIds.remove(foregroundId)
                posted.remove(foregroundId)
            }
            publishCards(this, completedOnly = true)
            // 上游 da635d42：别的线程可能刚发出 startForegroundService。无条件 stopSelf 会在新启动
            // 调 startForeground 之前销毁服务，系统报 ForegroundServiceDidNotStartInTimeException 崩溃；
            // 按最近一次 startId 停，有新启动时保留服务，由随后的 onStartCommand 重新进入前台。
            stopSelf(lastStartId)
        } else postForegroundNotification()
    }

    companion object {
        private const val CHANNEL = "eta_execution_tasks_v2"
        internal const val COMPLETION_CHANNEL = "eta_task_completion_v1"
        private const val NOTIFICATION_ID = 1107
        private const val ACTION_STOP = "io.github.mangi.eta.action.STOP_USER_EXECUTION"
        private const val ACTION_DISMISS_COMPLETED = "io.github.mangi.etax.action.DISMISS_COMPLETED_TASK"
        // Accepted only for PendingIntents left by older builds; new cards have no switch action.
        internal const val ACTION_NEXT_TASK = "io.github.mangi.etax.action.NEXT_TASK"
        internal const val ACTION_PAUSE_RUN = "io.github.mangi.etax.action.PAUSE_RUN"
        internal const val ACTION_RESUME_RUN = "io.github.mangi.etax.action.RESUME_RUN"
        internal const val ACTION_STOP_RUN = "io.github.mangi.etax.action.STOP_RUN"
        internal const val ACTION_REPLY = "io.github.mangi.etax.action.REPLY"
        internal const val REPLY_TEXT = "eta_reply_text"
        internal const val EXTRA_CONVERSATION_ID = "reply_conversation_id"
        private const val EXTRA_NOTIFICATION_ID = "reply_notification_id"
        private const val EXTRA_RUN_ID = "run_id"
        /** 17.2：通知里「允许 / 不要」按钮带的固定回复（不经过输入框）。 */
        private const val EXTRA_FIXED_REPLY = "fixed_reply"
        private val RUN_ACTIONS = setOf(ACTION_NEXT_TASK, ACTION_PAUSE_RUN, ACTION_RESUME_RUN, ACTION_STOP_RUN)
        private val leases = ExecutionLeaseRegistry()
        private val ownerSequence = AtomicLong()
        private val mainHandler = Handler(Looper.getMainLooper())
        @Volatile private var instance: AgentExecutionService? = null

        /** 息屏或锁定中：通知正文用锁屏简版（见 [lockStateReceiver]）。 */
        @Volatile
        @VisibleForTesting
        internal var lockScreenRedacted = false

        // 已完成的通知比执行服务活得久。只在还有卡片或服务时监听，并且不持有 Service。
        private var watchingLock = false
        private val lockStateReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val redact = when (intent.action) {
                    Intent.ACTION_SCREEN_OFF -> true
                    Intent.ACTION_USER_PRESENT -> false
                    Intent.ACTION_SCREEN_ON -> context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
                    else -> return
                }
                if (redact == lockScreenRedacted) return
                lockScreenRedacted = redact
                onProgressSurfaceChanged(context.applicationContext)
            }
        }

        private fun syncLockReceiver(context: Context) {
            val needed = instance != null || cards.values.any { it.completed }
            if (watchingLock == needed) return
            val app = context.applicationContext
            if (!needed) {
                runCatching { app.unregisterReceiver(lockStateReceiver) }
                watchingLock = false
                lockScreenRedacted = false
                return
            }
            lockScreenRedacted = !app.getSystemService(PowerManager::class.java).isInteractive ||
                app.getSystemService(KeyguardManager::class.java).isKeyguardLocked
            watchingLock = runCatching {
                ContextCompat.registerReceiver(app, lockStateReceiver,
                    IntentFilter().apply {
                        addAction(Intent.ACTION_SCREEN_OFF)
                        addAction(Intent.ACTION_SCREEN_ON)
                        addAction(Intent.ACTION_USER_PRESENT)
                    }, ContextCompat.RECEIVER_NOT_EXPORTED)
            }.isSuccess
        }
        /** 在跑的后台命令（说明，没有说明就是命令本身），按启动时间倒序；只在没有 AI 任务时显示。 */
        private var backgroundCommandLabels: List<String> = emptyList()

        /** 上游 0e8657e6：只剩后台命令在跑时，通知写几个命令、各是什么，点开直达终端。 */
        fun updateBackgroundCommands(labels: List<String>) {
            mainHandler.post {
                if (labels == backgroundCommandLabels) return@post
                backgroundCommandLabels = labels
                instance?.takeIf { it.foregroundActive }?.refreshNotification()
            }
        }

        /**
         * 后台命令共用一个租约；还有终端会话、通知回复等别的任务时，「全部停止」会一起结束它们，
         * 这时不能只写后台命令。
         */
        private fun backgroundCommandsOnly(task: TaskNotificationState?): Boolean =
            task == null && backgroundCommandLabels.isNotEmpty() && leases.count() == 1

        internal fun backgroundCommandSummary(labels: List<String>): String =
            labels.joinToString(" · ") { label ->
                val line = label.lineSequence().map(String::trim).firstOrNull(String::isNotEmpty).orEmpty()
                if (line.length > 40) line.take(39) + "…" else line
            }

        private fun terminalIntent(context: Context): PendingIntent = PendingIntent.getActivity(context, 0,
            Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_TERMINAL)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        private val cards = linkedMapOf<String, TaskNotificationState>()
        private val mutableTaskSnapshots = MutableStateFlow<List<TaskNotificationState>>(emptyList())
        /** Immutable, main-thread publication. UI observes; notification/runtime ownership is unchanged. */
        internal val taskSnapshots: StateFlow<List<TaskNotificationState>> = mutableTaskSnapshots.asStateFlow()
        private fun publishTaskSnapshots() {
            // 卡片每次变化（含移除）都重新确定上岛的任务，最后一个任务结束时电脑任务能马上接回灵动岛。
            refreshLiveOwner()
            val previous = mutableTaskSnapshots.value.associateBy { it.runId }
            val elapsed = SystemClock.elapsedRealtime()
            val wallTime = System.currentTimeMillis()
            mutableTaskSnapshots.value = cards.values.map { card ->
                val old = previous[card.runId]
                card.copy(
                    firstPublishedAtElapsedMs = old?.firstPublishedAtElapsedMs ?: elapsed.takeUnless { card.completed },
                    completedAtElapsedMs = if (card.completed) old?.completedAtElapsedMs ?: elapsed else null,
                    completedAtMillis = if (card.completed) old?.completedAtMillis ?: wallTime else null,
                )
            }
        }
        private val notificationIds = mutableMapOf<String, Int>()
        /** 运行卡片被撤掉时的编号，留给紧随其后的「已完成」原地更新（见 [idFor]）。 */
        private val tombstones = linkedMapOf<String, Int>()
        private val posted = mutableMapOf<Int, TaskNotificationState>()

        /**
         * 同一时间只让一张手机任务卡申请实况（上灵动岛 / 超级岛 / 流体云）。小米超级岛会把每一条实况通知都摆出来
         * （一个胶囊、一个圆点，状态栏还有一个小胶囊），几个任务同时跑就挤成一排（2026111642 小米 17 Max 反馈）。
         * 归属是粘的：上了岛的任务在结束或暂停前一直占着，后开始的任务不会把它挤下来，正在跑的卡片不会被半路撤下胶囊。
         * 电脑任务的实况通知看 [phoneLiveOwner]：手机有任务在岛上时它让开。
         */
        private var liveOwner: String? = null
        /**
         * 现在以实况（请求上岛）发出去的通知编号。2026121802：要不要「先撤再发」以前看 [posted] 里上一次的卡片状态，
         * 但换岛主时 [refreshLiveOwner] 会先把新旧两张卡从 [posted] 里删掉（为了强制重发），上一次是实况这件事就丢了，
         * 结果还是原地改回，澎湃 OS 留着旧的「思考中」岛。改成单独记发出去的通知本身是不是实况。
         */
        private val liveIds = mutableSetOf<Int>()
        /** 因为实况结束而撤掉重发的次数（测试用）。 */
        @Volatile internal var liveReposts = 0

        private fun isLive(notification: Notification) = notification.extras.getBoolean("android.requestPromotedOngoing", false)
        /** 这个编号上次发的是实况、这次不是：要先撤掉再发。 */
        private fun endsLive(id: Int, next: Notification) = id in liveIds && !isLive(next)
        private fun markLive(id: Int, sent: Notification) { if (isLive(sent)) liveIds.add(id) else liveIds.remove(id) }
        private val mutableLiveOwner = MutableStateFlow<String?>(null)
        internal val phoneLiveOwner: StateFlow<String?> = mutableLiveOwner.asStateFlow()
        private val mutablePhoneTaskOpen = MutableStateFlow(false)
        /**
         * 手机上还有没结束的任务（含暂停、排队）。电脑任务的实况也要给它让开：暂停的卡片在澎湃 OS 上
         * 可能还留着旧的「思考中」岛，电脑任务的「N 个运行中」胶囊再挂上去会叠在一起（2026121708）。
         */
        internal val phoneTaskOpen: StateFlow<Boolean> = mutablePhoneTaskOpen.asStateFlow()

        /** 按当前卡片重新确定上岛的任务；变了就让新旧两张卡都重发一次。 */
        private fun refreshLiveOwner() {
            mutablePhoneTaskOpen.value = cards.values.any { !it.completed }
            val owner = liveOwner?.takeIf { cards[it]?.let(::wasLive) == true }
                ?: cards.values.firstOrNull { wasLive(it) }?.runId
            if (owner == liveOwner) return
            listOfNotNull(liveOwner, owner).forEach { runId -> notificationIds[runId]?.let(posted::remove) }
            liveOwner = owner
            mutableLiveOwner.value = owner
        }
        private var phoneIcon: Icon? = null

        /** Send transparent pixels, not a vendor-reinterpreted layered vector. */
        @Synchronized internal fun taskPhoneIcon(context: Context): Icon = phoneIcon ?: run {
            val bitmap = Bitmap.createBitmap(96, 144, Bitmap.Config.ARGB_8888)
            val drawable = context.getDrawable(R.drawable.ic_task_phone)!!
            drawable.setBounds(0, 0, bitmap.width, bitmap.height)
            drawable.draw(Canvas(bitmap))
            Icon.createWithBitmap(bitmap).also { phoneIcon = it }
        }
        private val repliedRuns = linkedSetOf<String>()
        // Finite jobs may outlive the FGS: its last lease is normally released at completion.
        private val completionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        private val completionJobs = mutableMapOf<String, Job>()
        private val completionAlertCards = mutableSetOf<String>()
        private val completedRuns = linkedSetOf<String>()
        private var nextId = 0x45540000
        private var refreshPending = false
        private val refresh = Runnable {
            refreshPending = false
            instance?.takeIf { it.foregroundActive }?.refreshNotification()
        }

        private fun onMain(block: () -> Unit) {
            if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
        }

        /**
         * 任务卡片的编号。任务结束时会有先后顺序的竞态：任务列表先把卡片撤掉，「已完成」随后才到。
         * 撤掉时记下编号（[tombstones]），「已完成」回来就落在同一条通知上原地更新，
         * 不会另开一条、把旧的「生成回答中」留在通知栏里。
         */
        private fun idFor(runId: String): Int = notificationIds.getOrPut(runId) {
            tombstones.remove(runId)
                ?: if (notificationIds.isEmpty() && NOTIFICATION_ID !in tombstones.values) NOTIFICATION_ID else nextId++
        }

        /** 每个任务只查一次实况提升结果，避免诊断记录刷屏。 */
        private val liveUpdateChecked = Collections.synchronizedSet(mutableSetOf<String>())

        /**
         * 运行中的卡片发出约 1 秒后看一眼系统有没有把它提升成实况通知（流体云），记进诊断：
         * 申请了没有、卡片本身合不合格（Android 16 的 hasPromotableCharacteristics）、系统实际提升了没有、
         * 系统设置里是否允许本应用发实况通知。只在 Android 16 起、每个任务第一次运行中时记一次。
         */
        private fun checkLiveUpdate(context: Context, task: TaskNotificationState, id: Int) {
            if (!usesSystemTaskSurface() || !wasLive(task) || !liveUpdateChecked.add(task.runId)) return
            val app = context.applicationContext
            mainHandler.postDelayed({
                runCatching {
                    noteDeclinedPromotion(app, id)
                    val info = liveUpdateState(app, id) ?: "id=$id not_active"
                    RuntimeDiagnostics.record("live_update", info)
                    AndroidAgentLogger.info("Live update check: $info")
                }
            }, 1_000L)
        }

        /**
         * 二次确认（31.1）：申请了实况、系统也说允许、通知本身合格，一秒后却没被提升，说明这台手机不收，
         * 「自动」档改用胶囊。只看确定的「不收」，读不到的情况不算。
         */
        private fun noteDeclinedPromotion(context: Context, id: Int) {
            if (Build.VERSION.SDK_INT < 36 || promotionDeclined) return
            val manager = context.getSystemService(NotificationManager::class.java)
            val n = manager.activeNotifications.firstOrNull { it.id == id }?.notification ?: return
            if (!n.extras.getBoolean("android.requestPromotedOngoing", false)) return
            if (runCatching { manager.canPostPromotedNotifications() }.getOrNull() != true) return
            if (runCatching { n.hasPromotableCharacteristics() }.getOrNull() != true) return
            if (n.flags and Notification.FLAG_PROMOTED_ONGOING != 0) return
            promotionDeclined = true
            RuntimeDiagnostics.record("live_update", "id=$id declined_by_system capsule_fallback")
        }

        /** 当前这条通知的实况状态（诊断用）；通知已不在时返回 null。 */
        internal fun liveUpdateState(context: Context, id: Int): String? {
            if (Build.VERSION.SDK_INT < 36) return null
            val manager = context.getSystemService(NotificationManager::class.java)
            val active = manager.activeNotifications.firstOrNull { it.id == id } ?: return null
            val n = active.notification
            val requested = n.extras.getBoolean("android.requestPromotedOngoing", false)
            val promotable = runCatching { n.hasPromotableCharacteristics() }.getOrNull()
            val promoted = n.flags and Notification.FLAG_PROMOTED_ONGOING != 0
            val allowed = runCatching { manager.canPostPromotedNotifications() }.getOrNull()
            val importance = manager.getNotificationChannel(n.channelId)?.importance
            return "id=$id requested=$requested promotable=$promotable promoted=$promoted allowed=$allowed " +
                "ongoing=${n.flags and Notification.FLAG_ONGOING_EVENT != 0} fgs=${n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0} " +
                "channel=${n.channelId} importance=$importance"
        }

        /** 这条通知上次发出时是不是实况卡片（Android 16 起请求提升为流体云 / 实况通知）。 */
        internal fun wasLive(posted: TaskNotificationState?): Boolean =
            posted != null && !posted.completed && !posted.paused && posted.status != AgentOverlayStatus.Queued

        /**
         * 同一条通知从实况（运行中）变成已完成时，要先撤掉再重新发，而不是原地更新：
         * ColorOS 不会收起被原地改回普通的实况通知，流体云和通知栏里会一直留着旧的「运行中」，
         * 只有手动点「停止」才消失（2026111620 修过一次，后来为了让「已完成」落回同一条通知改回了原地更新）。
         * 编号不变，所以一个任务仍然只有一条通知。
         * 2026121708：暂停、回到排队也一样（澎湃 OS 上旧的「思考中」岛会留着，电脑任务的胶囊再挂上去就叠在一起）。
         * 前台服务自己那条撤不掉，只能原地更新；它由 [postForegroundNotification] 换前台编号时处理。
         */
        internal fun mustRepostFresh(previous: TaskNotificationState?, next: TaskNotificationState): Boolean =
            wasLive(previous) && !wasLive(next)

        /** 通知上点了暂停 / 停止，但运行时已经没有这个任务：收掉它的卡片和那条通知。 */
        private fun retireStaleCard(context: Context, runId: String, notificationId: Int) {
            if (cards[runId]?.completed == false) removeCard(context, runId)
            val service = instance
            if (notificationId != 0 && notificationId !in notificationIds.values &&
                (service == null || !service.foregroundActive || service.foregroundId != notificationId)) {
                context.getSystemService(NotificationManager::class.java).cancel(notificationId)
                liveIds.remove(notificationId)
                posted.remove(notificationId)
            }
        }

        private fun ensureChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.execution_channel), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    setSound(null, null); enableVibration(false); setShowBadge(false)
                })
            // Android does not allow raising an existing channel's importance on upgrade.
            // A separate channel changes alert policy, never the task's notification identity.
            manager.createNotificationChannel(
                NotificationChannel(COMPLETION_CHANNEL, context.getString(R.string.task_completion_channel), NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null); enableVibration(false); setShowBadge(false)
                })
        }

        private fun removeCard(context: Context, runId: String, tombstone: Boolean = false) {
            completionJobs.remove(runId)?.cancel()
            completionAlertCards.remove(runId)
            cards.remove(runId)
            syncLockReceiver(context)
            publishTaskSnapshots()
            notificationIds.remove(runId)?.let { id ->
                context.getSystemService(NotificationManager::class.java).cancel(id)
                liveIds.remove(id)
                posted.remove(id)
                if (tombstone) {
                    tombstones[runId] = id
                    while (tombstones.size > 16) tombstones.remove(tombstones.keys.first())
                }
            }
        }

        /** Ordinary streaming updates share one throttle. Completed cards are retained unchanged. */
        fun updateTasks(context: Context, snapshot: List<TaskNotificationState>) = onMain {
            val liveIds = snapshot.map { it.runId }.toSet()
            val removed = cards.values.filter { !it.completed && it.runId !in liveIds }.map { it.runId }
            // 「已完成」可能紧跟着到：记下编号，让它回到同一条通知上。
            removed.forEach { removeCard(context, it, tombstone = true) }
            var changed = removed.isNotEmpty()
            snapshot.forEach { task ->
                if (task.runId !in completedRuns && cards[task.runId]?.completed != true && cards[task.runId] != task) {
                    cards[task.runId] = task
                    idFor(task.runId)
                    changed = true
                }
            }
            if (changed) publishTaskSnapshots()
            if (changed || snapshot.isEmpty()) scheduleRefresh()
        }

        /** Terminal events bypass streaming throttles and update the original task card immediately. */
        fun completeTask(context: Context, task: TaskNotificationState) = onMain {
            val previous = cards[task.runId]
            // Late terminal callbacks must not recreate a dismissed, replied-to or reclaimed card.
            if (previous == null && task.runId in completedRuns) return@onMain
            if (previous?.completed == true && previous.status == task.status && previous.targetPackage == task.targetPackage &&
                previous.streamPreview == task.streamPreview) return@onMain
            val firstCompletion = completedRuns.add(task.runId)
            while (completedRuns.size > 64) completedRuns.remove(completedRuns.first())
            val replyFailed = previous?.takeIf { it.conversationId == task.conversationId }?.replyFailed == true
            cards[task.runId] = task.copy(completed = true, paused = false, replyFailed = replyFailed)
            idFor(task.runId)
            cards.values.filter { it.completed }.dropLast(3).map { it.runId }.forEach { removeCard(context, it) }
            publishTaskSnapshots()
            mainHandler.removeCallbacks(refresh)
            refreshPending = false
            val service = instance
            syncLockReceiver(context)
            if (service != null) service.refreshNotification() else publishCards(context, completedOnly = true)
            if (firstCompletion) {
                // 侧栏与首页的「完成未读」圆点（提示条只停 6 秒，错过了靠它找回来）。不受「完成提示」开关影响。
                cards[task.runId]?.let(FinishedUnseen::record)
                scheduleCompletionAlert(context.applicationContext, task.runId)
            }
        }

        internal fun onNotificationDismissed(context: Context, intent: Intent) = onMain {
            if (intent.action != ACTION_DISMISS_COMPLETED) return@onMain
            val runId = intent.getStringExtra(EXTRA_RUN_ID) ?: return@onMain
            val id = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)
            if (cards[runId]?.completed == true && notificationIds[runId] == id) removeCard(context, runId)
        }

        /** Request one native heads-up update, leaving animation, duration and dismissal to System UI. */
        private fun scheduleCompletionAlert(context: Context, runId: String) {
            val requestedAt = SystemClock.uptimeMillis()
            val job = completionScope.launch(start = CoroutineStart.LAZY) {
                try {
                    // Coalesce RunFinished and its final archive/result update without delaying the card itself.
                    delay(120)
                    val enabled = withTimeoutOrNull(1_500) {
                        AppearanceSettingsRepository.settings().taskCompletionAlertsEnabled
                    } == true
                    if (!enabled || SystemClock.uptimeMillis() - requestedAt > 2_000) return@launch
                    if (!context.getSystemService(PowerManager::class.java).isInteractive ||
                        context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.state != Display.STATE_ON ||
                        context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return@launch
                    val task = cards[runId]?.takeIf { it.completed } ?: return@launch
                    // 用户正停在这个对话上：回复就在眼前，不再弹完成横幅（卡片照常留在状态栏）。
                    if (ForegroundConversation.isShowing(task.conversationId)) return@launch
                    // 停在首页：首页顶部已经弹出「已完成 · 查看」提示条（HomeDoneNotice），不重复弹横幅。
                    if (ForegroundConversation.homeVisible && task.conversationId != null) return@launch
                    val id = notificationIds[runId] ?: return@launch
                    val manager = context.getSystemService(NotificationManager::class.java)
                    if (!taskNotificationsEnabled(context) ||
                        (manager.getNotificationChannel(COMPLETION_CHANNEL)?.importance ?: 0) < NotificationManager.IMPORTANCE_HIGH) return@launch
                    // Do not resurrect a card the user dismissed while the preference was loading.
                    if (manager.activeNotifications.none { it.id == id && it.tag == null }) return@launch
                    completionAlertCards.add(runId)
                    manager.notify(id, notification(context, task, id, alert = true))
                    posted[id] = task
                } catch (failure: Exception) {
                    if (failure is CancellationException) throw failure
                    // The original completed card is already present; alert failure must not affect it.
                    completionAlertCards.remove(runId)
                    AndroidAgentLogger.warn("Completion alert unavailable: type=${failure.safeLogType()}")
                }
            }
            completionJobs[runId] = job
            job.invokeOnCompletion { onMain { if (completionJobs[runId] === job) completionJobs.remove(runId) } }
            job.start()
        }

        @JvmStatic fun publishRunCompletion(context: Context, runId: String, conversationId: String, status: String, text: String) = onMain {
            val previous = cards[runId] ?: return@onMain
            if (previous.completed || previous.runtimeAuthoritative) return@onMain // Only the session terminal commit completes runtime cards.
            completeTask(context, previous.copy(conversationId = conversationId,
                status = if (status == "已完成") AgentOverlayStatus.ResultReady else AgentOverlayStatus.RunFailed,
                streamPreview = text.notificationFirstSentence()))
        }

        private fun scheduleRefresh() {
            if (instance?.foregroundActive != true || refreshPending) return
            refreshPending = true
            mainHandler.postDelayed(refresh, 750)
        }

        private fun publishCards(context: Context, exceptId: Int = 0, completedOnly: Boolean = false) {
            ensureChannel(context)
            refreshLiveOwner()
            val manager = context.getSystemService(NotificationManager::class.java)
            cards.values.forEach { task ->
                val id = idFor(task.runId)
                if (id != exceptId && (!completedOnly || task.completed) && posted[id] != task) {
                    val card = notification(context, task, id)
                    if (mustRepostFresh(posted[id], task) || endsLive(id, card)) {
                        manager.cancel(id)
                        if (id in liveIds) liveReposts++
                    }
                    manager.notify(id, card)
                    markLive(id, card)
                    posted[id] = task
                    checkLiveUpdate(context, task, id)
                }
            }
        }

        internal fun usesSystemTaskSurface(): Boolean = Build.VERSION.SDK_INT >= 36

        /**
         * 系统会把运行中的任务显示成流体云 / 实况通知：Android 16 起、通知开着、没有关掉这个 App 的实况通知。
         * 不满足时后台任务在屏幕上什么都看不到，由状态栏下的小胶囊兜底（2026121102）。
         */
        internal fun liveUpdatesAvailable(context: Context): Boolean {
            if (!usesSystemTaskSurface() || !taskNotificationsEnabled(context)) return false
            // 鸿蒙容器自报安卓 16，可是鸿蒙不显示安卓的实况：当成没有，进度交给悬浮胶囊。
            if (HarmonyContainer.active(context)) return false
            promotionAllowedForTest?.let { return it }
            val manager = context.getSystemService(NotificationManager::class.java)
            // 读不到时按「有」处理，和以前一样不出胶囊，免得流体云和胶囊同时出现。
            return runCatching { manager.canPostPromotedNotifications() }.getOrDefault(true)
        }

        /**
         * 发出去的实况被系统拒收：申请了、系统也说允许，可是一秒后回看没被提升（[checkLiveUpdate]）。
         * 「自动」档从这以后改用悬浮胶囊，直到 App 重启（31.1）。
         */
        @Volatile internal var promotionDeclined = false

        /** 胶囊画得出来：无障碍开着（用无障碍浮层，不要悬浮窗权限），或者给了悬浮窗权限。 */
        internal fun capsuleDrawable(context: Context): Boolean =
            AgentAccessibilityService.current() != null ||
                Settings.canDrawOverlays(context)

        /**
         * 这会儿任务进度由悬浮胶囊显示（31.1）：按「运行进度显示在」的档位要胶囊，而且胶囊画得出来。
         * 是的话任务通知不申请实况，免得胶囊和系统岛同时出现；画不出来时照旧交给系统。
         */
        internal fun capsuleOwnsTaskSurface(context: Context): Boolean =
            Prefs.taskProgressSurface()
                .wantsCapsule(liveUpdatesAvailable(context) && !promotionDeclined, Build.MANUFACTURER) &&
                capsuleDrawable(context)

        /** 「运行进度显示在」换了档：所有卡片按新档位重发，申请实况的那张撤掉或补上。 */
        internal fun onProgressSurfaceChanged(context: Context) = onMain {
            posted.clear()
            val service = instance
            if (service?.foregroundActive == true) service.refreshNotification() else publishCards(context)
        }

        /** 本机测试（Robolectric）不模拟实况通知权限，固定读成「没有」；测试里用它指定。 */
        @VisibleForTesting
        @Volatile internal var promotionAllowedForTest: Boolean? = null
        internal fun taskNotificationsEnabled(context: Context): Boolean {
            val manager = context.getSystemService(NotificationManager::class.java)
            return manager.areNotificationsEnabled() &&
                manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        }

        private fun conversationIntent(context: Context, conversationId: String?, compose: Boolean = false): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            conversationId?.takeIf(String::isNotBlank)?.let {
                intent.action = MainActivity.ACTION_OPEN_CONVERSATION_ID
                intent.data = Uri.Builder().scheme("eta-task").authority(if (compose) "continue" else "conversation").appendPath(it).build()
                intent.putExtra(MainActivity.EXTRA_CONVERSATION_ID, it)
                intent.putExtra(MainActivity.EXTRA_COMPOSE_REPLY, compose)
            }
            return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        private fun destination(context: Context, task: TaskNotificationState?, id: Int): PendingIntent {
            if (task?.completed == true) {
                if (!task.targetPackage.isNullOrBlank()) return PendingIntent.getActivity(context, id,
                    Intent(context, CompletedAppActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                        .setData(Uri.Builder().scheme("eta-task").authority("open").appendPath(task.runId).build())
                        .putExtra(CompletedAppActivity.EXTRA_RUN_ID, task.runId)
                        .putExtra(CompletedAppActivity.EXTRA_PACKAGE, task.targetPackage),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            }
            return conversationIntent(context, task?.conversationId)
        }

        internal fun task(runId: String): TaskNotificationState? = cards[runId]

        private fun notification(context: Context, task: TaskNotificationState?, id: Int, alert: Boolean = false): Notification {
            val status = task?.status
            val completed = task?.completed == true
            val progressing = !completed && task?.paused != true && status != AgentOverlayStatus.Queued
            val label = if (completed && status == AgentOverlayStatus.ResultReady) context.getString(R.string.background_task_completed)
                else status?.localizedText(context.resources)
                    ?: context.resources.getQuantityString(R.plurals.execution_summary, leases.count(), leases.count())
            val hasCompletionAlert = completed && task.runId in completionAlertCards
            val completionLabel = if (!hasCompletionAlert) null else when (status) {
                AgentOverlayStatus.ResultReady -> context.getString(R.string.task_completion_notice_success)
                AgentOverlayStatus.Stopped -> context.getString(R.string.task_completion_notice_stopped)
                else -> context.getString(R.string.task_completion_notice_failed)
            }
            val snapshot = task?.let { card -> taskSnapshots.value.firstOrNull { it.runId == card.runId } }
            val elapsed = snapshot?.completedAtElapsedMs?.let { end ->
                snapshot.firstPublishedAtElapsedMs?.let { start -> (end - start).coerceAtLeast(0L) }
            }
            val appName = task?.targetPackage?.let { pkg -> runCatching {
                context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString()
            }.getOrNull() }
            val copy = task?.let { taskNotificationCopy(context.resources, it, appName, it.step, elapsed) }
            // 17.2：这一轮因为「付款、发送、删除先问你」停下时，通知直接写要确认什么，并给「允许 / 不要」。
            val pendingConfirm = if (completed && !task.conversationId.isNullOrBlank())
                CriticalActionLedger.pendingFor(task.runId) else null
            val commandsOnly = backgroundCommandsOnly(task)
            val commandLabels = backgroundCommandLabels
            // 锁屏简版：不含任务标题、任务原文、要确认的内容和后台命令。
            val publicTitle = context.getString(if (completed) R.string.task_public_done else R.string.task_public_running)
            val publicText = context.getString(R.string.hig_unlock_to_view)
            val redacted = lockScreenRedacted && !io.github.mangi.eta.ui.notifications.allowTaskLockDetails(context)
            val fullTitle = copy?.title?.takeIf(String::isNotBlank) ?: if (commandsOnly) {
                context.resources.getQuantityString(R.plurals.execution_bg_cmd_running, commandLabels.size, commandLabels.size)
            } else context.getString(R.string.execution_title)
            val fullText = pendingConfirm?.let { confirmNoticeText(context, it) } ?: copy?.body ?: if (commandsOnly) {
                if (redacted) context.getString(R.string.execution_bg_cmd_open_hint)
                else backgroundCommandSummary(commandLabels).ifBlank { context.getString(R.string.execution_bg_cmd_open_hint) }
            } else label
            val contentIntent = when {
                commandsOnly -> terminalIntent(context)
                completed && !task.conversationId.isNullOrBlank() -> conversationIntent(context, task.conversationId)
                task?.targetPackage.isNullOrBlank() -> destination(context, task, id)
                else -> TaskPreviewActivity.pendingIntent(context, task, id)
            }
            val night = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val colors = if (night) io.github.mangi.eta.ui.theme.darkEtaColors() else io.github.mangi.eta.ui.theme.lightEtaColors()
            val builder = Notification.Builder(context, if (hasCompletionAlert) COMPLETION_CHANNEL else CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(colors.accent.toArgb())
                .setShowWhen(completed)
                // 正文始终非空：只有标题的卡片在部分系统的实况通知模板里图标会压住按钮（上游 f1227440）。
                .setContentTitle(if (redacted) publicTitle else fullTitle)
                .setContentText(if (redacted) publicText else fullText)
                .setContentIntent(contentIntent)
                // Keep the continue action available, including after an unsuccessful App handoff.
                .setOngoing(!completed).setAutoCancel(completed && task.targetPackage.isNullOrBlank()).setOnlyAlertOnce(!alert)
                // 锁定时正文本身已经是锁屏简版，直接公开显示：小米外屏锁屏会拿公开版的文字配上正文的按钮，
                // 按钮文字被当成隐私抹掉，只剩三个空白小方块（2026121708）。
                .setVisibility(if (redacted) Notification.VISIBILITY_PUBLIC else Notification.VISIBILITY_PRIVATE)
            if (!redacted && !task?.targetPackage.isNullOrBlank()) builder.setLargeIcon(taskPhoneIcon(context))
            // 用户允许显示后仍遵循系统的隐藏敏感通知设置。公开版一律不带步骤、按钮或结果。
            val publicBuilder = Notification.Builder(context, if (hasCompletionAlert) COMPLETION_CHANNEL else CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(colors.accent.toArgb())
                .setShowWhen(completed)
                .setContentTitle(publicTitle)
                .setContentText(publicText)
                .setContentIntent(contentIntent)
                .setOngoing(!completed)
            val actions = mutableListOf<Notification.Action>()
            if (!redacted) completionLabel?.let(builder::setSubText)
            if (completed) {
                val dismissed = Intent(context, TaskNotificationDismissReceiver::class.java).setAction(ACTION_DISMISS_COMPLETED)
                    .setData(Uri.Builder().scheme("eta-task").authority("dismiss").appendPath(task.runId).build())
                    .putExtra(EXTRA_RUN_ID, task.runId).putExtra(EXTRA_NOTIFICATION_ID, id)
                builder.setDeleteIntent(PendingIntent.getBroadcast(context, 0, dismissed,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            }
            if (task != null && !completed) {
                // 预览里已有「打开会话」。运行时优先保留暂停/继续与停止，避免挤掉停止按钮。
                actions.add(runAction(context, task.runId, id,
                    if (task.paused) ACTION_RESUME_RUN else ACTION_PAUSE_RUN,
                    if (task.paused) R.string.overlay_resume else R.string.overlay_pause,
                    if (task.paused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause))
                actions.add(runAction(context, task.runId, id, ACTION_STOP_RUN, R.string.overlay_stop_task, R.drawable.ic_assistant_stop))
            } else if (completed) {
                if (pendingConfirm != null) {
                    // 关键确认独占两个操作位。点正文仍可进会话；允许仍须先解锁。
                    actions.add(fixedReplyAction(context, task, id, R.string.confirm_allow,
                        context.getString(R.string.confirm_reply_allow), requireUnlock = true))
                    actions.add(fixedReplyAction(context, task, id, R.string.confirm_deny,
                        context.getString(R.string.confirm_reply_deny), requireUnlock = false))
                }
                if (!task.targetPackage.isNullOrBlank() && pendingConfirm == null) {
                    actions.add(Notification.Action.Builder(Icon.createWithResource(context, android.R.drawable.ic_menu_view),
                        context.getString(R.string.background_open_app), UnlockActionActivity.protect(context,
                            "app-${task.runId}", destination(context, task, id))).build())
                }
                if (Build.VERSION.SDK_INT < 31 && !task.conversationId.isNullOrBlank() && pendingConfirm == null) {
                    actions.add(Notification.Action.Builder(Icon.createWithResource(context, android.R.drawable.ic_menu_edit),
                        context.getString(R.string.device_open_reply), UnlockActionActivity.protect(context,
                            "compose-${task.runId}", conversationIntent(context, task.conversationId, compose = true))).build())
                } else if (Build.VERSION.SDK_INT >= 31 && !task.conversationId.isNullOrBlank() && pendingConfirm == null) {
                    val replyIntent = Intent(context, AgentExecutionService::class.java).setAction(ACTION_REPLY)
                        .setData(Uri.Builder().scheme("eta-task").authority("reply").appendPath(task.runId).build())
                        .putExtra(EXTRA_RUN_ID, task.runId).putExtra(EXTRA_CONVERSATION_ID, task.conversationId)
                        .putExtra(EXTRA_NOTIFICATION_ID, id)
                    val reply = PendingIntent.getForegroundService(context, 0, replyIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                    actions.add(Notification.Action.Builder(Icon.createWithResource(context, android.R.drawable.ic_menu_edit),
                        context.getString(R.string.background_continue_instruction), reply)
                        .addRemoteInput(RemoteInput.Builder(REPLY_TEXT).setLabel(context.getString(R.string.background_continue_instruction)).build())
                        .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY).setAllowGeneratedReplies(false)
                        .setAuthenticationRequired(true).build())
                }
            } else if (task == null) {
                val stop = PendingIntent.getService(context, 1, Intent(context, AgentExecutionService::class.java).setAction(ACTION_STOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                if (commandsOnly) {
                    actions.add(Notification.Action.Builder(null, context.getString(R.string.task_notice_view), terminalIntent(context)).build())
                }
                actions.add(Notification.Action.Builder(null, context.getString(R.string.execution_stop), stop).build())
            }
            if (!redacted) actions.forEach { builder.addAction(it) }
            val plan = task?.plan?.takeIf { it.total > 0 }
            if (!redacted && task != null && !usesSystemTaskSurface() && !completed) {
                val total = plan?.total ?: 100
                builder.setProgress(total, plan?.current?.coerceIn(0, total) ?: 0, progressing && plan == null)
            }
            if (!redacted && task != null && usesSystemTaskSurface()) {
                val total = plan?.total ?: 100
                val current = if (completed) total else plan?.current?.coerceIn(0, total) ?: 0
                val short = planShortText(task, completed) ?: shortText(context, task.status, completed)
                fun progress() = Notification.ProgressStyle().setProgressIndeterminate(progressing && plan == null)
                    .setProgressSegments(listOf(Notification.ProgressStyle.Segment(total))).setProgress(current)
                builder.setStyle(progress()).setShortCriticalText(short)
                // 31.1：悬浮胶囊在显示进度时不申请实况，两处不会同时出现。
                if (progressing && task.runId == liveOwner && !HarmonyContainer.active(context) && !capsuleOwnsTaskSurface(context)) {
                    builder.extras.putBoolean("android.requestPromotedOngoing", true)
                }
            }
            builder.setPublicVersion(publicBuilder.build())
            return builder.build()
        }

        private fun confirmNoticeText(context: Context, pending: CriticalActionLedger.Pending): String =
            context.getString(when (pending.kind) {
                CriticalActionKind.PAY -> R.string.confirm_notice_pay
                CriticalActionKind.SEND -> R.string.confirm_notice_send
                CriticalActionKind.DELETE -> R.string.confirm_notice_delete
            }, pending.label)

        /** 「允许 / 不要」：用通知回复的同一条路发一句固定的话给这个对话（新的一轮）。 */
        private fun fixedReplyAction(context: Context, task: TaskNotificationState, id: Int, label: Int, reply: String,
            requireUnlock: Boolean): Notification.Action {
            val intent = Intent(context, AgentExecutionService::class.java).setAction(ACTION_REPLY)
                .setData(Uri.Builder().scheme("eta-task").authority("confirm").appendPath(task.runId)
                    .appendPath(if (requireUnlock) "allow" else "deny").build())
                .putExtra(EXTRA_RUN_ID, task.runId).putExtra(EXTRA_CONVERSATION_ID, task.conversationId)
                .putExtra(EXTRA_NOTIFICATION_ID, id).putExtra(EXTRA_FIXED_REPLY, reply)
            val pending = PendingIntent.getForegroundService(context, if (requireUnlock) 1 else 2, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            return Notification.Action.Builder(Icon.createWithResource(context, R.drawable.ic_notification),
                context.getString(label), UnlockActionActivity.protect(context, intent.dataString!!, pending))
                .apply { if (Build.VERSION.SDK_INT >= 31) setAuthenticationRequired(requireUnlock) }.build()
        }

        private fun runAction(context: Context, runId: String, id: Int, action: String, label: Int, icon: Int): Notification.Action {
            val intent = Intent(context, AgentExecutionService::class.java).setAction(action)
                .setData(Uri.Builder().scheme("eta-task").authority("control").appendPath(runId).appendPath(action).build())
                .putExtra(EXTRA_RUN_ID, runId).putExtra(EXTRA_NOTIFICATION_ID, id)
            val pending = PendingIntent.getService(context, 2, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            return Notification.Action.Builder(Icon.createWithResource(context, icon), context.getString(label),
                UnlockActionActivity.protect(context, intent.dataString!!, pending)).build()
        }

        /**
         * 有计划的任务在干活时，状态栏胶囊（流体云收起时）显示「3/7」：苹果实时活动收起时只放最要紧的一条，
         * 进度比「执行中」有用。排队、暂停、你在操作、需要你、收尾和结束仍显示文字。
         */
        internal fun planShortText(task: TaskNotificationState, completed: Boolean): String? {
            val plan = task.plan ?: return null
            if (completed || task.paused || plan.total < 2 || plan.current !in 1..plan.total) return null
            return when (task.status) {
                AgentOverlayStatus.Preparing, AgentOverlayStatus.SupplementReceived, AgentOverlayStatus.Continuing,
                is AgentOverlayStatus.BackgroundScreen, is AgentOverlayStatus.RunningTool, is AgentOverlayStatus.HostedToolRunning,
                AgentOverlayStatus.Reasoning, AgentOverlayStatus.WaitingForModel -> "${plan.current}/${plan.total}"
                else -> null
            }
        }

        private fun shortText(context: Context, status: AgentOverlayStatus, completed: Boolean): String = context.getString(
            if (completed) when (status) {
                AgentOverlayStatus.ResultReady -> R.string.task_short_done
                AgentOverlayStatus.Stopped -> R.string.task_short_stopped
                else -> R.string.task_short_failed
            } else when (status) {
                AgentOverlayStatus.Queued, AgentOverlayStatus.WaitingForGui -> R.string.task_short_queued
                AgentOverlayStatus.Preparing, AgentOverlayStatus.SupplementReceived, AgentOverlayStatus.Continuing,
                is AgentOverlayStatus.BackgroundScreen, is AgentOverlayStatus.RunningTool,
                is AgentOverlayStatus.HostedToolRunning -> R.string.task_short_running
                AgentOverlayStatus.Reasoning, AgentOverlayStatus.WaitingForModel -> R.string.task_short_thinking
                AgentOverlayStatus.GeneratingAnswer -> R.string.task_short_answering
                AgentOverlayStatus.Paused -> R.string.task_short_paused
                AgentOverlayStatus.PreviewPaused, AgentOverlayStatus.AppTakeoverPaused -> R.string.task_short_in_control
                AgentOverlayStatus.ContinuationUnavailable -> R.string.task_short_needs_you
                AgentOverlayStatus.ResultReady, AgentOverlayStatus.Stopping, AgentOverlayStatus.Finishing -> R.string.task_short_finishing
                AgentOverlayStatus.Stopped -> R.string.task_short_stopped
                AgentOverlayStatus.RunFailed -> R.string.task_short_failed
            })

        fun acquire(context: Context, id: String, allowBoundFallback: Boolean = false, onStop: () -> Unit): Boolean {
            if (instance?.startRejected == true) return false
            val newBatch = leases.count() == 0
            if (!leases.acquire(id, allowBoundFallback, onStop)) return true
            if (newBatch) onMain {
                // A stopped/finished background page still needs its in-chat preview entry.
                // Completed cards remain bounded by completeTask and can be explicitly dismissed.
                cards.values.filter { it.completed && it.targetPackage.isNullOrBlank() }
                    .map { it.runId }.forEach { removeCard(context, it) }
            }
            return try {
                context.applicationContext.startForegroundService(Intent(context, AgentExecutionService::class.java))
                true
            } catch (failure: RuntimeException) {
                leases.release(id)
                AndroidAgentLogger.warn("Execution service start rejected: type=${failure.safeLogType()}")
                false
            }
        }

        fun release(id: String) {
            leases.release(id)
            mainHandler.post { instance?.refreshNotification() }
        }

        @JvmStatic fun pokeStreaming() { mainHandler.post { scheduleRefresh() } }
    }
}
