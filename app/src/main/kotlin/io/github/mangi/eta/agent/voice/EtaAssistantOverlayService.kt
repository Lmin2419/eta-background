package io.github.mangi.eta.agent.voice

import io.github.mangi.eta.ui.app.HarmonySettings
import io.github.mangi.eta.assistant.PowerProbe
import io.github.mangi.eta.assistant.WakeStage

import io.github.mangi.eta.data.model.TtsProvider
import io.github.mangi.eta.data.model.SpeechSettings
import io.github.mangi.eta.data.repository.SpeechSettingsRepository
import io.github.mangi.eta.ui.voice.openSpeechSettings
import io.github.mangi.eta.ui.voice.SpeechPlaybackErrors
import io.github.mangi.eta.ui.voice.LocalSpeechPlayback
import io.github.mangi.eta.ui.voice.LocalSpeechPlaybackEnabled
import android.os.PowerManager
import io.github.mangi.eta.core.compat.animationScale
import android.Manifest
import android.app.ActivityOptions
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.net.Uri
import androidx.core.net.toUri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import io.github.mangi.eta.core.compat.installOverlayBack
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.core.content.edit
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.voice.VoiceConversation.Access
import io.github.mangi.eta.agent.overlay.AgentOverlayVisibilityPolicy
import io.github.mangi.eta.agent.runtime.AgentEvent
import io.github.mangi.eta.agent.runtime.AgentExternalArchivePayload
import io.github.mangi.eta.agent.runtime.AgentRuntimeClient
import io.github.mangi.eta.agent.runtime.AgentRuntimeWire
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.ui.MainActivity
import io.github.mangi.eta.ui.app.AgentAppTheme
import io.github.mangi.eta.ui.app.AgentRunEventCoalescer
import io.github.mangi.eta.ui.app.AgentRunMessageProjector
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.SystemNoticeCode
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled

/**
 * Eta 数字助理的用户界面窗口。
 *
 * 系统助理会话承接电源键入口并采集上下文；这里固定使用全屏 TYPE_APPLICATION_OVERLAY，
 * 让输入法、动画和厂商助手式浮窗拥有同一个窗口生命周期。
 */
