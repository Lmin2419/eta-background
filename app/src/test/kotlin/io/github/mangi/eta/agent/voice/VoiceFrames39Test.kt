package io.github.mangi.eta.agent.voice

import android.app.Application
import android.graphics.Color as PixelColor
import android.os.SystemClock
import android.view.MotionEvent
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.AgentConversationMessages
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.captureMotion39
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.theme.EtaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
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
            val finishLabel = host.get().getString(R.string.voice_finish_speech)
            val stopLabel = host.get().getString(R.string.action_stop)
            val initialAction = panel.nodes().single { it.config.getOrNull(SemanticsProperties.TestTag) == "voice-primary-action" }
            val initialCenter = initialAction.boundsInRoot.center
            var stopSeen = false
            var questionFrames = 0
            panel.captureMotion39("voice/$variant/02-think", change = {
                speech = EtaSpeechPhase.IDLE
                input = ""
                state = EtaVoiceUiState(listOf(user), EtaVoicePhase.PROCESSING, EtaVoiceStatus.Reasoning)
            }, afterFrame = { frame ->
                // captureMotion39 writes the actual PNG before these checks, including on failure.
                val nodes = panel.nodes()
                val button = nodes.single { it.config.getOrNull(SemanticsProperties.TestTag) == "voice-primary-action" }
                assertTrue("real primary action frame $frame", button.config.contains(SemanticsActions.OnClick))
                val label = button.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().single()
                assertTrue("only finish or current Stop frame $frame: $label", label == finishLabel || label == stopLabel)
                if (stopSeen) assertEquals("previous action must not return during morph", stopLabel, label)
                if (label == stopLabel) stopSeen = true
                assertEquals("stable button x frame $frame", initialCenter.x, button.boundsInRoot.center.x, 1.5f)
                assertEquals("stable button y frame $frame", initialCenter.y, button.boundsInRoot.center.y, 1.5f)
                if (variant == "font200") assertCenteredGlyph(panel, button.boundsInRoot, frame)
                val viewport = nodes.singleOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == "voice-message-viewport" }
                if (viewport != null) {
                    val row = nodes.single { node ->
                        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == question }
                    }
                    val layouts = mutableListOf<TextLayoutResult>()
                    assertTrue(row.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
                    val text = layouts.single()
                    val visibleBounds = row.boundsInRoot
                    val clip = viewport.boundsInRoot
                    // 语义动作按最大宽度重建布局，单行气泡比它窄就会被 hasVisualOverflow 误报；直接看每一行画到哪。
                    assertFalse("question cut in height frame $frame", text.didOverflowHeight)
                    for (line in 0 until text.lineCount) {
                        assertFalse("question ellipsized frame $frame", text.isLineEllipsized(line))
                        assertTrue("question line $line cut in width frame $frame",
                            text.getLineRight(line) - text.getLineLeft(line) <= visibleBounds.width + 1.5f)
                    }
                    assertTrue("full question lines visible frame $frame: ${text.size} vs $visibleBounds in $clip",
                        visibleBounds.height + 1.5f >= text.size.height &&
                            visibleBounds.top >= clip.top - 1.5f && visibleBounds.bottom <= clip.bottom + 1.5f)
                    if (variant == "font200") assertTrue("large question genuinely wraps", text.lineCount >= 2)
                    questionFrames++
                }
            })
            assertTrue("actual processing question measured", questionFrames > 0)
            assertTrue("Stop becomes the real action", stopSeen)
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

    /** In the actual black/primary disk, the single centered contour must not leave
     * a second isolated arrow/square fragment at the upper or lower rim. */
    private fun assertCenteredGlyph(panel: Stage3TestPanel, bounds: Rect, frame: Int) {
        val bitmap = panel.bitmap()
        try {
            panel.draw(bitmap)
            val center = bounds.center
            val radius = minOf(bounds.width, bounds.height) * .32f
            val edgeBand = minOf(bounds.width, bounds.height) * .25f
            val cx = center.x
            val cy = center.y
            val disc = bitmap.getPixel((cx + radius * .86f).roundToInt(), cy.roundToInt())
            fun colorDifference(a: Int, b: Int) = maxOf(
                abs(PixelColor.red(a) - PixelColor.red(b)),
                abs(PixelColor.green(a) - PixelColor.green(b)),
                abs(PixelColor.blue(a) - PixelColor.blue(b)),
            )
            for (y in ceil(cy - radius).toInt()..floor(cy + radius).toInt()) {
                if (abs(y - cy) <= edgeBand) continue
                for (x in ceil(cx - radius).toInt()..floor(cx + radius).toInt()) {
                    if ((x - cx) * (x - cx) + (y - cy) * (y - cy) > radius * radius) continue
                    assertTrue("glyph escaped centered contour at frame $frame ($x,$y)",
                        colorDifference(bitmap.getPixel(x, y), disc) < 40)
                }
            }
        } finally { bitmap.recycle() }
    }

    @Test fun realStopTouchWorksWhileVoiceGlyphIsStillMorphing() {
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var state by mutableStateOf(EtaVoiceUiState())
        var speech by mutableStateOf(EtaSpeechState(phase = EtaSpeechPhase.LISTENING))
        var input by mutableStateOf("合成听写")
        var stops = 0
        var sends = 0
        var finishes = 0
        val panel = Stage3TestPanel(host.get(), fontScale = 2f, reduceMotion = false, blur = false) {
            AssistantComposer(state, input, speech, recognitionEnabled = true,
                inputFocusRequestKey = -1, onInputFocus = {}, onMicrophone = {},
                onCancelSpeech = {}, onFinishSpeech = { finishes++ }, onDownloadModel = {},
                onOpenSpeechSettings = {}, onKeyboard = {}, onInputChange = { input = it },
                onSubmit = { sends++ }, onStop = { stops++ })
        }
        try {
            panel.advance(30)
            val start = panel.nodes().single { it.config.getOrNull(SemanticsProperties.TestTag) == "voice-primary-action" }
            assertEquals(listOf(host.get().getString(R.string.voice_finish_speech)),
                start.config.getOrNull(SemanticsProperties.ContentDescription))
            speech = EtaSpeechState()
            input = ""
            state = EtaVoiceUiState(phase = EtaVoicePhase.PROCESSING, status = EtaVoiceStatus.Reasoning)
            panel.advance()
            panel.capture("voice39/font200-stop-first-frame")
            val stop = panel.nodes().single { it.config.getOrNull(SemanticsProperties.TestTag) == "voice-primary-action" }
            assertEquals(listOf(host.get().getString(R.string.action_stop)),
                stop.config.getOrNull(SemanticsProperties.ContentDescription))
            assertEquals(0, stops)
            val center = stop.boundsInRoot.center
            val down = SystemClock.uptimeMillis()
            panel.touch(MotionEvent.ACTION_DOWN, center.x, center.y, down)
            panel.advance()
            panel.touch(MotionEvent.ACTION_UP, center.x, center.y, down)
            panel.advance(2)
            assertEquals("Stop touch during the visible morph works once", 1, stops)
            assertEquals(0, sends)
            assertEquals(0, finishes)
            panel.capture("voice39/font200-stop-touch")
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }

}
