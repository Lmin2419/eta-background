package io.github.mangi.eta.agent.runtime

import io.github.mangi.eta.agent.device.DisplayOverlay
import io.github.mangi.eta.agent.overlay.localizedText
import io.github.mangi.eta.R

import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import android.annotation.SuppressLint
import android.app.Service
import android.app.ActivityOptions
import android.app.PendingIntent
import io.github.mangi.eta.ui.MainActivity
import android.os.Build
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.view.View
import io.github.mangi.eta.core.compat.installOverlayBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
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
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.agent.media.AgentImageCodec
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.overlay.AgentHapticFeedback
import io.github.mangi.eta.agent.overlay.AgentOverlayGlow
import io.github.mangi.eta.agent.overlay.AgentOverlayEndPulse
import io.github.mangi.eta.agent.overlay.ScreenCornerRadii
import io.github.mangi.eta.agent.overlay.AgentOverlayCapsule
import io.github.mangi.eta.agent.overlay.CapsuleCardWindow
import io.github.mangi.eta.agent.overlay.CapsuleFrame
import io.github.mangi.eta.agent.overlay.CapsuleLevel
import io.github.mangi.eta.agent.overlay.CapsuleMetrics
import io.github.mangi.eta.agent.overlay.CapsulePart
import io.github.mangi.eta.agent.overlay.CapsulePlacement
import io.github.mangi.eta.agent.overlay.CapsuleSeat
import io.github.mangi.eta.agent.overlay.HiddenCapsules
import io.github.mangi.eta.agent.overlay.OverlayOrientation
import io.github.mangi.eta.agent.overlay.LocalRestoredCapsule
import io.github.mangi.eta.agent.overlay.OverlaySignalHistory
import io.github.mangi.eta.agent.overlay.LocalCapsulePart
import io.github.mangi.eta.agent.overlay.windowSize
import io.github.mangi.eta.agent.overlay.capsuleCopy
import io.github.mangi.eta.agent.overlay.resizeInOneFrame
import io.github.mangi.eta.agent.overlay.AgentOverlayClearance
import io.github.mangi.eta.agent.overlay.AgentResultCard
import io.github.mangi.eta.agent.overlay.AgentOverlayPhase
import io.github.mangi.eta.agent.overlay.AgentOverlayState
import io.github.mangi.eta.agent.overlay.AgentOverlayStatus
import io.github.mangi.eta.agent.overlay.AgentOverlayVisibilityPolicy
import io.github.mangi.eta.agent.overlay.PhoneSystemQuestion
import io.github.mangi.eta.agent.overlay.applyEvent
import io.github.mangi.eta.agent.scheduler.ScheduledTaskRunContext
import io.github.mangi.eta.agent.scheduler.ScheduledTaskRunner
import io.github.mangi.eta.config.KeepScreenOnPolicy
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.darkEtaColors
import io.github.mangi.eta.ui.theme.lightEtaColors
import io.github.mangi.eta.ui.theme.toMiuixColors

/**
 * 模块进程内的通用 Agent Runtime。
 *
 * Hook 入口只发送请求和接收结果；模型调用、工具执行、运行状态浮窗都在本服务中完成。
 */
