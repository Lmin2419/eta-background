package io.github.mangi.eta.agent.roleplay

import java.util.Base64
import org.junit.Assert.*
import org.junit.Test

class CharacterShareLinkTest {
    @Test fun sharesUtf8JsonIncludingUnknownFields() {
        val card = CharacterCardCodec.decodeJson("""{"name":"林舟🌊","description":"故事","extensions":{"local_note":"记录"}}""")
        val link = checkNotNull(CharacterShareLink.encode(card))
        assertFalse(link.contains('='))
        assertEquals(CharacterCardCodec.encodeJson(card), CharacterCardCodec.encodeJson(CharacterShareLink.decode(link)))
    }

    @Test fun rejectsOtherSchemesCorruptionPaddingAndOversize() {
        val prefix = "etax://character/v1#"
        val link = checkNotNull(CharacterShareLink.encode(CharacterCardCodec.create("云")))
        val invalidUtf8 = Base64.getUrlEncoder().withoutPadding().encodeToString(byteArrayOf(0xff.toByte()))
        for (value in listOf(link.replace("etax:", "https:"), link.replace("/v1", "/v2"),
            prefix, link + "=", link + "?", prefix + invalidUtf8, prefix + "e30", prefix + "A".repeat(CharacterShareLink.MAX_LENGTH))) {
            assertThrows(IllegalArgumentException::class.java) { CharacterShareLink.decode(value) }
        }
        assertNull(CharacterShareLink.encode(CharacterCardCodec.create("云").withEdits(description = "林".repeat(5000))))
    }
}
