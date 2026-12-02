package io.github.mangi.eta.agent.roleplay

import java.util.Base64

internal object CharacterShareLink {
    private const val PREFIX = "etax://character/v1#"
    private const val MAX_BYTES = 12 * 1024
    val MAX_LENGTH = PREFIX.length + MAX_BYTES / 3 * 4
    private val encoder = Base64.getUrlEncoder().withoutPadding()

    fun encode(card: CharacterCard): String? {
        val json = CharacterCardCodec.encodeJson(card)
        if (json.length > MAX_BYTES) return null
        val bytes = json.toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_BYTES) return null
        return PREFIX + encoder.encodeToString(bytes)
    }

    fun decode(link: String): CharacterCard {
        if (link.length > MAX_LENGTH) throw CharacterCardException("CARD_LINK_TOO_LARGE", "Character link too long")
        if (!link.startsWith(PREFIX) || link.length == PREFIX.length) invalidLink()
        val payload = link.substring(PREFIX.length)
        val bytes = try { Base64.getUrlDecoder().decode(payload) } catch (_: IllegalArgumentException) { invalidLink() }
        if (encoder.encodeToString(bytes) != payload) invalidLink()
        return CharacterCardCodec.decodeBytes(bytes)
    }

    private fun invalidLink(): Nothing = throw CharacterCardException("CARD_LINK_INVALID", "Invalid character link")
}
