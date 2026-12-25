package io.github.mangi.eta.ui.ask

import org.junit.Assert.*
import org.junit.Test

class Ask38Test {
    @Test fun onlyNewScreenshotsAreCandidates() {
        assertTrue(isRecentShot("Pictures/Screenshots/", 100, 104))
        assertFalse(isRecentShot("Pictures/Camera/", 100, 104))
        assertFalse(isRecentShot("Pictures/Screenshots/", 100, 106))
    }
    @Test fun quotedDataIsBoundedAndPlain() {
        assertEquals("plain\ntext", quotedText("plain\u0000\n\u202etext"))
        assertEquals(12000, quotedText("a".repeat(200000)).length)
        assertEquals("", quotedText(null))
    }
}
