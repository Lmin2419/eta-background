package io.github.mangi.eta.agent.voice

import io.github.mangi.eta.R
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.data.model.*
import io.github.mangi.eta.data.provider.SpeechModelCatalog
import io.github.mangi.eta.data.provider.ProviderSourceRegistry
import io.github.mangi.eta.data.repository.ProviderRepository
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal enum class BoundSpeechApi { OPENAI_AUDIO, OPENAI_CHAT, DEEPSEEK, MIMO, QWEN, GEMINI, MINIMAX }

internal data class BoundSpeechChoice(
    val binding: SpeechBinding,
    val label: String,
    val api: BoundSpeechApi,
    val model: String,
)

internal fun boundSpeechChoices(provider: ProviderSetting, synthesis: Boolean): List<BoundSpeechChoice> {
    val url = provider.baseUrl.trim().toHttpUrlOrNull() ?: return emptyList()
    if (!provider.isEnabled || provider.authMode != ProviderAuthModes.API_KEY || provider.apiKey.isBlank() ||
        !url.isHttps || url.username.isNotEmpty() || url.password.isNotEmpty() || url.query != null || url.fragment != null) return emptyList()
    val source = ProviderSourceRegistry.resolve(provider)
    val api = when (source) {
        ProviderSourceTypes.DEEPSEEK -> BoundSpeechApi.DEEPSEEK
        ProviderSourceTypes.MIMO -> BoundSpeechApi.MIMO
        ProviderSourceTypes.BAILIAN -> BoundSpeechApi.QWEN
        ProviderSourceTypes.GEMINI -> if (provider is GeminiProviderSetting && !provider.isVertexAi) BoundSpeechApi.GEMINI else return emptyList()
        ProviderSourceTypes.MINIMAX -> if (synthesis) BoundSpeechApi.MINIMAX else return emptyList()
        ProviderSourceTypes.OPENAI, ProviderSourceTypes.CUSTOM -> if (provider is OpenAiCompatibleProviderSetting) BoundSpeechApi.OPENAI_AUDIO else return emptyList()
        else -> return emptyList()
    }
    val companion = when (api) {
        BoundSpeechApi.DEEPSEEK -> if (synthesis) "TTS API" else "ASR API"
        BoundSpeechApi.MIMO -> if (synthesis) "mimo-v2.5-tts" else "mimo-v2.5-asr"
        BoundSpeechApi.QWEN -> if (synthesis) "qwen3-tts-flash" else "qwen3-asr-flash"
        BoundSpeechApi.GEMINI -> if (synthesis) DEFAULT_GEMINI_TTS_MODEL_ID else null
        BoundSpeechApi.MINIMAX -> DEFAULT_MINIMAX_TTS_MODEL_ID
        BoundSpeechApi.OPENAI_AUDIO -> if (synthesis) "tts-1" else "whisper-1"
        BoundSpeechApi.OPENAI_CHAT -> null
    }
    return buildList {
        if (companion != null) add(BoundSpeechChoice(SpeechBinding(provider.id), "${provider.name} · API · $companion", api, companion))
        for (model in provider.models.filter { it.isEnabled }) {
            val id = model.modelId
            val modalities = if (synthesis) model.outputModalities else model.inputModalities
            val audio = modalities.any { it.equals("audio", ignoreCase = true) }
            val route = when (api) {
                BoundSpeechApi.OPENAI_AUDIO -> when {
                    synthesis && (id == "tts-1" || id == "tts-1-hd" || id.startsWith("gpt-4o-mini-tts")) -> api
                    !synthesis && (id == "whisper-1" || id == "gpt-transcribe" || ("transcribe" in id && id.startsWith("gpt-") && "diarize" !in id)) -> api
                    audio && provider is OpenAiCompatibleProviderSetting &&
                        provider.endpointMode == OpenAiEndpointMode.CHAT_COMPLETIONS -> BoundSpeechApi.OPENAI_CHAT
                    else -> null
                }
                BoundSpeechApi.GEMINI -> if ((!synthesis && audio) || (synthesis && SpeechModelCatalog.ttsPresets(TtsProvider.GEMINI).any { it.id == id })) api else null
                BoundSpeechApi.MINIMAX -> if (SpeechModelCatalog.ttsPresets(TtsProvider.MINIMAX).any { it.id == id }) api else null
                else -> api.takeIf { id == companion && api != BoundSpeechApi.DEEPSEEK }
            } ?: continue
            add(BoundSpeechChoice(SpeechBinding(provider.id, model.id), "${provider.name} · ${model.displayName.ifBlank { id }}", route, id))
        }
    }
}

internal fun boundSpeechUnavailable() = SpeechFailure(SpeechErrorCode.CONFIGURATION,
    AppStrings.get(R.string.speech_bound_unavailable, "请选择已绑定且支持这项语音功能的服务或模型"))

internal class BoundSpeechConnection(val choice: BoundSpeechChoice, val base: String, val key: String)

internal suspend fun boundSpeechConnection(binding: SpeechBinding?, synthesis: Boolean): BoundSpeechConnection {
    val provider = binding?.let { ProviderRepository.providerById(it.providerId) } ?: throw boundSpeechUnavailable()
    val choice = boundSpeechChoices(provider, synthesis).firstOrNull { it.binding == binding } ?: throw boundSpeechUnavailable()
    return BoundSpeechConnection(choice, speechBaseUrl(provider.baseUrl), provider.apiKey)
}
