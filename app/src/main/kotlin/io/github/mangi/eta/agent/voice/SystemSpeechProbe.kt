package io.github.mangi.eta.agent.voice

import io.github.mangi.eta.core.catchUnlessCancelled
import io.github.mangi.eta.core.compat.activitiesCompat
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/**
 * 设置页的「检测识别服务」：把手机上能找到的识别服务逐个试一遍，看它肯不肯为 PANG 开始听。
 * 每个服务一开始听就马上取消，不录内容。国内机型自带的服务常常只给自家应用用，
 * 这里把每个服务实际的反应原样记下来，用户可以直接选能用的那个，也可以把结果复制出来。
 */
internal object SystemSpeechProbe {
    enum class Outcome {
        /** 开始听了：能用。 */
        Ready,
        /** 拒绝 PANG（多半只给自家应用用，或缺麦克风权限）。 */
        Refused,
        /** 正忙（别的应用在用它）。 */
        Busy,
        /** 不支持当前语言或缺语言包。 */
        Language,
        /** 需要联网但连不上。 */
        Network,
        /** 拿不到麦克风。 */
        Audio,
        /** 连不上或报了别的错。 */
        Failed,
        /** 几秒内没有任何反应。 */
        Silent,
    }

    data class Result(
        val label: String,
        /** 用来固定选它的 ComponentName；系统离线识别为 null。 */
        val key: String?,
        val system: Boolean,
        val outcome: Outcome,
        val code: Int?,
        val elapsedMs: Long,
    )

    data class Report(
        val device: String,
        val micGranted: Boolean,
        /** 系统设置里的默认识别服务。 */
        val defaultService: String?,
        /** 能弹出系统「说话」输入框的应用。 */
        val dialogApps: List<String>,
        val results: List<Result>,
    ) {
        /** 复制给开发者看的纯文本。 */
        fun text(): String = buildString {
            appendLine(device)
            appendLine("mic=${if (micGranted) "granted" else "denied"}")
            appendLine("default=${defaultService ?: "-"}")
            appendLine("dialog=${dialogApps.ifEmpty { listOf("-") }.joinToString()}")
            if (results.isEmpty()) appendLine("services=none")
            results.forEach { result ->
                append("- ").append(result.label)
                result.key?.let { append(" [").append(it).append(']') }
                if (result.system) append(" system")
                append(": ").append(result.outcome.name)
                result.code?.let { append(" code=").append(it) }
                append(' ').append(result.elapsedMs).appendLine("ms")
            }
        }.trimEnd()
    }

    /** 错误码归类。还没开始听就报「没听到」也算服务能用：它已经在听了。 */
    fun outcomeOf(code: Int): Outcome = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> Outcome.Ready
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> Outcome.Refused
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> Outcome.Busy
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> Outcome.Language
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> Outcome.Network
        SpeechRecognizer.ERROR_AUDIO -> Outcome.Audio
        else -> Outcome.Failed
    }

    /** 逐个试；[onProgress] 报告正在试第几个（从 1 起）和总数。必须在主线程调用。 */
    suspend fun run(context: Context, onProgress: (Int, Int) -> Unit = { _, _ -> }): Report {
        val app = context.applicationContext
        val candidates = catchUnlessCancelled { SystemSpeechRecognizer.candidates(app) }.getOrDefault(emptyList())
        val onDevice = android.os.Build.VERSION.SDK_INT >= 33 && catchUnlessCancelled { android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(app) }.getOrDefault(false)
        val sources = candidates.map { Triple(it.label, SystemSpeechRecognizer.Source(it.component), it) } +
            if (onDevice) listOf(Triple(ON_DEVICE, SystemSpeechRecognizer.Source(null), null)) else emptyList()
        val micGranted = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val results = sources.mapIndexed { index, (label, source, candidate) ->
            onProgress(index + 1, sources.size)
            val started = SystemClock.elapsedRealtime()
            val (outcome, code) = probe(app, source)
            Result(label, candidate?.key, candidate?.system == true, outcome, code, SystemClock.elapsedRealtime() - started)
        }
        return Report(
            device = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT})",
            micGranted = micGranted,
            defaultService = catchUnlessCancelled { Settings.Secure.getString(app.contentResolver, "voice_recognition_service") }.getOrNull(),
            dialogApps = dialogApps(app),
            results = results,
        )
    }

    private suspend fun probe(context: Context, source: SystemSpeechRecognizer.Source): Pair<Outcome, Int?> {
        val handler = Handler(Looper.getMainLooper())
        var recognizer: SpeechRecognizer? = null
        fun release() {
            val previous = recognizer ?: return
            recognizer = null
            // 在回调里直接 destroy 有的服务会崩，放到下一轮主线程。
            handler.post {
                runCatching { previous.cancel() }
                runCatching { previous.destroy() }
            }
        }
        val answer = withTimeoutOrNull(PROBE_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                fun done(outcome: Outcome, code: Int?) {
                    if (!continuation.isActive) return
                    release()
                    continuation.resume(outcome to code)
                }
                continuation.invokeOnCancellation { handler.post { release() } }
                val created = try {
                    SystemSpeechRecognizer.create(context, source)
                } catch (error: RuntimeException) {
                    done(if (error is SecurityException) Outcome.Refused else Outcome.Failed, null)
                    return@suspendCancellableCoroutine
                }
                recognizer = created
                try {
                    created.setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) = done(Outcome.Ready, null)
                        override fun onBeginningOfSpeech() = done(Outcome.Ready, null)
                        override fun onError(error: Int) = done(outcomeOf(error), error)
                        override fun onRmsChanged(rmsdB: Float) = Unit
                        override fun onBufferReceived(buffer: ByteArray?) = Unit
                        override fun onEndOfSpeech() = Unit
                        override fun onResults(results: Bundle?) = done(Outcome.Ready, null)
                        override fun onPartialResults(partialResults: Bundle?) = Unit
                        override fun onEvent(eventType: Int, params: Bundle?) = Unit
                    })
                    created.startListening(
                        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1),
                    )
                } catch (error: RuntimeException) {
                    done(if (error is SecurityException) Outcome.Refused else Outcome.Failed, null)
                }
            }
        }
        if (answer == null) release()
        return answer ?: (Outcome.Silent to null)
    }

    private fun dialogApps(context: Context): List<String> = runCatching {
        context.packageManager.activitiesCompat(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH),
            PackageManager.MATCH_DEFAULT_ONLY,
        ).mapNotNull { it.activityInfo }
            .filter { it.packageName != context.packageName && it.exported }
            .map { "${it.packageName}/${it.name.substringAfterLast('.')}" }
            .distinct()
    }.getOrDefault(emptyList())

    /** 报告里系统离线识别的名字；界面上换成本地化文案。 */
    const val ON_DEVICE = "on_device"
    private const val PROBE_TIMEOUT_MS = 5_000L
}
