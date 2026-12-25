package io.github.mangi.eta.ui.artifact

import androidx.compose.runtime.compositionLocalOf
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi

internal data class Revisions(val items: List<Artifact>, val superseded: Boolean)
internal val LocalRevisions = compositionLocalOf<Revisions?> { null }

/** Group only adjacent answers in this conversation. Ambiguous or multi-file turns stand alone. */
internal object ArtifactHistory {
    private val adjust = Regex("调整|改为|改成|改一下|换成|一点|改回|上一版|上个版本|修改|修订|revise|change the|make it", RegexOption.IGNORE_CASE)

    private fun single(content: String): Artifact? {
        val backtick = content.indexOf("```")
        val tilde = content.indexOf("~~~")
        if (backtick >= 0 && tilde >= 0) return null
        val marker = if (tilde >= 0) "~~~" else "```"
        val start = maxOf(backtick, tilde)
        if (start < 0 || start > 0 && content[start - 1] != '\n') return null
        val first = content.indexOf('\n', start + 3)
        if (first !in start + 4..start + 15) return null
        val end = content.indexOf(marker, first)
        if (end <= first || content[end - 1] != '\n' || content.indexOf(marker, end + 3) >= 0) return null
        // Match MarkdownDocumentBuilder.codeFence: only the newline before the closing fence belongs to it.
        val body = content.substring(first + 1, end).removeSuffix("\n").removeSuffix("\r")
        return Artifact.read(content.substring(start + 3, first), body, false)
    }

    // Exclude partial answers and activity events before keying the parser. Only copy
    // references, never read a streaming body. Keep the original 120-row limit.
    fun completedWindow(messages: List<AgentChatMessageUi>): List<AgentChatMessageUi> {
        val result = ArrayList<AgentChatMessageUi>(minOf(messages.size, 120))
        for (i in maxOf(messages.size - 120, 0) until messages.size) {
            val row = messages[i]
            if (row is UserMessageUi || row is AgentMessageUi && !row.isStreaming) result.add(row)
        }
        return result
    }

    fun groups(messages: List<AgentChatMessageUi>): Map<String, Revisions> {
        val result = mutableMapOf<String, Revisions>()
        var previous: String? = null
        var versions = listOf<Artifact>()
        var revise = false
        var budget = 1_500_000
        for (message in messages.takeLast(120)) {
            if (message is UserMessageUi) {
                revise = adjust.containsMatchIn(message.content.take(160))
                continue
            }
            if (message !is AgentMessageUi || message.isStreaming) continue
            val card = if (message.content.length <= 330_000 && ("```" in message.content || "~~~" in message.content)) {
                budget -= message.content.length
                if (budget < 0) break
                single(message.content)
            } else null
            val old = versions.lastOrNull()
            val last = previous
            if (card != null && old != null && last != null && revise && card.type == old.type &&
                (card.title == old.title || card.title.isEmpty() || old.title.isEmpty())) {
                result[last] = Revisions(listOf(old), superseded = true)
                versions = versions.takeLast(7) + card
                result[message.id] = Revisions(versions, superseded = false)
            } else versions = listOfNotNull(card)
            previous = message.id
            revise = false
        }
        return result
    }
}
