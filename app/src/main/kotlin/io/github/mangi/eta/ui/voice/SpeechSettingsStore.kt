package io.github.mangi.eta.ui.voice

import kotlinx.coroutines.TimeoutCancellationException
import android.content.Context
import io.github.mangi.eta.agent.voice.BoundSpeechChoice
import io.github.mangi.eta.agent.voice.boundSpeechChoices
import io.github.mangi.eta.agent.voice.boundSpeechUnavailable
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.model.AsrProvider
import io.github.mangi.eta.data.model.TtsProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.voice.SpeechInputController
import io.github.mangi.eta.agent.voice.SpeechFailure
import io.github.mangi.eta.agent.voice.speechFailure
import io.github.mangi.eta.agent.voice.SpeechPlaybackController
import io.github.mangi.eta.agent.voice.fetchAccountVoices
import io.github.mangi.eta.data.model.SpeechCredentialField
import io.github.mangi.eta.data.model.SpeechCredentials
import io.github.mangi.eta.data.model.SpeechSettings
import io.github.mangi.eta.data.provider.AccountVoice
import io.github.mangi.eta.data.provider.SpeechModelCatalog
import io.github.mangi.eta.data.repository.SpeechCredentialsUnavailable
import io.github.mangi.eta.data.repository.SpeechSettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 单个子页面的语音配置：进入页面时加载，改了就生效（和其他设置一样，21 号 B3）。
 * 每次修改停 [AUTOSAVE_DELAY_MS] 后先按页面自己的校验检查、再整体落盘；输入密钥时连续打字只存一次。
 * 离开页面时还没落盘的修改马上写进去。校验不通过的修改不存，并在页面底部说明原因。
 */
