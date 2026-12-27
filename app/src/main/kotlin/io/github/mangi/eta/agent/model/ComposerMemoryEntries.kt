package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.model.AgentComposerPromptExpander.ConversationResolution
import io.github.mangi.eta.agent.model.AgentComposerPromptExpander.ConversationTurnExcerpt
import java.util.UUID
import okio.utf8Size

/** 使用内容稳定的条目标识，删除或重排记忆后不会误读相邻行。 */
internal object ComposerMemoryEntries {
    fun from(content: String): Map<String, String> = content.lineSequence().map(String::trim)
        .filter(String::isNotEmpty)
        .associateBy { "mem-" + UUID.nameUUIDFromBytes(it.toByteArray()) }

    /** 只保留最近的正文，先计入这次裁剪，后续提示词的字节预算再累加。 */
    fun summary(source: ConversationResolution.Found): ConversationResolution.Found {
        var remaining = AgentComposerDirectivesCodec.MAX_CONVERSATION_SUMMARY_CHARS
        var omittedBytes = source.omittedBytes
        val excerpts = mutableListOf<ConversationTurnExcerpt>()
        for (message in source.messages.asReversed()) {
            val text = message.content.take(remaining).dropLastWhile(Char::isHighSurrogate).trimEnd()
            omittedBytes += message.content.utf8Size(beginIndex = text.length)
            if (text.isEmpty()) {
                omittedBytes += message.prefix.utf8Size()
            } else {
                excerpts += message.copy(content = text)
            }
            remaining = (remaining - message.content.length).coerceAtLeast(0)
        }
        return source.copy(
            messages = excerpts.asReversed(),
            omittedMessages = source.omittedMessages + source.messages.size - excerpts.size,
            omittedBytes = omittedBytes,
        )
    }
}
