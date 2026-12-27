package io.github.mangi.eta.agent.voice

import android.os.Build
import android.os.SystemClock
import android.speech.SpeechRecognizer
import kotlinx.coroutines.TimeoutCancellationException
import android.content.Context
import io.github.mangi.eta.R
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.data.model.AsrProvider
import io.github.mangi.eta.data.model.SpeechCredentials
import io.github.mangi.eta.data.model.SpeechSettings
import io.github.mangi.eta.data.provider.SpeechModelCatalog
import io.github.mangi.eta.data.repository.SpeechSettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

internal data class SpeechInputState(
    val phase: EtaSpeechPhase = EtaSpeechPhase.IDLE,
    val preview: String = "",
    val level: Float = 0f,
    val progress: String = "",
    val error: String? = null,
    val systemIssue: EtaSpeechIssue? = null,
    val configureAvailable: Boolean = false,
    val downloadAvailable: Boolean = false,
    /** 系统识别服务都用不了，但有应用能弹出系统的「说话」输入框，可以退一步用它。 */
    val systemDialogAvailable: Boolean = false,
    /** 上游：输入栏长按话筒进入按住说话，松手直接发送。 */
    val holdToTalk: Boolean = false,
) {
    val active: Boolean get() = phase != EtaSpeechPhase.IDLE
}

