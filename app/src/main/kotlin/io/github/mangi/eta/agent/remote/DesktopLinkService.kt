package io.github.mangi.eta.agent.remote

import android.app.NotificationChannelGroup
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.RoundedCorner
import androidx.compose.runtime.Composable
import androidx.core.content.ContextCompat
import io.github.mangi.eta.agent.overlay.AgentOverlayEndPulse
import io.github.mangi.eta.agent.overlay.AmbientGlowRegistry
import io.github.mangi.eta.agent.runtime.AgentExecutionService
import io.github.mangi.eta.core.compat.AppLanguage
import io.github.mangi.eta.data.model.AppearanceGlowIntensity
import io.github.mangi.eta.data.model.AppearanceGlowShape
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import io.github.mangi.eta.core.compat.UnlockActionActivity
import io.github.mangi.eta.ui.notifications.privateNotification
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import io.github.mangi.eta.agent.overlay.AgentOverlayGlow
import io.github.mangi.eta.agent.overlay.DesktopCapsuleTask
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.agent.overlay.CapsulePlacement
import io.github.mangi.eta.agent.overlay.DesktopCapsuleWindow
import io.github.mangi.eta.agent.overlay.CapsuleSeat
import io.github.mangi.eta.agent.overlay.HiddenCapsules
import io.github.mangi.eta.agent.overlay.OverlayOrientation
import io.github.mangi.eta.agent.overlay.canShowTaskOverlay
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.agent.overlay.PhoneSystemQuestion
import io.github.mangi.eta.agent.overlay.AgentOverlayState
import io.github.mangi.eta.agent.overlay.ScreenCornerRadii
import io.github.mangi.eta.ui.MainActivity
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.darkEtaColors
import io.github.mangi.eta.ui.theme.lightEtaColors
import io.github.mangi.eta.ui.theme.toMiuixColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

/**
 * 电脑同步的常驻连接：开关打开且已配对时运行，进程在后台也保持与电脑的连接，
 * 让提醒、审批和「打开即见」不用等重连。
 *
 * 和 PANG 本机任务完全分开：独立的通知类别，默认静默、低优先级，不显示流光和流体云
 * （电脑上的任务可能一直在跑），这些都在「设置 → 电脑」里单独打开。
 */
