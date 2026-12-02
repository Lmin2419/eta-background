package io.github.mangi.eta.agent.voice

import android.app.Application
import io.github.mangi.eta.data.model.*
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.ui.app.DeviceModeScreens
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MultipartBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BoundSpeechTest {
    private val provider = OpenAiCompatibleProviderSetting(
        id = "saved", name = "My gateway", baseUrl = "https://speech.example/gateway/v1", apiKey = "test-fixture",
        models = listOf(
            Model("in", "whisper-1", "Transcriber"), Model("out", "tts-1-hd", "Reader"),
            Model("chat", "plain", "Chat"), Model("off", "tts-1", "Disabled", isEnabled = false),
            Model("both", "audio-chat", "Voice", inputModalities = listOf("audio"), outputModalities = listOf("audio")),
        ),
    )

    @Test fun listsOnlySupportedDirectionAndKeepsApiSeparateFromTheSavedModel() {
        val inputs = boundSpeechChoices(provider, false)
        val outputs = boundSpeechChoices(provider, true)
        assertEquals(listOf(null, "in", "both"), inputs.map { it.binding.modelId })
        assertEquals(listOf(null, "out", "both"), outputs.map { it.binding.modelId })
        assertEquals(BoundSpeechApi.OPENAI_CHAT, inputs.last().api)
        assertEquals("tts-1-hd", outputs[1].model)
        assertFalse(outputs.any { it.label.contains(provider.apiKey) })
        assertTrue(boundSpeechChoices(provider.copy(isEnabled = false), false).isEmpty())
        assertTrue(boundSpeechChoices(provider.copy(apiKey = ""), true).isEmpty())
        assertTrue(boundSpeechChoices(provider.copy(baseUrl = "http://speech.example"), true).isEmpty())
    }

    @Test fun vendorSpeechApiIsAvailableWithOnlyABoundChatAccount() {
        val ds = provider.copy(baseUrl = "https://api.deepseek.com", models = listOf(Model("text", "text-only", "Chat")))
        assertEquals(BoundSpeechApi.DEEPSEEK, boundSpeechChoices(ds, false).single().api)
        assertNull(boundSpeechChoices(ds, true).single().binding.modelId)
    }

    @Test fun inputAndPlaybackSendTheChosenModelToTheSavedApiAddress() {
        val input = BoundSpeechConnection(boundSpeechChoices(provider, false)[1], provider.baseUrl, provider.apiKey)
        val req = openAiTranscriptionRequest(input, byteArrayOf(1, 2, 3))
        assertEquals("https://speech.example/gateway/v1/audio/transcriptions", req.url.toString())
        val fields = req.body as MultipartBody
        val model = Buffer().also { fields.part(0).body.writeTo(it) }.readUtf8()
        assertEquals("whisper-1", model)
        val output = BoundSpeechConnection(boundSpeechChoices(provider, true)[1], provider.baseUrl, provider.apiKey)
        val speech = openAiSpeechRequest(output, "test utterance")
        assertEquals("https://speech.example/gateway/v1/audio/speech", speech.url.toString())
        val body = JSONObject(Buffer().also { speech.body!!.writeTo(it) }.readUtf8())
        assertEquals("tts-1-hd", body.getString("model"))
        assertEquals("pcm", body.getString("response_format"))
        assertEquals("Bearer test-fixture", req.header("Authorization"))
        assertEquals(req.header("Authorization"), speech.header("Authorization"))
    }

    @Test fun runtimeResolvesTheSavedAccountAgainAfterAKeyChangeOrRemoval() = runBlocking {
        DeviceModeScreens.initEnvironment()
        val saved = ProviderRepository.addProvider(provider.copy(id = "bound-speech-runtime"))
        val binding = SpeechBinding(saved.id, "out")
        try {
            assertEquals("tts-1-hd", boundSpeechConnection(binding, true).choice.model)
            ProviderRepository.updateProvider(provider.copy(id = saved.id, apiKey = "rotated-fixture"))
            assertEquals("rotated-fixture", boundSpeechConnection(binding, true).key)
            ProviderRepository.deleteProvider(saved.id)
            val missing = runCatching { boundSpeechConnection(binding, true) }.exceptionOrNull()
            assertEquals(SpeechErrorCode.CONFIGURATION, (missing as SpeechFailure).code)
        } finally {
            ProviderRepository.deleteProvider(saved.id)
        }
    }

    @Test fun savesIndependentReferencesAndDecodesExistingPreferences() {
        val config = SpeechSettings(asr = AsrProvider.BOUND, tts = TtsProvider.BOUND,
            asrBinding = SpeechBinding("saved", "in"), ttsBinding = SpeechBinding("other"))
        val data = Json.encodeToString(SpeechSettings.serializer(), config)
        assertFalse(data.contains("test-fixture"))
        assertFalse(data.contains("speech.example"))
        assertEquals(config, Json.decodeFromString<SpeechSettings>(data))
        val existing = Json.decodeFromString<SpeechSettings>("""{"asr":"SYSTEM","tts":"NONE"}""")
        assertNull(existing.asrBinding)
        assertNull(existing.ttsBinding)
        assertEquals(TtsProvider.NONE, existing.tts)
    }
}
