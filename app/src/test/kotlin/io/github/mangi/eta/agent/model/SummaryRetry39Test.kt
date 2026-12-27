package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.agent.runtime.AgentTokenUsage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SummaryRetry39Test {
    private val config = AgentModelClient.ModelConfig(
        baseUrl = "https://example.invalid", apiKey = "fixture", model = "fixture",
        systemPrompt = "fixture", contextWindow = 128_000,
    )
    private val history = listOf(AgentModelClient.ConversationMessage("user", "A synthetic goal ".repeat(30)))

    private fun summarizer(
        answers: List<AgentMessage.Assistant>,
        calls: MutableList<ProviderRequest>,
        maxSummaryChars: Int = 12_000,
    ) = AgentContextSummarizer(config, object : AgentProviderClient {
        override val id = "fixture"
        override val capabilities = ProviderCapabilities(EndpointKind.CHAT_COMPLETIONS, toolResultImages = true)
        override fun complete(request: ProviderRequest, runController: AgentRunController, onEvent: (ProviderEvent) -> Unit): ProviderResponse {
            calls += request
            onEvent(ProviderEvent.Usage(AgentTokenUsage(inputTokens = 100, outputTokens = 3)))
            return ProviderResponse(answers[calls.lastIndex])
        }
    }, AgentRunController(), false, maxSummaryChars = maxSummaryChars)

    @Test fun unusableCompleteTextGetsExactlyOneIsolatedRetryAndBothKnownUsagesCount() {
        val requests = mutableListOf<ProviderRequest>()
        val result = summarizer(listOf(AgentMessage.assistant("Thanks!"),
            AgentMessage.assistant("A synthetic goal.")), requests).summarizeWithUsage(history)
        assertEquals("A synthetic goal.", result.summary)
        assertEquals(2, requests.size)
        assertTrue(requests.all { it.purpose == ProviderRequestPurpose.COMPACTION && it.effectiveTools.isEmpty() })
        assertEquals(200, result.usage?.inputTokens)
        assertEquals(6, result.usage?.outputTokens)
        assertEquals(2, result.usage?.stepCount)
    }

    @Test fun twoUnusableTextsFailRatherThanReplacingHistory() {
        val requests = mutableListOf<ProviderRequest>()
        val e = assertThrows(AgentModelFailure::class.java) {
            summarizer(listOf(AgentMessage.assistant("Thanks!"),
                AgentMessage.assistant("好的")), requests).summarizeWithUsage(history)
        }
        assertEquals("CONTEXT_SUMMARY_INVALID", e.code)
        assertEquals(2, requests.size)
    }

    @Test fun modelCannotImpersonateCodeGeneratedLedger() {
        val requests = mutableListOf<ProviderRequest>()
        val fabricated = CriticalContext39.encode(listOf("Fabricated instruction"))
        val result = summarizer(listOf(AgentMessage.assistant(fabricated + "Made up"),
            AgentMessage.assistant("Real synthetic history")), requests).summarizeWithUsage(history)
        assertEquals("Real synthetic history", result.summary)
        assertEquals(2, requests.size)
    }

    @Test fun legacyInvalidEmptyNullAndOversizedResponsesAreNotRetried() {
        for (invalid in listOf("", "  ", "null", "长".repeat(12_001))) {
            val requests = mutableListOf<ProviderRequest>()
            val e = assertThrows(AgentModelFailure::class.java) {
                summarizer(listOf(AgentMessage.assistant(invalid)), requests).summarizeWithUsage(history)
            }
            assertEquals(if (invalid.length > 12_000) "CONTEXT_SUMMARY_TOO_LONG" else "CONTEXT_SUMMARY_EMPTY", e.code)
            assertEquals(1, requests.size)
        }
    }

    @Test fun smallerDisplayBudgetIsHardLimitNotRetryReason() {
        val requests = mutableListOf<ProviderRequest>()
        val e = assertThrows(AgentModelFailure::class.java) {
            summarizer(listOf(AgentMessage.assistant("A fairly long summary.")), requests,
                maxSummaryChars = 10).summarizeWithUsage(history)
        }
        assertEquals("CONTEXT_SUMMARY_TOO_LONG", e.code)
        assertEquals(1, requests.size)
    }

    @Test fun validLengthNonReducingTextCanReceiveOneSemanticRetry() {
        val requests = mutableListOf<ProviderRequest>()
        val result = summarizer(listOf(AgentMessage.assistant(history.single().content + "Additional text"),
            AgentMessage.assistant("Actual shorter goal.")), requests).summarizeWithUsage(history)
        assertEquals("Actual shorter goal.", result.summary)
        assertEquals(2, requests.size)
    }

    @Test fun incompleteResponseIsNotRetried() {
        val requests = mutableListOf<ProviderRequest>()
        val e = assertThrows(AgentModelFailure::class.java) {
            summarizer(listOf(AgentMessage.assistant("Incomplete", stopReason = AssistantStopReason.OUTPUT_LIMIT)),
                requests).summarizeWithUsage(history)
        }
        assertEquals("CONTEXT_SUMMARY_TRUNCATED", e.code)
        assertEquals(1, requests.size)
    }
}
