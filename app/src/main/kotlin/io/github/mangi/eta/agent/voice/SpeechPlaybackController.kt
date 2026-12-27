package io.github.mangi.eta.agent.voice

import kotlinx.coroutines.TimeoutCancellationException
import android.content.Context
import io.github.mangi.eta.R
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.data.model.TtsProvider
import io.github.mangi.eta.data.model.SpeechCredentials
import io.github.mangi.eta.data.model.SpeechSettings
import io.github.mangi.eta.data.repository.SpeechSettingsRepository
import java.io.Closeable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

internal data class SpeechPlaybackState(
    val messageId: String? = null, val loading: Boolean = false, val error: String? = null,
    val sentence: SpokenSentence? = null,
)

internal class SpeechPlaybackController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val beforePlayback: () -> Unit = {},
    private val interruptOnScreenOff: Boolean = true,
    private val afterPlayback: () -> Unit = {},
    private val synthesize: suspend (SpeechSettings, SpeechCredentials, String, (ByteArray) -> Unit) -> Unit = ::synthesizeSpeech,
    /** 整篇单会话流式合成；为 null 时只用逐段请求。 */
    private val streamSynthesize: (suspend (SpeechSettings, SpeechCredentials, List<String>, (ByteArray) -> Unit) -> Unit)? = ::streamSpeech,
    private val createOutput: () -> SpeechAudioOutput = ::SpeechPcmOutput,
) {
    private val mutableState = MutableStateFlow(SpeechPlaybackState())
    val state = mutableState.asStateFlow()
    private var job: Job? = null
    private var generation = 0L
    private var output: SpeechAudioOutput? = null
    private var lease: SpeechAudioLease? = null
    private var playbackActive = false

    fun speak(messageId: String, text: String, settings: SpeechSettings? = null, credentials: SpeechCredentials? = null) {
        stop()
        start(messageId, text, settings, credentials)
    }

    private var stream: Channel<SpokenSentence>? = null
    private var readerJob: Job? = null

    /** 同一轮的增量共用租约、输出和预取队列。停止后旧的订阅不能重启播放。 */
    inner class Reading internal constructor(
        private val messageId: String,
        private val settings: SpeechSettings,
        private val credentials: SpeechCredentials?,
        private val finished: () -> Unit,
    ) {
        private val splitter = SpokenSentences()
        private val session = generation
        private var submitted = false

        // 每次送进来的是同一回答的完整前缀。解析慢于模型时只需处理最新一份。
        private val updates = Channel<Pair<String, Boolean>>(Channel.CONFLATED)

        init {
            readerJob = scope.launch(Dispatchers.Main.immediate) {
                for ((text, final) in updates) {
                    val sentences = withContext(Dispatchers.Default) { splitter.feed(text, final) }
                    if (session != generation) break
                    if (sentences.isNotEmpty() && !submitted) {
                        submitted = true
                        val input = Channel<SpokenSentence>(Channel.UNLIMITED)
                        stream = input
                        start(messageId, "", settings, credentials, input, finished)
                    }
                    for (part in sentences) stream?.trySend(part)
                    if (final) {
                        stream?.close()
                        break
                    }
                }
            }
        }

        fun update(text: String, final: Boolean) {
            if (session != generation) return
            updates.trySend(text to final)
            if (final) updates.close()
        }

        fun cancel() { if (session == generation) stop() }
    }

    fun readAsWritten(
        messageId: String, settings: SpeechSettings, credentials: SpeechCredentials? = null,
        finished: () -> Unit = {},
    ): Reading {
        stop()
        return Reading(messageId, settings, credentials, finished)
    }

    private fun start(
        messageId: String, text: String, settings: SpeechSettings?, credentials: SpeechCredentials?,
        incoming: ReceiveChannel<SpokenSentence>? = null, finished: () -> Unit = {},
    ) {
        val session = generation
        mutableState.value = SpeechPlaybackState(messageId, loading = true)
        job = scope.launch(Dispatchers.Main.immediate) {
            try {
                lease = SpeechAudioLease(context, interruptOnScreenOff) { stop() }.also { it.acquire(playback = false) }
                val rawConfig = settings ?: SpeechSettingsRepository.settings()
                val rawSecrets = credentials ?: if (rawConfig.tts == TtsProvider.BOUND) SpeechCredentials() else SpeechSettingsRepository.credentials(context)
                val (config, secrets) = if (rawConfig.tts == TtsProvider.BOUND) rawConfig to rawSecrets
                    else SpeechSettingsRepository.resolveDeepSeekFallback(rawConfig, rawSecrets)
                validateSpeechSettings(config, secrets, synthesis = true)
                val readable = if (incoming != null) "" else withContext(Dispatchers.Default) { SpeechText.readable(text) }
                if (incoming == null && readable.isBlank()) {
                    throw SpeechFailure(
                        SpeechErrorCode.NO_SPEECH,
                        AppStrings.get(R.string.voice_i18n_playback_no_readable_text, "这条消息没有可朗读的正文"),
                    )
                }
                if (readable.length > 30_000) {
                    throw SpeechFailure(
                        SpeechErrorCode.CONFIGURATION,
                        AppStrings.get(R.string.voice_i18n_playback_text_too_long, "正文过长，请选择较短的回答朗读"),
                    )
                }
                lease?.requestPlaybackFocus { beforePlayback(); playbackActive = true }
                val player = createOutput()
                output = player
                playChunks(config, secrets, SpeechText.chunks(readable), player, incoming) { part ->
                    if (session == generation) mutableState.value = SpeechPlaybackState(messageId, sentence = part)
                }
                player.finish()
                withTimeout(180_000) { while (!player.drained()) delay(20) }
                if (session == generation) {
                    stop()
                    finished()
                }
            } catch (error: Exception) {
                if (error is CancellationException && error !is TimeoutCancellationException) throw error
                if (session == generation) {
                    val failure = error.speechFailure()
                    AndroidAgentLogger.warn("Eta speech playback failed: code=${failure.code} type=${error.javaClass.simpleName}")
                    stop()
                    mutableState.value = SpeechPlaybackState(error = failure.userMessage)
                }
            } finally {
                if (session == generation) stop()
            }
        }
    }

    /**
     * 合成按网络速度下载，播放按实时速度写入音轨，两者经队列解耦。若在合成回调里直接写音轨，
     * 读流会被播放节奏拖住，服务端也会长时间等待客户端读取。
     *
     * 优先把整篇放进一个流式合成会话，音频是一条连续的流，整体只在首尾淡入淡出。
     * 流式会话在出声前失败（例如账号未开通实时模型、自定义地址不支持 WebSocket）时，
     * 回落到逐段请求：最多领先播放 [PREFETCH_CHUNKS] 段，接缝处由 [SpeechSegmentFade] 淡入淡出。
     * 已经出声后再失败则直接报错，不从头重读。
     */
    private suspend fun playChunks(
        config: SpeechSettings,
        secrets: SpeechCredentials,
        chunks: List<String>,
        player: SpeechAudioOutput,
        incoming: ReceiveChannel<SpokenSentence>?,
        onFirstAudio: (SpokenSentence?) -> Unit,
    ) = coroutineScope {
        val queue = Channel<SpeechQueueItem>(Channel.UNLIMITED)
        val ahead = Semaphore(PREFETCH_CHUNKS)
        launch {
            try {
                var streamed = false
                val stream = streamSynthesize
                if (incoming != null) {
                    for (part in incoming) {
                        queue.send(SpeechQueueItem.Sentence(part))
                        for (chunk in SpeechText.chunks(part.text)) {
                            ahead.acquire()
                            synthesize(config, secrets, chunk) { bytes -> queue.trySend(SpeechQueueItem.Audio(bytes)) }
                            queue.send(SpeechQueueItem.ChunkEnd)
                        }
                    }
                    streamed = true
                } else if (stream != null && supportsSpeechSession(config)) {
                    try {
                        ahead.acquire()
                        stream(config, secrets, chunks) { bytes ->
                            streamed = true
                            queue.trySend(SpeechQueueItem.Audio(bytes))
                        }
                        queue.send(SpeechQueueItem.ChunkEnd)
                        streamed = true
                    } catch (error: Exception) {
                        if (error is CancellationException && error !is TimeoutCancellationException) throw error
                        val failureCode = error.speechFailure().code
                        if (streamed || failureCode in NON_FALLBACK_STREAM_ERRORS) throw error
                        AndroidAgentLogger.warn("Eta speech stream unavailable, using segments: code=$failureCode")
                        ahead.release()
                    }
                }
                if (!streamed) for (chunk in chunks) {
                    ahead.acquire()
                    synthesize(config, secrets, chunk) { bytes -> queue.trySend(SpeechQueueItem.Audio(bytes)) }
                    queue.send(SpeechQueueItem.ChunkEnd)
                }
                queue.close()
            } catch (error: Throwable) {
                // 合成超时是 CancellationException，子协程以它结束不会取消父作用域，必须经队列交给播放端。
                queue.close(error)
            }
        }
        val marks = Channel<Pair<Long, SpokenSentence>>(Channel.UNLIMITED)
        if (incoming != null) launch {
            for ((frame, part) in marks) {
                withTimeout(180_000) { while (isActive && player.position() < frame) delay(16) }
                onFirstAudio(part)
            }
        }
        withContext(Dispatchers.IO) {
            var announced = false
            var pending: SpokenSentence? = null
            var frames = 0L
            val fade = SpeechSegmentFade()
            // 音轨写满时 write 会休眠重试；可中断才能让宿主取消立即结束这里，随后关闭音轨。
            suspend fun play(bytes: ByteArray) {
                if (bytes.isEmpty()) return
                pending?.let { marks.send(frames to it); pending = null }
                runInterruptible { player.write(bytes) }
                frames += bytes.size / 2
            }
            for (item in queue) when (item) {
                is SpeechQueueItem.Sentence -> pending = item.part
                is SpeechQueueItem.Audio -> {
                    if (!announced && incoming == null) {
                        announced = true
                        withContext(Dispatchers.Main.immediate) { onFirstAudio(null) }
                    }
                    play(fade.write(item.bytes))
                }
                SpeechQueueItem.ChunkEnd -> {
                    play(fade.end())
                    if (incoming != null) player.startAvailable()
                    ahead.release()
                }
            }
            marks.close()
        }
    }

    /** 只持有当前音轨。旧探测结束时，无法碰到下一条语音。 */
    fun interruptionProbe(messageId: String): VoicePauseProbe? =
        if (state.value.messageId == messageId && !state.value.loading) output?.let(::VoicePauseProbe) else null

    fun stop() {
        generation++
        readerJob?.cancel()
        readerJob = null
        stream?.cancel()
        stream = null
        output?.close(); output = null
        job?.cancel(); job = null
        lease?.close(); lease = null
        if (playbackActive) afterPlayback()
        playbackActive = false
        mutableState.value = SpeechPlaybackState()
    }
}

private sealed interface SpeechQueueItem {
    class Audio(val bytes: ByteArray) : SpeechQueueItem
    class Sentence(val part: SpokenSentence) : SpeechQueueItem
    data object ChunkEnd : SpeechQueueItem
}

private const val PREFETCH_CHUNKS = 2
private val NON_FALLBACK_STREAM_ERRORS = setOf(
    SpeechErrorCode.AUTHENTICATION,
    SpeechErrorCode.CONFIGURATION,
    SpeechErrorCode.CREDENTIALS,
    SpeechErrorCode.RATE_LIMITED,
)

internal interface SpeechAudioOutput : Closeable {
    fun write(bytes: ByteArray)
    fun finish()
    fun pauseForSpeech(): Boolean = false
    fun resumeAfterSpeech() = Unit
    fun startAvailable() = Unit
    fun position(): Long = Long.MAX_VALUE
    fun drained(): Boolean
}
