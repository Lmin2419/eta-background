package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.model.AgentComposerPromptExpander.ConversationTurnExcerpt
import java.util.UUID

/** 使用内容稳定的条目标识，删除或重排记忆后不会误读相邻行。 */
internal object ComposerMemoryEntries {
    fun from(content: String): Map<String, String> = content.lineSequence().map(String::trim)
        .filter(String::isNotEmpty)
        .associateBy { "mem-" + UUID.nameUUIDFromBytes(it.toByteArray()) }

    fun summary(messages: List<ConversationTurnExcerpt>): List<ConversationTurnExcerpt> {
        var remaining = AgentComposerDirectivesCodec.MAX_CONVERSATION_SUMMARY_CHARS
        val excerpts = mutableListOf<ConversationTurnExcerpt>()
        for (message in messages.asReversed()) {
            if (remaining <= 0) break
            val text = message.content.take(remaining).dropLastWhile(Char::isHighSurrogate)
            excerpts += message.copy(content = text)
            remaining -= text.length
        }
        return excerpts.asReversed()
    }
}
