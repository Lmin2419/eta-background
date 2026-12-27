package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.model.AgentModelClient.ConversationMessage
import io.github.mangi.eta.agent.runtime.AgentRuntimeRunExecutor
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationReferenceSummaryTest {
    private fun expand(vararg messages: ConversationMessage): String {
        val resolved = AgentRuntimeRunExecutor.buildConversationResolution("conv-old", "历史", messages.toList())
        return AgentComposerPromptExpander.expand(
            basePrompt = "继续",
            directives = AgentComposerDirectives(
                contextReferences = listOf(AgentContextReference.ConversationSummary("conv-old", "历史", "")),
            ),
            resolveSkill = { error("unexpected skill") },
            readMindVault = { null },
            resolveConversation = { ComposerMemoryEntries.summary(resolved) },
            currentConversationId = "conv-current",
        )
    }

    private fun assertTruncated(prompt: String) {
        assertTrue(prompt.contains("""truncated="true">"""))
        assertTrue(prompt.contains("""conversation_history(conversation_id="conv-old""""))
        assertFalse(prompt.contains("完整用户/助手对话记录"))
    }

    @Test fun singleTurnLargerThanSummaryBudgetKeepsTheOriginalIdAndMissingByteCount() {
        val retained = "中".repeat(7_999)
        val prompt = expand(ConversationMessage("assistant", retained + "🌙尾"))
        assertTruncated(prompt)
        assertTrue(prompt.contains("""original_messages="1" retained_messages="1" omitted_messages="0" omitted_bytes="7""""))
        assertTrue(prompt.contains("[0] assistant:\n$retained\n</context_reference>"))
        assertFalse(prompt.contains("尾"))
    }

    @Test fun newestTurnAtLimitStillReportsOmittedOlderTurnsAndCheckpoints() {
        val newest = "新".repeat(8_000)
        val prompt = expand(
            ConversationMessage("assistant", "旧摘要", contextSummary = true),
            ConversationMessage("tool", "工具噪声"),
            ConversationMessage("user", newest),
        )
        assertTruncated(prompt)
        assertTrue(prompt.contains("""compacted="true" original_messages="2" retained_messages="1" omitted_messages="1""""))
        assertTrue(prompt.contains("[2] user:\n$newest"))
        assertFalse(prompt.contains("旧摘要"))
        assertFalse(prompt.contains("工具噪声"))
    }

    @Test fun exactBudgetWithOnlyToolMessagesFilteredDoesNotReportTruncation() {
        val prompt = expand(
            ConversationMessage("user", "初"),
            ConversationMessage("tool", "不可见"),
            ConversationMessage("assistant", "答".repeat(7_999)),
        )
        assertTrue(prompt.contains("""original_messages="2" retained_messages="2" omitted_messages="0" omitted_bytes="0""""))
        assertTrue(prompt.contains("""truncated="false">"""))
        assertTrue(prompt.contains("完整用户/助手对话记录"))
        assertFalse(prompt.contains("conversation_history("))
    }
}
