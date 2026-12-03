package io.github.mangi.eta.ui.app

import io.github.mangi.eta.agent.model.AgentModelClient.ConversationMessage
import io.github.mangi.eta.ui.model.*
import org.junit.Assert.*
import org.junit.Test

class SelectedMessageDeletionTest {
    private val rows = listOf(UserMessageUi("u1", "same"), AgentMessageUi("assistant-a-1-0", "a"),
        UserMessageUi("u2", "same"), AgentMessageUi("assistant-b-1-0", "b"))
    private val transcript = listOf(ConversationMessage("user", "same", messageId = "u1"),
        ConversationMessage("assistant", "a", messageId = "assistant-a-1"),
        ConversationMessage("user", "same", messageId = "u2"), ConversationMessage("assistant", "b", messageId = "assistant-b-1"))
    private val chat = AgentChatHomeUiState(rows, transcript, transcript, input = "draft", isStreaming = false, thinkingEnabled = false)

    @Test fun fullyAlignedLegacyRowsAllowDuplicateTextAndAllSelectedKeepsDraft() {
        val legacy = transcript.map { it.copy(messageId = "") }
        val old = chat.copy(history = legacy, journal = emptyList())
        val edit = checkNotNull(SelectedMessageDeletion.apply(old, setOf("u2")))
        assertEquals(listOf(rows[0], rows[1], rows[3]), edit.messages)
        assertEquals(listOf(legacy[0], legacy[1], legacy[3]), edit.history)
        assertEquals(edit.history, edit.journal)
        val empty = checkNotNull(SelectedMessageDeletion.apply(chat, rows.map { it.id }.toSet()))
        assertTrue(empty.messages.isEmpty() && empty.history.isEmpty() && empty.journal.isEmpty())
        assertEquals("draft", empty.input)
    }

    @Test fun incompleteOrAmbiguousHistoryRefusesEntireBatch() {
        val ids = setOf("u1", rows.last().id)
        val cases = listOf(
            chat.copy(journal = transcript.dropLast(1)),
            chat.copy(history = transcript + transcript.last()),
            chat.copy(history = listOf(ConversationMessage("system", contextSummary = true)) + transcript),
            chat.copy(history = transcript.dropLast(1) + transcript.last().copy(reasoningContent = "unselected thinking")),
            chat.copy(journal = transcript.dropLast(1) + transcript.last().copy(toolCallsJson = "[]")),
            chat.copy(messages = rows + AgentMessageUi("assistant-b-1-1", "another segment")),
            chat.copy(history = transcript.map { it.copy(messageId = "") }, hasEarlierMessages = true, messageStartIndex = 42),
        )
        cases.forEachIndexed { index, state -> assertNull("case $index", SelectedMessageDeletion.apply(state, ids)) }
        assertNull(SelectedMessageDeletion.apply(chat, setOf("u1", "stale")))
        assertNull(SelectedMessageDeletion.apply(chat, emptySet()))
        assertNull(SelectedMessageDeletion.apply(chat.copy(history = listOf(transcript.first())), setOf("u1")))
        assertNull(SelectedMessageDeletion.apply(chat.copy(journal = listOf(transcript.first())), setOf("u1")))
    }

    @Test fun verifiedPlainAnswerAfterToolsPreservesTheEntireUnselectedToolExchange() {
        val call = ConversationMessage("assistant", toolCallsJson = "[{}]", messageId = "assistant-a-0")
        val answer = ConversationMessage("tool", "tool output", toolCallId = "call")
        val mixed = transcript.take(1) + call + answer + transcript.drop(1)
        val edit = checkNotNull(SelectedMessageDeletion.apply(chat.copy(history = mixed, journal = mixed), setOf(rows.last().id)))
        assertEquals(rows.dropLast(1), edit.messages)
        assertEquals(mixed.dropLast(1), edit.history)
        assertEquals(edit.history, edit.journal)
    }

    @Test fun stableRowsInPagedSuffixPreserveEarlierTranscriptInBothCopies() {
        val partial = chat.copy(messages = rows.drop(2), messageStartIndex = 2, hasEarlierMessages = true)
        val edit = checkNotNull(SelectedMessageDeletion.apply(partial, setOf(rows.last().id)))
        assertEquals(listOf(rows[2]), edit.messages)
        assertEquals(2, edit.messageStartIndex)
        assertTrue(edit.hasEarlierMessages)
        assertEquals(transcript.dropLast(1), edit.history)
        assertEquals(edit.history, edit.journal)
    }
}
