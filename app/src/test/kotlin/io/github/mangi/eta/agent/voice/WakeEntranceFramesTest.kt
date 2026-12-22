package io.github.mangi.eta.agent.voice

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 长按电源键唤醒的入场动画逐帧截图（build/reports/eta-stage3/wake-*.png），看整段动效用。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w384dp-h832dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WakeEntranceFramesTest {
    @Test fun lightWake() = frames("light", dark = false)
    @Test fun darkWake() = frames("dark", dark = true)

    /** 面板停稳后的几种样子：打字、说话、按住说话、识别中、有对话时说话。 */
    @Test @Config(qualifiers = "zh-rCN-w384dp-h560dp-xhdpi") fun panelStates() {
        DeviceModeScreens.initEnvironment()
        val spoken = "明天早上八点提醒我带合同，顺便看看去公司的路上堵不堵"
        val chat = EtaVoiceUiState(messages = listOf(io.github.mangi.eta.ui.model.UserMessageUi("u", "总结当前屏幕"),
            io.github.mangi.eta.ui.model.AgentMessageUi("a", "这是一张快递单，今天下午四点前送到。")))
        val cases = listOf(
            Triple("typing", EtaVoiceUiState(), EtaSpeechState()) to "",
            Triple("speaking", EtaVoiceUiState(), EtaSpeechState(phase = EtaSpeechPhase.LISTENING)) to spoken,
            Triple("holding", EtaVoiceUiState(), EtaSpeechState(phase = EtaSpeechPhase.LISTENING, holdToTalk = true)) to "",
            Triple("recognizing", EtaVoiceUiState(), EtaSpeechState(phase = EtaSpeechPhase.RECOGNIZING)) to spoken,
            Triple("follow-up", chat, EtaSpeechState(phase = EtaSpeechPhase.LISTENING)) to "几点送到",
        )
        for (dark in listOf(false, true)) for ((case, text) in cases) {
            val (name, state, speech) = case
            val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            val panel = Stage3TestPanel(host.get(), dark = dark, reduceMotion = false) {
                Box(Modifier.fillMaxSize().background(if (dark) Color(0xFF121212) else Color(0xFFF4F4F2)))
                EtaVoicePanel(speechLevel = { .5f }, state = state, input = text, speech = speech,
                    recognitionEnabled = true, entranceComplete = true, onEntranceFinished = {},
                    onContentReady = {}, onInputFocus = {}, onMicrophone = {}, onCancelSpeech = {}, onFinishSpeech = {},
                    onDownloadModel = {}, onOpenSpeechSettings = {}, onKeyboard = {}, inputFocusRequestKey = -1,
                    canOpenConversation = state.messages.isNotEmpty(), handoffRunning = false, exitRequested = false, onInputChange = {},
                    onSuggestionClick = {}, onSubmit = {}, onStop = {}, onClose = {}, onOpenConversation = {})
            }
            try { panel.advance(120); panel.capture("wake-panel-$name-${if (dark) "dark" else "light"}") }
            finally { panel.close(); host.pause().stop().destroy() }
        }
    }

    private fun frames(name: String, dark: Boolean) {
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var entranceComplete by mutableStateOf(false)
        val panel = Stage3TestPanel(host.get(), dark = dark, reduceMotion = false) {
            // 唤醒时底下是别的 App：放一个普通的浅色 / 深色页面当背景。
            Column(Modifier.fillMaxSize().background(if (dark) Color(0xFF121212) else Color(0xFFF4F4F2)).padding(24.dp)) {
                BasicText("12:30", style = TextStyle(fontSize = 40.sp, color = if (dark) Color.White else Color.Black))
                repeat(6) {
                    Box(Modifier.padding(top = 16.dp).fillMaxWidth().height(72.dp)
                        .background(if (dark) Color(0xFF1E1E1E) else Color.White))
                }
            }
            EtaVoicePanel(speechLevel = { .35f }, state = EtaVoiceUiState(), input = "", speech = EtaSpeechState(phase = EtaSpeechPhase.LISTENING),
                recognitionEnabled = true, entranceComplete = entranceComplete, onEntranceFinished = { entranceComplete = true },
                onContentReady = {}, onInputFocus = {}, onMicrophone = {}, onCancelSpeech = {}, onFinishSpeech = {},
                onDownloadModel = {}, onOpenSpeechSettings = {}, onKeyboard = {}, inputFocusRequestKey = -1,
                canOpenConversation = false, handoffRunning = false, exitRequested = false, onInputChange = {},
                onSuggestionClick = {}, onSubmit = {}, onStop = {}, onClose = {}, onOpenConversation = {})
        }
        try {
            var frame = 0
            for (target in listOf(3, 6, 9, 12, 15, 18, 22, 27, 34, 45, 100)) {
                panel.advance(target - frame)
                frame = target
                panel.capture("wake-$name-${frame.toString().padStart(3, '0')}")
            }
        } finally {
            panel.close(); host.pause().stop().destroy()
        }
    }
}
