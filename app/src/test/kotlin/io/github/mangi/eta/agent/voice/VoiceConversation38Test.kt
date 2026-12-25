package io.github.mangi.eta.agent.voice

import org.junit.Assert.*
import org.junit.Test

class VoiceConversation38Test {
    @Test fun closingAndConfirmationAreNeverAnotherRequest() {
        for (text in listOf(" 好了。", "没事了", "沒事了！", "Never mind.")) {
            assertEquals(VoiceConversation.Reply.Close, VoiceConversation.reply(text))
        }
        for (text in listOf("好", "好的。", "确认", "行！", "OK.")) {
            assertEquals(VoiceConversation.Reply.TapRequired, VoiceConversation.reply(text))
        }
        assertEquals(VoiceConversation.Reply.Ask, VoiceConversation.reply("准备好了再告诉我"))
    }

    @Test fun noHiddenListening() {
        for (mask in 0..15) {
            val allowed = VoiceConversation.permitted(mask and 1 != 0, mask and 2 != 0, mask and 4 != 0, mask and 8 != 0)
            assertEquals(mask == 1, allowed)
        }
        assertEquals(8_000L, VoiceConversation.SILENCE_MS)
    }
}