internal class AgentRuntimeService : Service(), LifecycleOwner, SavedStateRegistryOwner {
    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(io.github.mangi.eta.core.compat.AppLanguage.wrap(base))
    }


    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    private val mainHandler = Handler(Looper.getMainLooper())
    private val resultIo = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "agent-result-io") }
    private val serviceMessenger = Messenger(IncomingHandler())

    private val runs = RuntimeRunRegistry()
    private val guiControl = GuiControlCoordinator.shared
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    @Volatile private var destroyed = false
    @Volatile private var lastGuiOwnerRunId: String? = null
    private var displayedRun: RuntimeRunRegistry.Run? = null
    private val pendingStarts = linkedMapOf<String, () -> Unit>()
    private val pendingNotificationReplies = mutableSetOf<String>()
    private var localPrefsListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    private var windowManager: WindowManager? = null
    private var glowView: ComposeView? = null
    private var runtimeGlowEnabled = true
    /** 流光亮在屏幕四周还是顶部光条（2026121702）。 */
    private var runtimeGlowShape = io.github.mangi.eta.data.model.AppearanceGlowShape.EDGE
    // 当前光效窗口是真的在画流光（而不是只为保持亮屏的 1×1 空窗口）。
    private var glowWindowVisual = false
    private var endPulseParams: WindowManager.LayoutParams? = null
    private val hiddenCapsules = HiddenCapsules()
    private val orientation by lazy { OverlayOrientation(this) { publishExecutionState() } }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!destroyed && windowManager != null) refitGlowWindows()
    }

    private val rotationWatcher by lazy {
        io.github.mangi.eta.agent.overlay.DisplayRotationWatcher(this) { refitGlowWindows() }
    }
    private var endPulseView: ComposeView? = null
    // Fail closed until the persisted preference is loaded; this controls only the legacy fallback.
    private var taskCompletionAlertsEnabled = false
    private var capsuleView: ComposeView? = null
    private var resultCardView: ComposeView? = null
    private var glowParams: WindowManager.LayoutParams? = null
    private var capsuleParams: WindowManager.LayoutParams? = null
    private var resultCardParams: WindowManager.LayoutParams? = null
    private var resultCardBack: AutoCloseable? = null

    /** 窗口投影所选任务；各运行的流式状态保留在自己的记录中。 */
    private val state = mutableStateOf(AgentOverlayState.Initial)
    private val taskItems = mutableStateOf(emptyList<io.github.mangi.eta.agent.overlay.OverlayTaskItem>())
    private val ambientState = mutableStateOf(AgentOverlayState.Initial)
    private val screenReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_USER_PRESENT && TaskPreviewRegistry.hasPausedForLock()) {
                android.widget.Toast.makeText(this@AgentRuntimeService, R.string.runtime_lock_pause_android11,
                    android.widget.Toast.LENGTH_LONG).show()
            }
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                if (Build.VERSION.SDK_INT == 30) TaskPreviewRegistry.onScreenOff()
                if (finishingCapsule != null) dismissAndStop() else removeAmbientWindows()
            }
            publishExecutionState() // Screen-on never resumes work without the user's action.
        }
    }
    private val capsuleExpanded = mutableStateOf(false)
    private val capsuleFrame = CapsuleFrame(size = ::capsuleSize, apply = ::resizeCapsule)
    private var capsuleCardHeight = 0
    /** 岛的窗口里真正接触摸的几块（窗口坐标）；其余是透明的，挡不住任何东西。药丸没有这个，整个窗口都算。 */
    private var capsuleTouchAreas = emptyList<androidx.compose.ui.unit.IntRect>()
    /** 卓易通里卡片另开一个窗口，见 [CapsuleCardWindow]。建窗口时定下来。 */
    private var capsuleSplit = false
    private val capsuleCard = CapsuleCardWindow(onOutside = ::collapseFromOutside)
    /** 胶囊摆在哪：围着摄像头的灵动岛，或状态栏下面的药丸。建窗口时定下来，屏幕变了再重新定。 */
    private var capsulePlace = CapsulePlacement(null, 0, 0)
    /** Agent 手势穿过胶囊时为 true：窗口不可触摸，胶囊淡出让路。 */
    private val capsuleYielded = mutableStateOf(false)
    private val restoreCapsule = Runnable { setCapsuleYielded(false) }
    private val clearanceHost = object : AgentOverlayClearance.Host {
        override fun capsuleTouchBounds(): Rect? {
            val onCard = capsuleCard.showing && capsuleExpanded.value
            val view = (if (onCard) capsuleCard.view else capsuleView)?.takeIf { it.isAttachedToWindow } ?: return null
            val areas = if (onCard) capsuleCard.areas else capsuleTouchAreas
            val location = IntArray(2).also(view::getLocationOnScreen)
            val slop = dpToPx(CAPSULE_CLEARANCE_SLOP_DP)
            if (capsulePlace.island != null) {
                if (areas.isEmpty()) return null
                return Rect(location[0] + areas.minOf { it.left } - slop, location[1] + areas.minOf { it.top } - slop,
                    location[0] + areas.maxOf { it.right } + slop, location[1] + areas.maxOf { it.bottom } + slop)
            }
            return Rect(
                location[0] - slop,
                location[1] - slop,
                location[0] + view.width + slop,
                location[1] + view.height + slop,
            )
        }

        override fun yieldCapsule() = setCapsuleYielded(true)

        override fun scheduleCapsuleRestore(delayMs: Long) {
            mainHandler.removeCallbacks(restoreCapsule)
            mainHandler.postDelayed(restoreCapsule, delayMs)
        }

        override fun cancelRestore() = mainHandler.removeCallbacks(restoreCapsule)
    }
    private val hideToken = Any()
    private var finishingCapsule: ComposeView? = null
    private val phoneQuestion = PhoneSystemQuestion()

    override fun onCreate() {
        super.onCreate()
        notificationOwner = this
        // e52：后台屏在息屏时醒不过来，能不能点亮主屏——按设置和这次运行是不是定时任务决定。
        com.eta.shadow.ShadowTools.mainWakePolicy = java.util.function.Predicate { sessionId ->
            val run = runs.get(io.github.mangi.eta.config.BgScreenMainWake.runIdOf(sessionId))
            val scheduled = run?.request?.handoff?.source == AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE
            Prefs.bgScreenMainWake().allows(scheduled)
        }
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        androidx.core.content.ContextCompat.registerReceiver(this, screenReceiver, android.content.IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF)
            if (Build.VERSION.SDK_INT == 30) addAction(Intent.ACTION_USER_PRESENT)
        }, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        AgentOverlayClearance.attach(clearanceHost)
        Prefs.localAgentPreferences()?.let { prefs ->
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == Prefs.Keys.AGENT_KEEP_SCREEN_ON_ENABLED || key == Prefs.Keys.AGENT_KEEP_SCREEN_ON_MODE) {
                    mainHandler.post(::updateKeepScreenOn)
                }
                val reposition = CapsulePlacement.affectedBy(key, this)
                if (reposition || key == Prefs.Keys.TASK_PROGRESS_SURFACE) mainHandler.post {
                    if (destroyed) return@post
                    // 先拿走展开的卡片和旧窗口。只重新发布已有任务，不能换运行实例或中止任务。
                    if (reposition) {
                        phoneQuestion.dismiss()
                        if (finishingCapsule == null) removeCapsuleWindow()
                    }
                    publishExecutionState()
                    if (key == Prefs.Keys.PHONE_SYSTEM || key == Prefs.Keys.TASK_PROGRESS_SURFACE) {
                        AgentExecutionService.onProgressSurfaceChanged(this)
                    }
                }
            }
            localPrefsListener = listener
            prefs.registerOnSharedPreferenceChangeListener(listener)
        }
        serviceScope.launch { guiControl.state.collect(::applyGuiControlState) }
        serviceScope.launch {
            AppearanceSettingsRepository.settingsFlow().collect { appearance ->
                taskCompletionAlertsEnabled = appearance.taskCompletionAlertsEnabled
                if (runtimeGlowEnabled != appearance.runtimeGlowEnabled || runtimeGlowShape != appearance.runtimeGlowShape) {
                    runtimeGlowEnabled = appearance.runtimeGlowEnabled
                    runtimeGlowShape = appearance.runtimeGlowShape
                    glowView?.let { view -> runCatching { windowManager?.removeView(view) } }
                    glowView = null
                    glowParams = null
                    publishExecutionState()
                }
            }
        }
    }

    override fun onBind(intent: Intent): IBinder? {
        if (intent.action != AgentRuntimeWire.ACTION_BIND) return null
        return serviceMessenger.binder
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_KEEP_ALIVE || runs.all().isEmpty()) {
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (runs.all().isNotEmpty()) {
            AndroidAgentLogger.debug {
                "Agent runtime client unbound while run is active; detached run continues"
            }
        }
        return false
    }

    override fun onDestroy() {
        com.eta.shadow.ShadowTools.mainWakePolicy = java.util.function.Predicate { false }
        rotationWatcher.stop()
        orientation.clear()
        destroyed = true
        pendingStarts.clear()
        taskStates.value = emptyList()
        if (notificationOwner === this) notificationOwner = null
        localPrefsListener?.let { listener ->
            Prefs.localAgentPreferences()?.unregisterOnSharedPreferenceChangeListener(listener)
        }
        localPrefsListener = null
        runCatching { unregisterReceiver(screenReceiver) }
        setKeepScreenOn(false)
        runs.all().forEach { run ->
            run.releaseIncoming()
            run.session.cancel(
                AppStrings.get(R.string.runtime_err_service_stopped, "Agent Runtime 服务已停止")
            )
        }
        // 暂停只由本服务发起，而操作权协调器是进程级的：遗留的暂停会让 Eta MCP 服务的屏幕操作一直等待
        guiControl.resumeForUser()
        displayedRun = null
        finishingCapsule?.animate()?.cancel()
        finishingCapsule = null
        serviceScope.cancel()
        AgentExecutionService.updateTasks(this, emptyList())
        resultIo.shutdownNow()
        mainHandler.removeCallbacksAndMessages(null)
        AgentOverlayClearance.detach(clearanceHost)
        phoneQuestion.dismiss()
        unregisterResultCardBack()
        resultCardView?.let { view -> runCatching { windowManager?.removeView(view) } }
        capsuleExpanded.value = false
        capsuleCard.remove()
        capsuleView?.let { view -> runCatching { windowManager?.removeView(view) } }
        glowView?.let { view -> runCatching { windowManager?.removeView(view) } }
        removeEndPulse()
        resultCardView = null
        capsuleView = null
        CapsuleSeat.release(this)
        capsuleFrame.stop()
        glowView = null
        resultCardParams = null
        capsuleParams = null
        glowParams = null
        windowManager = null
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        super.onDestroy()
    }

    private inner class IncomingHandler : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            if (!isMessageSenderAllowed(msg)) {
                if (msg.what == AgentRuntimeWire.MSG_START_RUN) {
                    AgentRuntimeWire.closeImageDescriptors(msg.data)
                } else if (msg.what == AgentRuntimeWire.MSG_STEER) {
                    AgentWireText.close(msg.data)
                }
                return
            }
            when (msg.what) {
                AgentRuntimeWire.MSG_START_RUN -> {
                    val data = msg.data
                    if (data == null) {
                        finishWithFailure(
                            AppStrings.get(R.string.runtime_err_missing_body, "Agent Runtime 请求缺少消息体"),
                            msg.replyTo,
                        )
                        return
                    }
                    val incoming = runCatching {
                        AgentRuntimeWire.incomingRunRequestFromBundle(data)
                    }.getOrElse { throwable ->
                        AndroidAgentLogger.warnThrottled("runtime_invalid_start_request") {
                            "Agent runtime rejected invalid start request: type=${throwable.safeLogType()}"
                        }
                        finishWithFailure(
                            AppStrings.get(R.string.runtime_err_invalid_format, "Agent Runtime 请求格式无效"),
                            msg.replyTo,
                        )
                        return
                    }
                    val request = incoming.request
                    if (request.runId.isBlank() || (request.operation != AgentRuntimeWire.OP_COMPACT && request.prompt.isBlank() && incoming.images.isEmpty() && !incoming.hasDeferredPrompt)) {
                        incoming.close()
                        finishWithFailure(
                            AppStrings.get(
                                R.string.runtime_err_missing_input,
                                "Agent Runtime 请求缺少 runId 或用户输入",
                            ),
                            msg.replyTo,
                        )
                        return
                    }
                    ingestRunRequest(incoming, msg.replyTo)
                }

                AgentRuntimeWire.MSG_CANCEL -> {
                    val runId = msg.data?.let(AgentRuntimeWire::runIdFromBundle).orEmpty()
                    if (runId.isNotBlank()) cancelRun(runId)
                }

                AgentRuntimeWire.MSG_CANCEL_SUBAGENT -> {
                    val data = msg.data ?: return
                    val (runId, toolCallId, subagentId) = AgentRuntimeWire.cancelSubagentTargetFromBundle(data)
                    if (toolCallId.isNotBlank() || subagentId.isNotBlank()) {
                        io.github.mangi.eta.agent.subagent.SubagentSessionStore.cancelSubagentByUser(
                            parentRunId = runId,
                            toolCallId = toolCallId,
                            subagentId = subagentId,
                        )
                    }
                }

                AgentRuntimeWire.MSG_STEER -> {
                    steerRun(msg.data, msg.replyTo)
                }

                AgentRuntimeWire.MSG_ACK_RESULT -> {
                    val runId = AgentRuntimeWire.runIdFromBundle(msg.data ?: return)
                    dispatchResultIo { AgentRuntimeResultStore.remove(this@AgentRuntimeService, runId) }
                }

                AgentRuntimeWire.MSG_READ_CONTEXT_RESULT -> {
                    val runId = AgentRuntimeWire.runIdFromBundle(msg.data ?: return)
                    val owner = msg.data.getString("context_owner").orEmpty()
                    val replyTo = msg.replyTo
                    dispatchResultIo {
                        val target = AgentRuntimeResultStore.readOwned(this@AgentRuntimeService, runId, owner)
                        sendResultNow(
                            replyTo,
                            target?.result ?: AgentRuntimeWire.RunResult(
                                runId,
                                false,
                                "",
                                AppStrings.get(
                                    R.string.runtime_err_full_result_unavailable,
                                    "完整运行结果不可用",
                                ),
                                contextSnapshotRef = runId,
                            ),
                        )
                    }
                }

                AgentRuntimeWire.MSG_DRAIN_RESULTS -> {
                    sendDrainedResults(msg.replyTo, msg.data?.getBoolean("complete_result_refs") == true)
                }

                AgentRuntimeWire.MSG_QUERY_ACTIVE_RUN -> {
                    sendActiveRun(msg.replyTo)
                }

                AgentRuntimeWire.MSG_QUERY_ACTIVE_RUNS -> {
                    sendActiveRuns(msg.replyTo)
                }

                AgentRuntimeWire.MSG_ATTACH_RUN -> {
                    attachRun(
                        runId = AgentRuntimeWire.runIdFromBundle(msg.data ?: return),
                        replyTo = msg.replyTo,
                    )
                }
            }
        }
    }

    private fun ingestRunRequest(
        incoming: AgentRuntimeWire.IncomingRunRequest,
        replyTo: Messenger?,
    ) {
        val run = admitRun(incoming.request, replyTo, incoming) ?: return
        enqueueRun(run) {
            thread(name = "agent-runtime-image-ingest") {
                val prepared = runCatching {
                    run.entryPersistence.join()
                    run.session.controller.throwIfCancelled()
                    run.awaitPredecessors()
                    val request = AgentRuntimeImageTransfer.materialize(incoming)
                    if (!AgentRuntimeRequestConfigResolver.requiresRuntimeConfig(request)) {
                        request
                    } else {
                        val runtimeConfig = runBlocking {
                            if (AgentRuntimeRequestConfigResolver.usesDefaultRuntimeConfig(request)) {
                                // 上游 3.4.3：浮窗助手可单独指定模型与思考等级，未指定时回落到当前模型。
                                RuntimeConfigRepository.assistantOverlayRuntimeConfig()
                            } else {
                                RuntimeConfigRepository.oauthRuntimeConfigFor(
                                    providerId = request.config.providerId,
                                    authMode = request.config.authMode,
                                    modelName = request.config.model,
                                )
                            }
                        } ?: throw RuntimeConfigUnavailableException()
                        AgentRuntimeRequestConfigResolver.applyRuntimeConfig(request, runtimeConfig)
                    }
                }
                mainHandler.post {
                    run.releaseIncoming()
                    if (destroyed || !runs.contains(run) || run.session.controller.isCancelled) return@post
                    prepared.fold(
                        onSuccess = { request ->
                            val permissions = AgentRuntimePolicy.permissions(
                                Prefs.localAgentPreferences()
                            )
                            run.prepared(
                                request.copy(
                                    config = AgentRuntimePolicy.constrain(request.config, permissions),
                                ),
                            )
                            executePreparedRun(run)
                        },
                        onFailure = { throwable ->
                            AndroidAgentLogger.warnThrottled("runtime_request_prepare_failed") {
                                "Agent runtime request preparation failed: type=${throwable.safeLogType()}"
                            }
                            failBeforeExecution(
                                run,
                                when (throwable) {
                                    is AgentRuntimeImageTransfer.ImageTransferException ->
                                        throwable.message ?: "Agent Runtime 无法读取图片"
                                    is RuntimeConfigUnavailableException ->
                                        "请先在 PANG 中配置可用的模型"
                                    else -> "Agent Runtime 无法准备请求"
                                },
                            )
                        },
                    )
                }
            }
        }
    }

    private fun enqueueRun(run: RuntimeRunRegistry.Run, start: () -> Unit) {
        pendingStarts[run.runId] = start
        drainPendingRuns()
    }

    private fun drainPendingRuns() {
        if (destroyed) return
        pendingStarts.keys.removeAll { runs.get(it) == null }
        while (true) {
            val next = runs.claimNext(pendingStarts.keys) ?: break
            pendingStarts.remove(next.runId)?.invoke()
        }
        publishExecutionState()
    }

    private fun startRun(
        request: AgentRuntimeWire.RunRequest,
        replyTo: Messenger? = null,
        persistEntry: Boolean = false,
    ): Boolean {
        val run = admitRun(request, replyTo) ?: return false
        if (persistEntry && request.handoff?.source == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE) {
            run.entryPersistence = java.util.concurrent.CompletableFuture.runAsync({
                check(AgentRunCheckpointStore.start(applicationContext, request))
                AssistantRunRecovery.changed()
            }, entryPersistenceIo)
        }
        enqueueRun(run) {
            run.prepared(request)
            executePreparedRun(run)
        }
        return true
    }

    private fun prepareNotificationReply(sourceRunId: String, conversationId: String, text: String,
        pending: () -> Boolean, complete: (Boolean) -> Unit) {
        if (!pending() || destroyed || runs.all().any { it.conversationId == conversationId } ||
            !pendingNotificationReplies.add(conversationId)) { complete(false); return }
        serviceScope.launch {
            try {
                val request = withContext(Dispatchers.IO) {
                    NotificationReplyRequest.load(applicationContext, sourceRunId, conversationId, text)
                }
                if (pending() && !destroyed && runs.all().none { it.conversationId == conversationId }) {
                    complete(startRun(request, persistEntry = true))
                } else complete(false)
            } catch (failure: Exception) {
                AndroidAgentLogger.warn("Notification reply admission failed: type=${failure.safeLogType()}")
                complete(false)
            } finally { pendingNotificationReplies.remove(conversationId) }
        }
    }

    private fun admitRun(
        request: AgentRuntimeWire.RunRequest,
        replyTo: Messenger?,
        incoming: AgentRuntimeWire.IncomingRunRequest? = null,
    ): RuntimeRunRegistry.Run? {
        if (destroyed) {
            incoming?.close()
            sendRequestIngestedTo(replyTo, request.runId)
            sendResultTo(
                replyTo,
                AgentRuntimeWire.RunResult(
                    request.runId,
                    false,
                    "",
                    AppStrings.get(R.string.runtime_err_service_stopped, "Agent Runtime 服务已停止"),
                ),
            )
            return null
        }
        val admission = runs.admit(request) {
            lateinit var session: AgentRuntimeSession
            session = AgentRuntimeSession(
                runId = request.runId,
                operation = request.operation,
                onCommitting = { mainHandler.post { if (!destroyed) publishExecutionState() } },
                eventSink = { event -> sendEventTo(replyTo, event) },
                resultSink = { result -> sendResultTo(replyTo, result) },
                beforeTerminalPublish = { result ->
                    runs.finish(request.runId, session)?.let { finished ->
                        finished.releaseIncoming()
                        mainHandler.post {
                            AgentExecutionService.completeTask(this, notificationState(finished).copy(
                                completed = true, status = finished.presentationStatus(),
                                streamPreview = (if (result.ok) result.content else result.error.orEmpty()).notificationFirstSentence()))
                        }
                    }
                    AgentExecutionService.release("run:${request.runId}")
                    mainHandler.post {
                        if (!destroyed) {
                            pendingStarts.remove(request.runId)
                            drainPendingRuns()
                            updateKeepScreenOn()
                            if (runs.all().isEmpty() && displayedRun == null && !guiControl.state.value.userPaused) stopSelf()
                        }
                    }
                },
            )
            RuntimeRunRegistry.Run(request, session, incoming) {
                sendRequestIngestedTo(replyTo, request.runId)
            }
        }
        val run = when (admission) {
            is RuntimeRunRegistry.Admission.Accepted -> admission.run
            is RuntimeRunRegistry.Admission.Duplicate -> {
                incoming?.close()
                sendRequestIngestedTo(replyTo, request.runId)
                if (replyTo != null) {
                    val attached = admission.run.session.attach(
                        eventSink = { event -> sendEventTo(replyTo, event) },
                        resultSink = { result -> sendResultTo(replyTo, result) },
                    )
                    if (!attached) sendResultTo(
                        replyTo,
                        AgentRuntimeWire.RunResult(
                            request.runId,
                            false,
                            "",
                            AppStrings.get(
                                R.string.runtime_err_finished_recover,
                                "任务已结束，请恢复完整结果",
                            ),
                            contextSnapshotRef = request.runId,
                            operation = request.operation,
                        ),
                    )
                }
                return null
            }
            is RuntimeRunRegistry.Admission.Rejected -> {
                incoming?.close()
                sendRequestIngestedTo(replyTo, request.runId)
                AndroidAgentLogger.debug { "Agent runtime request rejected: code=${admission.code}" }
                sendResultTo(replyTo, AgentRuntimeWire.RunResult(
                    request.runId, false, "", admission.message,
                    operation = request.operation, rewriteTargetMessageId = request.rewriteTargetMessageId,
                ))
                return null
            }
        }
        // Root 入口保留原有绑定服务生命周期；新增 FGS 不能成为厂商后台入口的新前置权限。
        // 定时任务显式关闭运行进度通知且设备具备后台豁免时，同样跳过 FGS，做到运行时 0 通知。
        val silentScheduledRun = isSilentScheduledRun(request)
        val skipForegroundLease = silentScheduledRun &&
            ScheduledTaskRunner.canRunSilentlyWithoutForegroundService(this)
        if (!skipForegroundLease) {
            val allowBoundFallback = RootAccess.isGranted
            val executionHeld = AgentExecutionService.acquire(
                this, "run:${request.runId}", allowBoundFallback = allowBoundFallback,
            ) { mainHandler.post { cancelRun(request.runId) } }
            if (!executionHeld && !allowBoundFallback) {
                failBeforeExecution(
                    run,
                    AppStrings.get(
                        R.string.runtime_err_fgs_start_failed,
                        "无法启动后台执行服务，请返回 Eta 后重试",
                    ),
                )
                return null
            }
        }
        admission.replacedRuns.forEach { cancelRun(it.runId) }
        runCatching {
            startService(Intent(this, AgentRuntimeService::class.java).setAction(ACTION_KEEP_ALIVE))
        }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("runtime_keep_alive_start_failed") {
                "Agent runtime keep-alive start failed: type=${throwable.safeLogType()}"
            }
        }
        // Persist the entry before preparation so a newly opened UI can discover it immediately.
        if (request.handoff?.let(AssistantRunRecovery::payload) != null) {
            run.entryPersistence = java.util.concurrent.CompletableFuture.runAsync({
                AgentRunCheckpointStore.start(applicationContext, request)
            }, entryPersistenceIo)
        }
        publishExecutionState()
        updateKeepScreenOn()
        return run
    }

    private fun failBeforeExecution(run: RuntimeRunRegistry.Run, message: String) {
        run.releaseIncoming()
        val result = AgentRuntimeWire.RunResult(
            run.runId, false, "", message,
            operation = run.request.operation, rewriteTargetMessageId = run.request.rewriteTargetMessageId,
        )
        dispatchResultIo {
            // A cancellation during preparation must commit after the initial entry write,
            // so a late database write cannot resurrect an already completed task.
            runCatching { run.entryPersistence.join() }
            run.session.complete(result) {
                runCatching { persistRunArtifacts(run.snapshotRequest(), result, emptyList()) }
                    .onFailure { throwable ->
                        AndroidAgentLogger.error("Agent runtime preparation result persistence failed: type=${throwable.safeLogType()}")
                    }
            }
        }
    }

    private fun executePreparedRun(run: RuntimeRunRegistry.Run) {
        if (!runs.contains(run)) return
        val screenOnBinding = run.session.controller.register { mainHandler.post(::updateKeepScreenOn) }
        val pauseBinding = run.session.controller.observePause {
            InterruptedStage37.rememberPause(applicationContext, run.session.runId, it)
            mainHandler.post { if (!destroyed) { publishExecutionState(); updateKeepScreenOn() } }
        }
        thread(name = "agent-runtime") {
            try {
                try { run.entryPersistence.join() } catch (_: Exception) {
                    RuntimeDiagnostics.record("entry_persistence", "checkpoint_failed")
                    failBeforeExecution(run, "无法保存任务记录，请稍后重试")
                    return@thread
                }
                try {
                    run.session.controller.throwIfCancelled()
                } catch (_: AgentRunCancelledException) {
                    failBeforeExecution(run, run.session.controller.cancellationReason)
                    return@thread
                }
                executeRun(run)
            } finally {
                screenOnBinding.close()
                pauseBinding.close()
            }
        }
    }

    private fun executeRun(run: RuntimeRunRegistry.Run) {
        // etax: 任务开始/结束的通知栏钩子。3.3.4 把执行重构到这里，ok/error 从 outcome.result 取；
        // try/finally 保证成功、出错、提前返回都发出收尾通知。
        val shadowChat = run.request.operation == AgentRuntimeWire.OP_CHAT
        if (shadowChat) run.notice.onRunStarted()
        var shadowResult: AgentRuntimeWire.RunResult? = null
        try {
            val outcome = AgentRuntimeRunExecutor(
                context = this,
                guiControl = guiControl,
                currentPermissions = ::currentRuntimePermissions,
                snapshotRequest = run::snapshotRequest,
                onAcceptedEvent = { event, _ ->
                    handleAcceptedRunEvent(run, event)
                },
                persistArtifacts = ::persistRunArtifacts,
                onBackgroundScreenPhase = { phase -> mainHandler.post {
                    if (!destroyed && !run.session.isTerminal) {
                        run.backgroundScreenPhase = phase
                        publishExecutionState()
                    }
                } },
                onBackgroundAppOpened = { packageName -> mainHandler.post {
                    if (!destroyed) { run.lastBackgroundApp = packageName; publishExecutionState() }
                } },
            ).execute(run.session, run.request)
            shadowResult = outcome.result
            if (!outcome.shouldUpdateHost) return
            postTerminalOverlay(
                run = run,
                result = outcome.result,
                completedContext = outcome.response?.let { completedResponse ->
                    outcome.completedRequest?.let { completedRequest ->
                        RuntimeRunRegistry.CompletedContext(
                            request = completedRequest,
                            response = completedResponse,
                        )
                    }
                },
            )
        } finally {
            // etax: 成功 / 出错 / 停止都走这里，明确发出收尾通知
            if (shadowChat) {
                run.notice.onRunFinished(
                    this,
                    shadowResult?.ok == true,
                    shadowResult?.error ?: if (shadowResult == null) "运行异常中断" else null,
                )
            }
        }
    }

    private fun handleAcceptedRunEvent(
        run: RuntimeRunRegistry.Run,
        event: AgentEvent,
    ) {
        if (event is AgentEvent.AssistantBlockDelta && event.kind == AgentEvent.AssistantBlockKind.TEXT) {
            run.notice.append(event.delta)
        }
        if (event is AgentEvent.GuiControlChanged) {
            run.guiStatus = event.status
            if (event.status == GuiControlStatus.Acquired) {
                run.hasUsedGuiOverlay = true
                lastGuiOwnerRunId = run.runId
            }
        }
        mainHandler.post {
            if (destroyed) return@post
            val guiState = guiControl.state.value
            val ownsGui = guiState.ownerRunId == run.runId
            // StateFlow 可以合并短暂的获得与释放；终态归属仍以顺序事件记录的最后所有者为准。
            if (event is AgentEvent.GuiControlChanged && event.status == GuiControlStatus.Acquired &&
                !guiState.userPaused && lastGuiOwnerRunId == run.runId && (ownsGui || guiState.ownerRunId == null)) {
                bindDisplayedRun(run)
            }
            if (AgentOverlayVisibilityPolicy.shouldRecordForegroundExecution(event, true, run.hasUsedGuiOverlay)) {
                run.hasExecutedForegroundTool = true
                run.hasUsedGuiOverlay = true
            }
            runCatching {
                run.overlayState = run.overlayState.applyEvent(event)
                if (displayedRun === run && !run.session.isTerminal) {
                    state.value = run.overlayState.copy(status = taskStatus(run), phase = run.presentationPhase())
                    syncActiveRunOverlayVisibility(run)
                }
                publishExecutionState()
            }.onFailure { throwable ->
                AndroidAgentLogger.warnThrottled("runtime_overlay_event_failed") {
                    "Agent runtime overlay event failed: type=${throwable.safeLogType()}"
                }
            }
        }
    }

    private fun persistRunArtifacts(
        request: AgentRuntimeWire.RunRequest,
        result: AgentRuntimeWire.RunResult,
        events: List<AgentEvent>,
    ) {
        // outbox 是终态与在途 checkpoint 之间的提交点；失败时保留 checkpoint 供下次恢复。
        persistCompletedRun(request, result)
        runCatching { persistArchivedRun(request, result, events) }
            .onFailure { throwable ->
                AndroidAgentLogger.error(
                    "Agent runtime archive persistence failed: type=${throwable.safeLogType()}"
                )
            }
        AssistantRunRecovery.changed()
    }

    private fun postTerminalOverlay(
        run: RuntimeRunRegistry.Run,
        result: AgentRuntimeWire.RunResult,
        completedContext: RuntimeRunRegistry.CompletedContext? = null,
    ) {
        mainHandler.post {
            if (destroyed) return@post
            run.completedContext = completedContext
            run.takeNextTurn()?.takeIf { result.ok && completedContext != null }?.let { text ->
                continueCompleted(run, text)
                return@post
            }
            if (runs.all().any { !it.session.isTerminal }) {
                publishExecutionState()
                return@post
            }
            val guiState = guiControl.state.value
            if (lastGuiOwnerRunId != run.runId || guiState.userPaused ||
                (guiState.ownerRunId != null && guiState.ownerRunId != run.runId)) return@post
            bindDisplayedRun(run)
            updateKeepScreenOn()
            runCatching {
                if (result.ok) {
                    enterFinalState(
                        state.value.copy(
                            phase = AgentOverlayPhase.FINISHED,
                            status = AgentOverlayStatus.ResultReady,
                            detailText = result.content.trim().ifBlank { state.value.detailText },
                        ),
                    )
                } else {
                    val stopped = run.session.controller.isCancelled || isStoppedError(result.error)
                    enterFinalState(
                        AgentOverlayState(
                            phase = AgentOverlayPhase.FAILED,
                            status = if (stopped) {
                                AgentOverlayStatus.Stopped
                            } else {
                                AgentOverlayStatus.RunFailed
                            },
                            detailText = if (stopped) {
                                AppStrings.get(R.string.runtime_err_stopped, LEGACY_STOPPED_ERROR)
                            } else {
                                result.error.orEmpty()
                            },
                        ),
                    )
                }
            }.onFailure { throwable ->
                AndroidAgentLogger.warnThrottled("runtime_terminal_overlay_failed") {
                    "Agent runtime terminal overlay failed: type=${throwable.safeLogType()}"
                }
            }
        }
    }

    private fun sendEventTo(
        target: Messenger?,
        event: AgentEvent,
    ) {
        runCatching {
            val msg = Message.obtain(null, AgentRuntimeWire.MSG_EVENT)
            msg.data = AgentRuntimeWire.eventToBundle(event)
            target?.send(msg)
        }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("runtime_event_delivery_failed") {
                "Agent runtime event delivery failed: type=${throwable.safeLogType()}"
            }
        }
    }

    private fun dispatchResultIo(block: () -> Unit) {
        try {
            resultIo.execute {
                try { block() } catch (failure: Exception) {
                    AndroidAgentLogger.warnThrottled("runtime_result_io_failed") {
                        "Agent runtime result I/O failed: type=${failure.safeLogType()}"
                    }
                }
            }
        } catch (_: RejectedExecutionException) {
            AndroidAgentLogger.info("Agent runtime result delivery deferred after service stop")
        }
    }

    private fun sendResultTo(target: Messenger?, result: AgentRuntimeWire.RunResult) {
        dispatchResultIo { sendResultNow(target, result) }
    }

    private fun sendResultNow(
        target: Messenger?,
        result: AgentRuntimeWire.RunResult,
    ) {
        runCatching {
            val msg = Message.obtain(null, AgentRuntimeWire.MSG_RESULT)
            msg.data = AgentRuntimeWire.toBundle(result, cacheDir)
            AgentWireText.send(target, msg)
        }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("runtime_result_delivery_failed") {
                "Agent runtime result delivery failed: type=${throwable.safeLogType()}"
            }
            // 不把传输失败伪装成已交付终态；引用使新客户端保留 outbox，等待完整恢复。
            val fallback = AgentRuntimeWire.RunResult(
                result.runId,
                false,
                "",
                AppStrings.get(
                    R.string.runtime_err_result_transfer_failed,
                    "完整结果传输失败，已保存的历史未删除。请重新打开会话恢复。",
                ),
                contextSnapshotRef = result.runId,
                operation = result.operation,
            )
            try {
                target?.send(Message.obtain(null, AgentRuntimeWire.MSG_RESULT).apply {
                    data = AgentRuntimeWire.toBundle(fallback)
                })
            } catch (deliveryFailure: Exception) {
                AndroidAgentLogger.warnThrottled("runtime_result_failure_notice_undelivered") {
                    "Agent runtime result notice undelivered: type=${deliveryFailure.safeLogType()}"
                }
            }
        }
    }

    private fun sendRequestIngestedTo(
        target: Messenger?,
        runId: String,
    ) {
        runCatching {
            val msg = Message.obtain(null, AgentRuntimeWire.MSG_REQUEST_INGESTED)
            msg.data = AgentRuntimeWire.ackBundle(runId)
            target?.send(msg)
        }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("runtime_ingest_ack_failed") {
                "Agent runtime ingest acknowledgement failed: type=${throwable.safeLogType()}"
            }
        }
    }

    private fun sendDrainedResults(replyTo: Messenger?, referencesOnly: Boolean) {
        dispatchResultIo { sendDrainedResultsNow(replyTo, referencesOnly) }
    }

    private fun sendDrainedResultsNow(replyTo: Messenger?, referencesOnly: Boolean) {
        runCatching {
            val msg = Message.obtain(null, AgentRuntimeWire.MSG_DRAIN_RESULTS_RESPONSE)
            msg.data = AgentRuntimeWire.completedRunsToBundle(
                if (referencesOnly) AgentRuntimeResultStore.pendingPage(this) else AgentRuntimeResultStore.list(this, 8)
            )
            replyTo?.send(msg)
        }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("runtime_drain_results_failed") {
                "Agent runtime drain results failed: type=${throwable.safeLogType()}"
            }
        }
    }

    private fun sendActiveRun(replyTo: Messenger?) {
        runCatching {
            val msg = Message.obtain(null, AgentRuntimeWire.MSG_QUERY_ACTIVE_RUN_RESPONSE)
            val snapshots = runs.snapshots()
            val runId = snapshots.firstOrNull { it.runId == guiControl.state.value.ownerRunId }?.runId
                ?: snapshots.firstOrNull()?.runId.orEmpty()
            msg.data = AgentRuntimeWire.ackBundle(runId)
            replyTo?.send(msg)
        }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("runtime_active_run_delivery_failed") {
                "Agent runtime active run delivery failed: type=${throwable.safeLogType()}"
            }
        }
    }

    private fun sendActiveRuns(replyTo: Messenger?) {
        runCatching {
            replyTo?.send(Message.obtain(null, AgentRuntimeWire.MSG_QUERY_ACTIVE_RUNS_RESPONSE).apply {
                data = AgentRuntimeWire.activeRunsToBundle(runs.snapshots())
            })
        }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("runtime_active_runs_delivery_failed") {
                "Agent runtime active runs delivery failed: type=${throwable.safeLogType()}"
            }
        }
    }

    private fun attachRun(runId: String, replyTo: Messenger?) {
        val session = runs.get(runId)?.session
        val attached = replyTo != null &&
            runId.isNotBlank() &&
            session?.runId == runId &&
            session.attach(
                eventSink = { event -> sendEventTo(replyTo, event) },
                resultSink = { result -> sendResultTo(replyTo, result) },
                onReplayComplete = { sendAttachRunResponse(runId, replyTo, attached = true) },
            )
        if (!attached) sendAttachRunResponse(runId, replyTo, attached = false)
    }

    private fun sendAttachRunResponse(runId: String, replyTo: Messenger?, attached: Boolean) {
        runCatching {
            val msg = Message.obtain(null, AgentRuntimeWire.MSG_ATTACH_RUN_RESPONSE)
            msg.data = AgentRuntimeWire.attachRunResponseBundle(runId, attached)
            replyTo?.send(msg)
        }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("runtime_attach_run_delivery_failed") {
                "Agent runtime attach response failed: type=${throwable.safeLogType()}"
            }
        }
    }

    private fun persistCompletedRun(
        request: AgentRuntimeWire.RunRequest,
        result: AgentRuntimeWire.RunResult
    ) {
        val handoff = request.handoff ?: return
        AgentRuntimeResultStore.add(
            this,
            AgentRuntimeWire.CompletedRun(
                handoff = handoff,
                result = result,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    private fun persistArchivedRun(
        request: AgentRuntimeWire.RunRequest,
        result: AgentRuntimeWire.RunResult,
        events: List<AgentEvent>
    ) {
        val handoff = request.handoff ?: return
        AgentExternalArchivePayload.from(handoff.payload) ?: return
        val userImagePreviews = if (
            handoff.source == AgentRuntimeWire.ETA_VOICE_HANDOFF_SOURCE
        ) {
            request.images
                .asSequence()
                .take(MAX_ARCHIVED_USER_IMAGE_PREVIEWS)
                .mapNotNull { image ->
                    AgentImageCodec.previewFromReference(this, image)?.reference
                }
                .toList()
        } else {
            emptyList()
        }
        AgentRunArchiveStore.add(
            this,
            AgentRunArchiveStore.ArchivedRun(
                handoff = handoff,
                events = events,
                result = result,
                createdAt = System.currentTimeMillis(),
                userImagePreviews = userImagePreviews,
            )
        )
    }

    private fun finishWithFailure(
        message: String,
        replyTo: Messenger? = null,
    ) {
        sendResultTo(
            replyTo,
            AgentRuntimeWire.RunResult(runId = "", ok = false, content = "", error = message),
        )
    }

    private fun requestStop(runId: String?) {
        if (runId == null || runs.get(runId) == null) {
            if (!guiControl.state.value.userPaused && displayedRun?.runId == runId &&
                guiControl.state.value.ownerRunId == null) dismissAndStop()
            return
        }
        cancelRun(runId)
    }

    private fun cancelRun(runId: String) {
        if (runId.isBlank()) return
        val run = runs.get(runId) ?: return
        if (run.preparing) {
            run.session.controller.cancel()
            failBeforeExecution(
                run,
                AppStrings.get(R.string.runtime_err_stopped, LEGACY_STOPPED_ERROR),
            )
            return
        }
        val session = run.session
        if (!session.isTerminal) {
            session.controller.cancel()
            run.overlayState = run.overlayState.copy(status = AgentOverlayStatus.Stopping)
            if (displayedRun === run && !guiControl.state.value.userPaused) state.value = run.overlayState
            updateKeepScreenOn()
            publishExecutionState()
        }
    }

    private fun steerRun(data: Bundle?, replyTo: Messenger?) {
        if (data == null) {
            sendSteerResponse("", replyTo, accepted = false)
            return
        }
        var runId = ""
        val text = try {
            runId = AgentRuntimeWire.runIdFromBundle(data)
            AgentRuntimeWire.steerTextFromBundle(data).trim()
        } catch (throwable: Throwable) {
            AndroidAgentLogger.warnThrottled("runtime_invalid_steer_request") {
                "Agent runtime rejected invalid steer request: type=${throwable.safeLogType()}"
            }
            ""
        } finally {
            AgentWireText.close(data)
        }
        val run = runId.takeIf(String::isNotBlank)?.let(runs::get)
        val event = if (run != null && text.isNotBlank()) run.supplement(text) else null
        // 暂停时又说了一句，就是让它接着做；这一轮收不下也要先跑完，后面的消息才轮得到。
        if (run != null && text.isNotBlank()) resumeIfPaused(run)
        if (run == null || event == null) {
            sendSteerResponse(runId, replyTo, accepted = false)
            return
        }
        AndroidAgentLogger.info(
            "Agent runtime supplement received: index=${event.index}, chars=${event.text.length}"
        )
        run.overlayState = run.overlayState.applyEvent(event)
        if (displayedRun === run && guiControl.state.value.ownerRunId == run.runId && !guiControl.state.value.userPaused) {
            state.value = run.overlayState
        }
        sendSteerResponse(runId, replyTo, accepted = true, supplementIndex = event.index)
    }

    private fun sendSteerResponse(
        runId: String,
        replyTo: Messenger?,
        accepted: Boolean,
        supplementIndex: Int = 0,
    ) {
        runCatching {
            val msg = Message.obtain(null, AgentRuntimeWire.MSG_STEER_RESPONSE)
            msg.data = AgentRuntimeWire.steerResponseBundle(runId, accepted, supplementIndex)
            replyTo?.send(msg)
        }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("runtime_steer_response_delivery_failed") {
                "Agent runtime steer response failed: type=${throwable.safeLogType()}"
            }
        }
    }

    private fun requestPause(runId: String?) {
        val run = runId?.let(runs::get) ?: return
        if (guiControl.state.value.ownerRunId == runId) guiControl.pauseForUser(runId)
        else run.session.controller.pause()
        run.overlayState = run.overlayState.copy(phase = AgentOverlayPhase.PAUSED, status = AgentOverlayStatus.Paused)
        publishExecutionState()
    }

    private fun requestResume() = resume(displayedRun?.takeIf { runs.contains(it) })

    // 旧窗口退场时送达的点击不能恢复新卡片的任务。保留原有的用户暂停和手动接管检查。
    private fun resumeFromCapsule(target: RuntimeRunRegistry.Run?) {
        if (displayedRun === target) requestResume()
    }

    /** 用户在暂停时补充了一句：先把话交给任务，再恢复。用户自己正操作着屏幕时仍不抢（[resume] 会提醒）。 */
    private fun resumeIfPaused(run: RuntimeRunRegistry.Run) {
        if (!run.session.isTerminal && run.session.controller.isPaused) resume(run)
    }

    private fun resume(run: RuntimeRunRegistry.Run?) {
        if (!isMainDisplayOn() || getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked) return
        if (run == null || run.session.controller.isCancelled || guiControl.state.value.ownerRunId == run.runId) guiControl.resumeForUser()
        // A preview pauses the run directly. Retaining a GUI lease does not imply
        // GuiControlCoordinator owns that pause, so both authorities must be resumed.
        // The controller still refuses while manual input holds its lease.
        if (run != null && !run.session.isTerminal && run.session.controller.resume()) {
            run.overlayState = run.overlayState.copy(phase = AgentOverlayPhase.RUNNING, status = AgentOverlayStatus.Continuing)
        } else if (run?.session?.controller?.let { !it.isCancelled && it.isPaused && it.pausedForPreview } == true) {
            android.widget.Toast.makeText(this, getString(io.github.mangi.eta.R.string.preview_return_ai_reminder), android.widget.Toast.LENGTH_SHORT).show()
        }
        drainPendingRuns()
        updateKeepScreenOn()
        publishExecutionState()
    }

    private fun handleNotificationAction(action: String, runId: String) {
        val run = runs.get(runId)?.takeUnless { it.session.isTerminal } ?: return
        when (action) {
            AgentExecutionService.ACTION_NEXT_TASK -> {
                val active = runs.all().filterNot { it.session.isTerminal }
                val next = active.getOrNull((active.indexOf(run) + 1) % active.size) ?: return
                selectOverlayTask(next.runId)
            }
            AgentExecutionService.ACTION_PAUSE_RUN -> requestPause(runId)
            AgentExecutionService.ACTION_RESUME_RUN -> {
                bindDisplayedRun(run)
                requestResume()
            }
            AgentExecutionService.ACTION_STOP_RUN -> requestStop(runId)
        }
    }

    private fun requestSupplement(runId: String?, text: String) {
        val supplementText = text.trim()
        if (supplementText.isBlank()) return
        setCapsuleInputMode(focusable = false)
        // 只给说话时对着的那个任务：它已经结束移走了，也不能落到别的任务上。
        val run = runId?.let(runs::get) ?: displayedRun?.takeIf { it.runId == runId } ?: return
        runs.get(run.runId)?.takeUnless { it.session.isTerminal }?.let { active ->
            val event = active.supplement(supplementText)
            if (event == null) active.keepForNextTurn(supplementText)
            else AndroidAgentLogger.info(
                "Agent runtime supplement received: index=${event.index}, chars=${event.text.length}"
            )
            resumeIfPaused(active)
            // 恢复被拒（用户正自己操作着）时仍是「已暂停」，话已经留下，继续后就会看到。
            active.overlayState = active.overlayState.applyEvent(
                event ?: AgentEvent.UserSupplementReceived(0, supplementText))
            if (displayedRun === active) state.value = active.overlayState
            return
        }
        // 刚结束、收尾还没走完：留给收尾时接着跑。
        if (run.completedContext == null) run.keepForNextTurn(supplementText)
        else continueCompleted(run, supplementText)
    }

    /** 用刚做完的那一轮接着跑下一轮；不是 App 里的对话时没法接，卡片上会说明。 */
    private fun continueCompleted(run: RuntimeRunRegistry.Run, supplementText: String) {
        val completed = run.completedContext ?: return
        if (completed.request.operation != AgentRuntimeWire.OP_CHAT ||
            completed.request.handoff?.source != AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE) {
            state.value = state.value.copy(status = AgentOverlayStatus.ContinuationUnavailable)
            return
        }
        val continuationRequest = AgentContinuationBuilder.build(
            request = completed.request,
            response = completed.response,
            supplement = supplementText,
        )
        startRun(continuationRequest)
    }

    private fun ensureOverlayVisible() {
        showOverlay()
    }

    private fun syncActiveRunOverlayVisibility(run: RuntimeRunRegistry.Run?) {
        if (AgentOverlayVisibilityPolicy.shouldSuppressOverlayInEtaUi(
                handoffSource = run?.request?.handoff?.source,
                etaUiInForeground = MainActivity.isInForeground,
            )
        ) {
            removeAmbientWindows()
        } else {
            ensureOverlayVisible()
        }
    }

    private fun handleEtaUiVisibilityChanged() {
        if (destroyed) return
        if (MainActivity.isInForeground) hiddenCapsules.update(emptyList(), true)
        // 「前台」档：你正看着 PANG 时，用后台虚拟屏的对话也常亮；离开界面就恢复按系统息屏。
        updateKeepScreenOn()
        val run = displayedRun ?: return
        val suppress = AgentOverlayVisibilityPolicy.shouldSuppressOverlayInEtaUi(
            handoffSource = run.request.handoff?.source,
            etaUiInForeground = MainActivity.isInForeground,
        )
        if (suppress && finishingCapsule != null) {
            dismissAndStop()
            return
        }
        if (resultCardView != null) {
            if (suppress) dismissResult(run)
            return
        }
        if (runs.contains(run) && !run.session.isTerminal) {
            publishExecutionState()
            return
        }
        if (!guiControl.state.value.userPaused) return
        if (suppress) {
            removeAmbientWindows()
        } else {
            state.value = run.overlayState
            ensureOverlayVisible()
        }
    }

    /** 14.1 常亮三档：关 / 前台操作和对话时（默认）/ 所有任务。判定规则见 [KeepScreenOnPolicy]。 */
    private fun updateKeepScreenOn() {
        if (destroyed) {
            setKeepScreenOn(false)
            return
        }
        val ownerRunId = guiControl.state.value.ownerRunId
        val facts = runs.all().map { run ->
            KeepScreenOnPolicy.RunFacts(
                active = !run.session.isTerminal &&
                    !run.session.controller.isCancelled &&
                    !run.session.controller.isPaused,
                ownsGui = run.runId == ownerRunId,
                scheduled = run.request.handoff?.source == AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE,
                usesBackgroundScreen = run.backgroundScreenPhase != null || run.lastBackgroundApp != null,
            )
        }
        setKeepScreenOn(KeepScreenOnPolicy.shouldKeepOn(Prefs.keepScreenOnMode(), facts, MainActivity.isInForeground))
    }

    private fun applyGuiControlState(guiState: GuiControlCoordinator.State) {
        if (destroyed) return
        if (guiState.userPaused && finishingCapsule != null) removeCapsuleWindow()
        val owner = guiState.ownerRunId?.let(runs::get)
        if (owner != null && (displayedRun == null || displayedRun?.let(runs::contains) != true)) {
            bindDisplayedRun(owner)
            AgentHapticFeedback.perform(this, AgentHapticFeedback.Type.RUN_STARTED)
        }
        when {
            guiState.userPaused -> {
                state.value = (owner?.overlayState ?: AgentOverlayState.Initial).copy(
                    phase = AgentOverlayPhase.PAUSED,
                    status = AgentOverlayStatus.Paused,
                    detailText = AppStrings.get(R.string.runtime_detail_gui_paused, "手机操作已暂停"),
                )
                owner?.overlayState = state.value
                syncActiveRunOverlayVisibility(owner ?: displayedRun)
            }
            owner != null -> {
                if (owner.overlayState.phase == AgentOverlayPhase.PAUSED) {
                    owner.overlayState = owner.overlayState.copy(
                        phase = AgentOverlayPhase.RUNNING,
                        status = AgentOverlayStatus.Continuing,
                        detailText = "",
                    )
                }
                state.value = owner.overlayState
                syncActiveRunOverlayVisibility(owner)
            }
            // The projection below owns the final capsule and glow teardown.
            else -> Unit
        }
        updateKeepScreenOn()
        publishExecutionState()
    }

    private fun bindDisplayedRun(run: RuntimeRunRegistry.Run) {
        if (displayedRun === run) return
        removeOverlayWindows()
        displayedRun?.completedContext = null
        displayedRun = run
        capsuleExpanded.value = false
    }

    private fun publishExecutionState() {
        if (destroyed) return
        val active = runs.all().filterNot { it.session.isTerminal }
        hiddenCapsules.update(active.map { it.runId }, MainActivity.isInForeground)
        if (active.isEmpty()) orientation.clear()
        // 手机操作权仍在时，暂停也保留当前任务。只收窄胶囊选择项，后台任务和通知仍取完整列表。
        val ownerId = guiControl.state.value.ownerRunId
        val owner = active.firstOrNull { it.runId == ownerId }
        val selectable = if (owner == null) active else listOf(owner)
        taskItems.value = selectable.map { run ->
            io.github.mangi.eta.agent.overlay.OverlayTaskItem(run.runId, run.request.prompt.take(38))
        }
        val selected = owner ?: displayedRun?.takeIf { it in active } ?: active.lastOrNull()
        if (selected != null) {
            if (displayedRun !== selected) bindDisplayedRun(selected)
            state.value = selected.overlayState.copy(status = taskStatus(selected),
                detailText = if (TaskPreviewRegistry.pausedForLock(selected.runId))
                    getString(R.string.runtime_lock_pause_android11) else selected.overlayState.detailText,
                // The foreground permission pause outlives a cancelled owner. Keep its
                // resume control visible; it is not a second terminal state for that task.
                phase = if (guiControl.state.value.userPaused) AgentOverlayPhase.PAUSED else selected.presentationPhase())
            val working = active.any { !it.queued && !it.session.controller.isPaused && !it.session.controller.isCancelled }
            ambientState.value = state.value.copy(phase = if (working) AgentOverlayPhase.RUNNING else AgentOverlayPhase.PAUSED)
            if (!isMainDisplayOn() || AgentOverlayVisibilityPolicy.shouldSuppressOverlayInEtaUi(
                    selected.request.handoff?.source, MainActivity.isInForeground)) removeAmbientWindows()
            else if (working) syncActiveRunOverlayVisibility(selected)
            else {
                syncActiveRunOverlayVisibility(selected)
                // Preserve fallback pause controls while removing the animated edge window.
                glowView?.let { view -> runCatching { windowManager?.removeView(view) } }
                glowView = null
                glowParams = null
            }
        } else {
            // Foreground history may keep the legacy result context, never a running
            // glow. Background tools can also share names with foreground tools.
            ambientState.value = ambientState.value.copy(phase = AgentOverlayPhase.FINISHED)
            // 流光正亮着时任务全部结束：四周细光亮起再暗下去一次，作为「结束」提示。
            if (glowView != null && glowWindowVisual && runtimeGlowEnabled && isMainDisplayOn() &&
                !MainActivity.isInForeground) showEndPulse()
            glowView?.let { view -> runCatching { windowManager?.removeView(view) } }
            glowView = null
            glowParams = null
            if (!guiControl.state.value.userPaused && !holdCompletedCapsule()) {
                removeAmbientWindows()
                if (displayedRun?.hasExecutedForegroundTool != true) displayedRun = null
            }
        }
        // 定时任务关了「运行时显示进度通知」时不出任务通知（上游 90d21919），只在完成时按任务设置推结果。
        val snapshots = active.filterNot { isSilentScheduledRun(it.request) }.map(::notificationState)
        taskStates.value = snapshots
        AgentExecutionService.updateTasks(this, snapshots)
        if (capsuleView != null) capsuleFrame.fit()
    }

    private fun taskStatus(run: RuntimeRunRegistry.Run) = run.presentationStatus()

    private fun notificationState(run: RuntimeRunRegistry.Run) = TaskNotificationState(
        runId = run.runId, conversationId = run.conversationId, title = run.request.prompt,
        status = taskStatus(run),
        runtimeAuthoritative = true,
        streamPreview = if (run.overlayState.status == AgentOverlayStatus.GeneratingAnswer || run.overlayState.status == AgentOverlayStatus.ResultReady)
            run.overlayState.detailText.takeLast(80) else run.overlayState.thought.takeLast(80),
        paused = run.session.controller.isPaused,
        targetPackage = run.lastBackgroundApp,
        step = run.overlayState.round.takeIf { it > 0 },
        plan = run.overlayState.plan,
    )

    private fun selectOverlayTask(id: String) {
        // 横滑在吸附完成后才提交。手势开始后可能已有另一条任务拿到操作权，不能先拆窗口再切回来。
        val ownerId = guiControl.state.value.ownerRunId
        if (ownerId != null && ownerId != id && runs.get(ownerId)?.session?.isTerminal == false) return
        val run = runs.get(id)?.takeUnless { it.session.isTerminal } ?: return
        val expanded = capsuleExpanded.value
        bindDisplayedRun(run)
        capsuleExpanded.value = expanded
        publishExecutionState()
        if (expanded) openCapsuleWindow(open = true)
    }

    private fun isSilentScheduledRun(request: AgentRuntimeWire.RunRequest): Boolean {
        val handoff = request.handoff ?: return false
        if (handoff.source != AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE) return false
        val scheduled = AgentExternalArchivePayload.from(handoff.payload)
            ?.adapterPayload
            ?.let(ScheduledTaskRunContext::fromAdapterPayload)
            ?: return false
        return !scheduled.showRunningNotification
    }

    @SuppressLint("WakelockTimeout")
    private fun setKeepScreenOn(enabled: Boolean) {
        keepScreenOnState.value = enabled
        capsuleView?.keepScreenOn = enabled
        glowView?.keepScreenOn = enabled
        if (!enabled && !runtimeGlowEnabled) {
            glowView?.let { view -> runCatching { windowManager?.removeView(view) } }
            glowView = null
            glowParams = null
        }
    }

    /**
     * AI 正在动你眼前的屏幕：拿着屏幕操作权的任务在跑，没被你暂停。操作权从第一次点按、滑动、输入起一直拿到
     * 任务交还（「释放手机操作」或任务结束），步骤之间不会来回切；后台屏幕的操作不拿操作权（TaskScreenSession）。
     */
    private fun operatingScreen(): Boolean {
        val gui = guiControl.state.value
        if (gui.userPaused) return false
        val session = gui.ownerRunId?.let(runs::get)?.session ?: return false
        return !session.isTerminal && !session.controller.isPaused && !session.controller.isCancelled
    }

    private fun isMainDisplayOn(): Boolean = getSystemService(android.hardware.display.DisplayManager::class.java)
        .getDisplay(android.view.Display.DEFAULT_DISPLAY)?.state.let {
            // 容器里的屏幕可能报「未知」，那不是熄屏。
            it == android.view.Display.STATE_ON || it == android.view.Display.STATE_UNKNOWN
        }

    private fun showOverlay() {
        if (!isMainDisplayOn()) return
        // TYPE_ACCESSIBILITY_OVERLAY 免 SYSTEM_ALERT_WINDOW 权限；仅回退态（无障碍未启用）才需检查
        if (AgentAccessibilityService.current() == null && !Settings.canDrawOverlays(this)) return
        val wm = overlayContext().getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        windowManager = wm
        rotationWatcher.start()
        val suppressed = orientation.check(capsuleView != null && capsulePlace.island?.covered == true) ||
            displayedRun?.runId in hiddenCapsules
        if (suppressed) {
            phoneQuestion.dismiss()
            removeCapsuleWindow()
            removeEndPulse()
        } else phoneQuestion.showOnce(this, wm, overlayType(), ::createOverlayComposeView)

        // ── 氛围光窗口：全屏触摸穿透，彩虹光圈，截图时被 takeScreenshotOfWindow 过滤 ─
        // 2026121102：四周流光只表示「AI 正在动你眼前的屏幕」。后台屏幕、查网页、终端、思考和写回答不拿屏幕操作权，
        // 不亮光，进度交给流体云 / 实况通知（没有实况时是下面的小胶囊）。
        val showGlow = !suppressed && runtimeGlowEnabled && operatingScreen()
        if (glowView != null && glowWindowVisual != showGlow) {
            // 光效窗口要么在画流光，要么是只为保持亮屏的 1×1 空窗口：AI 接管或交还屏幕时换一个。
            val handedBack = glowWindowVisual && !guiControl.state.value.userPaused
            glowView?.let { view -> runCatching { wm.removeView(view) } }
            glowView = null
            glowParams = null
            // 交还屏幕：四周亮一下再暗下去（和接管时的开场流光成对）；任务还在后台继续，进度看流体云。
            if (!suppressed && handedBack && runtimeGlowEnabled && !MainActivity.isInForeground) showEndPulse()
        }
        if ((showGlow || keepScreenOn.value) && glowView == null) {
            val corners = screenCornerRadii()

            rotationWatcher.start()

            val glow = createOverlayComposeView {
                if (showGlow) {
                    androidx.compose.runtime.DisposableEffect(Unit) {
                        io.github.mangi.eta.agent.overlay.AmbientGlowRegistry.phoneGlowShowing.value = true
                        onDispose { io.github.mangi.eta.agent.overlay.AmbientGlowRegistry.phoneGlowShowing.value = false }
                    }
                    AgentOverlayGlow(state = ambientState.value, corners = corners, startSweep = true, shape = runtimeGlowShape)
                }
            }
            val glowLp = glowLayoutParams().apply {
                // Keep the existing foreground-only screen-on behavior when visuals are off.
                // This empty, touch-through window has no animation and acquires no wake lock.
                if (!showGlow) { width = 1; height = 1 }
            }
            glow.keepScreenOn = keepScreenOn.value
            runCatching { wm.addView(glow, glowLp) }.onFailure { throwable ->
                AndroidAgentLogger.warnThrottled("runtime_glow_add_view_failed") {
                    "Agent runtime glow addView failed: type=${throwable.safeLogType()}"
                }
            }.onSuccess {
                glowView = glow
                glowParams = glowLp
                glowWindowVisual = showGlow
            }
        }

        // System Live Updates own the task surface. The edge glow remains an independent window.
        // Without promotion (older Android, or Live Updates turned off for the app) the capsule is the fallback.
        // 31.1：「运行进度显示在」可以选总是用胶囊、只用系统；自动档在三星、系统拒收实况时也用胶囊。
        if (suppressed || !AgentExecutionService.capsuleOwnsTaskSurface(this)) {
            removeCapsuleWindow()
            return
        }
        if (capsuleView != null) return

        // ── 状态胶囊窗口：围着摄像头（或状态栏下方居中），收起时一句状态，点击展开控制 ─────
        rotationWatcher.start()
        capsulePlace = CapsulePlacement.resolve(this, wm, overlayType())
        capsuleSplit = HarmonyContainer.active(this) || capsulePlace.island?.compactWindow == true
        val restored = orientation.takeRestored()
        val capsule = createOverlayComposeView {
            val part = if (!capsuleSplit) CapsulePart.Whole
                else if (capsuleExpanded.value && capsuleCard.ready) CapsulePart.Covered else CapsulePart.Rest
            CompositionLocalProvider(LocalCapsulePart provides part, LocalRestoredCapsule provides restored) { Capsule(capsuleExpanded.value && !capsuleSplit, onCard = false) }
        }
        capsule.setOnTouchListener { _, event ->
            // 卡片另开窗口时由那个窗口管：点在卡片上，对这里来说也是外面。
            if (event.actionMasked == android.view.MotionEvent.ACTION_OUTSIDE && !capsuleSplit) collapseFromOutside()
            false
        }
        val capsuleLp = capsuleLayoutParams(capsuleFrame.start(open = capsuleExpanded.value && !capsuleSplit))
        OverlaySignalHistory.local.attach(capsule)
        capsule.keepScreenOn = keepScreenOn.value
        CapsuleSeat.claim(this)
        runCatching { wm.addView(capsule, capsuleLp) }.onFailure { throwable ->
            CapsuleSeat.release(this)
            AndroidAgentLogger.warnThrottled("runtime_capsule_add_view_failed") {
                "Agent runtime capsule addView failed: type=${throwable.safeLogType()}"
            }
            RuntimeDiagnostics.phonePlacement = null
            RuntimeDiagnostics.lastCapsule = "add_failed ${throwable.safeLogType()}"
            return
        }
        RuntimeDiagnostics.phonePlacement = capsulePlace.diagnostic(capsuleLp.type)
        RuntimeDiagnostics.lastCapsule = "added type=${capsuleLp.type}"
        capsuleView = capsule
        capsuleParams = capsuleLp
    }

    /** 胶囊的界面，两个窗口用同一份。[onCard]：画在另开的卡片窗口里。 */
    @Composable
    private fun Capsule(open: Boolean, onCard: Boolean) {
        val island = capsulePlace.forWindow(onCard).island
        val controlRun = displayedRun
        val controlRunId = controlRun?.runId
        // 每次点开重看一遍：任务跑着的时候校正过，提示就不再出现。
        val calibrate = remember(open) {
            (::openIslandCalibration).takeIf { island != null && io.github.mangi.eta.agent.overlay.CameraHoles.needsCheck(this) }
        }
        AgentOverlayCapsule(
            state = state.value,
            expanded = open,
            yielded = capsuleYielded.value,
            onToggleExpanded = ::toggleCapsule,
            onCollapsedSettled = ::onCapsuleCollapsedSettled,
            onExpandedHeight = ::onCapsuleCardHeight,
            island = island,
            onIslandLine = { if (!onCard) capsuleFrame.line(it) },
            // 卓易通里手指还按着时改窗口大小，这一下点击可能就断了：松手点开时再放大。
            onIslandPress = { RuntimeDiagnostics.capsulePresses++; if (!capsuleSplit) capsuleFrame.prime() },
            onIslandTouchable = { if (onCard) capsuleCard.areas = it else capsuleTouchAreas = it },
            onTucked = { hidden -> if (hidden) capsuleExpanded.value = false; if (!onCard) capsuleFrame.tuck(hidden) },
            onCalibrate = calibrate,
            onHide = {
                if (controlRun != null && controlRun === displayedRun) {
                    hiddenCapsules.hide(listOf(controlRun.runId))
                    publishExecutionState()
                }
            },
            onPause = { requestPause(controlRunId) },
            onResume = { resumeFromCapsule(controlRun) },
            onStop = { requestStop(controlRunId) },
            onSupplementModeChange = ::setCapsuleInputMode,
            onSupplement = { requestSupplement(controlRunId, it) },
            tasks = taskItems.value,
            selectedTaskId = controlRunId,
            onSelectTask = ::selectOverlayTask,
            onOpenConversation = { openEtaFromResult(displayedRun) },
            onOpenPreview = {
                val card = controlRunId?.let(AgentExecutionService::task)
                if (card?.targetPackage.isNullOrBlank()) openEtaFromResult(displayedRun)
                else startActivity(Intent(this, TaskPreviewActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("run_id", card.runId)
                    .putExtra("package", card.targetPackage))
            },
        )
    }

    /** 卓易通里点开胶囊：在它正上方盖一个够大的窗口，在里面张开。[open]：已经是张开的样子。 */
    private fun showCapsuleCard(open: Boolean = false): Boolean {
        val wm = windowManager ?: return false
        return capsuleCard.show(wm, open, capsuleLayoutParams(capsuleSize(CapsuleLevel.Card), onCard = true)) {
            createOverlayComposeView {
                capsuleCard.Content(wanted = capsuleExpanded.value, onSettled = ::onCapsuleCollapsedSettled) { Capsule(capsuleExpanded.value && capsuleCard.ready, onCard = true) }
            }
        }
    }

    /**
     * 让路时同步切换触摸穿透：标志位立刻生效保证手势不被截走，视觉过渡交给胶囊内的动画。
     * 恢复时先淡入再收回触摸，两者顺序无关紧要，因为恢复发生在手势结束之后。
     */
    private fun setCapsuleYielded(yielded: Boolean) {
        if (finishingCapsule != null) return
        if (!yielded) mainHandler.removeCallbacks(restoreCapsule)
        capsuleYielded.value = yielded
        val wm = windowManager ?: return
        capsuleCard.params?.let { card ->
            val through = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            capsuleCard.setFlags(if (yielded) card.flags or through else card.flags and through.inv())
        }
        val capsule = capsuleView ?: return
        val lp = capsuleParams ?: return
        val nextFlags = if (yielded) {
            lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        }
        if (lp.flags == nextFlags) return
        lp.flags = nextFlags
        runCatching { wm.updateViewLayout(capsule, lp) }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("runtime_capsule_clearance_failed") {
                "Agent runtime capsule clearance update failed: type=${throwable.safeLogType()}"
            }
        }
    }

    private fun toggleCapsule() {
        val expand = !capsuleExpanded.value
        RuntimeDiagnostics.capsuleTaps++
        // 先把窗口扩到展开档再开始动画；收起由胶囊在动画结束后回调 onCollapsedSettled 缩窗。
        if (expand && !openCapsuleWindow()) return
        if (expand) DisplayOverlay.touched()
        capsuleExpanded.value = expand
    }

    /**
     * 点卡片外面就收起。两种情况不收：正在补充一句话（会丢掉打了一半的字）；AI 正在操作眼前这块屏幕
     * （系统不说是谁点的，AI 的点击也会走到这里，卡片会自己合上）。
     */
    private fun collapseFromOutside() {
        val typing = (capsuleCard.params ?: capsuleParams)?.let { it.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE == 0 } ?: false
        if (!capsuleExpanded.value || typing || capsuleYielded.value || guiControl.state.value.ownerRunId != null) return
        capsuleExpanded.value = false
    }

    /** 拆掉胶囊窗口。连「已展开」一起清掉：下次重建时从收起的样子开始，窗口和界面才对得上。 */
    private fun removeCapsuleWindow() {
        finishingCapsule?.let {
            mainHandler.removeCallbacksAndMessages(hideToken)
            it.animate().cancel()
            finishingCapsule = null
        }
        capsuleExpanded.value = false
        capsuleCard.remove()
        capsuleView?.let { view -> runCatching { windowManager?.removeView(view) } }
        capsuleView = null
        CapsuleSeat.release(this)
        capsuleParams = null
        capsuleTouchAreas = emptyList()
        capsuleFrame.stop()
    }

    /** 屏幕转了方向、折叠或展开以后，摄像头不在原来的位置了：换个地方重新画。 */
    private fun refitCapsule() {
        val wm = windowManager ?: return
        if (finishingCapsule != null) return
        if (capsuleView == null || CapsulePlacement.resolve(this, wm, overlayType()) == capsulePlace) return
        removeCapsuleWindow()
        publishExecutionState()
    }

    private fun openIslandCalibration() {
        capsuleExpanded.value = false
        runCatching { startActivity(MainActivity.islandCalibrationIntent(this)) }
    }

    private fun openCapsuleWindow(open: Boolean = false): Boolean {
        if (capsuleSplit) return showCapsuleCard(open)
        // 岛的卡片收着时就量好了；药丸要等展开停稳才知道，先给够。
        if (capsulePlace.island == null) capsuleCardHeight = 0
        capsuleFrame.open()
        return true
    }

    private fun onCapsuleCollapsedSettled() {
        if (capsuleExpanded.value) return
        if (capsuleSplit) capsuleCard.remove() else capsuleFrame.settled()
    }

    /** 卡片停稳后的实际高度：窗口收紧到它，多出来的透明区域不再挡着下面的应用。 */
    private fun onCapsuleCardHeight(px: Int) {
        capsuleCardHeight = px
        if (capsuleSplit) capsuleCard.fit(capsuleSize(CapsuleLevel.Card)) else if (capsuleExpanded.value) capsuleFrame.fit()
    }

    private fun resizeCapsule(size: androidx.compose.ui.unit.IntSize) {
        val wm = windowManager ?: return
        val capsule = capsuleView ?: return
        val lp = capsuleParams ?: return
        lp.width = size.width
        lp.height = size.height
        runCatching { wm.updateViewLayout(capsule, lp) }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("runtime_capsule_resize_failed") {
                "Agent runtime capsule resize failed: type=${throwable.safeLogType()}"
            }
        }
    }

    private fun showResultCard(wm: WindowManager) {
        if (resultCardView != null) return
        val card = createOverlayComposeView {
            val resultRun = displayedRun
            AgentResultCard(
                state = state.value,
                onClose = { dismissResult(resultRun) },
                onOpenEta = { openEtaFromResult(resultRun) },
            )
        }
        val lp = resultCardLayoutParams()
        runCatching { wm.addView(card, lp) }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("runtime_result_card_add_view_failed") {
                "Agent runtime result card addView failed: type=${throwable.safeLogType()}"
            }
            return
        }
        resultCardView = card
        resultCardParams = lp
        registerResultCardBack(card)
        card.requestFocus()
    }

    /**
     * 结果卡片是任务结束后的停留界面，系统返回应先关闭它，而不是退回底下的应用。
     * 窗口需可获焦才能收到返回；卡片外仍是 FLAG_NOT_TOUCH_MODAL，触摸照常穿透到下层。
     */
    /**
     * 回到 Eta 本体并定位到本次任务的会话。卡片窗口可见时属于前台可见的用户操作，
     * 允许从服务启动 Activity；启动失败时保留卡片，不让用户丢失结果。
     */
    private fun openEtaFromResult(run: RuntimeRunRegistry.Run?) {
        val handoff = run?.request?.handoff
        val conversationId = handoff
            ?.takeIf { it.source == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE }
            ?.let { AgentUiHandoffPayload.from(it.payload).conversationId }
            ?.takeIf(String::isNotBlank)
        val archive = handoff
            ?.takeIf { it.source != AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE }
            ?.let { item -> AgentExternalArchivePayload.from(item.payload)?.conversationKey?.let { item.source to it } }
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .apply {
                when {
                    conversationId != null -> {
                        action = MainActivity.ACTION_OPEN_CONVERSATION_ID
                        putExtra(MainActivity.EXTRA_CONVERSATION_ID, conversationId)
                    }
                    archive != null -> {
                        action = MainActivity.ACTION_OPEN_ARCHIVED_CONVERSATION
                        putExtra(MainActivity.EXTRA_HANDOFF_SOURCE, archive.first)
                        putExtra(MainActivity.EXTRA_CONVERSATION_KEY, archive.second)
                    }
                }
            }
        val options = ActivityOptions.makeBasic().apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                pendingIntentBackgroundActivityStartMode = if (Build.VERSION.SDK_INT >= 36) {
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
                } else {
                    @Suppress("DEPRECATION")
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                }
            }
        }
        val launched = runCatching {
            PendingIntent.getActivity(
                this, RESULT_OPEN_REQUEST_CODE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ).send(this, 0, null, null, null, null, options.toBundle())
        }
        if (launched.isFailure) {
            AndroidAgentLogger.warn("Agent runtime result open failed: type=${launched.exceptionOrNull()?.safeLogType()}")
            return
        }
        dismissResult(run)
    }

    private fun dismissResult(run: RuntimeRunRegistry.Run?) {
        if (run != null && displayedRun === run && lastGuiOwnerRunId == run.runId &&
            guiControl.state.value.ownerRunId == null && !guiControl.state.value.userPaused) dismissAndStop()
    }

    private fun registerResultCardBack(view: View) {
        unregisterResultCardBack()
        val resultRun = displayedRun
        resultCardBack = view.installOverlayBack { dismissResult(resultRun) }
        if (resultCardBack == null) AndroidAgentLogger.warn("Agent runtime result card back dispatcher unavailable")
    }

    private fun unregisterResultCardBack() {
        val registration = resultCardBack ?: return
        resultCardBack = null
        runCatching { registration.close() }
    }

    private fun createOverlayComposeView(content: @Composable () -> Unit): ComposeView =
        ComposeView(overlayContext()).apply {
            setViewTreeLifecycleOwner(this@AgentRuntimeService)
            setViewTreeSavedStateRegistryOwner(this@AgentRuntimeService)
            setContent {
                val dark = isNightMode()
                val palette = if (dark) darkEtaColors() else lightEtaColors()
                MiuixTheme(colors = palette.toMiuixColors(if (dark) darkColorScheme() else lightColorScheme())) {
                    EtaTheme(palette) {
                        // 部分 ROM 会给 TYPE_ACCESSIBILITY_OVERLAY 分配软件 Canvas；Miuix 的
                        // RuntimeShader 只检查系统版本，因此系统浮层统一使用其普通圆角回退。
                        CompositionLocalProvider(LocalSquircleEnabled provides false) {
                            DisplayOverlay.Watch(content)
                        }
                    }
                }
            }
        }

    /**
     * 胶囊窗口多大：收起时按那句话定宽，展开时先给够，卡片停稳后收紧到实际高度。什么时候变见 [CapsuleFrame]。
     * WRAP_CONTENT 会让每一帧的尺寸变化都触发 WindowManager 重新布局整个窗口，这是卡顿的来源；
     * 但窗口内透明区域同样会吞掉触摸（包括 Agent 自己注入的点击），所以也不能一直停在大的那一档。
     */
    private fun capsuleSize(level: CapsuleLevel): androidx.compose.ui.unit.IntSize {
        val metrics = resources.displayMetrics
        val available = (metrics.widthPixels - dpToPx(16)).coerceAtLeast(1)
        val tallest = (metrics.heightPixels - capsulePlace.y).coerceAtLeast(1)
        val fontScale = resources.configuration.fontScale.coerceAtLeast(1f)
        val cardHeight = minOf(tallest, capsuleCardHeight.takeIf { it > 0 } ?: dpToPx((CAPSULE_CARD_ROOM_DP * fontScale).toInt()))
        capsulePlace.island?.let { island ->
            val room = maxOf(capsuleCardHeight, island.dropTop + dpToPx((CAPSULE_CARD_ROOM_DP * fontScale).toInt()))
            return island.windowSize(this, level, minOf(tallest, room))
        }
        if (level == CapsuleLevel.Card) return androidx.compose.ui.unit.IntSize(minOf(available, dpToPx(CapsuleMetrics.EXPANDED_WIDTH_DP)), cardHeight)
        val copy = state.value.capsuleCopy(resources, taskItems.value.size)
        return androidx.compose.ui.unit.IntSize(
            CapsuleMetrics.collapsedWidthPx(this, copy.text, copy.trailing, available),
            minOf(tallest, dpToPx(CapsuleMetrics.collapsedHeightDp(fontScale))))
    }

    private fun capsuleLayoutParams(size: androidx.compose.ui.unit.IntSize, onCard: Boolean = false): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            size.width,
            size.height,
            overlayType(),
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            capsulePlace.forWindow(onCard).applyTo(this)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        }

    private fun resultCardLayoutParams(): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            resultCardWindowHeightPx(),
            overlayType(),
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            // 半屏底部居中，窗口外触摸穿透
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            x = 0
            y = 0
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        }

    private fun overlayType(): Int =
        // 无障碍服务可用时用 TYPE_ACCESSIBILITY_OVERLAY（免 SYSTEM_ALERT_WINDOW 权限，且截图
        // filterValidWindows 可过滤）；需用无障碍服务 context 创建，否则 BadTokenException
        if (AgentAccessibilityService.current() != null)
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        else
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

    private fun overlayContext(): Context =
        AgentAccessibilityService.current() ?: this

    /** 横竖屏切换后：光效窗口按新的屏幕大小铺满，开孔位置重新取。 */
    private fun refitGlowWindows() {
        val wm = windowManager ?: return
        if (orientation.check(capsuleView != null && capsulePlace.island?.covered == true)) {
            removeEndPulse()
            removeCapsuleWindow()
            phoneQuestion.dismiss()
            if (runs.all().isNotEmpty()) publishExecutionState()
            return
        }

        io.github.mangi.eta.agent.overlay.DisplayRotationWatcher.refit(wm, glowView, glowParams)
        io.github.mangi.eta.agent.overlay.DisplayRotationWatcher.refit(wm, endPulseView, endPulseParams)
        refitCapsule()
    }

    @Suppress("DEPRECATION")
    private fun glowLayoutParams(): WindowManager.LayoutParams {
        // 真实屏幕高度（含状态栏 + 导航栏），MATCH_PARENT 在部分设备不含系统栏
        val realHeight = runCatching {
            val point = android.graphics.Point()
            @Suppress("DEPRECATION")
            windowManager?.defaultDisplay?.getRealSize(point)
            point.y
        }.getOrDefault(WindowManager.LayoutParams.MATCH_PARENT)
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            realHeight,
            overlayType(),
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            // 全屏覆盖（含状态栏/导航栏），触摸穿透不拦截页面操作；
            // TYPE_ACCESSIBILITY_OVERLAY 让 takeScreenshotOfWindow 过滤掉，对 Agent 透明
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            // 非应用窗口默认按系统栏与挖孔收缩窗口框，光带画出的圆角就会整体下移，和物理屏幕角错位。
            // 显式不避让任何 inset，窗口原点才与屏幕原点重合，Display 上报的圆角半径才对得上。
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
    }

    /** 「结束」提示：单独一个触摸穿透的全屏窗口，播完一次呼吸就自己收起。 */
    private fun showEndPulse() {
        if (endPulseView != null) return
        val wm = windowManager ?: return
        val corners = screenCornerRadii()
        val intensity = io.github.mangi.eta.data.model.AppearanceGlowIntensity.SOFT
        val view = createOverlayComposeView {
            AgentOverlayEndPulse(corners, intensity, runtimeGlowShape) { mainHandler.post { removeEndPulse() } }
        }
        val params = glowLayoutParams()
        runCatching { wm.addView(view, params) }
            .onSuccess { endPulseView = view; endPulseParams = params }
            .onFailure { throwable ->
                AndroidAgentLogger.warnThrottled("runtime_end_pulse_add_view_failed") {
                    "Agent runtime end pulse addView failed: type=${throwable.safeLogType()}"
                }
            }
    }

    private fun removeEndPulse() {
        endPulseView?.let { view -> runCatching { (windowManager ?: (overlayContext().getSystemService(Context.WINDOW_SERVICE) as? WindowManager))?.removeView(view) } }
        endPulseView = null
    }

    /**
     * 屏幕四角的物理圆角半径。光效窗口覆盖整屏，直接取 Display 上报的值；
     * 部分 ROM 不上报时用 0，兜底按常见大圆角机型估一个保守值，宁可略小也不让光带越出屏幕。
     */
    private fun screenCornerRadii(): ScreenCornerRadii {
        val display = (overlayContext().getSystemService(Context.DISPLAY_SERVICE) as? android.hardware.display.DisplayManager)
            ?.getDisplay(android.view.Display.DEFAULT_DISPLAY)
        val fallback = dpToPx(FALLBACK_SCREEN_CORNER_DP).toFloat()
        if (android.os.Build.VERSION.SDK_INT < 31) return ScreenCornerRadii(fallback, fallback, fallback, fallback)
        fun radius(position: Int): Float =
            display?.getRoundedCorner(position)?.radius?.takeIf { it > 0 }?.toFloat() ?: fallback
        return ScreenCornerRadii(
            topLeft = radius(android.view.RoundedCorner.POSITION_TOP_LEFT),
            topRight = radius(android.view.RoundedCorner.POSITION_TOP_RIGHT),
            bottomRight = radius(android.view.RoundedCorner.POSITION_BOTTOM_RIGHT),
            bottomLeft = radius(android.view.RoundedCorner.POSITION_BOTTOM_LEFT),
        )
    }

    private fun setCapsuleInputMode(focusable: Boolean) {
        val wm = windowManager ?: return
        val capsule = capsuleCard.view ?: capsuleView ?: return
        val lp = capsuleCard.params ?: capsuleParams ?: return
        val nextFlags = if (focusable) {
            lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            lp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        if (lp.flags == nextFlags) return
        lp.flags = nextFlags
        runCatching { wm.updateViewLayout(capsule, lp) }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("runtime_capsule_focus_update_failed") {
                "Agent runtime capsule focus update failed: type=${throwable.safeLogType()}"
            }
        }
    }

    private fun resultCardWindowHeightPx(): Int =
        (resources.displayMetrics.heightPixels * RESULT_CARD_HEIGHT_RATIO).toInt()

    private fun dpToPx(dp: Int): Int =
        (dp * resources.displayMetrics.density).toInt()

    /** Only an existing compact capsule may linger. Never keep input or a wake lock. */
    private fun holdCompletedCapsule(): Boolean {
        val run = displayedRun ?: return false
        val view = capsuleView ?: return false
        if (!taskCompletionAlertsEnabled || run.session.result?.ok != true ||
            capsuleExpanded.value || capsuleYielded.value || guiControl.state.value.userPaused ||
            !isMainDisplayOn() || runs.all().any { it !== run } ||
            AgentOverlayVisibilityPolicy.shouldSuppressOverlayInEtaUi(run.request.handoff?.source, MainActivity.isInForeground)
        ) return false
        if (finishingCapsule === view) return true
        val params = capsuleParams ?: return false
        val wm = windowManager ?: return false
        mainHandler.removeCallbacks(restoreCapsule)
        view.keepScreenOn = false
        params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        if (runCatching { wm.updateViewLayout(view, params) }.isFailure) return false
        finishingCapsule = view
        state.value = AgentOverlayState(phase = AgentOverlayPhase.FINISHED, status = AgentOverlayStatus.ResultReady)
        val motion = io.github.mangi.eta.ui.theme.EtaMotion.Default
        fun current() = !destroyed && displayedRun === run && capsuleView === view && finishingCapsule === view
        mainHandler.postDelayed({
            if (current()) view.animate().alpha(0f).setDuration(motion.toastExit.toLong()).start()
        }, hideToken, motion.islandHoldMillis)
        // A detached view may not finish an animation. Release on the service clock.
        mainHandler.postDelayed({
            if (current() && !guiControl.state.value.userPaused) dismissAndStop()
        }, hideToken, motion.islandHoldMillis + motion.toastExit)
        return true
    }

    private fun enterFinalState(finalState: AgentOverlayState) {
        state.value = finalState

        if (!taskCompletionAlertsEnabled || AgentExecutionService.taskNotificationsEnabled(this)) {
            if (finalState.phase == AgentOverlayPhase.FINISHED && holdCompletedCapsule()) return
            dismissAndStop()
            return
        }

        val run = displayedRun
        if (AgentOverlayVisibilityPolicy.shouldShowResultCard(
                hasExecutedForegroundTool = run?.hasExecutedForegroundTool == true,
                handoffSource = run?.request?.handoff?.source,
                etaUiInForeground = MainActivity.isInForeground,
            )
        ) {
            // 非系统通知回退界面采用上游结果卡；无交互时由卡片延时退场。
            capsuleExpanded.value = false
            removeAmbientWindows()
            if (windowManager == null && (AgentAccessibilityService.current() != null || Settings.canDrawOverlays(this))) {
                windowManager = overlayContext().getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            }
            windowManager?.let(::showResultCard) ?: dismissAndStop()
            mainHandler.removeCallbacksAndMessages(hideToken)
        } else {
            dismissAndStop()
        }
    }

    private fun removeAmbientWindows() {
        phoneQuestion.dismiss()
        mainHandler.removeCallbacks(restoreCapsule)
        capsuleYielded.value = false
        capsuleView?.keepScreenOn = false
        removeCapsuleWindow()
        glowView?.let { view -> runCatching { windowManager?.removeView(view) } }
        glowView = null
        glowParams = null
    }

    private fun dismissAndStop() {
        // stopSelf 不会销毁仍被客户端绑定的服务；窗口关闭后不再保留完整请求与结果历史。
        displayedRun?.completedContext = null
        displayedRun = null
        removeOverlayWindows()
        if (runs.all().isEmpty() && !guiControl.state.value.userPaused) stopSelf()
    }

    private fun removeOverlayWindows() {
        phoneQuestion.dismiss()
        removeEndPulse()
        mainHandler.removeCallbacksAndMessages(hideToken)
        mainHandler.removeCallbacks(restoreCapsule)
        capsuleYielded.value = false
        capsuleView?.keepScreenOn = false
        unregisterResultCardBack()
        resultCardView?.let { view -> runCatching { windowManager?.removeView(view) } }
        removeCapsuleWindow()
        glowView?.let { view -> runCatching { windowManager?.removeView(view) } }
        resultCardView = null
        glowView = null
        resultCardParams = null
        glowParams = null
        windowManager = null
    }

    private fun isMessageSenderAllowed(msg: Message): Boolean =
        msg.sendingUid == Process.myUid()

    private fun isNightMode(): Boolean {
        val mode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mode == Configuration.UI_MODE_NIGHT_YES
    }

    private fun isStoppedError(error: String?): Boolean {
        if (error.isNullOrBlank()) return false
        return error == LEGACY_STOPPED_ERROR ||
            error == SYNTHETIC_STOPPED_ERROR ||
            error == "Stopped" ||
            error == AppStrings.get(R.string.runtime_err_stopped, LEGACY_STOPPED_ERROR)
    }

    private fun currentRuntimePermissions(): AgentRuntimePolicy.Permissions =
        AgentRuntimePolicy.permissions(
            Prefs.localAgentPreferences()
        )

    companion object {
        private val taskStates = MutableStateFlow<List<TaskNotificationState>>(emptyList())
        internal val tasks = taskStates.asStateFlow()

        private val entryPersistenceIo = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "eta-entry-persistence").apply { isDaemon = true }
        }
        @Volatile private var notificationOwner: AgentRuntimeService? = null

        internal fun displayOverlay(collapse: Boolean): DisplayOverlay? {
            val owner = notificationOwner ?: return DisplayOverlay()
            return with(owner) {
                val flags = (capsuleCard.params ?: capsuleParams)?.flags ?: WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                DisplayOverlay.snapshot(capsuleView ?: finishingCapsule, capsuleCard.view, resultCardView,
                    glowView != null && glowWindowVisual || endPulseView != null, capsuleExpanded.value,
                    flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE == 0,
                    if (collapse) ({ capsuleExpanded.value = false }) else null)
            }
        }

        internal fun submitNotificationReply(sourceRunId: String, conversationId: String, text: String,
            pending: () -> Boolean, complete: (Boolean) -> Unit) {
            val owner = notificationOwner ?: run { complete(false); return }
            owner.prepareNotificationReply(sourceRunId, conversationId, text, pending, complete)
        }

        /** 运行时是否还有这个没结束的任务（通知按钮判断卡片是不是陈旧的）。主线程调用。 */
        internal fun hasActiveRun(runId: String): Boolean {
            val owner = notificationOwner ?: return false
            return !owner.destroyed && owner.runs.get(runId)?.session?.isTerminal == false
        }

        internal fun dispatchNotificationAction(action: String, runId: String) {
            val owner = notificationOwner ?: return
            owner.mainHandler.post {
                if (!owner.destroyed) owner.handleNotificationAction(action, runId)
            }
        }

        // 有活跃任务且开启常亮开关时为 true；同步投影到 App 前台窗口、悬浮窗并持有屏幕唤醒锁。
        private val keepScreenOnState = MutableStateFlow(false)
        val keepScreenOn = keepScreenOnState.asStateFlow()

        internal fun onEtaUiVisibilityChanged() {
            val instance = notificationOwner ?: return
            instance.mainHandler.post { instance.handleEtaUiVisibilityChanged() }
        }

        private const val ACTION_KEEP_ALIVE = "io.github.mangi.eta.agent.runtime.KEEP_ALIVE"
        private const val LEGACY_STOPPED_ERROR = "已停止"
        private const val SYNTHETIC_STOPPED_ERROR = "eta_status:stopped"
        private const val RESULT_CARD_HEIGHT_RATIO = 0.5f
        private const val RESULT_OPEN_REQUEST_CODE = 1108
        /** 展开动画期间先给这么高，停稳后按卡片实际高度收紧。 */
        private const val CAPSULE_CARD_ROOM_DP = 320
        /** 注入点击只是一个点，目标控件常贴着胶囊边缘，判定范围向外多留一点。 */
        private const val CAPSULE_CLEARANCE_SLOP_DP = 8
        private const val FALLBACK_SCREEN_CORNER_DP = 28
        private const val MAX_ARCHIVED_USER_IMAGE_PREVIEWS = 4
    }

    private class RuntimeConfigUnavailableException : IllegalStateException()
}
