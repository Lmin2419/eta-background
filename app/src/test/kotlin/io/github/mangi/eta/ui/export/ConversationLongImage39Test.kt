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

    @Test fun printedQuestionIsOneRoundedGroupAndAdjacentQuestionsStaySeparate() {
        val palette = ConversationLongImage.Palette(Color.WHITE, Color.BLACK, Color.DKGRAY, Color.LTGRAY)
        val twoQuestions = listOf(
            ConversationLongImage.Block(ConversationLongImage.Speaker.USER, "First synthetic question"),
            ConversationLongImage.Block(ConversationLongImage.Speaker.USER, "Second synthetic question"),
            ConversationLongImage.Block(ConversationLongImage.Speaker.ASSISTANT, "A synthetic answer"),
        )
        val out = ByteArrayOutputStream()
        val pages = ConversationLongImage.render("", twoQuestions, labels, palette,
            ConversationLongImage.LayoutStyle.ARTICLE, watermark = false) { out }
        assertEquals(1, pages.size)
        val image = BitmapFactory.decodeByteArray(out.toByteArray(), 0, out.size())!!
        try {
            // x=68 is inside the card and before the measured text column at 76.
            // One solid background run per question: a separate speaker stripe would give four.
            var bands = 0
            var inside = false
            for (y in 0 until image.height) {
                val filled = image.getPixel(68, y) == palette.question
                if (filled && !inside) bands++
                inside = filled
            }
            assertEquals(2, bands)
            // At its rounded left edge, the card cannot be a solid sharp rectangle.
            val firstFill = (0 until image.height).first { image.getPixel(68, it) == palette.question }
            assertFalse(image.getPixel(61, firstFill) == palette.question)
        } finally { image.recycle() }
    }

    @Test fun allThreeLayoutsKeepBoundedQuestionContinuationsAtNarrowWidth() {
        val palette = ConversationLongImage.Palette(Color.WHITE, Color.BLACK, Color.DKGRAY, Color.LTGRAY)
        val blocks = listOf(ConversationLongImage.Block(ConversationLongImage.Speaker.USER,
            "Synthetic question line with 中文 and words\n".repeat(90)),
            ConversationLongImage.Block(ConversationLongImage.Speaker.ASSISTANT, "Synthetic response"))
        for (style in ConversationLongImage.LayoutStyle.entries) {
            val recorded = mutableListOf<ConversationLongImage.Page>()
            val streams = mutableListOf<ByteArrayOutputStream>()
            val pages = ConversationLongImage.render("Fixture", blocks, labels, palette, style,
                width = 240, maxHeight = 480) { page ->
                recorded += page
                ByteArrayOutputStream().also(streams::add)
            }
            assertTrue(pages.size > 1)
            assertEquals(recorded, pages)
            assertEquals((1..pages.size).toList(), pages.map { it.number })
            assertTrue(pages.all { it.width == 240 && it.height in 1..480 })
            pages.zip(streams).forEach { (page, stream) ->
                val bytes = stream.toByteArray()
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                assertEquals(page.width, bounds.outWidth)
                assertEquals(page.height, bounds.outHeight)
            }
        }
    }

    @Test fun answersArePrintedWithoutMarkdownMarks() {
        val answer = """
            ## 路线对比

            **推荐高铁**，*省心*，比 ~~飞机~~ 早到。先看 `G7001`，再看[官网](https://example.invalid/a)。

            1. 出门
               - 带身份证
               - 带*充电宝*
            2. 过安检

            > 节假日提前一小时

            | 方式 | 时间 | 价格 |
            |---|---|---|
            | 高铁 | 1 小时 20 分 | ¥73 |
            | 开车 | 3 小时 | 油费 ¥150 |

            | 项目 | 结果 |
            |---|---|
            | 天气 | 晴 |

            - [x] 订票
            - [ ] 订酒店

            ```kotlin
            fun main() = println("**不是加粗**")
            ```
        """.trimIndent()
        val text = LongImageText(48, Color.DKGRAY).styled(answer).toString()
        val visible = text.replace("**不是加粗**", "")
        for (mark in listOf("**", "##", "~~", "`", "|", "](", "https://", "> ", "[x]")) assertFalse("$mark in $text", mark in visible)
        for (line in listOf("路线对比", "1. 出门", "– 带身份证", "2. 过安检", "时间：1 小时 20 分", "天气：晴", "✓ 订票", "○ 订酒店", "节假日提前一小时"))
            assertTrue("$line in $text", line in text.lines())
        assertTrue("官网" in text)
        assertFalse("最多空一行", "\n\n\n" in text)
        val chat = listOf(ConversationLongImage.Block(ConversationLongImage.Speaker.USER, "周末去上海怎么走？**别**改这句"),
            ConversationLongImage.Block(ConversationLongImage.Speaker.ASSISTANT, answer))
        for ((name, palette) in listOf(
            "light" to ConversationLongImage.Palette(0xfffffefc.toInt(), 0xff1f1e1c.toInt(), 0xff6b6862.toInt(), 0xfff1eee8.toInt()),
            "dark" to ConversationLongImage.Palette(0xff1b1a19.toInt(), 0xfff4f2ee.toInt(), 0xffa9a59d.toInt(), 0xff2c2a28.toInt()),
        )) {
            val pages = ConversationLongImage.render("", chat, labels, palette, ConversationLongImage.LayoutStyle.ARTICLE, width = 1080,
                maxHeight = ConversationLongImage.MAX_PAGE_HEIGHT) {
                java.io.File("build/reports/eta-stage3/longimage39/markdown-$name.png").apply { parentFile!!.mkdirs() }.outputStream()
            }
            assertEquals(1, pages.size)
        }
    }
}