internal class DesktopLinkService : Service(), LifecycleOwner, SavedStateRegistryOwner {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var glowView: ComposeView? = null
    private var endPulseView: ComposeView? = null
    private var glowWindowParams: WindowManager.LayoutParams? = null
    private var endPulseParams: WindowManager.LayoutParams? = null
    private val hiddenCapsules = HiddenCapsules()
    private var displayOff = false
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    displayOff = true
                    updateCapsule(emptyList())
                    removeEndPulse()
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> displayOff = false
                else -> return
            }
            placementRevision.value++
        }
    }
    private val orientation by lazy { OverlayOrientation(this) { placementRevision.value++ } }
    private var overlaySuppressed = false
    private var tasksRunning = false

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (capsule != null || glowView != null || endPulseView != null || overlaySuppressed) placementRevision.value++
    }

    private val rotationWatcher by lazy {
        io.github.mangi.eta.agent.overlay.DisplayRotationWatcher(this) {
            val context = AgentAccessibilityService.current() ?: this
            val wm = context.getSystemService(WindowManager::class.java) ?: return@DisplayRotationWatcher
            if (tasksRunning && orientation.check(capsule?.covered == true)) {
                removeEndPulse()
                updateCapsule(emptyList())
                placementRevision.value++
                return@DisplayRotationWatcher
            }

            io.github.mangi.eta.agent.overlay.DisplayRotationWatcher.refit(wm, glowView, glowWindowParams)
            io.github.mangi.eta.agent.overlay.DisplayRotationWatcher.refit(wm, endPulseView, endPulseParams)
            capsule?.refit()
        }
    }
    // 电脑任务要不要亮流光（开关打开且电脑上有任务在跑）；真正显示还要看手机流光。
    private val glowWanted = MutableStateFlow(false)
    /** 电脑任务自己的流光样式；空表示跟手机任务一样（外观 › 运行提示，2026122105）。 */
    private val glowShapeWanted = MutableStateFlow<String?>(null)

    // ---- 电脑任务胶囊（外观 › 运行提示 › 电脑任务选「悬浮胶囊」，2026122105）----
    private var capsule: DesktopCapsuleWindow? = null
    private val phoneQuestion = PhoneSystemQuestion()
    private val placementRevision = MutableStateFlow(0)
    private val placementListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (CapsulePlacement.affectedBy(key, this)) {
            // 先收卡片再按新设置挂窗。任务和连接保持原样。
            updateCapsule(emptyList())
            placementRevision.value++
        }
    }

    private var reminders: DesktopReminders? = null
    private var started = false

    override fun onCreate() {
        super.onCreate()
        savedStateController.performAttach()
        savedStateController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
        DesktopLinkSettings.init(this)
        Prefs.localAgentPreferences()?.registerOnSharedPreferenceChangeListener(placementListener)
        ContextCompat.registerReceiver(this, screenReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        CapsuleSeat.attach(this) { updateCapsule(emptyList()) }
        ensureChannels(this)
        startInForeground(buildOngoing(LinkSummary()))
        DesktopBridge.acquire(this)
        DesktopBridge.setBackground(!MainActivity.isInForeground)
        lifecycleRegistry.currentState = Lifecycle.State.STARTED
        reminders = DesktopReminders(this, scope).also { it.start() }
        scope.launch {
            combine(DesktopBridge.client.state, DesktopBridge.sessions, DesktopLinkSettings.state,
                AgentExecutionService.phoneLiveOwner,
                combine(phoneTaskOpenWithGrace(), MainActivity.foreground, placementRevision, ::Triple)
            ) { state, sessions, prefs, phoneLive, (phoneOpen, inApp, revision) ->
                // 手机上有任务占着灵动岛时，电脑任务不再另发一条实况（小米超级岛会两条都摆出来）；
                // 电脑任务照样在常驻通知里显示「电脑上 N 个任务运行中」。
                // 2026121708：手机任务暂停、排队时也让开，系统里还挂着别的实况通知时也让开——
                // 澎湃 OS 上「思考中」的岛和「N 个运行中」胶囊叠在一起，锁屏通知也跟着不显示。
                // 电脑胶囊同样让给手机任务（手机任务自己有胶囊或实况）。
                val yield = phoneLive != null || phoneOpen || otherLiveShowing()
                // 你正看着 PANG 时悬浮胶囊也收起：App 里已经列着同一条任务，再叠一个会挡住标题（2026122206）。
                val current = summarize(state, sessions, prefs)
                // 重连时 runningIds 只是暂时为空，不能把断线误当成任务已结束。
                if (inApp || current.phase == Phase.Connected) hiddenCapsules.update(current.runningIds, inApp)
                current.let { if (yield) it.copy(fluidCloud = false, capsule = false) else it }
                    .let { if (inApp) it.copy(capsule = false) else it } to revision
            }.distinctUntilChanged().collect { (summary, _) ->
                // 常驻通知本身从不提升为流体云；流体云是单独一条只在运行时存在的通知，
                // 运行结束直接取消它。同一条通知从「提升」改回普通时，ColorOS 不一定收起胶囊，
                // 会出现任务完成提醒弹出、旧流体云还挂着的情况。
                notificationManager().notify(ONGOING_ID, buildOngoing(summary.copy(fluidCloud = false)))
                if (summary.fluidCloud) notificationManager().notify(LIVE_ID, buildLive(summary))
                else notificationManager().cancel(LIVE_ID)
                tasksRunning = summary.runningIds.isNotEmpty()
                if (tasksRunning) rotationWatcher.start() else orientation.clear()
                val visible = summary.runningIds.zip(summary.running) { id, title -> DesktopCapsuleTask(id, title) }
                    .filterNot { it.id in hiddenCapsules }
                overlaySuppressed = displayOff || !canShowTaskOverlay() ||
                    // 没有任务时不查方向，查了会一直每秒看一次。
                    (tasksRunning && (orientation.check(capsule?.covered == true) || visible.isEmpty()))
                if (overlaySuppressed) removeEndPulse()
                glowWanted.value = summary.glow && !overlaySuppressed
                glowShapeWanted.value = summary.glowShape
                updateCapsule(if (summary.capsule && !overlaySuppressed) visible else emptyList())
            }
        }
        scope.launch {
            // 2026122105 起电脑任务的流光单独选（外观 › 运行提示 › 电脑任务）：开关和样式都不再跟手机任务的流光开关走，
            // 样式没单独选过时跟手机一样；手机任务的流光亮着时让开。
            var visible = false
            combine(glowWanted, glowShapeWanted, AppearanceSettingsRepository.settingsFlow(),
                AmbientGlowRegistry.phoneGlowShowing) { wanted, ownShape, look, phone ->
                val shape = AppearanceGlowShape.entries.firstOrNull { it.persistedValue == ownShape }
                    ?: look.runtimeGlowShape
                Triple(wanted, shape, phone)
            }.collect { (wanted, shape, phone) ->

                val show = wanted && !phone
                if (shape != glowShape) {
                    // 换了流光样式：亮着的话换一个窗口重画。
                    glowShape = shape
                    if (visible) { updateGlow(false); updateGlow(true) }
                }
                if (show != visible) {
                    // 任务跑完（不是被手机流光顶掉、也不是关了开关）时亮一下「结束」提示。
                    if (!overlaySuppressed && !show && !wanted && !phone && glowView != null) showEndPulse()
                    updateGlow(show)
                    visible = show
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISABLE) {
            DesktopLinkSettings.update { it.copy(enabled = false) }
            DesktopLinkController.sync(this)
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        Prefs.localAgentPreferences()?.unregisterOnSharedPreferenceChangeListener(placementListener)
        CapsuleSeat.detach(this)
        unregisterReceiver(screenReceiver)
        rotationWatcher.stop()
        orientation.clear()
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        reminders?.stop()
        updateGlow(false)
        updateCapsule(emptyList())
        removeEndPulse()
        notificationManager().cancel(LIVE_ID)
        scope.cancel()
        if (started) DesktopBridge.release()
        started = false
        super.onDestroy()
    }

    private fun startInForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= 34) startForeground(ONGOING_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(ONGOING_ID, notification)
        started = true
    }

    private fun notificationManager() = getSystemService(NotificationManager::class.java)

    // ---- 常驻通知 ----------------------------------------------------------

    /** 常驻通知需要的全部信息；只有它变化时才重发通知。 */
    private data class LinkSummary(
        val phase: Phase = Phase.Connecting,
        val running: List<String> = emptyList(),
        /** 和 [running] 一一对应的会话 id，胶囊里点哪个开哪个。 */
        val runningIds: List<String> = emptyList(),
        val lowPriority: Boolean = true,
        val fluidCloud: Boolean = false,
        val capsule: Boolean = false,
        val glow: Boolean = false,
        val glowShape: String? = null,
        val detail: String? = null,
    )

    private enum class Phase { Connecting, Connected, Offline }

    private fun summarize(state: DesktopBridgeClient.State, sessions: DesktopSessionsState, prefs: DesktopLinkPrefs): LinkSummary {
        val busy = sessions.rows.filter { it.busy && !it.subagent && !it.archived }
        val running = busy.map { it.title?.takeIf(String::isNotBlank) ?: getString(R.string.desktop_untitled) }
        val phase = when (state) {
            is DesktopBridgeClient.State.Connected -> Phase.Connected
            is DesktopBridgeClient.State.Unauthorized -> Phase.Offline
            else -> Phase.Connecting
        }
        val detail = DesktopConnectionIssue.from(state)?.let { getString(it.label) }
        val active = phase == Phase.Connected && running.isNotEmpty()
        // 卓易通不显示安卓实况。仅运行期改用悬浮胶囊，不改偏好，「只在通知栏」仍照用户的选择。
        val fallback = prefs.fluidCloud && HarmonyContainer.active(this)
        return LinkSummary(
            phase = phase,
            running = if (phase == Phase.Connected) running else emptyList(),
            runningIds = if (phase == Phase.Connected) busy.map { it.id } else emptyList(),
            lowPriority = prefs.ongoingLowPriority,
            fluidCloud = prefs.fluidCloud && !fallback && active,
            capsule = (prefs.capsule || fallback) && active,
            glow = prefs.glow && active,
            glowShape = prefs.glowShape,
            detail = detail,
        )
    }

    /**
     * 手机上有没结束的任务；结束后再多算 [PHONE_GRACE_MS]。澎湃 OS 收起手机任务的岛要一点时间，
     * 电脑任务的「N 个运行中」胶囊马上挂上去会和还没收起的「思考中」叠在一起（2026121802）。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun phoneTaskOpenWithGrace(): Flow<Boolean> {
        var seenOpen = false
        return combine(AgentExecutionService.phoneTaskOpen,
            CapsuleSeat.occupied) { task, window -> task || window }.distinctUntilChanged().transformLatest { open ->
            if (open) { seenOpen = true; emit(true) }
            else {
                if (seenOpen) { emit(true); kotlinx.coroutines.delay(PHONE_GRACE_MS) }
                emit(false)
            }
        }
    }

    /** 系统里还有本 App 别的实况通知（手机任务卡）在显示：以系统实际状态为准，防止内存里的记录和系统对不上。 */
    private fun otherLiveShowing(): Boolean {
        if (Build.VERSION.SDK_INT < 36) return false
        return runCatching {
            notificationManager().activeNotifications.any { active ->
                active.id != LIVE_ID && active.id != ONGOING_ID &&
                    (active.notification.flags and Notification.FLAG_PROMOTED_ONGOING != 0 ||
                        active.notification.extras.getBoolean("android.requestPromotedOngoing", false))
            }
        }.getOrDefault(false)
    }

    /** 电脑上有任务在跑时的流体云 / 实时活动通知（Android 16 起系统提升为胶囊）。 */
    private fun buildLive(summary: LinkSummary): Notification {
        val builder = privateNotification(this, CHANNEL_ONGOING, R.string.desktop_link_subtext)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.desktop_link_running, summary.running.size))
            .setContentText(summary.running.take(3).joinToString(" · "))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setContentIntent(DesktopLinkNav.openIntent(this, null, REQUEST_OPEN_LIST))
        if (Build.VERSION.SDK_INT >= 36) {
            builder.setStyle(Notification.ProgressStyle().setProgressIndeterminate(true))
                .setShortCriticalText(getString(R.string.desktop_link_short, summary.running.size))
            builder.extras.putBoolean("android.requestPromotedOngoing", true)
        }
        builder.setPublicVersion(publicFace(this, getString(R.string.desktop_link_running, summary.running.size),
            CHANNEL_ONGOING, summary.running.size, null).build())
        return builder.build()
    }

    private fun buildOngoing(summary: LinkSummary): Notification {
        val title = when (summary.phase) {
            Phase.Connected -> if (summary.running.isEmpty()) getString(R.string.desktop_link_connected)
            else getString(R.string.desktop_link_running, summary.running.size)
            Phase.Connecting -> getString(R.string.desktop_link_connecting)
            Phase.Offline -> getString(R.string.desktop_link_offline)
        }
        val text = when {
            summary.running.isNotEmpty() -> summary.running.take(3).joinToString(" · ")
            summary.detail != null -> summary.detail
            else -> getString(R.string.desktop_link_idle_text)
        }
        val channel = if (summary.lowPriority && !summary.fluidCloud) CHANNEL_ONGOING_LOW else CHANNEL_ONGOING
        // 断开要先解锁：锁屏上别人按不了。
        val disconnect = PendingIntent.getService(this, REQUEST_DISABLE,
            Intent(this, DesktopLinkService::class.java).setAction(ACTION_DISABLE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val disable = Notification.Action.Builder(null, getString(R.string.desktop_link_disable),
            UnlockActionActivity.protect(this, "desktop-disable", disconnect))
            .apply { if (Build.VERSION.SDK_INT >= 31) setAuthenticationRequired(true) }.build()
        val builder = privateNotification(this, channel, R.string.desktop_link_subtext)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_SERVICE)
            .apply { if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE) }
            .setContentIntent(DesktopLinkNav.openIntent(this, null, REQUEST_OPEN_LIST))
            .addAction(disable)
        if (summary.fluidCloud && Build.VERSION.SDK_INT >= 36) {
            // 流体云 / 实时活动：系统把带进度样式、请求提升的常驻通知显示成胶囊。
            builder.setStyle(Notification.ProgressStyle().setProgressIndeterminate(true))
                .setShortCriticalText(getString(R.string.desktop_link_short, summary.running.size))
            builder.extras.putBoolean("android.requestPromotedOngoing", true)
        }
        // 锁屏版标题只有连接状态和任务个数（正文版的标题本来就不含会话内容）。
        builder.setPublicVersion(publicFace(this, title, channel, if (summary.fluidCloud) summary.running.size else 0, disable).build())
        return builder.build()
    }

    // ---- 流光 --------------------------------------------------------------

    /** 流光样式跟外观设置走（2026121702）。 */
    @Volatile private var glowShape = AppearanceGlowShape.EDGE

    private fun updateGlow(show: Boolean) {
        val context = AgentAccessibilityService.current() ?: this
        val wm = context.getSystemService(WindowManager::class.java) ?: return
        if (!show) {
            glowView?.let { view -> runCatching { wm.removeView(view) } }
            glowView = null
            return
        }
        if (glowView != null) return
        val accessibility = AgentAccessibilityService.current() != null
        if (!accessibility && !Settings.canDrawOverlays(this)) return
        val view = overlayView(context) {
            AgentOverlayGlow(state = AgentOverlayState.Initial, corners = cornerRadii(context), startSweep = true, shape = glowShape)
        }

        rotationWatcher.start()
        val params = glowParams(wm, accessibility)
        runCatching { wm.addView(view, params) }.onSuccess { glowView = view; glowWindowParams = params }
    }

    private fun glowParams(wm: WindowManager, accessibility: Boolean): WindowManager.LayoutParams {
        @Suppress("DEPRECATION")
        val realHeight = runCatching {
            val point = Point()
            wm.defaultDisplay.getRealSize(point)
            point.y
        }.getOrDefault(WindowManager.LayoutParams.MATCH_PARENT)
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            realHeight,
            if (accessibility) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY else WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            windowAnimations = 0
        }
    }

    // ---- 电脑任务胶囊 --------------------------------------------------------

    /** 有任务就显示（更新列表），没有就收掉。要无障碍浮层或悬浮窗权限，和手机任务的胶囊一样。 */
    private fun updateCapsule(tasks: List<DesktopCapsuleTask>) {
        if (tasks.isEmpty() || CapsuleSeat.occupied.value) {
            phoneQuestion.dismiss()
            capsule?.update(emptyList())
            capsule = null
            return
        }
        capsule?.takeIf { it.showing }?.let { it.update(tasks); return }
        val accessibility = AgentAccessibilityService.current()
        if (accessibility == null && !Settings.canDrawOverlays(this)) return
        val context = accessibility ?: this
        val wm = context.getSystemService(WindowManager::class.java) ?: return
        val type = if (accessibility != null) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            else WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        rotationWatcher.start()
        phoneQuestion.showOnce(context, wm, type) { overlayView(context, it) }
        val calibrate = { runCatching { startActivity(MainActivity.islandCalibrationIntent(this)) }; Unit }
        capsule = DesktopCapsuleWindow(context, wm, type, ::overlayView, onOpen = ::openFromCapsule,
            restored = orientation.takeRestored(), onHide = { ids ->
                hiddenCapsules.hide(ids)
                placementRevision.value++
            }, onCalibrate = calibrate).also { it.update(tasks) }
    }

    /** 打开某个电脑会话；[sessionId] 为空时打开电脑会话列表。 */
    private fun openFromCapsule(sessionId: String?) {
        val intent = Intent(this, MainActivity::class.java)
            .setAction(DesktopLinkNav.ACTION_OPEN_DESKTOP)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (sessionId != null) intent.putExtra(DesktopLinkNav.EXTRA_SESSION_ID, sessionId)
        runCatching { startActivity(intent) }
    }

    private fun overlayView(context: Context, content: @Composable () -> Unit) = ComposeView(context).apply {
        setViewTreeLifecycleOwner(this@DesktopLinkService)
        setViewTreeSavedStateRegistryOwner(this@DesktopLinkService)
        setContent {
            val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val palette = if (dark) darkEtaColors() else lightEtaColors()
            MiuixTheme(colors = palette.toMiuixColors(if (dark) darkColorScheme() else lightColorScheme())) {
                EtaTheme(palette) {
                    CompositionLocalProvider(LocalSquircleEnabled provides false) { content() }
                }
            }
        }
    }

    /** 电脑任务跑完：四周细光呼吸一次，单独一个触摸穿透窗口，播完自己收起。 */
    private fun showEndPulse() {
        if (endPulseView != null) return
        val context = AgentAccessibilityService.current() ?: this
        val wm = context.getSystemService(WindowManager::class.java) ?: return
        val accessibility = AgentAccessibilityService.current() != null
        if (!accessibility && !Settings.canDrawOverlays(this)) return
        val corners = cornerRadii(context)
        val intensity = AppearanceGlowIntensity.SOFT
        val view = overlayView(context) {
            AgentOverlayEndPulse(corners, intensity, glowShape) { scope.launch { removeEndPulse() } }
        }
        val params = glowParams(wm, accessibility)
        runCatching { wm.addView(view, params) }.onSuccess { endPulseView = view; endPulseParams = params }
    }

    private fun removeEndPulse() {
        val view = endPulseView ?: return
        endPulseView = null
        val wm = (AgentAccessibilityService.current() ?: this).getSystemService(WindowManager::class.java)
        runCatching { wm?.removeView(view) }
    }

    private fun cornerRadii(context: Context): ScreenCornerRadii {
        val display = context.getSystemService(DisplayManager::class.java)
            ?.getDisplay(Display.DEFAULT_DISPLAY)
        val fallback = 32f * context.resources.displayMetrics.density
        if (Build.VERSION.SDK_INT < 31) return ScreenCornerRadii(fallback, fallback, fallback, fallback)
        fun radius(position: Int): Float = display?.getRoundedCorner(position)?.radius?.takeIf { it > 0 }?.toFloat() ?: fallback
        return ScreenCornerRadii(
            topLeft = radius(RoundedCorner.POSITION_TOP_LEFT),
            topRight = radius(RoundedCorner.POSITION_TOP_RIGHT),
            bottomRight = radius(RoundedCorner.POSITION_BOTTOM_RIGHT),
            bottomLeft = radius(RoundedCorner.POSITION_BOTTOM_LEFT),
        )
    }

    companion object {
        const val CHANNEL_ONGOING_LOW = "desktop_link_low"
        const val CHANNEL_ONGOING = "desktop_link"
        const val CHANNEL_REMINDERS = "desktop_reminders"
        const val CHANNEL_REMINDERS_SILENT = "desktop_reminders_silent"
        private const val ONGOING_ID = 0x0D5B0001
        private const val LIVE_ID = 0x0D5B0002
        /** 手机任务结束后，电脑任务的实况再等这么久才挂出来（见 [phoneTaskOpenWithGrace]）。 */
        internal const val PHONE_GRACE_MS = 8_000L
        private const val ACTION_DISABLE = "io.github.mangi.eta.desktop.DISABLE"
        private const val REQUEST_OPEN_LIST = 7100
        private const val REQUEST_DISABLE = 7101

        /**
         * 锁屏版：只写连接状态和在跑几个任务，不写会话标题；按钮和正文版一样（按钮文字不含会话内容），
         * 免得小米外屏锁屏把正文版的按钮文字抹掉、只剩空白小方块（2026121708）。
         */
        internal fun publicFace(context: Context, title: String, channel: String, running: Int, action: Notification.Action?): Notification.Builder =
            Notification.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(context.getString(R.string.hig_unlock_to_view))
                .setContentIntent(DesktopLinkNav.openIntent(context, null, REQUEST_OPEN_LIST))
                .setOngoing(true)
                .apply {
                    action?.let(::addAction)
                    if (running > 0 && Build.VERSION.SDK_INT >= 36) {
                        setStyle(Notification.ProgressStyle().setProgressIndeterminate(true))
                        setShortCriticalText(context.getString(R.string.desktop_link_short, running))
                    }
                }

        /** 电脑同步的通知类别，与 PANG 本机任务的类别分开，可在系统设置里单独管理。 */
        fun ensureChannels(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val group = context.getString(R.string.desktop_link_channel_group)
            manager.createNotificationChannelGroup(NotificationChannelGroup(CHANNEL_GROUP, group))
            fun silent(channel: NotificationChannel) = channel.apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                setGroup(CHANNEL_GROUP)
            }
            manager.createNotificationChannel(silent(NotificationChannel(CHANNEL_ONGOING_LOW,
                context.getString(R.string.desktop_link_channel_ongoing_low), NotificationManager.IMPORTANCE_LOW)))
            manager.createNotificationChannel(silent(NotificationChannel(CHANNEL_ONGOING,
                context.getString(R.string.desktop_link_channel_ongoing), NotificationManager.IMPORTANCE_DEFAULT)))
            manager.createNotificationChannel(NotificationChannel(CHANNEL_REMINDERS,
                context.getString(R.string.desktop_link_channel_reminders), NotificationManager.IMPORTANCE_HIGH).apply { setGroup(CHANNEL_GROUP) })
            manager.createNotificationChannel(silent(NotificationChannel(CHANNEL_REMINDERS_SILENT,
                context.getString(R.string.desktop_link_channel_reminders_silent), NotificationManager.IMPORTANCE_DEFAULT)).apply { setShowBadge(true) })
        }

        private const val CHANNEL_GROUP = "desktop_link_group"
    }
}

