package io.github.mangi.eta.ui.markdown

import org.junit.Assert.*
import org.junit.Test

class FenceTransition38Test {
    @Test fun tildeFenceDoesNotOpenASecondBlockDuringTableArrival() {
        val code = "~~~kotlin\nval minutes = 30\n~~~\n\n"
        val header = "| 线路 | 时间 |\n| --- | --- |\n"
        val session = StreamingGfmParserSession()
        for (suffix in listOf("", "| 线路 | 时间 |", header, header + "| 快车 | 30分钟 |")) {
            val snapshot = session.parse(code + suffix, false)
            assertEquals(1, snapshot.document.blocks.filterIsInstance<MarkdownCode>().size)
            assertEquals("val minutes = 30", (snapshot.document.blocks.first() as MarkdownCode).text.text)
        }
    }

    @Test fun bracketsInCodeAreNotAnUnfinishedLinkInTheNextParagraph() {
        val code = "~~~text\n[\n~~~\n\n"
        assertEquals(code + "正文", StreamingGfmProjection.project(code + "正文[链接", false))
        assertEquals(code + "**正文**", StreamingGfmProjection.project(code + "**正文", false))
    }
}
