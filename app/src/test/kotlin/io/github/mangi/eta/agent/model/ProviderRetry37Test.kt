package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.agent.runtime.RetryWindows
import org.junit.Assert.*
import org.junit.Test

class ProviderRetry37Test {
    @Test fun parsedSecondsDateAndBadValues() {
        assertEquals(7000L, RetryAfter37.millis(" 7 "))
        assertEquals(0L, RetryAfter37.millis("0"))
        assertEquals(10_000L, RetryAfter37.millis("Thu, 1 Jan 1970 00:00:11 GMT", 1000L))
        assertNull(RetryAfter37.millis("-1"))
        assertNull(RetryAfter37.millis("Friday"))
        assertTrue(RetryAfter37.millis("99999999999999999999999999")!! > RetryAfter37.LIMIT_MS)
    }

    @Test fun oneRunCannotWakeAnotherOrBypassPause() {
        val a = AgentRunController().apply { runtimeRunId = "a" }
        val b = AgentRunController().apply { runtimeRunId = "b" }
        val first = RetryWindows.open(a, 1, 30000L)
        val second = RetryWindows.open(b, 1, 30000L)
        try {
            b.pause()
            assertFalse(second.now())
            assertTrue(RetryWindows.live("assistant-a-retry-1")!!.now())
            assertEquals(0L, first.latch.count)
            assertEquals(1L, second.latch.count)
            assertFalse(first.now())
        } finally {
            first.close()
            second.close()
        }
        assertNull(RetryWindows.live("assistant-b-retry-1"))
    }

    @Test fun noExtraAttemptBeyondOneMinute() {
        for (header in listOf("0", "7", "60", "61", "garbage")) {
            val waits = mutableListOf<Long>()
            var count = 0
            val provider = object : AgentProviderClient {
                override val id = "fixture"
                override val capabilities = ProviderCapabilities(EndpointKind.CHAT_COMPLETIONS)
                override fun complete(request: ProviderRequest, runController: AgentRunController, onEvent: (ProviderEvent) -> Unit): ProviderResponse {
                    if (++count == 1) throw AgentModelFailure.http(429, "", retryAfter = header)
                    throw AgentModelFailure.http(403, "")
                }
            }
            val request = ProviderRequest(AgentModelClient.ModelConfig(
                baseUrl = "https://example.invalid", apiKey = "", model = "test", systemPrompt = "",
            ), emptyList())
            val error = assertThrows(AgentModelFailure::class.java) {
                AgentModelRetry { _, ms -> waits.add(ms) }.complete(1, request, provider, AgentRunController(), {}, { _, _ -> }, {})
            }
            if (header == "61") {
                assertEquals(1, count)
                assertTrue(waits.isEmpty())
                assertTrue(error.message.orEmpty().contains("61"))
            } else {
                assertEquals(listOf((header.toLongOrNull() ?: 2L) * 1000), waits)
            }
        }
    }
}