internal class EtaAssistantOverlayService : Service(), LifecycleOwner, SavedStateRegistryOwner {
    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(io.github.mangi.eta.core.compat.AppLanguage.wrap(base))
    }

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cancellationExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "EtaAssistantRuntimeCancel")
    }
    private val runtimeClient = AgentRuntimeClient(this, AndroidAgentLogger)
    private val runMessageProjector = AgentRunMessageProjector(reviewLabels = { failures ->
        getString(io.github.mangi.eta.R.string.completion_review_marker) to
            resources.getQuantityString(io.github.mangi.eta.R.plurals.completion_review_details, failures, failures)
    })
    private val eventCoalescer = AgentRunEventCoalescer()
    private var deltaFlushJob: Job? = null
    private var speechLevel by mutableFloatStateOf(0f)
    private var speechState by mutableStateOf(EtaSpeechState())
    private var speechSettings by mutableStateOf<SpeechSettings?>(null)
    private var speechHeld = false
    private var manualCapture = false
    private var reviewInterruption = false
    private var microphoneBusy by mutableStateOf(false)
    private var monitoringPlayback = false
    private var pendingListen: Job? = null
    private var interruptHint by mutableStateOf(false)
    private val voicePrefs by lazy { VoiceConversation.preferences(this) }
    private var followUp = false
    private var quietJob: Job? = null
    private var privacyJob: Job? = null
    private var detectedSpeech = false
    private var speakRunId: String? = null
    private var reading: SpeechPlaybackController.Reading? = null
    private var readingId: String? = null
    private val speechForeground by lazy { AssistantSpeechForeground(this) }
    private val playback by lazy {
        SpeechPlaybackController(this, scope, beforePlayback = speechForeground::playback, afterPlayback = speechForeground::stop)
    }
    private val speechInput by lazy {
        SpeechInputController(
            context = this,
            scope = scope,
            automaticEndpoint = true,
            beforeCapture = speechForeground::recording,
            afterCapture = speechForeground::stop,
            onResult = { text ->
                endFollowUp()
                speechState = EtaSpeechState()
                val resultAccess = microphoneAccess(manualCapture, capturing = true)
                manualCapture = false
                if (resultAccess != Access.Allowed) {
                    microphoneBusy = resultAccess == Access.Busy
                    return@SpeechInputController
                }
                val review = reviewInterruption
                reviewInterruption = false
                when (VoiceConversation.reply(text, review || activeRunId != null)) {
                    VoiceConversation.Reply.Close -> dismissAndStop()
                    VoiceConversation.Reply.TapRequired -> {
                        inputText = text
                        if (activeRunId == null) showKeyboard()
                    }
                    VoiceConversation.Reply.Ask -> submitPromptInternal(text, fromSpeech = true)
                }
            },
        )
    }
    private var conversationKey = "eta_assistant_${UUID.randomUUID()}"
    private var conversationHistory = AssistantTurnHistory()

    private var windowManager: WindowManager? = null
    private var windowView: ComposeView? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var detachingWindowView: View? = null
    private val windowDetachCallbacks = mutableListOf<(Boolean) -> Unit>()
    private var closeBack: AutoCloseable? = null
    private var runJob: Job? = null
    private var dismissalJob: Job? = null
    private var afterDismiss: (() -> Unit)? = null
    internal val overlayUriHandler: UriHandler = AssistantOverlayUriHandler(
        dismiss = { launch ->
            if (!handoffInProgress && !handoffExitRequested) {
                afterDismiss = launch
                dismissAndStop()
            }
        },
        startActivity = ::startActivity,
        onFailed = { Toast.makeText(this, R.string.chat_sources_open_failed, Toast.LENGTH_SHORT).show() },
    )
    private var activeRunId: String? = null
    private var entryGeneration = 0L
    private var presentedEntryGeneration = -1L
    private var entryInputPending = false
    private var entryEntranceComplete by mutableStateOf(false)
    private var entryContentReady = false
    private var entryDrawn = false
    private var entryScreenContext: EtaAssistantScreenContext? = null
    private var hiddenForForegroundOperation = false
    private var handoffInProgress by mutableStateOf(false)
    private var handoffExitRequested by mutableStateOf(false)
    private var inputText by mutableStateOf("")
    private var inputFocusRequestKey by mutableIntStateOf(-1)
    private var uiState by mutableStateOf(EtaVoiceUiState())

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        activeService = this
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        scope.launch(Dispatchers.Main.immediate) {
            SpeechSettingsRepository.settingsFlow().collect { settings ->
                val wasEnabled = speechSettings?.recognitionEnabled == true
                speechSettings = settings
                if (!settings.autoSpeak || settings.tts == TtsProvider.NONE) stopAutoReading()
                if (wasEnabled && !settings.recognitionEnabled) {
                    playback.stop()
                    cancelSpeech()
                    if (windowView != null && activeRunId == null) entryInputPending = true
                }
                presentEntryInput()
            }
        }
        scope.launch(Dispatchers.Main.immediate) {
            playback.state.map { if (!it.loading) it.messageId else null }.distinctUntilChanged().collectLatest { id ->
                interruptHint = false
                if (id == null || !canInterrupt() || audio.activeRecordingConfigurations.isNotEmpty()) return@collectLatest
                val detector = VoiceInterrupt(this@EtaAssistantOverlayService)
                val probe = playback.interruptionProbe(id) ?: return@collectLatest
                val ready = runCatching { detector.supported() && run { speechForeground.duplex(); true } }.getOrDefault(false)
                try {
                    val heard = if (ready) {
                        monitoringPlayback = true
                        try {
                            detector.detect(probe)
                        } finally {
                            monitoringPlayback = false
                        }
                    } else false
                    if (!canInterrupt() || playback.state.value.messageId != id) return@collectLatest
                    if (heard) interruptAndListen()
                    else {
                        if (ready) runCatching { speechForeground.playback() }
                        if (!voicePrefs.getBoolean(VoiceConversation.TAP_HINT, false)) {
                            interruptHint = true
                            voicePrefs.edit { putBoolean(VoiceConversation.TAP_HINT, true) }
                        }
                    }
                } finally {
                    // 离场、切换音轨、取消探测都必须释放暂停，仅恢复仍存在的原音轨。
                    probe.close()
                }
            }
        }
        scope.launch(Dispatchers.Main.immediate) {
            speechInput.state.collect { state ->
                if (followUp && (state.preview.isNotBlank() || state.level > .1f)) detectedSpeech = true
                speechLevel = state.level
                if (state.preview.isNotBlank()) inputText = state.preview
                speechState = EtaSpeechState(
                    phase = state.phase,
                    // 连接、聆听、识别中的阶段播报由语音条目与波形承担，反馈条只保留
                    // 错误和空闲态的模型下载消息，避免与语音界面重复叙事。
                    message = state.error ?: state.progress.takeIf { it.isNotBlank() && state.phase == EtaSpeechPhase.IDLE },
                    downloadAvailable = state.downloadAvailable,
                    configureAvailable = state.error != null && !state.downloadAvailable,
                    feedbackIsError = state.error != null,
                    holdToTalk = speechHeld && state.active,
                )
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            AssistantSpeechForeground.ACTION_STOP -> { entryInputPending = false; cancelSpeech(); stopAutoReading(); playback.stop() }
            ACTION_SHOW -> showEntry(intent.getStringExtra(EXTRA_SCREEN_CONTEXT_ID))
            ACTION_HANDOFF_READY -> finishHandoff()
            else -> Unit
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        entryGeneration++
        afterDismiss = null
        EtaAssistantScreenContexts.release(entryScreenContext?.id)
        entryScreenContext = null
        detachCurrentRun()   // ⑤: 销毁时脱钩而非取消，任务留在后台继续跑
        removeWindow()
        scope.cancel()
        cancellationExecutor.shutdown()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        if (activeService === this) activeService = null
        super.onDestroy()
    }

    private fun showEntry(screenContextId: String?) {
        PowerProbe.reached(WakeStage.SERVICE)
        if (!Settings.canDrawOverlays(this)) {
            if (!PowerProbe.testing) Toast.makeText(this, R.string.native_assistant_overlay_required, Toast.LENGTH_LONG).show()
            EtaAssistantScreenContexts.release(screenContextId)
            AndroidAgentLogger.warnThrottled("eta_assistant_overlay_permission_missing") {
                "Eta assistant overlay permission is missing"
            }
            stopSelf()
            return
        }
        dismissalJob?.cancel()
        dismissalJob = null
        afterDismiss = null
        detachCurrentRun()   // 独立唤醒不替换仍在后台执行的会话
        conversationKey = "eta_assistant_${UUID.randomUUID()}"
        if (entryScreenContext?.id != screenContextId) {
            EtaAssistantScreenContexts.release(entryScreenContext?.id)
            entryScreenContext = EtaAssistantScreenContexts.find(screenContextId)
        }
        removeWindow()
        val generation = ++entryGeneration
        presentedEntryGeneration = -1L
        entryInputPending = true
        entryEntranceComplete = false
        entryContentReady = false
        entryDrawn = false
        inputFocusRequestKey = -1
        inputText = ""
        uiState = EtaVoiceUiState()
        hiddenForForegroundOperation = false
        handoffInProgress = false
        handoffExitRequested = false
        presentEntry(generation)
    }

    private fun presentEntry(generation: Long) {
        if (generation != entryGeneration || presentedEntryGeneration == generation) return
        presentedEntryGeneration = generation
        showWindow()
        val view = windowView
        if (view == null) {
            PowerProbe.reached(WakeStage.BLOCKED)
            if (!PowerProbe.testing) Toast.makeText(this, R.string.power_wake_interrupted, Toast.LENGTH_LONG).show()
            stopSelf()
            return
        }
        if (Build.VERSION.SDK_INT >= 37) {
            // Android 17 can spend seconds between accepting an overlay and drawing it.
            // A probe which timed out in the meantime must never turn into a live mic.
            val diagnostic = PowerProbe.testing
            view.afterAssistantDraw {
                if (generation != entryGeneration || view !== windowView || handoffExitRequested ||
                    handoffInProgress || hiddenForForegroundOperation || diagnostic != PowerProbe.testing
                ) return@afterAssistantDraw
                entryDrawn = true
                io.github.mangi.eta.assistant.NativeAssistantWakeEvidence.recordVisible(this)
                presentEntryInput()
            }
        } else {
            io.github.mangi.eta.assistant.NativeAssistantWakeEvidence.recordVisible(this)
            presentEntryInput()
        }
    }

    private fun presentEntryInput() {
        if (PowerProbe.testing) { entryInputPending = false; return }
        if (Build.VERSION.SDK_INT >= 37 && !entryDrawn) return
        if (!entryInputPending || handoffExitRequested || windowView == null || activeRunId != null) return
        val settings = speechSettings ?: return
        val canRecord = settings.recognitionEnabled &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        // 文字模式先完成唤醒光效和输入栏显现，最后才交接焦点并请求键盘。
        if (!canRecord && (!entryEntranceComplete || !entryContentReady)) return
        entryInputPending = false
        if (canRecord) {
            startSpeech(manual = false)
        } else {
            if (settings.recognitionEnabled) {
                speechState = EtaSpeechState(errorRes = R.string.voice_audio_permission)
            }
            showKeyboard()
        }
    }

    private val audio by lazy { getSystemService(android.media.AudioManager::class.java) }
    private var modeListener: AutoCloseable? = null
    private fun watchCalls(): AutoCloseable {
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            val listener = android.media.AudioManager.OnModeChangedListener { mode ->
                if (mode == android.media.AudioManager.MODE_IN_CALL || mode == android.media.AudioManager.MODE_IN_COMMUNICATION)
                    releaseVoice(busy = true)
            }
            audio.addOnModeChangedListener(mainExecutor, listener)
            return AutoCloseable { audio.removeOnModeChangedListener(listener) }
        }
        // R also checks MODE_RINGTONE / MODE_IN_CALL in the existing capture watchdog.
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: android.content.Context, intent: android.content.Intent) {
                if (intent.action == android.telephony.TelephonyManager.ACTION_PHONE_STATE_CHANGED &&
                    intent.getStringExtra(android.telephony.TelephonyManager.EXTRA_STATE) !=
                    android.telephony.TelephonyManager.EXTRA_STATE_IDLE) releaseVoice(busy = true)
            }
        }
        androidx.core.content.ContextCompat.registerReceiver(this, receiver,
            android.content.IntentFilter(android.telephony.TelephonyManager.ACTION_PHONE_STATE_CHANGED),
            androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
        return AutoCloseable { unregisterReceiver(receiver) }
    }
    private val recordingListener = object : android.media.AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<android.media.AudioRecordingConfiguration>) {
            if (configs.size > 1 || configs.any { it.isClientSilenced }) releaseVoice(busy = true)
        }
    }
    private val prefListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == VoiceConversation.CONTINUOUS && followUp && !continuous()) cancelSpeech()
    }

    private fun continuous() = voicePrefs.getBoolean(VoiceConversation.CONTINUOUS, true)

    private fun microphoneAccess(manual: Boolean, capturing: Boolean = false): Access {
        val recordings = audio.activeRecordingConfigurations
        return VoiceConversation.access(
            visible = speechSettings?.recognitionEnabled == true && !handoffExitRequested && !handoffInProgress &&
                windowView?.isShown == true && !hiddenForForegroundOperation,
            interactive = getSystemService(PowerManager::class.java).isInteractive,
            locked = getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked,
            calling = (android.os.Build.VERSION.SDK_INT < 31 && audio.mode == android.media.AudioManager.MODE_RINGTONE) ||
                audio.mode == android.media.AudioManager.MODE_IN_CALL ||
                audio.mode == android.media.AudioManager.MODE_IN_COMMUNICATION,
            busy = if (capturing) recordings.size > 1 || recordings.any { it.isClientSilenced }
                else monitoringPlayback || recordings.isNotEmpty(),
            manual = manual,
        )
    }

    private fun canInterrupt() = microphoneAccess(manual = false, capturing = true) == Access.Allowed

    private fun releaseVoice(busy: Boolean = false) {
        microphoneBusy = busy && (microphoneBusy || speechInput.state.value.active || pendingListen?.isActive == true || followUp)
        manualCapture = false
        pendingListen?.cancel()
        endFollowUp()
        stopAutoReading()
        playback.stop()
        speechInput.cancel()
    }

    private fun endFollowUp() {
        quietJob?.cancel()
        quietJob = null
        followUp = false
        detectedSpeech = false
    }

    private fun listenAgain(generation: Long) = whenMicrophoneFree(generation, manual = false) {
        if (!continuous() || checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED) return@whenMicrophoneFree
        startSpeech(manual = false, continuing = true)
    }

    private fun interruptAndListen(manual: Boolean = false) {
        if (playback.state.value.messageId == null ||
            microphoneAccess(manual, capturing = true) == Access.Closed) return
        stopAutoReading()
        playback.stop()
        // 打断只针对播报。运行中的任务仍由停止按钮控制，新说的话留作可确认的草稿。
        val running = activeRunId
        whenMicrophoneFree(entryGeneration, manual, running) {
            startSpeech(manual = manual, interruptedRun = running)
        }
    }

    private fun whenMicrophoneFree(generation: Long, manual: Boolean, interruptedRun: String? = null, listen: () -> Unit) {
        pendingListen?.cancel()
        pendingListen = scope.launch(Dispatchers.Main.immediate) {
            val access = VoiceConversation.awaitMicrophone(probe = {
                if (generation != entryGeneration || (activeRunId != null && activeRunId != interruptedRun) ||
                    playback.state.value.messageId != null ||
                    speechInput.state.value.active) Access.Closed else microphoneAccess(manual)
            })
            if (access == Access.Allowed) listen()
            else if (access == Access.Busy && manual) microphoneBusy = true
        }
    }

    private fun startSpeech(holdToTalk: Boolean = false, manual: Boolean, continuing: Boolean = false,
        interruptedRun: String? = null) {
        if ((activeRunId != null && activeRunId != interruptedRun) ||
            speechSettings?.recognitionEnabled != true || speechInput.state.value.active) return
        entryInputPending = false
        val access = microphoneAccess(manual)
        microphoneBusy = access == Access.Busy
        if (access != Access.Allowed) return
        playback.stop()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            try {
                HarmonySettings.explain(this, "microphone")
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                dismissAndStop()
            } catch (_: RuntimeException) {
                speechState = EtaSpeechState(errorRes = R.string.voice_audio_permission)
            }
            return
        }
        inputFocusRequestKey = -1
        inputText = ""
        updateSoftInput(visible = false)
        windowView?.let { view ->
            (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.hideSoftInputFromWindow(view.windowToken, 0)
            view.clearFocus()
        }
        speechLevel = 0f
        speechHeld = holdToTalk
        manualCapture = manual
        reviewInterruption = interruptedRun != null
        endFollowUp()
        if (continuing) {
            followUp = true
            val generation = entryGeneration
            quietJob = scope.launch(Dispatchers.Main.immediate) {
                delay(VoiceConversation.SILENCE_MS)
                if (followUp && !detectedSpeech && generation == entryGeneration) dismissAndStop()
            }
        }
        speechState = EtaSpeechState(phase = EtaSpeechPhase.STARTING, holdToTalk = holdToTalk)
        speechInput.start(holdToTalk = holdToTalk)
    }

    private fun cancelSpeech() {
        manualCapture = false
        microphoneBusy = false
        pendingListen?.cancel()
        endFollowUp()
        speechInput.cancel()
        speechHeld = false
        speechState = EtaSpeechState()
    }

    private fun switchToKeyboard() {
        cancelSpeech()
        showKeyboard()
    }

    private fun showWindow() {
        if (windowView != null) return
        val generation = entryGeneration
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val view = createComposeView {
            val appearance by remember { AppearanceSettingsRepository.settingsFlow() }
                .collectAsState(initial = AppearanceSettings())
            AgentAppTheme(
                appearance = appearance.copy(themeMode = io.github.mangi.eta.data.model.AppearanceThemeMode.SYSTEM),
                applyInterfaceScale = false,
                couiOverlayHost = false,
            ) {
                // ColorOS 在 Overlay 窗口切换期间可能短暂使用软件画布；RuntimeShader
                // 无法在该画布绘制，因此浮窗统一使用 Miuix 的圆角回退路径。
                CompositionLocalProvider(LocalSquircleEnabled provides false,
                    LocalUriHandler provides overlayUriHandler,
                    LocalSpeechPlayback provides playback,
                    LocalSpeechPlaybackEnabled provides (speechSettings?.let { it.tts != TtsProvider.NONE } == true)) {
                    SpeechPlaybackErrors(playback)
                    val speaking = playback.state.collectAsState().value.messageId != null &&
                        speechSettings?.recognitionEnabled == true
                    EtaVoicePanel(
                        state = uiState.copy(interruptible = speaking, interruptHint = interruptHint),
                        speech = if (microphoneBusy) EtaSpeechState(errorRes = R.string.voice_interruption_microphone_busy) else speechState,
                        recognitionEnabled = speechSettings?.recognitionEnabled,
                        entranceComplete = entryEntranceComplete,
                        onEntranceFinished = {
                            if (generation == entryGeneration && !handoffExitRequested) {
                                entryEntranceComplete = true
                                presentEntryInput()
                            }
                        },
                        onContentReady = {
                            if (generation == entryGeneration && !handoffExitRequested) {
                                entryContentReady = true
                                presentEntryInput()
                            }
                        },
                        onInputFocus = { entryInputPending = false },
                        speechLevel = { speechLevel },
                        onMicrophone = { hold ->
                            pendingListen?.cancel()
                            if (speaking) interruptAndListen(manual = true) else startSpeech(hold, manual = true)
                        },
                        onCancelSpeech = { entryInputPending = false; cancelSpeech() },
                        onFinishSpeech = { speechInput.finish() },
                        onDownloadModel = { speechInput.downloadModel() },
                        onOpenSpeechSettings = {
                            openSpeechSettings(this)
                            dismissAndStop()
                        },
                        onKeyboard = ::switchToKeyboard,
                        input = inputText,
                        inputFocusRequestKey = inputFocusRequestKey,
                        onInputChange = { inputText = it },
                        onSuggestionClick = ::submitPrompt,
                        onSubmit = ::submitInput,
                        onStop = {
                            if (speaking) { stopAutoReading(); playback.stop() }
                            if (!speaking || activeRunId != null) stopCurrentRun()
                        },
                        onClose = ::dismissAndStop,
                        canOpenConversation = activeRunId == null &&
                            uiState.messages.any { message ->
                                message is AgentMessageUi && message.content.isNotBlank()
                            },
                        handoffRunning = handoffInProgress,
                        exitRequested = handoffExitRequested,
                        onExitFinished = { finishDismissal(generation) },
                        onOpenConversation = ::openConversation,
                    )
                }
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            dimAmount = 0f
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            title = "EtaAssistantOverlay"
        }
        runCatching { wm.addView(view, params) }.onFailure { throwable ->
            AndroidAgentLogger.warnThrottled("eta_assistant_overlay_add_failed") {
                "Eta assistant overlay addView failed: type=${throwable.javaClass.simpleName}"
            }
            return
        }
        windowManager = wm
        windowView = view
        windowParams = params
        modeListener = watchCalls()
        audio.registerAudioRecordingCallback(recordingListener, mainHandler)
        voicePrefs.registerOnSharedPreferenceChangeListener(prefListener)
        privacyJob = scope.launch(Dispatchers.Main.immediate) {
            while (windowView === view) {
                delay(100)
                val active = speechInput.state.value.active
                if (active || monitoringPlayback || followUp) {
                    val access = microphoneAccess(manual = active && manualCapture, capturing = true)
                    if (access != Access.Allowed) releaseVoice(busy = access == Access.Busy)
                }
            }
        }
        registerSystemBackCallback(view)
        view.requestFocus()
    }

    private fun createComposeView(content: @Composable () -> Unit): ComposeView =
        ComposeView(this).apply {
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            isFocusableInTouchMode = true
            setViewTreeLifecycleOwner(this@EtaAssistantOverlayService)
            setViewTreeSavedStateRegistryOwner(this@EtaAssistantOverlayService)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent(content)
        }

    private fun registerSystemBackCallback(view: View) {
        unregisterSystemBackCallback()
        closeBack = view.installOverlayBack(::dismissAndStop)
        if (closeBack == null) AndroidAgentLogger.warn("Eta assistant overlay back dispatcher unavailable")
    }

    private fun unregisterSystemBackCallback() {
        closeBack?.close()
        closeBack = null
    }

    private fun showKeyboard(status: EtaVoiceStatus = EtaVoiceStatus.InputRequest) {
        entryInputPending = false
        uiState = uiState.copy(
            phase = EtaVoicePhase.READY,
            status = status,
        )
        updateSoftInput(visible = true)
        inputFocusRequestKey++
    }

    private fun submitInput() {
        val prompt = inputText.trim()
        if (prompt.isBlank() || activeRunId != null) return
        submitPrompt(prompt)
    }

    private fun submitPrompt(prompt: String) = submitPromptInternal(prompt, fromSpeech = false)

    private fun submitPromptInternal(prompt: String, fromSpeech: Boolean) {
        val normalized = prompt.trim()
        if (normalized.isBlank() || activeRunId != null) return
        pendingListen?.cancel()
        microphoneBusy = false
        manualCapture = false
        endFollowUp()
        entryInputPending = false
        inputFocusRequestKey = -1
        speechInput.cancel()
        speechState = EtaSpeechState()
        playback.stop()
        val sessionKey = conversationKey
        val priorHistory = conversationHistory
        val capture = entryScreenContext?.also { entryScreenContext = null }?.takeIf {
            val first = shouldAttachEntryScreenContext(uiState.messages.isNotEmpty(), priorHistory.messages.isNotEmpty())
            if (!first) EtaAssistantScreenContexts.release(it.id)
            first
        }
        inputText = ""
        activeRunId = UUID.randomUUID().toString()
        val runId = activeRunId ?: return
        speakRunId = runId.takeIf { fromSpeech && speechSettings?.autoSpeak == true }
        reading = null
        readingId = null
        uiState = uiState.copy(
            phase = EtaVoicePhase.PROCESSING,
            status = EtaVoiceStatus.Reasoning,
            messages = uiState.messages + UserMessageUi(
                id = "user-$runId",
                content = normalized,
            ),
        )
        updateSoftInput(visible = false)
        runJob = scope.launch {
            val screen = consumeEntryScreenContext(capture)
            val runImages = listOfNotNull(screen.image)
            val config = AgentModelClient.loadConfig()
            val payload = AgentExternalArchivePayload(
                userText = normalized,
                conversationKey = sessionKey,
                title = normalized.take(40),
            )
            val result = runtimeClient.run(
                request = AgentRuntimeWire.RunRequest(
                    runId = runId,
                    prompt = normalized,
                    assistantScreenContext = screen.text,
                    config = config,
                    images = runImages,
                    history = priorHistory.messages,
                    modelSessionId = sessionKey,
                    handoff = AgentRuntimeWire.EntryHandoff(
                        id = "$sessionKey:$runId",
                        source = AgentRuntimeWire.ETA_VOICE_HANDOFF_SOURCE,
                        payload = payload.toJson(),
                        dismissEntrySurfaceOnForegroundOperation = true,
                    ),
                ),
                onEvent = { event -> handleRuntimeEvent(runId, event) },
            )
            val shouldStopAfterResult = withContext(Dispatchers.Main.immediate) {
                if (activeRunId != runId) return@withContext false
                flushPendingDelta(runId)
                activeRunId = null
                runJob = null
                if (result.contextSnapshot != null) {
                    conversationHistory = AssistantTurnHistory(result.contextSnapshot.messages, priorHistory.entryImage ?: screen.image)
                } else if (result.ok) {
                    conversationHistory = priorHistory.append(normalized, screen.image, result.transcript)
                }
                if (result.ok) {
                    uiState = uiState.copy(
                        phase = EtaVoicePhase.READY,
                        status = EtaVoiceStatus.Completed,
                        messages = finishRunMessages(runId, result),
                    )
                } else {
                    uiState = uiState.copy(
                        phase = EtaVoicePhase.ERROR,
                        status = EtaVoiceStatus.Failed(result.error),
                        messages = finishRunMessages(runId, result),
                    )
                }
                if (result.ok) submitReading(runId, uiState.messages, final = true) else stopAutoReading()
                if (!hiddenForForegroundOperation) {
                    updateSoftInput(visible = false)
                }
                hiddenForForegroundOperation
            }
            runtimeClient.ackResult(runId)
            if (shouldStopAfterResult) {
                withContext(Dispatchers.Main.immediate) {
                    if (activeRunId == null) {
                        removeWindow()
                        stopSelf()
                    }
                }
            }
        }.also { job ->
            // 协程尚未进入 snapshot 就被取消时，也要释放这一次唤醒的采集器。
            if (capture != null) job.invokeOnCompletion { EtaAssistantScreenContexts.release(capture.id) }
        }
    }

    private fun handleRuntimeEvent(runId: String, event: AgentEvent) {
        scope.launch(Dispatchers.Main.immediate) {
            if (activeRunId != runId) return@launch
            if (AgentOverlayVisibilityPolicy.shouldDismissEntrySurfaceFor(event)) {
                hideForForegroundOperation()
            }
            if (event is AgentEvent.AssistantBlockDelta) {
                if (event.kind == AgentEvent.AssistantBlockKind.TOOL_CALL || event.delta.isEmpty()) return@launch
                eventCoalescer.append(runId, event)?.let { ready ->
                    uiState = projectRuntimeEvent(runId, ready, uiState)
                }
                if (deltaFlushJob?.isActive != true) {
                    deltaFlushJob = scope.launch(Dispatchers.Main.immediate) {
                        delay(50)
                        deltaFlushJob = null
                        if (activeRunId == runId) flushPendingDelta(runId)
                    }
                }
            } else {
                flushPendingDelta(runId)
                uiState = projectRuntimeEvent(runId, event, uiState)
            }
        }
    }

    private fun flushPendingDelta(runId: String) {
        deltaFlushJob?.cancel()
        deltaFlushJob = null
        eventCoalescer.flush(runId)?.let { event ->
            uiState = projectRuntimeEvent(runId, event, uiState)
        }
    }

    private fun projectRuntimeEvent(
        runId: String,
        event: AgentEvent,
        state: EtaVoiceUiState,
    ): EtaVoiceUiState {
        var messages = runMessageProjector.applyEvent(runId, event, state.messages)
        var status = state.status
        var phase = state.phase
        when (event) {
            is AgentEvent.UserSupplementReceived -> {
                val id = "user-$runId-supplement-${event.index}"
                if (messages.none { it.id == id }) {
                    messages = messages + UserMessageUi(id = id, content = event.text)
                }
            }
            is AgentEvent.ToolStarted -> status = EtaVoiceStatus.RunningTool(event.name)
            is AgentEvent.HostedToolStarted -> status = EtaVoiceStatus.RunningTool(event.name)
            is AgentEvent.RunFailed -> {
                phase = EtaVoicePhase.ERROR
                status = EtaVoiceStatus.Failed(event.reason)
            }
            is AgentEvent.ContextCompaction -> if (!AgentEvent.ContextCompaction.isBackgroundPhase(event.phase)) {
                status = EtaVoiceStatus.Reasoning
            }
            is AgentEvent.ModelRetryScheduled,
            is AgentEvent.ProviderRequestStarted,
            -> status = EtaVoiceStatus.Reasoning
            else -> Unit
        }
        if (event is AgentEvent.RunFailed) stopAutoReading()
        else if (event is AgentEvent.AssistantBlockDelta && event.kind == AgentEvent.AssistantBlockKind.TEXT) {
            submitReading(runId, messages, final = false)
        }
        return state.copy(messages = messages, phase = phase, status = status)
    }

    private fun submitReading(runId: String, messages: List<AgentChatMessageUi>, final: Boolean) {
        val config = speechSettings ?: return
        if (speakRunId != runId || !config.autoSpeak || config.tts == TtsProvider.NONE ||
            hiddenForForegroundOperation || handoffInProgress || handoffExitRequested || windowView?.isShown != true ||
            !getSystemService(PowerManager::class.java).isInteractive) {
            if (speakRunId == runId) stopAutoReading()
            return
        }
        val message = messages.lastOrNull { it is AgentMessageUi && it.id.startsWith("assistant-$runId") } as? AgentMessageUi
        if (message == null) {
            if (final) stopAutoReading()
            return
        }
        if (readingId != message.id) {
            readingId = message.id
            val generation = entryGeneration
            reading = playback.readAsWritten(message.id, config) { listenAgain(generation) }
        }
        reading?.update(message.content, final)
        if (final) speakRunId = null
    }

    private fun stopAutoReading() {
        speakRunId = null
        reading?.cancel()
        reading = null
        readingId = null
    }

    private fun finishRunMessages(
        runId: String,
        result: AgentRuntimeWire.RunResult,
    ): List<AgentChatMessageUi> {
        var messages = runMessageProjector.finalizeText(
            runId,
            runMessageProjector.finalizeThinking(runId, uiState.messages),
        )
        if (!result.ok) {
            messages = runMessageProjector.failRunningTools(
                result.error ?: SYNTHETIC_RUNTIME_FAILED,
                messages,
            )
        }
        val notice = when {
            result.ok && result.content.isBlank() -> SystemNoticeCode.EmptyResult
            !result.ok && (
                result.error == LEGACY_STOPPED_ERROR ||
                    result.error == SYNTHETIC_STOPPED ||
                    result.error == "Stopped" ||
                    result.error == getString(R.string.runtime_err_stopped)
                ) -> SystemNoticeCode.Stopped
            !result.ok -> SystemNoticeCode.RuntimeFailed
            else -> null
        }
        messages = AgentRunMessageProjector.applyResult(
            runId, messages, result.content, notice,
            detail = result.error.takeIf { notice == SystemNoticeCode.RuntimeFailed },
        )
        runMessageProjector.clearRun(runId)
        return messages
    }

    private fun stopCurrentRun() {
        stopAutoReading()
        val runId = activeRunId
        if (runId != null) {
            flushPendingDelta(runId)
            activeRunId = null
            requestRuntimeCancellation(runId)
            runJob?.cancel()
            runJob = null
            uiState = uiState.copy(
                phase = EtaVoicePhase.READY,
                status = EtaVoiceStatus.Stopped,
                messages = runMessageProjector.failRunningTools(
                    SYNTHETIC_STOPPED,
                    runMessageProjector.finalizeText(
                        runId,
                        runMessageProjector.finalizeThinking(runId, uiState.messages),
                    ),
                ),
            )
            runMessageProjector.clearRun(runId)
            updateSoftInput(visible = true)
            inputFocusRequestKey++
        } else {
            dismissAndStop()
        }
    }

    private fun requestRuntimeCancellation(runId: String) {
        runCatching {
            cancellationExecutor.execute { runtimeClient.cancelRun(runId) }
        }
    }

    /**
     * ⑤: 离开半窗不停任务——只清本 overlay 的本地状态，**绝不发 MSG_CANCEL**
     * （不调 requestRuntimeCancellation）。AgentRuntimeClient.run 阻塞在 latch 上、
     * 协程取消不会中断它，所以这次 run 留在 AgentRuntimeService 继续跑完，
     * 进度/结果走通知；用户要停用通知里的「停止」。runJob 不 cancel，让它自然收尾并 ack。
     */
    private fun detachCurrentRun() {
        conversationHistory = AssistantTurnHistory()
        endFollowUp()
        stopAutoReading()
        playback.stop()
        speechInput.cancel()
        speechState = EtaSpeechState()
        val runId = activeRunId ?: return
        flushPendingDelta(runId)
        activeRunId = null
        runJob = null
    }

    private fun updateSoftInput(visible: Boolean) {
        val wm = windowManager ?: return
        val view = windowView ?: return
        val params = windowParams ?: return
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING or
            if (visible) {
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
            } else {
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            }
        runCatching { wm.updateViewLayout(view, params) }
    }

    private fun hideForForegroundOperation(onComplete: ((Boolean) -> Unit)? = null) {
        hiddenForForegroundOperation = true
        EtaVoiceInteractionSession.requestHideForForegroundOperation(this)
        removeWindow(onComplete)
    }

    private fun removeWindow(onComplete: ((Boolean) -> Unit)? = null) {
        microphoneBusy = false
        manualCapture = false
        pendingListen?.cancel()
        if (privacyJob != null) {
            privacyJob?.cancel()
            privacyJob = null
            modeListener?.close()
            modeListener = null
            audio.unregisterAudioRecordingCallback(recordingListener)
            voicePrefs.unregisterOnSharedPreferenceChangeListener(prefListener)
        }
        endFollowUp()
        stopAutoReading()
        entryInputPending = false
        playback.stop()
        speechInput.cancel()
        speechState = EtaSpeechState()
        unregisterSystemBackCallback()
        detachingWindowView?.let { detachingView ->
            onComplete?.let(windowDetachCallbacks::add)
            if (!detachingView.isAttachedToWindow) {
                finishWindowDetach(success = true)
            }
            return
        }

        val view = windowView
        val wm = windowManager
        if (view == null || wm == null || !view.isAttachedToWindow) {
            windowView = null
            windowParams = null
            windowManager = null
            onComplete?.invoke(true)
            return
        }

        onComplete?.let(windowDetachCallbacks::add)
        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = Unit

            override fun onViewDetachedFromWindow(view: View) {
                view.removeOnAttachStateChangeListener(this)
                finishWindowDetach(success = true)
            }
        }
        detachingWindowView = view
        view.addOnAttachStateChangeListener(attachListener)

        val removed = runCatching {
            (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.hideSoftInputFromWindow(view.windowToken, 0)
            wm.removeView(view)
            view.disposeComposition()
            true
        }.getOrElse { throwable ->
            view.removeOnAttachStateChangeListener(attachListener)
            AndroidAgentLogger.warnThrottled("eta_assistant_overlay_remove_failed") {
                "Eta assistant overlay removeView failed: type=${throwable.javaClass.simpleName}"
            }
            false
        }
        if (!removed) {
            finishWindowDetach(success = false)
            return
        }

        windowView = null
        windowParams = null
        windowManager = null
        if (!view.isAttachedToWindow) {
            view.removeOnAttachStateChangeListener(attachListener)
            finishWindowDetach(success = true)
        }
    }

    private fun finishWindowDetach(success: Boolean) {
        detachingWindowView = null
        val callbacks = windowDetachCallbacks.toList()
        windowDetachCallbacks.clear()
        callbacks.forEach { callback -> callback(success) }
    }

    private fun dismissAndStop() {
        if (handoffExitRequested) return
        val generation = entryGeneration
        entryInputPending = false
        EtaAssistantScreenContexts.release(entryScreenContext?.id)
        entryScreenContext = null
        detachCurrentRun()   // ⑤: 关闭/返回半窗也只脱钩，任务后台继续，停止走通知
        handoffExitRequested = true
        releaseWindowInput()
        // Compose 在实际退出动画结束后关闭窗口。兜底只负责无帧/窗口丢失的情况，
        // 并遵守系统动画倍率；不能固定延时截断慢速动画。
        dismissalJob = scope.launch(Dispatchers.Main.immediate) {
            delay((ASSISTANT_EXIT_DURATION_MS * animationScale()).toLong()
                .plus(250L).coerceIn(250L, 3_000L))
            finishDismissal(generation)
        }
    }

    private fun releaseWindowInput() {
        val view = windowView ?: return
        entryInputPending = false
        (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.hideSoftInputFromWindow(view.windowToken, 0)
        view.clearFocus()
        val params = windowParams ?: return
        params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        runCatching { windowManager?.updateViewLayout(view, params) }
    }

    private fun finishDismissal(generation: Long) {
        if (generation != entryGeneration || !handoffExitRequested) return
        // 使动画回调与兜底回调互斥，也防止旧窗口的回调关闭快速重新唤起的新窗口。
        entryGeneration++
        dismissalJob?.cancel()
        dismissalJob = null
        handoffInProgress = false
        val launch = afterDismiss
        afterDismiss = null
        val dismissed = entryGeneration
        removeWindow { removed ->
            if (entryGeneration != dismissed) return@removeWindow
            if (removed) launch?.invoke()
            stopSelf()
        }
    }

    private fun openConversation() {
        if (handoffInProgress || handoffExitRequested || uiState.messages.isEmpty()) return
        val generation = entryGeneration
        handoffInProgress = true
        releaseVoice()
        AndroidAgentLogger.info("Eta assistant handoff requested")
        updateSoftInput(visible = false)
        val intent = Intent(this, MainActivity::class.java)
            .setAction(ACTION_OPEN_CONVERSATION)
            .putExtra(EXTRA_CONVERSATION_KEY, conversationKey)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION,
            )
        val creatorOptions = ActivityOptions.makeBasic().apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                pendingIntentCreatorBackgroundActivityStartMode =
                    if (Build.VERSION.SDK_INT >= 36) {
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
                    } else {
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    }
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            HANDOFF_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            creatorOptions.toBundle(),
        )
        val senderOptions = ActivityOptions.makeBasic().apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                pendingIntentBackgroundActivityStartMode =
                    if (Build.VERSION.SDK_INT >= 36) {
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
                    } else {
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    }
            }
        }
        runCatching { pendingIntent.send(this, 0, null, null, null, null, senderOptions.toBundle()) }
            .onFailure {
                handoffInProgress = false
                AndroidAgentLogger.warn("Eta assistant handoff activity launch failed")
                return
            }
        scope.launch(Dispatchers.Main.immediate) {
            delay(HANDOFF_TIMEOUT_MS)
            if (generation == entryGeneration && handoffInProgress && !handoffExitRequested) {
                AndroidAgentLogger.warn("Eta assistant handoff timed out waiting for chat")
                handoffInProgress = false
            }
        }
    }

    private fun finishHandoff() {
        if (!handoffInProgress) return
        if (handoffExitRequested) return
        AndroidAgentLogger.info("Eta assistant handoff chat ready")
        dismissAndStop()
    }

    internal companion object {
        internal fun shouldAttachEntryScreenContext(hasMessages: Boolean, hasHistory: Boolean) =
            !hasMessages && !hasHistory

        internal suspend fun consumeEntryScreenContext(capture: EtaAssistantScreenContext?): EtaAssistantScreenContext.Snapshot {
            if (capture == null) return EtaAssistantScreenContext.Snapshot()
            return try {
                capture.snapshot()
            } finally {
                EtaAssistantScreenContexts.release(capture.id)
            }
        }

        const val ACTION_SHOW = "io.github.mangi.eta.agent.voice.SHOW"
        const val ACTION_OPEN_CONVERSATION = "io.github.mangi.eta.agent.voice.OPEN_CONVERSATION"
        const val EXTRA_CONVERSATION_KEY = "io.github.mangi.eta.agent.voice.extra.CONVERSATION_KEY"
        private const val EXTRA_SCREEN_CONTEXT_ID = "assistant_screen_context_id"
        private const val ACTION_HANDOFF_READY = "io.github.mangi.eta.agent.voice.HANDOFF_READY"
        private const val HANDOFF_TIMEOUT_MS = 5_000L
        private const val HANDOFF_REQUEST_CODE = 0x455441
        private const val LEGACY_STOPPED_ERROR = "已停止"
        private const val SYNTHETIC_STOPPED = "eta_status:stopped"
        private const val SYNTHETIC_RUNTIME_FAILED = "eta_status:runtime_failed"
        private const val FOREGROUND_DISMISS_TIMEOUT_MS = 2_000L
        private val mainHandler = Handler(Looper.getMainLooper())

        @Volatile
        private var activeService: EtaAssistantOverlayService? = null

        /**
         * Eta 自己拥有入口浮层，直接关闭并等待具体 View detach；不能按包名猜测，
         * 因为入口、Runtime 与结果浮层都属于同一个包。
         */
        fun dismissForForegroundOperation(context: Context): Boolean {
            val service = activeService
            if (service == null) {
                EtaVoiceInteractionSession.requestHideForForegroundOperation(context)
                return true
            }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                service.hideForForegroundOperation()
                return service.windowView == null && service.detachingWindowView == null
            }

            val completed = CountDownLatch(1)
            val dismissed = AtomicBoolean(false)
            mainHandler.post {
                val current = activeService
                if (current == null) {
                    EtaVoiceInteractionSession.requestHideForForegroundOperation(context)
                    dismissed.set(true)
                    completed.countDown()
                } else if (current !== service) {
                    completed.countDown()
                } else {
                    current.hideForForegroundOperation { success ->
                        dismissed.set(success)
                        completed.countDown()
                    }
                }
            }
            return try {
                completed.await(FOREGROUND_DISMISS_TIMEOUT_MS, TimeUnit.MILLISECONDS) &&
                    dismissed.get()
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                false
            }
        }

        fun show(context: Context, screenContextId: String?) {
            context.applicationContext.startService(
                Intent(context.applicationContext, EtaAssistantOverlayService::class.java)
                    .setAction(ACTION_SHOW)
                    .putExtra(EXTRA_SCREEN_CONTEXT_ID, screenContextId),
            )
        }

        fun dismiss(context: Context) {
            // Home/系统返回也走同一退出动画；stopService 会立刻销毁 Compose、跳过过渡。
            val service = activeService ?: return
            if (Looper.myLooper() == Looper.getMainLooper()) service.dismissAndStop()
            else mainHandler.post { if (activeService === service) service.dismissAndStop() }
        }

        fun notifyHandoffReady(context: Context) {
            context.applicationContext.startService(
                Intent(context.applicationContext, EtaAssistantOverlayService::class.java)
                    .setAction(ACTION_HANDOFF_READY),
            )
        }
    }
}

