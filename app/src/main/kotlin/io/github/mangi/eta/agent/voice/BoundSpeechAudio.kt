package io.github.mangi.eta.agent.voice

import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.ProviderUrls
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.data.model.*
import java.util.Base64
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

private const val TRANSCRIBE = "Transcribe the spoken words verbatim in their original language. Return only the transcript."

internal fun openAiTranscriptionRequest(connection: BoundSpeechConnection, wav: ByteArray): Request {
    val body = MultipartBody.Builder().setType(MultipartBody.FORM)
        .addFormDataPart("model", connection.choice.model)
        .addFormDataPart("file", "speech.wav", wav.toRequestBody("audio/wav".toMediaType()))
        .build()
    return Request.Builder().url(connection.base + "/audio/transcriptions")
        .header("Authorization", "Bearer " + connection.key.trim()).post(body).build()
}

internal fun openAiSpeechRequest(connection: BoundSpeechConnection, text: String): Request {
    val body = JSONObject().put("model", connection.choice.model).put("input", text)
        .put("voice", "alloy").put("response_format", "pcm")
    return SpeechHttp.jsonRequest(connection.base + "/audio/speech", connection.key, body).build()
}

internal suspend fun recognizeBoundSpeech(settings: SpeechSettings, wav: ByteArray): String {
    val connection = boundSpeechConnection(settings.asrBinding, synthesis = false)
    val base = connection.base
    val key = connection.key
    val model = connection.choice.model
    return when (connection.choice.api) {
        BoundSpeechApi.DEEPSEEK -> recognizeDeepSeekSpeech(DeepSeekAsrConfig(base.removeSuffix("/v1")), key, wav)
        BoundSpeechApi.MIMO -> recognizeMimoSpeech(settings.mimoAsr.copy(baseUrl = base), key, wav)
        BoundSpeechApi.QWEN -> recognizeQwenShortAudio(settings.copy(qwenAsr = QwenSpeechConfig(baseUrl = base.removeSuffix("/compatible-mode/v1"))), SpeechCredentials(qwenAsr = key), wav)
        BoundSpeechApi.OPENAI_AUDIO -> SpeechHttp.json(openAiTranscriptionRequest(connection, wav)).getString("text").trim()
        BoundSpeechApi.OPENAI_CHAT -> {
            val content = JSONArray().put(JSONObject().put("type", "text").put("text", TRANSCRIBE))
                .put(JSONObject().put("type", "input_audio").put("input_audio", JSONObject().put("format", "wav").put("data", Base64.getEncoder().encodeToString(wav))))
            val body = JSONObject().put("model", model).put("modalities", JSONArray().put("text"))
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
            SpeechHttp.json(SpeechHttp.jsonRequest(ProviderUrls.openAiChatCompletionsUrl(base), key, body).build())
                .getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim()
        }
        BoundSpeechApi.GEMINI -> {
            val parts = JSONArray().put(JSONObject().put("text", TRANSCRIBE)).put(JSONObject().put("inlineData",
                JSONObject().put("mimeType", "audio/wav").put("data", Base64.getEncoder().encodeToString(wav))))
            val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            val endpoint = ProviderUrls.geminiModelsUrl(base).toHttpUrl().newBuilder().addPathSegment(model.removePrefix("models/") + ":generateContent").build()
            val request = Request.Builder().url(endpoint).header("x-goog-api-key", key.trim())
                .post(body.toString().toRequestBody("application/json".toMediaType())).build()
            val result = SpeechHttp.json(request).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
            (0 until result.length()).joinToString("") { i -> result.getJSONObject(i).optString("text") }.trim()
        }
        BoundSpeechApi.MINIMAX -> throw boundSpeechUnavailable()
    }
}

internal suspend fun synthesizeBoundSpeech(settings: SpeechSettings, text: String, onAudio: (ByteArray) -> Unit) {
    val connection = boundSpeechConnection(settings.ttsBinding, synthesis = true)
    val base = connection.base
    val key = connection.key
    val model = connection.choice.model
    when (connection.choice.api) {
        BoundSpeechApi.DEEPSEEK -> synthesizeDeepSeek(settings.deepseekTts.copy(baseUrl = base.removeSuffix("/v1")), key, text, onAudio)
        BoundSpeechApi.MIMO -> synthesizeMimo(settings.mimoTts.copy(baseUrl = base), key, text, onAudio)
        BoundSpeechApi.QWEN -> synthesizeSpeech(settings.copy(tts = TtsProvider.QWEN, qwenTts = QwenSpeechConfig(baseUrl = base.removeSuffix("/compatible-mode/v1"))), SpeechCredentials(qwenTts = key), text, onAudio)
        BoundSpeechApi.GEMINI -> synthesizeGemini(settings.geminiTts.copy(baseUrl = base.removeSuffix("/v1beta"), model = GeminiTtsModel.entries.first { it.apiId == model }), key, text, onAudio)
        BoundSpeechApi.MINIMAX -> synthesizeMiniMax(settings.minimaxTts.copy(baseUrl = base.removeSuffix("/v1"), model = MiniMaxTtsModel.entries.first { it.apiId == model }), key, text, onAudio)
        BoundSpeechApi.OPENAI_AUDIO -> {
            SpeechHttp.read(openAiSpeechRequest(connection, text)) { response ->
                val type = response.body.contentType()
                if (type?.subtype !in setOf("pcm", "wav", "wave", "x-wav", "octet-stream")) throw invalidBoundAudio()
                val audio = SpeechSegmentAudio(onAudio)
                val buf = ByteArray(8192)
                val input = response.body.byteStream()
                while (true) {
                    val count = input.read(buf)
                    if (count < 0) break
                    audio.write(buf.copyOf(count))
                }
                audio.end(true)
            }
        }
        BoundSpeechApi.OPENAI_CHAT -> {
            val messages = JSONArray().put(JSONObject().put("role", "system").put("content", "Read the user's text aloud verbatim."))
                .put(JSONObject().put("role", "user").put("content", text))
            val body = JSONObject().put("model", model).put("messages", messages).put("modalities", JSONArray().put("text").put("audio"))
                .put("audio", JSONObject().put("voice", "alloy").put("format", "pcm16"))
            SpeechHttp.read(SpeechHttp.jsonRequest(ProviderUrls.openAiChatCompletionsUrl(base), key, body).build()) { response ->
                val source = response.body.source()
                if (source.request(12L * 1024 * 1024 + 1)) throw invalidBoundAudio()
                val data = JSONObject(source.readUtf8()).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getJSONObject("audio").getString("data")
                val audio = SpeechSegmentAudio(onAudio)
                audio.write(Base64.getDecoder().decode(data))
                audio.end(true)
            }
        }
    }
}

private fun invalidBoundAudio() = SpeechFailure(SpeechErrorCode.PROTOCOL,
    AppStrings.get(R.string.voice_i18n_audio_format_or_length_invalid, "语音音频格式或长度无效"))