/** 按手机端开关和配对状态启停常驻连接。 */
internal object DesktopLinkController {
    /** 手机端总开关：关闭时立即断开，不再保留常驻通知。 */
    fun setEnabled(context: Context, on: Boolean) {
        DesktopLinkSettings.init(context)
        DesktopLinkSettings.update { it.copy(enabled = on) }
        if (on) DesktopBridge.retry() else DesktopBridge.client.stop()
        sync(context)
    }

    fun sync(context: Context) {
        val app = context.applicationContext
        DesktopBridge.prepare(app)
        val wanted = DesktopLinkSettings.state.value.enabled && DesktopBridge.config.value?.isComplete == true
        val intent = Intent(app, DesktopLinkService::class.java)
        if (wanted) {
            // 从后台（如开机广播之外的场景）启动前台服务可能被系统拒绝；下次打开 App 会再试。
            runCatching { app.startForegroundService(intent) }
        } else {
            app.stopService(intent)
            if (!DesktopLinkSettings.state.value.enabled) DesktopBridge.client.stop()
        }
    }
}

/** 开机后恢复常驻连接（用户打开了电脑同步时）。 */
internal class DesktopLinkBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            DesktopLinkController.sync(context)
        }
    }
}

/** 从通知打开电脑会话：MainActivity 收到后交给界面跳转。 */
internal object DesktopLinkNav {
    const val ACTION_OPEN_DESKTOP = "io.github.mangi.eta.action.OPEN_DESKTOP"
    const val EXTRA_SESSION_ID = "io.github.mangi.eta.extra.DESKTOP_SESSION_ID"

    /** 待打开的目标：空字符串表示会话列表。 */
    private val _requests = MutableStateFlow<String?>(null)
    val requests: StateFlow<String?> = _requests.asStateFlow()

    fun accept(intent: Intent?) {
        if (intent?.action != ACTION_OPEN_DESKTOP) return
        _requests.value = intent.getStringExtra(EXTRA_SESSION_ID).orEmpty()
        intent.action = null
    }

    fun consume() {
        _requests.value = null
    }

    fun openIntent(context: Context, sessionId: String?, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(ACTION_OPEN_DESKTOP)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (sessionId != null) intent.putExtra(EXTRA_SESSION_ID, sessionId)
        return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
