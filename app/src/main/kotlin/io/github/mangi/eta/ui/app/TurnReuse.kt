package io.github.mangi.eta.ui.app

import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi

/** 17.3：回答 [messageId] 是回应哪句话的——往前找最近的一条用户消息（空的不算）。找不到返回 null。 */
internal fun turnPromptBefore(messages: List<AgentChatMessageUi>, messageId: String): String? {
    val index = messages.indexOfFirst { it.id == messageId }.takeIf { it >= 0 } ?: return null
    return messages.subList(0, index).asReversed().firstNotNullOfOrNull { message ->
        (message as? UserMessageUi)?.content?.trim()?.takeIf { it.isNotEmpty() }
    }
}
