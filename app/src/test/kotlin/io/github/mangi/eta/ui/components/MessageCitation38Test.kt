package io.github.mangi.eta.ui.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import io.github.mangi.eta.ui.model.MessageSourceUi
import org.junit.Assert.*
import org.junit.Test

class MessageCitation38Test {
    private val sources = listOf(
        MessageSourceUi("https://example.com/tickets"),
        MessageSourceUi("https://example.org/metro"),
    )

    @Test fun onlyRealReferencesUseBadgesAndCopyStillContainsTheOriginal() {
        val raw = AnnotatedString("票价见[1]，地铁见[2]，另有[3]。")
        val ranges = raw.sourceRanges(sources)
        assertEquals(listOf(0, 1), ranges.map { it.index })
        assertEquals(raw.text, raw.markSources(ranges).text)
        val code = AnnotatedString("a[1]", SpanStyle(fontFamily = FontFamily.Monospace))
        assertTrue(code.sourceRanges(sources).isEmpty())
        assertTrue(raw.sourceRanges(emptyList()).isEmpty())
    }
}
