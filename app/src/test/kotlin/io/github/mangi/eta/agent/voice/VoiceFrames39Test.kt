package io.github.mangi.eta.agent.voice

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.AgentConversationMessages
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.captureMotion39
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.theme.EtaTheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A07 actual panel and conversation components; synthetic speech/transcript state only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w384dp-h640dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VoiceFrames39Test {
    @Test fun light() = render("light", false, 1f)
    @Test fun dark() = render("dark", true, 1f)
    @Test @Config(qualifiers = "zh-rCN-w250dp-h640dp-mdpi")
    fun cover() = render("cover", false, 1f)
    @Test fun largeText() = render("font200", false, 2f)

    private fun render(variant: String, dark: Boolean, scale: Float) {
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val question = "明早九点的高铁，几点从家走？"
        val answer = "建议八点一刻出发。去车站约二十五分钟，还能留二十分钟检票。"
        val user = UserMessageUi("voice-q", question)
        val response = AgentMessageUi("voice-a", answer)
        var entrance by mutableStateOf(false)
        var state by mutableStateOf(EtaVoiceUiState())
        var speech by mutableStateOf(EtaSpeechPhase.LISTENING)
        var input by mutableStateOf(question)
        var visible by mutableStateOf(false)
        var handoff by mutableStateOf(false)
        var opened by mutableStateOf(false)
        var closed by mutableIntStateOf(0)
        val panel = Stage3TestPanel(host.get(), dark, fontScale = scale, reduceMotion = false, blur = false) {
            Box(Modifier.fillMaxSize().background(EtaTheme.colors.groupedCanvas))
            if (opened) AgentConversationMessages(listOf(user, response), rememberLazyListState(), false, 8.dp,
                true, {}, modifier = Modifier.fillMaxSize().background(EtaTheme.colors.canvas).padding(top = 48.dp))
            if (visible && closed == 0) EtaVoicePanel(
                speechLevel = { if (speech == EtaSpeechPhase.LISTENING) .55f else 0f },
                state = state, input = input, speech = EtaSpeechState(phase = speech),
                recognitionEnabled = true, entranceComplete = entrance, onEntranceFinished = { entrance = true },
                onContentReady = {}, onInputFocus = {}, onMicrophone = {}, onCancelSpeech = {}, onFinishSpeech = {},
                onDownloadModel = {}, onOpenSpeechSettings = {}, onKeyboard = {}, inputFocusRequestKey = -1,
                canOpenConversation = state.messages.isNotEmpty(), handoffRunning = handoff, exitRequested = opened,
                onExitFinished = { closed++ }, onInputChange = {}, onSuggestionClick = {}, onSubmit = {},
                onStop = {}, onClose = {}, onOpenConversation = {},
            )
        }
        try {
            panel.advance(12)
            panel.captureMotion39("voice/$variant/01-wake-listen", change = { visible = true })
            panel.advance(16)
            panel.captureMotion39("voice/$variant/02-think", change = {
                speech = EtaSpeechPhase.IDLE
                input = ""
                state = EtaVoiceUiState(listOf(user), EtaVoicePhase.PROCESSING, EtaVoiceStatus.Reasoning)
            })
            panel.advance(16)
            panel.captureMotion39("voice/$variant/03-answer", change = {
                state = EtaVoiceUiState(listOf(user, response), EtaVoicePhase.READY, EtaVoiceStatus.Completed)
            })
            panel.advance(16)
            panel.captureMotion39("voice/$variant/04-handoff", change = {
                handoff = true
                opened = true
            })
            panel.advance(32)
            assertEquals("single completed handoff", 1, closed)
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
