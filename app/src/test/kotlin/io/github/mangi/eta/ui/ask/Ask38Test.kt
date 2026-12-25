package io.github.mangi.eta.ui.ask

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [36], application = android.app.Application::class)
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

    @Test fun followUpCarriesTheAnswersItRefersTo() {
        val first = AskReply("a", "翻译").finished("春天", false)
        val failed = AskReply("b", "解释").finished("", false)
        assertFalse(askPrompt("翻译", "spring", emptyList()).contains("earlier"))
        val data = org.json.JSONObject(askPrompt("短一点", "spring", listOf(first, failed)).substringAfter('\n'))
        assertEquals("spring", data.getString("quotation"))
        val turns = data.getJSONArray("earlier")
        assertEquals(1, turns.length())
        assertEquals("春天", turns.getJSONObject(0).getString("answered"))
        val long = List(9) { AskReply("n$it", "q$it").finished("字".repeat(9000), false) }
        assertTrue(askPrompt("短一点", "spring", long).length < 17_000)
    }
}
