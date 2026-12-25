package io.github.mangi.eta.ui.artifact

import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

class CompletedWindowReuse38Test {
    @Test fun streamingTailReusesTheCompletedListAcrossTokens() {
        val history = List(1200) { AgentMessageUi("a$it", "answer $it") }
        val question = UserMessageUi("u", "修改")
        fun messages(part: String): List<AgentChatMessageUi> =
            history + question + AgentMessageUi("stream", part, isStreaming = true)
        val completed = ArtifactHistory.completedWindow(messages("first"))
        assertEquals(119, completed.size)
        var previous = completed
        repeat(50) {
            previous = ArtifactHistory.completedWindow(messages("token $it"), previous)
            assertSame(completed, previous)
        }
    }

    @Test fun shrinkingEditingAndCompletingTheWindowRetainExactlyTheCurrentRows() {
        val a = AgentMessageUi("a", "a")
        val b = AgentMessageUi("b", "b")
        val question = UserMessageUi("u", "修改")
        val previous = ArtifactHistory.completedWindow(listOf(a, b, question))
        val shortened = ArtifactHistory.completedWindow(listOf(a, b), previous)
        assertEquals(listOf(a, b), shortened)
        assertNotSame(previous, shortened)
        val replacement = b.copy(content = "edited")
        val edited = ArtifactHistory.completedWindow(listOf(a, replacement), shortened)
        assertEquals(listOf(a, replacement), edited)
        assertSame(replacement, edited.last())
        val finished = AgentMessageUi("stream", "final")
        val complete = ArtifactHistory.completedWindow(listOf(a, replacement, finished), edited)
        assertEquals(listOf(a, replacement, finished), complete)
        assertEquals(emptyList<AgentChatMessageUi>(), ArtifactHistory.completedWindow(emptyList(), complete))
        assertFalse(previous === complete)
        assertEquals(listOf(question, a), ArtifactHistory.completedWindow(listOf(question, a), previous))
    }

    @Test fun movingRawWindowNeverRescuesAnOlderCompletedRow() {
        val history = List(120) { AgentMessageUi("a$it", "answer $it") }
        val previous = ArtifactHistory.completedWindow(history)
        val partial = AgentMessageUi("stream", "new", isStreaming = true)
        val next = ArtifactHistory.completedWindow(history + partial, previous)
        assertEquals(history.drop(1), next)
        assertNotSame(previous, next)
        assertSame(next, ArtifactHistory.completedWindow(history + partial.copy(content = "more"), next))
    }

    @Test fun markerSearchKeepsBothFenceKindsAndMixedFenceRejection() {
        val edit = UserMessageUi("edit", "修改一下")
        for (marker in listOf("```", "~~~")) {
            val first = AgentMessageUi("a", "${marker}html\n<html>one</html>\n$marker")
            val last = first.copy(id = "b", content = first.content.replace("one", "two"))
            assertEquals(2, ArtifactHistory.groups(listOf(first, edit, last)).getValue("b").items.size)
            val other = if (marker == "```") "~~~" else "```"
            assertEquals(emptyMap<String, Revisions>(), ArtifactHistory.groups(listOf(first, edit,
                last.copy(content = last.content + "\n" + other))))
        }
    }
}
