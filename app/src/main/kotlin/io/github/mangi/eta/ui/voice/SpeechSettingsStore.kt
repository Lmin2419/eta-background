package io.github.mangi.eta.ui.voice

import android.content.Context
import io.github.mangi.eta.agent.voice.BoundSpeechChoice
import io.github.mangi.eta.agent.voice.boundSpeechChoices
import io.github.mangi.eta.agent.voice.boundSpeechUnavailable
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.model.AsrProvider
import io.github.mangi.eta.data.model.TtsProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.voice.SpeechFailure
import io.github.mangi.eta.agent.voice.SpeechInputController
import io.github.mangi.eta.agent.voice.SpeechPlaybackController
import io.github.mangi.eta.data.model.SpeechCredentialField
import io.github.mangi.eta.data.model.SpeechCredentials
import io.github.mangi.eta.data.model.SpeechSettings
import io.github.mangi.eta.data.repository.SpeechCredentialsUnavailable
import io.github.mangi.eta.data.repository.SpeechSettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 单个子页面的语音配置草稿：进入页面时加载，编辑只改内存，点击保存先执行页面自己的
 * 校验再整体落盘。跨页面不共享草稿，未保存的修改离开页面即丢弃。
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
    var saving by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var messageIsError by mutableStateOf(false)
        private set
    val recognition = SpeechInputController(context, scope, onResult = {
        message = context.getString(R.string.speech_test_result, it)
        messageIsError = false
    })
    val playback = SpeechPlaybackController(context, scope)

    init {
        scope.launch {
            try {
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
        stop()
        settings = value
        message = null
    }

    fun credential(field: SpeechCredentialField, value: String) {
        stop()
        credentials = credentials.withValue(field, value)
        credentialsEdited = true
        message = null
    }

    fun validateBinding(synthesis: Boolean) {
        val missing = if (synthesis) {
            settings.tts == TtsProvider.BOUND && boundOutputs.none { it.binding == settings.ttsBinding }
        } else {
            settings.recognitionEnabled && settings.asr == AsrProvider.BOUND && boundInputs.none { it.binding == settings.asrBinding }
        }
        if (missing) throw boundSpeechUnavailable()
    }

    fun stop() {
        recognition.cancel()
        playback.stop()
    }

    /** [validate] 由页面按自己的方向提供（识别 / 播报 / 不校验），校验失败即中断保存。 */
    fun save(validate: () -> Unit) {
        if (!loaded || saving) return
        val config = settings
        val secrets = credentials
        stop()
        try {
            validate()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            val reason = (error as? SpeechFailure)?.userMessage
                ?: context.getString(R.string.speech_save_retry)
            message = context.getString(R.string.speech_save_failed, reason)
            messageIsError = true
            return
        }
        saving = true
        scope.launch {
            try {
                if (credentialsEdited) {
                    SpeechSettingsRepository.saveCredentials(context, secrets)
                    if (credentials === secrets) credentialsEdited = false
                }
                SpeechSettingsRepository.save(config)
                message = context.getString(
                    if (settings === config && credentials === secrets) {
                        R.string.speech_saved
                    } else {
                        R.string.speech_saved_with_pending
                    },
                )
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
    }
}
