package io.github.mangi.eta.agent.voice

import android.app.Application
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.mangi.eta.agent.overlay.journeySheet
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w384dp-h600dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VoiceJourneyTest {
    @Test fun light() = journey(false)
    @Test fun dark() = journey(true)

    private fun journey(dark: Boolean) {
        DeviceModeScreens.initEnvironment()
        val name = if (dark) "-dark" else "-light"
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var entrance by mutableStateOf(false)
        var exit by mutableStateOf(false)
        var state by mutableStateOf(EtaVoiceUiState())
        var input by mutableStateOf("")
        var phase by mutableStateOf(EtaSpeechPhase.LISTENING)
        var handoff by mutableStateOf(false)
        var level by mutableFloatStateOf(0f)
        var visible by mutableStateOf(false)
        var closed = false
        val panel = Stage3TestPanel(host.get(), dark = dark, reduceMotion = false) {
            Box(Modifier.fillMaxSize().background(if (dark) Color(0xFF353639) else Color(0xFFE0E4EC)))
            if (visible) EtaVoicePanel(speechLevel = { level }, state = state, input = input,
                speech = EtaSpeechState(phase = phase), recognitionEnabled = true,
                entranceComplete = entrance, onEntranceFinished = { entrance = true }, onContentReady = {},
                onInputFocus = {}, onMicrophone = {}, onCancelSpeech = {}, onFinishSpeech = {}, onDownloadModel = {},
                onOpenSpeechSettings = {}, onKeyboard = {}, inputFocusRequestKey = -1,
                canOpenConversation = state.messages.isNotEmpty(), handoffRunning = handoff, exitRequested = exit,
                onExitFinished = { closed = true }, onInputChange = {}, onSuggestionClick = {}, onSubmit = {},
                onStop = {}, onClose = {}, onOpenConversation = {})
        }
        fun capture(phase: String, full: Boolean = false) =
            panel.journeySheet("voice-" + phase + name, if (full) 600 else 340, bottom = true)
        try {
            // 量出宿主已经就绪时，从申请展示到画面首次发生变化的帧数。不能当成真机电源键时间。
            panel.advance(4)
            val base = panel.bitmap()
            val image = panel.bitmap()
            try {
                panel.draw(base)
                val start = SystemClock.uptimeMillis()
                visible = true
                var frames = 0
                do {
                    panel.advance()
                    panel.draw(image)
                    frames++
                } while (image.sameAs(base) && frames < 12)
                val elapsed = SystemClock.uptimeMillis() - start
                assertTrue(!image.sameAs(base))
                File("build/reports/eta-stage3/motion/voice-first" + name + ".txt").apply {
                    parentFile?.mkdirs()
                    writeText("Robolectric warm panel first pixel change: $frames frames, $elapsed ms simulated")
                }
            } finally { base.recycle(); image.recycle() }
            capture("wake-listen", true)
            level = .82f
            input = "明天几点出发"
            capture("voice-level")
            phase = EtaSpeechPhase.RECOGNIZING
            capture("recognize")
            phase = EtaSpeechPhase.IDLE
            state = EtaVoiceUiState(listOf(UserMessageUi("u", input)), EtaVoicePhase.PROCESSING, EtaVoiceStatus.Reasoning)
            input = ""
            capture("think")
            phase = EtaSpeechPhase.LISTENING
            level = .3f
            capture("interrupt")
            phase = EtaSpeechPhase.IDLE
            capture("resume")
            state = state.copy(messages = state.messages + AgentMessageUi("a", "从家到车站预计 28 分钟。"))
            capture("reply")
            state = state.copy(phase = EtaVoicePhase.READY, status = EtaVoiceStatus.Completed,
                messages = state.messages.take(1) + AgentMessageUi("a", "从家到车站预计 28 分钟。建议早上八点十五分出发，预留十分钟检票。"))
            capture("finish")
            phase = EtaSpeechPhase.LISTENING
            input = "再早一点呢"
            capture("followup")
            exit = true
            capture("dismiss")
            assertTrue(closed)
            visible = false
            panel.advance(2)
            closed = false
            exit = false
            phase = EtaSpeechPhase.IDLE
            input = ""
            state = state.copy(phase = EtaVoicePhase.PROCESSING, status = EtaVoiceStatus.Reasoning)
            visible = true
            panel.advance(65)
            handoff = true
            exit = true
            capture("handoff", true)
            assertTrue(closed)
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
