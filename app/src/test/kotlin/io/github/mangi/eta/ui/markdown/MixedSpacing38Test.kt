package io.github.mangi.eta.ui.markdown

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.em
import org.junit.Assert.*
import org.junit.Test

class MixedSpacing38Test {
    @Test fun tracksOnlyBoundariesAndLeavesTheCopySourceIntact() {
        val text = "第3版PDF共25kg"
        val result = AnnotatedString(text).readableBoundaries()
        assertEquals(text, result.text)
        assertEquals(listOf(0, 1, 2, 5, 6, 8), result.spanStyles.map { it.start })
        result.spanStyles.forEach {
            assertEquals(it.start + 1, it.end)
            assertEquals(.25.em, it.item.letterSpacing)
        }
    }

    @Test fun preSpacedWordsAndLinkedLabelsAreLeftAlone() {
        val text = buildAnnotatedString {
            append("查看PDF版本 2026 年")
            addLink(LinkAnnotation.Url("https://example.org/"), 2, 5)
        }
        assertSame(text, text.readableBoundaries())
    }
}
