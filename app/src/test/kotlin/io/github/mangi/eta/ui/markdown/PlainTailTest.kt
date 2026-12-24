package io.github.mangi.eta.ui.markdown

import org.junit.Test
import org.junit.Assert.*

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [36], application = android.app.Application::class)
class PlainTailTest {
    @Test fun appendingToPlainParagraphReusesPrefixAndReparsesTail() {
        val prefix = ("界".repeat(98) + "\n\n").repeat(300)
        val session = StreamingGfmParserSession()
        val before = session.parse(prefix+"末",false)
        assertEquals(30001, session.parsedCharacters)
        val source = prefix+"末段\n\n新增"
        val after = session.parse(source,false)
        assertEquals(6,session.parsedCharacters)
        assertSame(before.document.blocks.first(),after.document.blocks.first())
        assertEquals(StreamingGfmParserSession().parse(source,false).document.blocks,after.document.blocks)
        for (suffix in listOf("**加粗**","|a|\n|---|","- 嵌套","~~~kt\nx","\\(x\\)","[链接](")) {
            val next = source+suffix
            val result = session.parse(next,false)
            assertEquals(next.length,session.parsedCharacters)
            assertEquals(StreamingGfmParserSession().parse(next,false).renderedSource,result.renderedSource)
            session.parse(source,false)
        }
    }
}
