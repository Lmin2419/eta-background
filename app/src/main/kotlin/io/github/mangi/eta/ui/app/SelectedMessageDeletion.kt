package io.github.mangi.eta.ui.app

import io.github.mangi.eta.agent.model.AgentModelClient.ConversationMessage
import io.github.mangi.eta.ui.model.AgentChatHomeUiState
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi

/** Remove only rows proven to belong to the selection in both durable transcripts. */
internal object SelectedMessageDeletion {
    private data class Row(val id: String, val role: String, val content: String)
    enum class Result { Saved, Changed, Unmapped, WriteFailed }

    fun apply(state: AgentChatHomeUiState, ids: Set<String>): AgentChatHomeUiState? {
        if (ids.isEmpty() || state.roleplay != null || !state.isConversationLoaded || state.isStreaming ||
            state.isCompacting || state.backgroundCompacting || state.messageEdit != null) return null
        val visible = state.messages.mapNotNull {
            when (it) {
                is UserMessageUi -> Row(it.id, "user", it.content)
                is AgentMessageUi -> Row(it.id, "assistant", it.content)
                else -> null
            }
        }
        val chosen = visible.filter { it.id in ids }
        if (chosen.size != ids.size || chosen.map { it.id }.toSet() != ids) return null
        if (state.messages.count { it.id in ids } != chosen.size) return null
        val whole = !state.hasEarlierMessages && state.messageStartIndex == 0
        val history = remove(state.history, visible, chosen, whole) ?: return null
        val journal = if (state.journal.isEmpty() || state.journal == state.history) history
            else remove(state.journal, visible, chosen, whole) ?: return null
        // The store rebuilds an empty checkpoint from UI rows and an empty journal from history.
        // Refuse a removal that would accidentally introduce other content on the next load.
        if (history.isEmpty() && (!whole || visible.size != chosen.size)) return null
        if (journal.isEmpty() && history.isNotEmpty()) return null
        return state.copy(messages = state.messages.filterNot { it.id in ids }, history = history, journal = journal)
    }

    private fun remove(transcript: List<ConversationMessage>, visible: List<Row>, chosen: List<Row>, whole: Boolean): List<ConversationMessage>? {
        if (transcript.any { it.contextSummary || it.compactedUserTurns != 0 || it.summaryThroughUserTurn != 0 ||
                it.compactionArchiveId.isNotBlank() }) return null
        val byId = transcript.withIndex().filter { it.value.messageId.isNotBlank() }.groupBy { it.value.messageId }
        // Older plain transcripts can be mapped by position only when every row in the full chat agrees.
        val offset = transcript.size - visible.size
        val aligned = offset >= 0 && (!whole || offset == 0) && visible.indices.all { index ->
            val row = visible[index]
            val msg = transcript[offset + index]
            row.role == msg.role && row.content == msg.content &&
                ((whole && msg.messageId.isEmpty()) || row.id == msg.messageId ||
                    (row.role == "assistant" && msg.messageId.isNotEmpty() && row.id.startsWith("${msg.messageId}-")))
        }
        val assistantOwners = HashMap<String, Int>()
        for (row in visible) {
            if (row.role != "assistant") continue
            var candidate = row.id
            while (candidate.isNotEmpty()) {
                if (candidate in byId) assistantOwners[candidate] = (assistantOwners[candidate] ?: 0) + 1
                candidate = candidate.substringBeforeLast('-', "")
            }
        }
        val visibleIndices = visible.withIndex().associate { it.value.id to it.index }
        val removed = HashSet<Int>()
        for (row in chosen) {
            var matchId = row.id
            if (matchId !in byId && row.role == "assistant" && row.id.startsWith("assistant-")) {
                // The projector appends a part number (or "result") to the durable run/round ID.
                val part = row.id.substringAfterLast('-')
                val roundId = row.id.substringBeforeLast('-')
                if ((part.toIntOrNull() != null || part == "result") && roundId.substringAfterLast('-').toIntOrNull() != null) {
                    val run = roundId.removePrefix("assistant-").substringBeforeLast('-')
                    val prompt = visibleIndices["user-$run"]
                    if (whole || (prompt != null && prompt < visibleIndices.getValue(row.id))) matchId = roundId
                }
            }
            val matches = byId[matchId]
            val index = when {
                matches != null -> matches.singleOrNull()?.index
                aligned -> offset + visibleIndices.getValue(row.id)
                else -> null
            }
            if (index == null || !removed.add(index)) return null
            val match = transcript[index]
            if (!whole && row.role == "assistant" && row == visible.first() && match.messageId != row.id) return null
            if (match.contentJson.isNotBlank() || match.role != row.role || match.content != row.content || match.reasoningContent.isNotBlank() ||
                match.toolCallsJson.isNotBlank() || match.toolCallId.isNotBlank()) return null
            if (match.messageId.isNotEmpty() && byId[match.messageId]?.size != 1) return null
            // A single transcript answer can have several displayed pieces (retry, segmented streaming).
            if (row.role == "assistant" && match.messageId.isNotBlank() && assistantOwners[match.messageId] != 1) return null
        }
        return transcript.filterIndexed { i, _ -> i !in removed }
    }
}
