package io.github.mangi.eta.ui.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlainParagraph38Test {
    @Test fun neverDiscardNonVisualAnnotationsOrMixedSpacing() {
        val text = buildAnnotatedString { append("Nothing additional") }
        assertTrue(text.hasPlainLayout())
        assertFalse(buildAnnotatedString {
            append("read")
            addLink(LinkAnnotation.Url("https://example.org"), 0, 4)
        }.hasPlainLayout())
        assertFalse(buildAnnotatedString {
            append("value")
            addStringAnnotation("source", "a", 0, 3)
        }.hasPlainLayout())
        assertFalse(buildAnnotatedString {
            append("red")
            addStyle(SpanStyle(color = Color.Red), 0, 3)
        }.hasPlainLayout())
        assertFalse(buildAnnotatedString { append("第3天") }.readableBoundaries().hasPlainLayout())
    }
}
