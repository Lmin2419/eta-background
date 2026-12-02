package io.github.mangi.eta.ui.app

import android.app.Application
import android.view.PixelCopy
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.data.model.*
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.SpeechSettingsRepository
import io.github.mangi.eta.ui.voice.SpeechRecognitionScreen
import io.github.mangi.eta.ui.voice.SpeechSynthesisScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BoundSpeechScreenTest {
    @Test fun eachSpeechPageDisplaysItsOwnSavedSelection() {
        DeviceModeScreens.initEnvironment()
        val provider = OpenAiCompatibleProviderSetting("voice-demo", "我的语音服务", "https://voice.example/v1",
            apiKey = "test-fixture", models = listOf(Model("input-demo", "whisper-1", "语音转写"), Model("output-demo", "tts-1", "朗读")))
        val original = runBlocking { SpeechSettingsRepository.settings() }
        try {
            runBlocking {
                ProviderRepository.addProvider(provider)
                SpeechSettingsRepository.save(original.copy(asr = AsrProvider.BOUND, tts = TtsProvider.BOUND,
                    asrBinding = SpeechBinding(provider.id, "input-demo"), ttsBinding = SpeechBinding(provider.id, "output-demo")))
            }
            for (synthesis in listOf(false, true)) {
                val selected = if (synthesis) "我的语音服务 · 朗读" else "我的语音服务 · 语音转写"
                val shot = DeviceModeScreens.capture(if (synthesis) "bound-speech-output" else "bound-speech-input",
                    deviceMode = false, act = { panel ->
                        fun visible() = panel.nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
                        val deadline = System.nanoTime() + 8_000_000_000L
                        while (selected !in visible() && System.nanoTime() < deadline) panel.advance(3)
                        assertTrue("Missing saved voice selection in " + visible(), selected in visible())
                        assertFalse(visible().any { it.contains("test-fixture") })
                    }) {
                    DeviceModeScreens.SettingsProviders {
                        if (synthesis) SpeechSynthesisScreen({}) else SpeechRecognitionScreen({}, {})
                    }
                }
                assertEquals(PixelCopy.SUCCESS, shot.result)
                shot.bitmap.recycle()
            }
        } finally {
            runBlocking {
                SpeechSettingsRepository.save(original)
                ProviderRepository.deleteProvider(provider.id)
            }
        }
    }
}
