package io.github.mangi.eta.agent.voice

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import io.github.mangi.eta.ui.components.AgentConversationMessages
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.theme.EtaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.basic.Text

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w384dp-h600dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VoiceScenes38Test {
    @Test fun day() = scenes(false)
    @Test fun night() = scenes(true)
    @Test @Config(qualifiers = "en-rUS-w250dp-h640dp-mdpi")
    fun narrowWithDoubleText() = scenes(true, narrow = true)

    private enum class Step { Listen, Think, Answer, Work }

    private fun scenes(dark: Boolean, narrow: Boolean = false) {
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val question = if (narrow) "What time should I leave home for the morning train?" else "明早九点的高铁，几点从家走？"
        val answer = if (narrow) "Leave by 8:15. Allow 25 minutes to drive and 20 minutes to board."
            else "建议八点一刻出发。去车站约二十五分钟，还能留二十分钟检票。"
        val user = UserMessageUi("q", question)
        val response = AgentMessageUi("a", answer)
        var preview by mutableStateOf(question)
        var step by mutableStateOf(Step.Listen)
        var followUp by mutableStateOf(false)
        var speaking by mutableStateOf(false)
        var explaining by mutableStateOf(false)
        var waitingForChat by mutableStateOf(false)
        var opened by mutableStateOf(false)
        var closed by mutableIntStateOf(0)
        val panel = Stage3TestPanel(host.get(), dark, fontScale = if (narrow) 2f else 1f, reduceMotion = narrow) {
            Column(Modifier.fillMaxSize().background(EtaTheme.colors.groupedCanvas).padding(20.dp)) {
                Text(if (narrow) "Trips" else "我的行程", style = EtaTheme.type.title2, color = EtaTheme.colors.textPrimary)
                Spacer(Modifier.height(16.dp))
                Column(Modifier.fillMaxWidth().background(EtaTheme.colors.surface, EtaTheme.shapes.radiusLg).padding(20.dp)) {
                    Text("G152", style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
                    Spacer(Modifier.height(12.dp))
                    Text(if (narrow) "09:00" else "09:00　　 →　　 10:24", style = EtaTheme.type.title2, color = EtaTheme.colors.textPrimary)
                }
            }
            val state = when (step) {
                Step.Listen -> EtaVoiceUiState()
                Step.Think -> EtaVoiceUiState(listOf(user), EtaVoicePhase.PROCESSING, EtaVoiceStatus.Reasoning)
                Step.Answer -> EtaVoiceUiState(listOf(user, response), EtaVoicePhase.READY, EtaVoiceStatus.Completed)
                Step.Work -> EtaVoiceUiState(listOf(user), EtaVoicePhase.PROCESSING, EtaVoiceStatus.RunningTool("calendar"))
            }
            // 在已收到主窗口 ready 的测试场景中，窗口下面放真实对话列表。
            if (opened) {
                AgentConversationMessages(listOf(user, response), rememberLazyListState(), false, 8.dp,
                    true, {}, modifier = Modifier.fillMaxSize().background(EtaTheme.colors.canvas).padding(top = 48.dp))
            }
            val listening = step == Step.Listen || followUp
            if (closed == 0) EtaVoicePanel(
                speechLevel = { if (listening) .55f else 0f }, state = state.copy(interruptible = speaking, interruptHint = explaining), input = if (listening) preview else "",
                speech = EtaSpeechState(phase = if (listening) EtaSpeechPhase.LISTENING else EtaSpeechPhase.IDLE),
                recognitionEnabled = true, entranceComplete = true, onEntranceFinished = {}, onContentReady = {},
                onInputFocus = {}, onMicrophone = {}, onCancelSpeech = {}, onFinishSpeech = {}, onDownloadModel = {},
                onOpenSpeechSettings = {}, onKeyboard = {}, inputFocusRequestKey = -1,
                canOpenConversation = state.messages.isNotEmpty(), handoffRunning = waitingForChat || opened, exitRequested = opened,
                onExitFinished = { closed++ }, onInputChange = {}, onSuggestionClick = {}, onSubmit = {},
                onStop = {}, onClose = {}, onOpenConversation = {},
            )
        }
        val mode = if (narrow) "narrow" else if (dark) "dark" else "light"
        fun strip(scene: String) {
            repeat(16) { index ->
                panel.advance(if (index == 0) 1 else if (index % 2 == 0) 1 else 2)
                if (scene == "Handoff" && index == 1 && !narrow) assertEquals("先铺满再交接", 0, closed)
                panel.capture("voice38/$mode/$scene-${index.toString().padStart(2, '0')}")
            }
        }
        try {
            for (from in Step.entries) {
                step = from
                panel.advance(64)
                panel.capture("voice38/$mode/${from.name}")
                assertTrue(panel.nodes().any { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == question } == true })
                if (narrow) continue
                for (to in Step.entries.filterNot { it == from }) {
                    step = to
                    strip("${from.name}-${to.name}")
                    step = from
                    panel.advance(48)
                }
            }
            step = Step.Listen
            preview = (question + " ").repeat(8) + "G152"
            panel.advance(40)
            panel.capture("voice38/$mode/LongPreview")
            assertTrue(panel.nodes().any { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.endsWith("G152") }
            })
            preview = preview.dropLast(3)
            panel.advance(2)
            preview += "156"
            panel.advance(18)
            panel.capture("voice38/$mode/Corrected")
            assertTrue(panel.nodes().any { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.endsWith("G156") }
            })
            preview = question
            step = Step.Answer
            speaking = true
            explaining = true
            panel.advance(64)
            panel.capture("voice38/$mode/InterruptHint")
            explaining = false
            panel.advance(32)
            panel.capture("voice38/$mode/InterruptAction")
            step = Step.Listen
            speaking = false
            strip("Interrupt")
            step = Step.Answer
            panel.advance(64)
            // 只比交接前、窗口拆掉后的两份实排文字，避免量到已透明的旧气泡。
            fun questionSize() = panel.nodes().first { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == question }
            }.size
            // A follow-up can be cancelled or fail before the service appends a new user message.
            // The previous answer must remain visible throughout the transcript fade-out.
            if (!narrow) {
                followUp = true
                panel.advance(16)
                followUp = false
                repeat(12) { i ->
                    panel.advance()
                    panel.capture("voice38/$mode/CancelFollowUp-${i.toString().padStart(2, '0')}")
                    assertTrue("取消续听时旧问答消失，帧 $i", panel.nodes().any { node ->
                        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.contains(answer.take(6)) }
                    })
                }
                panel.advance(32)
            }
            val before = if (narrow) null else questionSize()
            // 第一次没有收到 ready，回到面板。减动效下也不能提前关闭。
            waitingForChat = true
            panel.advance(40)
            assertEquals(0, closed)
            if (before != null) assertEquals("面板上移不应改变问题的排版", before, questionSize())
            waitingForChat = false
            panel.advance(40)
            assertEquals(0, closed)
            opened = true
            strip("Handoff")
            panel.advance(32)
            assertEquals(1, closed)
            if (before != null) assertEquals("转到主会话时问题不应重新换行", before, questionSize())
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
