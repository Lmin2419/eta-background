package io.github.mangi.eta.ui.ask

import android.app.Application
import android.graphics.Rect
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.AgentEvent
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h840dp-mdpi")
class AskCard38Test {
    @Test fun originUsesWindowOffsetAndIgnoresStaleBoundsAfterFolding() {
        val area = Size(250f, 700f)
        assertEquals(Offset(70f, 100f), askOrigin(Rect(100, 100, 160, 140), Offset(60f, 20f), area))
        assertEquals(Offset(125f, 350f), askOrigin(Rect(400, 80, 420, 100), Offset.Zero, area))
        assertEquals(Offset(125f, 350f), askOrigin(null, Offset.Zero, area))
    }

    @Test fun onlyVisibleTextStreamsAndTruncationNeverReplacesTheSelection() {
        val first = AskReply("turn", "解释")
        val tool = AgentEvent.AssistantBlockDelta(1, AgentEvent.AssistantBlockKind.TOOL_CALL, 1, 2, "隐藏")
        val text = tool.copy(kind = AgentEvent.AssistantBlockKind.TEXT, delta = "流式")
        val partial = first.delta(tool).delta(text).delta(text.copy(delta = "回答"))
        assertEquals("流式回答", partial.body)
        assertFalse(partial.complete)
        assertFalse(partial.finished("一".repeat(24_001), true).replace)
        assertFalse(partial.finished("正常", false).replace)
        assertTrue(partial.finished("改写", true).replace)
        assertEquals("完成", partial.finished("完成", false).delta(text).body)
    }

    @Test fun light() = render(false)
    @Test fun dark() = render(true)

    private fun render(dark: Boolean) {
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val reply = mutableStateOf<AskReply?>(null)
        val requests = mutableListOf<String>()
        val exits = mutableListOf<AskExit>()
        val panel = Stage3TestPanel(host.get(), dark, reduceMotion = false, blur = false) {
            AskCard("入春后，南风带来了第一场雨。", 0, false, Rect(32, 155, 180, 174), reply.value,
                false, false, null, { command, _ -> requests += command }, {}, { action, _ -> exits += action })
        }
        val mode = if (dark) "dark" else "light"
        fun frames(name: String) {
            repeat(16) {
                panel.advance(2)
                panel.capture("ask38/$mode-$name-" + it.toString().padStart(2, '0'))
            }
        }
        try {
            frames("open")
            assertTrue(requests.isEmpty())
            val input = panel.nodes().first { it.config.contains(SemanticsActions.SetText) }
            assertTrue(input.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("解释")))
            panel.advance(4)
            val field = panel.nodes().first { it.config.contains(SemanticsActions.OnImeAction) }
            assertEquals(ImeAction.Send, field.config[SemanticsProperties.ImeAction])
            assertTrue(field.config[SemanticsActions.OnImeAction].action!!.invoke())
            assertEquals(listOf("解释"), requests)
            val sample = AskReply("turn", "解释", "**南风** 指从南边吹来的风。")
            reply.value = sample
            panel.advance(15)
            reply.value = sample.finished(sample.body + "\n\n- 季节是春天。\n- 时间在雨后。", false)
            panel.advance(24)
            panel.capture("ask38/$mode-answer")
            panel.click(panel.nodes().first { host.get().getString(R.string.action_close) in
                it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() })
            frames("close")
            assertEquals(listOf(AskExit.Cancel), exits)
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
