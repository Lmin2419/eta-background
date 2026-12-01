package io.github.mangi.eta.ui.app

import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 17.3「存为常用 / 每天再做」：从回答往前找它回应的那句话。 */
class TurnReuseTest {
    private val messages = listOf(
        UserMessageUi("u1", "第一句"),
        AgentMessageUi("a1", "第一条回答"),
        UserMessageUi("u2", "  每天早上帮我看看天气  "),
        UserMessageUi("u3", "   "),
        AgentMessageUi("a2", "好的"),
    )

    @Test fun findsTheNearestNonBlankUserMessage() {
        assertEquals("第一句", turnPromptBefore(messages, "a1"))
        assertEquals("每天早上帮我看看天气", turnPromptBefore(messages, "a2"))
        assertNull(turnPromptBefore(messages, "u1"))
        assertNull(turnPromptBefore(messages, "missing"))
    }
}
