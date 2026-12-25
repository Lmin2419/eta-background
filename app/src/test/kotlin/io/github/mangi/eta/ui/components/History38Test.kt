package io.github.mangi.eta.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.*
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.markdown.*
import io.github.mangi.eta.ui.model.AgentMessageUi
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
class History38Test {
    @Test fun shortLinesKeepTheSameCharactersAndTypographyAsParsedParagraphs() {
        val parser = StreamingGfmParserSession()
        for (line in listOf("Benchmark message 499", "三张票共120元", "预留20km的里程", "你好，世界。")) {
            assertTrue(shortPlainLine(line))
            val doc = parser.parse(line, true).document
            val regular = (doc.blocks.single() as MarkdownParagraph).text
            val direct = androidx.compose.ui.text.AnnotatedString(line).readableBoundaries()
            assertEquals(regular.text, direct.text)
            assertEquals(regular.spanStyles, direct.spanStyles)
        }
        for (rich in listOf("", " ", "> 引用", "**加粗**", "你好\n世界", "https://example.com",
            "a@b.com", "# 标题", "    缩进", "a|b", "[1]", "很长".repeat(300))) {
            assertFalse(shortPlainLine(rich))
        }
    }

    @Test fun deferredMenuStillOffersSelectionAndCopyWhenAnOldAnswerIsLongPressed() {
        DeviceModeScreens.initEnvironment()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(controller.get(), blur = false) {
            ChatMessageItem(AgentMessageUi("test", "Benchmark message 17"), {}, {}, {}, false,
                showCopyAction = false, showMessageActions = true)
        }
        try {
            panel.advance(10)
            fun find(id: Int) = panel.nodes().any { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == controller.get().getString(id) }
            }
            assertFalse(find(R.string.eta_select_text))
            val answer = panel.nodes().first { it.config.contains(SemanticsActions.OnLongClick) }
            assertTrue(answer.config[SemanticsActions.OnLongClick].action!!.invoke())
            panel.advance(40)
            assertTrue(find(R.string.eta_select_text))
            assertTrue(find(R.string.copy_answer))
        } finally {
            panel.close()
            controller.pause().stop().destroy()
        }
    }
}
