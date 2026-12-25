package io.github.mangi.eta.ui.artifact

import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class CompletedWindow38Test {
    @Test fun partialTextDoesNotRestartHistoryButCompletionAndEditsDo() {
        val original = List(1200) { AgentMessageUi("a$it", "answer $it") }
        val question = UserMessageUi("u", "修改一下")
        fun key(part: String, streaming: Boolean = true, edit: String = "original") =
            ArtifactHistory.completedWindow(original + AgentMessageUi("last", edit) + question +
                AgentMessageUi("a", part, isStreaming = streaming))
        val first = key("a")
        assertEquals(119, first.size)
        assertEquals(first, key("abc"))
        assertNotEquals(first, key("abc", false))
        assertNotEquals(first, key("abc", edit = "changed"))
    }
}
