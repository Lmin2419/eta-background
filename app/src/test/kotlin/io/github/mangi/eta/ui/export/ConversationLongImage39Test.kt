package io.github.mangi.eta.ui.export

import android.graphics.BitmapFactory
import android.graphics.Color
import io.github.mangi.eta.agent.model.AgentFileReference
import io.github.mangi.eta.agent.model.AgentFileReferenceKind
import io.github.mangi.eta.agent.model.AgentFileReferencePromptCodec
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ConversationLongImage39Test {
    private val labels = ConversationLongImage.Labels("You", "PANG") { "$it image(s) not included" }

    @Test fun onlySelectedFinishedUserAndAssistantTextWithoutToolOrAttachmentMetadata() {
        val prompt = AgentFileReferencePromptCodec.format("Summarize", listOf(
            AgentFileReference("fixture.txt", "/fixture/private.txt", AgentFileReferenceKind.File),
        ))
        val blocks = ConversationLongImage.project(listOf(
            UserMessageUi("u1", prompt, images = listOf("private_image")),
            ThinkingMessageUi("private", "PRIVATE_THOUGHT", false),
            AgentMessageUi("a1", "Result"),
            AgentMessageUi("live", "unfinished", isStreaming = true),
            UserMessageUi("unselected", "not selected"),
        ), setOf("u1", "private", "a1", "live"))
        assertEquals(listOf("Summarize", "Result"), blocks.map { it.text })
        assertEquals(1, blocks.first().omittedImages)
        assertFalse(blocks.toString().contains("private"))
    }

    @Test fun damagedInternalAttachmentEnvelopeIsOmittedButOrdinaryTextSurvives() {
        val valid = AgentFileReferencePromptCodec.format("Summarize", listOf(
            AgentFileReference("fixture.txt", "/fixture/private.txt", AgentFileReferenceKind.File),
        ))
        val damaged = valid.replace("## My request:", "## damaged request:")
        assertTrue(AgentFileReferencePromptCodec.parse(damaged).references.isEmpty())
        val wrongPrefix = valid.replaceFirst("\n\n", "\n")
        assertTrue(AgentFileReferencePromptCodec.parse(wrongPrefix).references.isEmpty())
        val ordinary = "I wrote # Files mentioned by the user: in my notes."
        val ordinaryPrefix = "# Files mentioned by the user: example prose"
        val blocks = ConversationLongImage.project(listOf(
            UserMessageUi("bad", damaged),
            UserMessageUi("wrong-prefix", wrongPrefix, images = listOf("synthetic_image")),
            UserMessageUi("ordinary", ordinary),
            UserMessageUi("ordinary-prefix", ordinaryPrefix),
            UserMessageUi("valid", valid),
        ), setOf("bad", "wrong-prefix", "ordinary", "ordinary-prefix", "valid"))
        assertEquals(listOf(ordinary, ordinaryPrefix, "Summarize"), blocks.map { it.text })
        assertFalse(blocks.toString().contains("/fixture/"))
    }

    @Test fun pageLimitsAndRealNativeRendering() {
        val messages = listOf(
            ConversationLongImage.Block(ConversationLongImage.Speaker.USER, "请解释一下这个表格"),
            ConversationLongImage.Block(ConversationLongImage.Speaker.ASSISTANT,
                "## Example\n| Category | Count |\n| alpha | 42 |\n" +
                    "a long code line with spaces and mixed 中文 ".repeat(440)),
        )
        val out = mutableListOf<ByteArrayOutputStream>()
        val palette = ConversationLongImage.Palette(Color.WHITE, Color.BLACK, Color.DKGRAY, Color.LTGRAY)
        val pages = ConversationLongImage.render("Synthetic conversation", messages, labels, palette,
            ConversationLongImage.LayoutStyle.ARTICLE, width = 480, maxHeight = 640) {
            ByteArrayOutputStream().also(out::add)
        }
        assertTrue(pages.size > 1)
        assertEquals((1..pages.size).toList(), pages.map { it.number })
        pages.zip(out).forEach { (page, bytes) ->
            assertTrue(page.height in 1..640)
            val decoded = BitmapFactory.decodeByteArray(bytes.toByteArray(), 0, bytes.size())!!
            try { assertEquals(page.width, decoded.width); assertEquals(page.height, decoded.height) }
            finally { decoded.recycle() }
        }
    }

    @Test fun actualThreePrintedLayoutCandidates() {
        val fixture = listOf(
            ConversationLongImage.Block(ConversationLongImage.Speaker.USER, "Compare three possibilities."),
            ConversationLongImage.Block(ConversationLongImage.Speaker.ASSISTANT,
                "A careful answer\n\n1. First possibility\n2. Second possibility\n3. Third possibility\n\n| Example | Value |\n| A | 12.5 |"),
        )
        val directory = File("build/reports/eta-stage3/long-image39").apply { mkdirs() }
        for ((tone, palette) in listOf(
            "light" to ConversationLongImage.Palette(Color.WHITE, Color.BLACK, Color.DKGRAY, Color.LTGRAY),
            "dark" to ConversationLongImage.Palette(0xff222222.toInt(), Color.WHITE, Color.LTGRAY, Color.DKGRAY),
        )) for (style in ConversationLongImage.LayoutStyle.entries) {
            ConversationLongImage.render("Synthetic conversation", fixture, labels, palette, style, width = 720) {
                File(directory, "${tone}-${style.name.lowercase()}-${it.number}.png").outputStream()
            }
        }
    }
}