internal class SpeechSettingsStore(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    var settings by mutableStateOf(SpeechSettings())
        private set
    var credentials by mutableStateOf(SpeechCredentials())
        private set
    var loaded by mutableStateOf(false)
        private set
    var boundInputs by mutableStateOf(emptyList<BoundSpeechChoice>())
        private set
    var boundOutputs by mutableStateOf(emptyList<BoundSpeechChoice>())
        private set
    var hasProviderDeepSeekKey by mutableStateOf(false)
        private set
    private var credentialsEdited = false
    /** 有还没落盘的修改。 */
    private var dirty = false
    private var pending: Job? = null
    /** 页面自己的校验（识别 / 播报 / 不校验），由 [SpeechSaveBlock] 登记。 */
    var validator: () -> Unit = {}
    var saving by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var messageIsError by mutableStateOf(false)
        private set

    var showAccountVoiceSheet by mutableStateOf(false)
        private set
    var accountVoices by mutableStateOf<List<AccountVoice>>(emptyList())
        private set
    var accountVoicesLoading by mutableStateOf(false)
        private set
    var accountVoicesError by mutableStateOf<String?>(null)
        private set
    var accountVoicePickCount by mutableIntStateOf(0)
        private set

    private var accountVoicesJob: Job? = null
    private var accountVoicesGeneration = 0L
    private var accountVoicesProvider: TtsProvider? = null

    val recognition = SpeechInputController(context, scope, onResult = {
        message = context.getString(R.string.speech_test_result, it)
        messageIsError = false
    })
    val playback = SpeechPlaybackController(context, scope)

    init {
        scope.launch {
            try {
                // 上一页退出时的修改可能还在写，先读会看到旧值，再改别的还会把旧值存回去。
                leaving?.join()
                settings = SpeechSettingsRepository.settings()
                val providers = ProviderRepository.allProviders()
                boundInputs = providers.flatMap { boundSpeechChoices(it, false) }
                boundOutputs = providers.flatMap { boundSpeechChoices(it, true) }
                hasProviderDeepSeekKey = SpeechSettingsRepository.deepSeekProviderCredentials() != null
                try {
                    credentials = SpeechSettingsRepository.credentials(context)
                } catch (_: SpeechCredentialsUnavailable) {
                    message = context.getString(R.string.speech_credentials_lost)
                    messageIsError = true
                }
                loaded = true
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                message = context.getString(R.string.speech_load_failed)
                messageIsError = true
            }
        }
    }

    fun edit(value: SpeechSettings) {
        val providerChanged = value.tts != settings.tts
        val connectionChanged = value.minimaxTts.baseUrl != settings.minimaxTts.baseUrl ||
            value.geminiTts.baseUrl != settings.geminiTts.baseUrl
        stop()
        if (providerChanged || connectionChanged) {
            clearAccountVoices()
        }
        settings = value
        message = null
        scheduleSave()
    }

    fun credential(field: SpeechCredentialField, value: String) {
        stop()
        if (field == SpeechCredentialField.MINIMAX_TTS || field == SpeechCredentialField.GEMINI_TTS) {
            clearAccountVoices()
        }
        credentials = credentials.withValue(field, value)
        credentialsEdited = true
        message = null
        scheduleSave()
    }

    private fun scheduleSave() {
        if (!loaded) return
        dirty = true
        pending?.cancel()
        pending = scope.launch {
            delay(AUTOSAVE_DELAY_MS)
            persist()
        }
    }

    /** 离开页面时把还没落盘的修改写进去；页面的协程这时已经取消，所以用独立的作用域。 */
    fun flush() {
        pending?.cancel()
        if (!loaded || !dirty) return
        val config = settings
        val secrets = credentials
        val withCredentials = credentialsEdited
        if (runCatching { validator() }.isFailure) return
        dirty = false
        val previous = leaving
        leaving = CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            previous?.join()
            runCatching {
                if (withCredentials) SpeechSettingsRepository.saveCredentials(context, secrets)
                SpeechSettingsRepository.save(config)
            }
        }
    }

    fun validateBinding(synthesis: Boolean) {
        val missing = if (synthesis) {
            settings.tts == TtsProvider.BOUND && boundOutputs.none { it.binding == settings.ttsBinding }
        } else {
            settings.recognitionEnabled && settings.asr == AsrProvider.BOUND && boundInputs.none { it.binding == settings.asrBinding }
        }
        if (missing) throw boundSpeechUnavailable()
    }

    fun openAccountVoices() {
        showAccountVoiceSheet = true
        if (accountVoicesProvider == settings.tts && accountVoices.isNotEmpty() && accountVoicesError == null) {
            return
        }
        refreshAccountVoices()
    }

    fun refreshAccountVoices() {
        accountVoicesJob?.cancel()
        val generation = ++accountVoicesGeneration
        val snapshotSettings = settings
        val snapshotCredentials = credentials
        accountVoicesLoading = true
        accountVoicesError = null
        accountVoicesJob = scope.launch {
            try {
                val voices = fetchAccountVoices(snapshotSettings, snapshotCredentials)
                if (generation != accountVoicesGeneration) return@launch
                accountVoices = voices
                accountVoicesProvider = snapshotSettings.tts
                accountVoicesError = null
            } catch (error: Exception) {
                if (error is CancellationException && error !is TimeoutCancellationException) {
                    throw error
                }
                if (generation != accountVoicesGeneration) return@launch
                accountVoicesError = error.speechFailure().userMessage
            } finally {
                if (generation == accountVoicesGeneration) {
                    accountVoicesLoading = false
                }
            }
        }
    }

    fun dismissAccountVoices() {
        accountVoicesJob?.cancel()
        accountVoicesJob = null
        accountVoicesGeneration++
        accountVoicesLoading = false
        showAccountVoiceSheet = false
    }

    fun selectAccountVoice(voiceId: String) {
        edit(SpeechModelCatalog.withVoice(settings, settings.tts, voiceId.trim()))
        accountVoicePickCount++
        dismissAccountVoices()
    }

    private fun clearAccountVoices() {
        accountVoicesJob?.cancel()
        accountVoicesJob = null
        accountVoicesGeneration++
        accountVoices = emptyList()
        accountVoicesProvider = null
        accountVoicesLoading = false
        accountVoicesError = null
    }

    fun stop() {
        recognition.cancel()
        playback.stop()
        accountVoicesJob?.cancel()
        accountVoicesJob = null
        accountVoicesLoading = false
    }

    private suspend fun persist() {
        if (!loaded || !dirty) return
        val config = settings
        val secrets = credentials
        try {
            validator()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            val reason = (error as? SpeechFailure)?.userMessage
                ?: context.getString(R.string.speech_save_retry)
            message = context.getString(R.string.speech_save_failed, reason)
            messageIsError = true
            return
        }
        saving = true
        try {
            if (credentialsEdited) {
                SpeechSettingsRepository.saveCredentials(context, secrets)
                if (credentials === secrets) credentialsEdited = false
            }
            SpeechSettingsRepository.save(config)
            dirty = settings !== config || credentials !== secrets
            message = context.getString(R.string.speech_saved)
            messageIsError = false
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            val reason = (error as? SpeechFailure)?.userMessage
                ?: context.getString(R.string.speech_save_retry)
            message = context.getString(R.string.speech_save_failed, reason)
            messageIsError = true
        } finally {
            saving = false
        }
    }

    private companion object {
        const val AUTOSAVE_DELAY_MS = 600L

        /** 最近一次退出页面时的写盘。只在主线程读写。 */
        var leaving: Job? = null
    }
}