internal class SpeechInputController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val automaticEndpoint: Boolean = false,
    private val beforeCapture: () -> Unit = {},
    private val afterCapture: () -> Unit = {},
    private val refiner: SpeechTranscriptRefiner = SpeechTranscriptRefiner(),
    private val onResult: (String) -> Unit,
    /** 按住说话识别完成后直接交给这里发送；为空时和轻点听写一样走 [onResult]。 */
    private val onHoldResult: ((String) -> Unit)? = null,
) {
    private val mutableState = MutableStateFlow(SpeechInputState())
    val state = mutableState.asStateFlow()
    private var generation = 0L
    private var finishRequested = false
    private var pendingSystemResult: String? = null
    private var job: Job? = null
    private var delivery: Job? = null
    private var pauseJob: Job? = null
    private var recorder: SpeechRecorder? = null
    private var system: EtaSpeechInput? = null
    private var lease: SpeechAudioLease? = null
    private var capturing = false
    private var autoSubmit = false
    private var refineTranscript = false

    /**
     * [holdToTalk] 表示用户按住说话：松手才结束，期间的停顿不会自动发送。
     * 停顿自动发送只对构造时声明 [automaticEndpoint] 的入口生效，聊天听写始终等待用户确认。
     */
    fun start(settings: SpeechSettings? = null, credentials: SpeechCredentials? = null, holdToTalk: Boolean = false) {
        cancel()
        val session = generation
        mutableState.value = SpeechInputState(
            phase = EtaSpeechPhase.STARTING,
            progress = AppStrings.get(R.string.voice_i18n_progress_connecting, "正在连接"),
            holdToTalk = holdToTalk,
        )
        job = scope.launch(Dispatchers.Main.immediate) {
            try {
                val rawConfig = settings ?: SpeechSettingsRepository.settings()
                if (!rawConfig.recognitionEnabled) return@launch
                val rawSecrets = credentials ?: if (rawConfig.asr == AsrProvider.SYSTEM || rawConfig.asr == AsrProvider.BOUND) SpeechCredentials()
                    else SpeechSettingsRepository.credentials(context)
                // 上游 3.4.4：DeepSeek 语音未单独填 Key 时，沿用模型服务里配置的 DeepSeek Key。
                val (config, secrets) = if (rawConfig.asr == AsrProvider.BOUND) rawConfig to rawSecrets
                    else SpeechSettingsRepository.resolveDeepSeekFallback(rawConfig, rawSecrets)
                validateSpeechSettings(config, secrets, synthesis = false)
                // Fail before taking microphone focus if a saved provider was removed or disabled.
                if (config.asr == AsrProvider.BOUND) boundSpeechConnection(config.asrBinding, synthesis = false)
                lease = SpeechAudioLease(context) { cancel() }.also { it.acquire(playback = false) }
                val endpointSilenceMs = if (automaticEndpoint && !holdToTalk) config.autoSendSilenceMs else 0
                autoSubmit = endpointSilenceMs > 0
                val pause = VoicePause(endpointSilenceMs)
                if (autoSubmit) pauseJob = scope.launch(Dispatchers.Main.immediate) {
                    while (generation == session) {
                        kotlinx.coroutines.delay(50)
                        val capture = mutableState.value
                        if (capture.phase == EtaSpeechPhase.IDLE || capture.phase == EtaSpeechPhase.RECOGNIZING) break
                        if (capture.phase == EtaSpeechPhase.LISTENING) {
                            val now = SystemClock.elapsedRealtime()
                            pause.update(now, capture.level, capture.preview)
                            if (pause.complete(now)) { finish(); break }
                        }
                    }
                }
                val serviceSilence = pause.duration("，")
                refineTranscript = config.refineTranscript
                if (config.asr == AsrProvider.SYSTEM) {
                    startSystem(session, serviceSilence, config.systemRecognizer.ifBlank { null })
                    awaitCancellation()
                } else {
                    val audio = SpeechRecorder()
                    recorder = audio
                    fun update(transform: (SpeechInputState) -> SpeechInputState) {
                        scope.launch(Dispatchers.Main.immediate) {
                            if (generation == session) mutableState.value = transform(mutableState.value)
                        }
                    }
                    val text = coroutineScope {
                        var recording: Job? = null
                        val begin = {
                            if (recording == null) {
                                beforeCapture()
                                capturing = true
                                recording = launch {
                                    try {
                                        audio.record(
                                            onReady = { update { it.copy(phase = EtaSpeechPhase.LISTENING,
                                                progress = if (it.holdToTalk) AppStrings.get(R.string.voice_i18n_progress_hold_to_talk, "松开发送，移出取消") else AppStrings.get(R.string.voice_i18n_progress_listening_tap_done, "正在聆听，点击完成结束")) } },
                                            onLevel = { level -> update { it.copy(level = level) } },
                                        )
                                    } finally {
                                        if (generation == session) releaseCapture()
                                    }
                                    update { it.copy(phase = EtaSpeechPhase.RECOGNIZING, level = 0f,
                                        progress = if (it.holdToTalk) AppStrings.get(R.string.voice_i18n_progress_recognizing_and_sending, "正在识别并发送") else AppStrings.get(R.string.voice_i18n_progress_recognizing, "正在识别")) }
                                }
                            }
                            Unit
                        }
                        try {
                            if (SpeechModelCatalog.asrCapabilities(config.asr).streaming) {
                                recognizeSpeechStream(config, secrets, audio.frames, begin,
                                    onPreview = { preview -> update { it.copy(preview = preview) } },
                                    onEndpoint = { audio.finish() }, endpointSilenceMs = serviceSilence)
                            } else {
                                begin()
                                val wav = withTimeout(65_000) { collectSpeechAudio(audio.frames) }
                                recognizeSpeechFile(context, config, secrets, wav) { progress ->
                                    update { it.copy(phase = EtaSpeechPhase.RECOGNIZING, progress = progress) }
                                }
                            }
                        } finally {
                            audio.cancel()
                            recording?.cancel()
                        }
                    }
                    if (text.isBlank()) throw SpeechFailure(SpeechErrorCode.NO_SPEECH, AppStrings.get(R.string.voice_i18n_no_speech_recognized, "没有识别到语音，请重试"))
                    val final = refined(session, text)
                    if (generation == session) complete(final)
                }
            } catch (error: Exception) {
                if (error is CancellationException && error !is TimeoutCancellationException) throw error
                if (generation == session) {
                    val failure = error.speechFailure()
                    AndroidAgentLogger.warn("Eta speech recognition failed: code=${failure.code} type=${error.javaClass.simpleName}")
                    cancel()
                    mutableState.value = SpeechInputState(
                        error = failure.userMessage,
                        configureAvailable = failure.code == SpeechErrorCode.CONFIGURATION ||
                            failure.code == SpeechErrorCode.CREDENTIALS,
                    )
                }
            } finally {
                if (generation == session) cancel()
            }
        }
    }

    /** 系统识别结果从回调到达，纠错需要挂起，因此在会话自身的协程外单独交付。 */
    private fun deliver(session: Long, text: String) {
        if (!refineTranscript) { complete(text); return }
        pendingSystemResult = null
        finishRequested = true
        lease?.close(); lease = null
        delivery = scope.launch(Dispatchers.Main.immediate) {
            val final = refined(session, text)
            if (generation == session) complete(final)
        }
    }

    /** 交付识别结果：按住说话时直接发送（[onHoldResult]），否则填进输入框（[onResult]）。 */
    private fun complete(text: String) {
        val holdMode = mutableState.value.holdToTalk
        cancel()
        val hold = onHoldResult
        if (holdMode && hold != null) hold(text) else onResult(text)
    }

    /** 纠错失败不影响交付；只有纠错仍属于当前会话时才展示进度。 */
    private suspend fun refined(session: Long, text: String): String {
        if (!refineTranscript || generation != session) return text
        mutableState.value = mutableState.value.copy(
            phase = EtaSpeechPhase.RECOGNIZING,
            preview = text,
            progress = AppStrings.get(R.string.voice_i18n_progress_refining, "正在校对"),
            level = 0f,
        )
        return try {
            refiner.refine(text)
        } catch (error: Exception) {
            if (error is CancellationException && error !is TimeoutCancellationException) throw error
            val failure = error.speechFailure()
            AndroidAgentLogger.warn("Eta speech refine skipped: code=${failure.code} type=${error.javaClass.simpleName}")
            text
        }
    }

    private fun startSystem(session: Long, endpointSilenceMs: Int, preferredService: String?) {
        fun update(transform: (SpeechInputState) -> SpeechInputState) {
            if (generation == session) mutableState.value = transform(mutableState.value)
        }
        system = EtaSpeechInput(context,
            onListening = { update { it.copy(phase = EtaSpeechPhase.LISTENING, progress = AppStrings.get(R.string.voice_progress_listening, "正在聆听")) } },
            onRecognizing = { update { it.copy(phase = EtaSpeechPhase.RECOGNIZING, progress = AppStrings.get(R.string.voice_i18n_progress_recognizing, "正在识别")) } },
            onLevel = { level -> update { it.copy(level = level) } },
            onPartial = { text -> update { it.copy(preview = text) } },
            onResult = { text ->
                if (generation == session) {
                    if (autoSubmit || finishRequested) deliver(session, text)
                    else {
                        pendingSystemResult = text
                        lease?.close(); lease = null
                        update { it.copy(phase = EtaSpeechPhase.LISTENING, preview = text, progress = AppStrings.get(R.string.voice_progress_done_tap_insert, "识别完成，点击完成插入"), level = 0f) }
                    }
                }
            },
            onError = { issue ->
                if (generation == session) { lease?.close(); lease = null }
                val unusable = issue.kind == EtaSpeechIssueKind.NO_SERVICE ||
                    issue.kind == EtaSpeechIssueKind.SERVICE_TIMEOUT ||
                    issue.errorCode == SpeechRecognizer.ERROR_CLIENT ||
                    (Build.VERSION.SDK_INT >= 31 && issue.errorCode == SpeechRecognizer.ERROR_SERVER_DISCONNECTED)
                update { SpeechInputState(error = context.getString(speechIssueMessage(issue)), systemIssue = issue,
                    downloadAvailable = issue.kind == EtaSpeechIssueKind.DOWNLOAD_AVAILABLE,
                    systemDialogAvailable = unusable && SystemSpeechRecognizer.dialogAvailable(context)) }
            },
            onDownloadStatus = { status -> update {
                SpeechInputState(progress = context.getString(when (status) {
                    EtaSpeechDownloadStatus.DOWNLOADING -> R.string.voice_model_downloading
                    EtaSpeechDownloadStatus.SCHEDULED -> R.string.voice_model_scheduled
                    EtaSpeechDownloadStatus.READY -> R.string.voice_model_ready
                    EtaSpeechDownloadStatus.FAILED -> R.string.voice_model_download_failed
                }), downloadAvailable = status == EtaSpeechDownloadStatus.FAILED)
            } },
            completeSilenceMs = endpointSilenceMs.takeIf { it > 0 },
            preferredService = preferredService,
        ).also { it.start() }
    }

    fun finish() {
        if (!mutableState.value.active) return
        pendingSystemResult?.let { text -> deliver(generation, text); return }
        if (finishRequested) return
        finishRequested = true
        if (mutableState.value.phase == EtaSpeechPhase.STARTING) { cancel(); return }
        // stopListening may synchronously deliver an error/result. Publish the waiting
        // state first so a terminal callback cannot be overwritten with a phantom busy state.
        val progressText = if (mutableState.value.holdToTalk) {
            AppStrings.get(R.string.voice_i18n_progress_recognizing_and_sending, "正在识别并发送")
        } else {
            AppStrings.get(R.string.voice_i18n_progress_recognizing, "正在识别")
        }
        mutableState.value = mutableState.value.copy(phase = EtaSpeechPhase.RECOGNIZING, progress = progressText, level = 0f)
        recorder?.finish()
        system?.finish()
    }

    fun downloadModel() { system?.downloadModel() }

    fun cancel() {
        generation++
        pauseJob?.cancel(); pauseJob = null
        finishRequested = false
        autoSubmit = false
        refineTranscript = false
        pendingSystemResult = null
        // 先取消识别协程，避免关闭录音通道被当作正常录音完成而提交请求（上游修复）。
        job?.cancel(); job = null
        recorder?.cancel(); recorder = null
        releaseCapture()
        system?.cancel(); system = null
        delivery?.cancel(); delivery = null
        lease?.close(); lease = null
        mutableState.value = SpeechInputState()
    }

    /** 系统「说话」输入框带回来的文字：和轻点听写一样填进输入框，不自动发送。 */
    fun acceptDialogResult(text: String) {
        cancel()
        text.trim().takeIf(String::isNotEmpty)?.let(onResult)
    }

    private fun releaseCapture() {
        if (capturing) afterCapture()
        capturing = false
    }
}
