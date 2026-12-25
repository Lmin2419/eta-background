package io.github.mangi.eta.ui.ask

import org.junit.Assert.*
import org.junit.Test

class Ask38Test {
    @Test fun rejectMalformedPayloadBeforeForwarding() {
        fun accepts(authority: String?, scheme: String = "content", length: Int = 120, grant: Boolean = true) =
            allowedShare(scheme, authority, length, grant, "org.example.eta")
        assertTrue(accepts("com.android.providers.media.documents"))
        for (bad in listOf(null, "", "0@org.example.eta.fileprovider", "ORG.EXAMPLE.ETA.FileProvider", "a/b", "a%00b"))
            assertFalse(accepts(bad))
        assertFalse(accepts("provider", "file"))
        assertFalse(accepts("provider", "https"))
        assertFalse(accepts("provider", length = 2049))
        assertFalse(accepts("provider", grant = false))
    }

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
