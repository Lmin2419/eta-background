package io.github.mangi.eta.ui.app

import android.app.Application
import io.github.mangi.eta.ui.model.AgentChatHomeUiState
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.model.UserMessageUi
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class ConversationSummariesTest {
    @Test fun titleOrderPreviewLimitAndSearchAcrossHistorySurviveSnapshotReplacement() {
        val model = ConversationSummaries(RuntimeEnvironment.getApplication(), { it.name }, { null })
        fun state(text: String) = AgentChatHomeUiState(
            messages = listOf(UserMessageUi("1", text), UserMessageUi("2", "文".repeat(70))),
            input = "", isStreaming = false, thinkingEnabled = false,
        )
        val snapshots = mapOf("a" to state("昨日计划"), "b" to state("其他"))
        fun project(query: String, rows: Map<String, AgentChatHomeUiState> = snapshots) = model.project(
            ConversationPaneUiState(emptyList(), "a", query), "a", rows, mapOf("a" to 10L, "b" to 20L),
            mapOf("a" to "甲", "b" to "乙"), emptyList(), emptySet(), emptyMap(),
        )
        assertEquals(listOf("乙", "甲"), project("").conversations.map { it.title })
        assertEquals("文".repeat(48), project("计划").conversations.single().preview)
        assertTrue(project("计划", snapshots + ("a" to state("已处理"))).conversations.isEmpty())
        model.remove("a")
        model.clear()
        assertEquals("a", project("甲").conversations.single().id)
    }
}
