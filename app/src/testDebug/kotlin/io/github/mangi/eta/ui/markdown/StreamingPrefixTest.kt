package io.github.mangi.eta.ui.markdown

import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class StreamingPrefixTest {
    @Test fun duplicateAndAppendedContentReusePlainChecksButNotCorrections() {
        val parser = StreamingGfmParserSession()
        val prefix = ("字".repeat(98) + "\n\n").repeat(300) + "末"
        val old = parser.parse(prefix, false)
        assertSame(old, parser.parse(prefix, false))
        assertEquals(0, parser.parsedCharacters)
        val next = prefix + "段"
        val updated = parser.parse(next, false)
        assertEquals(1, parser.checkedPlainCharacters)
        assertEquals(2, parser.parsedCharacters)
        assertSame(old.document.blocks.first(), updated.document.blocks.first())
        assertSame(old.document.revealKeys, updated.document.revealKeys)
        val corrected = next.replaceRange(0, 2, "# ")
        val fixed = parser.parse(corrected, false)
        assertEquals(corrected.length, parser.parsedCharacters)
        assertEquals(StreamingGfmParserSession().parse(corrected, false).document.blocks, fixed.document.blocks)
        val complete = parser.parse(corrected, true)
        assertTrue(complete.isComplete)
        assertEquals(corrected.length, parser.parsedCharacters)
    }
}
