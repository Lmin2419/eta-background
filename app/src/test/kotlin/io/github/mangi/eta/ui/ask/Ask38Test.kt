package io.github.mangi.eta.ui.ask

import org.junit.Assert.*
import org.junit.Test

class Ask38Test {
    @Test fun quotedDataIsBoundedAndPlain() {
        assertEquals("plain\ntext", quotedText("plain\u0000\n\u202etext"))
        assertEquals(12000, quotedText("a".repeat(200000)).length)
        assertEquals("", quotedText(null))
    }
}
