package io.github.mangi.eta.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.RunPerformanceSummary
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.markdown.*
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.MessageSourceUi
import io.github.mangi.eta.ui.theme.EtaTheme
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w360dp-h820dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AnswerDetails38Test {
    private val sources = listOf(
        MessageSourceUi("https://example.com/tickets", "车票预订说明"),
        MessageSourceUi("https://example.org/metro", "地铁时刻表"),
    )

    @Test fun conclusionKeepsOnlyTheFirstSentence() {
        assertEquals("已列出三项待办", completionHeadline("# 已列出三项待办。请核对。", "完成"))
        assertEquals("完成", completionHeadline("~~~kotlin\nval v = 1", "完成"))
    }

    @Test fun previewOpensAtTheNumberAndTheSummaryAppearsOnce() {
        DeviceModeScreens.initEnvironment()
        for (night in listOf(false, true)) {
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            val answer = AgentMessageUi("answer", "已列出两条出行建议。\n\n提前买好高铁票[1]，再核对到站后的地铁班次[2]。", sources = sources)
            val panel = Stage3TestPanel(controller.get(), dark = night, blur = false) {
                val style = rememberMarkdownStyle(MarkdownTone.Answer)
                remember(style) { staticMarkdownDocumentCache.parse(answer.content, style.inline) }
                Column(Modifier.fillMaxSize().background(EtaTheme.colors.canvas).padding(top = 56.dp)) {
                    ChatMessageItem(answer, {}, {}, {}, false, showMessageActions = true)
                    TaskCompletionCard(
                        RunPerformanceSummary(8000, 0, 1000, 0, 0, 0, 1, 0, 1, 0, 0, 0, 0, 0, 1, emptyList(),
                            outcome = RunPerformanceSummary.Outcome.SUCCESS),
                        answer, actionsEnabled = false,
                    )
                }
            }
            try {
                fun labels(label: String) = panel.nodes().filter { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
                }
                panel.advance(32)
                val count = controller.get().resources.getQuantityString(R.plurals.answer_source_count, 2, 2)
                assertEquals(1, labels(count).size)
                panel.capture("sources38-$night")
                panel.click(labels("1").single())
                panel.advance(28)
                panel.capture("citation38-$night", windows = true)
                assertTrue(labels("example.com").isNotEmpty())
            } finally {
                panel.close()
                controller.pause().stop().destroy()
            }
        }
    }

    @Test fun streamingPresentsOneRowAtATime() {
        DeviceModeScreens.initEnvironment()
        val parts = listOf("", "去", "去杭州，", "去杭州，记得留出换乘时间。", "\n\n~~~kotlin\n",
            "val minutes = 30", "\n~~~\n\n", "| 线路 | 时间 |\n", "| --- | --- |\n", "| 快车 | 30分钟 |")
        val packets = listOf("", parts[1], parts[2]) + parts.drop(3).runningReduce { a, b -> a + b }
        for (night in listOf(false, true)) {
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            var content by mutableStateOf("")
            var running by mutableStateOf(true)
            val panel = Stage3TestPanel(controller.get(), dark = night, blur = false, reduceMotion = false) {
                Box(Modifier.fillMaxSize().background(EtaTheme.colors.canvas).padding(top = 32.dp)) {
                    ChatMessageItem(AgentMessageUi("stream", content, isStreaming = running), {}, {}, {}, false,
                        showMessageActions = true)
                }
            }
            try {
                panel.advance(28)
                repeat(16) { index ->
                    if (index < packets.size) content = packets[index] else running = false
                    panel.advance(if (index < 2) 3 else 10)
                    panel.capture("stream38-$night/${index.toString().padStart(2, '0')}")
                }
                panel.advance(60)
                assertTrue(panel.nodes().any { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "快车" }
                })
            } finally {
                panel.close()
                controller.pause().stop().destroy()
            }
        }
    }
}
