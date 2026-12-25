package io.github.mangi.eta.ui.markdown

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Test

class AnswerRhythm38Test {
    @Test fun trackingPreservesSourceWithoutTouchingIdentifiersOrCode() {
        val text = AnnotatedString("用Android写20km、12.5MB，型号A2Z。")
        val readable = text.readableBoundaries()
        assertEquals(text.text, readable.text)
        assertEquals(listOf(0, 7, 8, 10, 17, 22), readable.spanStyles.map { it.start })
        val code = AnnotatedString(text.text, SpanStyle(fontFamily = FontFamily.Monospace))
        assertSame(code, code.readableBoundaries())
    }

    @Test fun headersHaveRoomAboveAndStayAttachedToTheirText() {
        val paragraph = MarkdownParagraph(0, AnnotatedString("开篇"))
        for (level in 1..3) {
            val title = MarkdownHeading(3, level, AnnotatedString("一日游"))
            with(Density(1f)) {
                assertEquals(0.dp, readingGap(null, title, MarkdownTone.Answer))
                assertEquals(24.dp, readingGap(paragraph, title, MarkdownTone.Answer))
                assertEquals(8.dp, readingGap(title, paragraph, MarkdownTone.Answer))
            }
        }
    }
}