/** 首轮截图仅随当前浮窗历史留在内存；追问和持久会话沿用已脱敏的原话、图片占位与回答。 */
internal class AssistantTurnHistory(
    val messages: List<AgentModelClient.ConversationMessage> = emptyList(),
    val entryImage: AgentModelClient.ModelImage? = null,
) {
    fun append(
        prompt: String,
        image: AgentModelClient.ModelImage?,
        transcript: List<AgentModelClient.ConversationMessage>,
    ) = AssistantTurnHistory(
        messages + AgentModelClient.buildUserHistoryMessage(prompt, listOfNotNull(image)) + transcript,
        entryImage ?: image,
    )
}

/** 服务窗口内只跳到浏览器、邮件草稿或拨号盘，绝不直接发送或拨出。 */
internal class AssistantOverlayUriHandler(
    private val dismiss: (() -> Unit) -> Unit,
    private val startActivity: (Intent) -> Unit,
    private val onFailed: () -> Unit,
) : UriHandler {
    override fun openUri(uri: String) {
        val raw = uri.trim()
        if (raw.isEmpty() || raw.any { it.isWhitespace() || it.isISOControl() }) return
        val target = raw.toUri().normalizeScheme()
        val intent = when (target.scheme) {
            "https", "http" -> {
                if (target.host.isNullOrBlank() || target.userInfo != null) return
                Intent(Intent.ACTION_VIEW, target).addCategory(Intent.CATEGORY_BROWSABLE)
            }
            "mailto", "tel" -> {
                if (!target.isOpaque || target.schemeSpecificPart.isNullOrBlank()) return
                Intent(if (target.scheme == "tel") Intent.ACTION_DIAL else Intent.ACTION_SENDTO, target)
            }
            else -> return
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        dismiss {
            try {
                startActivity(intent)
            } catch (_: RuntimeException) {
                onFailed()
            }
        }
    }
}
