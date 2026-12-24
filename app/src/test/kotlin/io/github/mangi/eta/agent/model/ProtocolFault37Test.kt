package io.github.mangi.eta.agent.model

import com.sun.net.httpserver.HttpServer
import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.data.model.GeminiEndpointMode
import io.github.mangi.eta.data.model.OpenAiEndpointMode
import io.github.mangi.eta.data.model.ProviderTypes
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Real loopback HTTP, including each provider's request builder, cancellation hook and SSE reader. */
@RunWith(Parameterized::class)
class ProtocolFault37Test(private val endpoint: String, private val fault: String) {
    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0} {1}")
        fun cases() = EndpointKind.entries.flatMap { kind ->
            listOf("401","402","403","404","408","413","429","500","503","empty","html","invalid",
                "tool","partial","unicode","slow").map { arrayOf(kind.name, it) }
        }
    }

    private fun client() = when (EndpointKind.valueOf(endpoint)) {
        EndpointKind.CHAT_COMPLETIONS -> OpenAiChatCompletionsProvider
        EndpointKind.RESPONSES -> OpenAiResponsesProvider
        EndpointKind.ANTHROPIC_MESSAGES -> AnthropicMessagesProvider
        EndpointKind.GEMINI_INTERACTIONS -> GeminiInteractionsProvider
        EndpointKind.GEMINI_GENERATE_CONTENT -> GeminiGenerateContentProvider
        EndpointKind.VERTEX_GENERATE_CONTENT -> VertexGenerateContentProvider
    }

    private fun body(): ByteArray {
        val data = when (fault) {
            "empty" -> ""
            "html" -> "<html><head><title>Offline</title></head></html>"
            "invalid" -> "data: not-json\n\n"
            "unicode" -> return "data: {\"text\":\"".toByteArray() + "始".toByteArray().copyOf(2)
            "tool" -> "data: {\"type\":\"tool_call\",\"arguments\":{\"name\":\""
            "partial" -> {
                val frame = when (EndpointKind.valueOf(endpoint)) {
                    EndpointKind.CHAT_COMPLETIONS -> """{"choices":[{"delta":{"content":"片段"}}]}"""
                    EndpointKind.RESPONSES -> """{"type":"response.output_text.delta","delta":"片段","output_index":0,"content_index":0}"""
                    EndpointKind.ANTHROPIC_MESSAGES -> """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"片段"}}"""
                    EndpointKind.GEMINI_INTERACTIONS -> """{"event_type":"content.delta","index":0,"delta":{"type":"text","text":"片段"}}"""
                    else -> """{"candidates":[{"content":{"parts":[{"text":"片段"}]}}]}"""
                }
                "data: $frame\n\n"
            }
            else -> """{"error":{"message":"fixture"}}"""
        }
        return data.toByteArray()
    }

    @Test fun neverCommitsOrRunsAToolFromIncompleteData() {
        val received = CountDownLatch(1)
        val release = CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val worker = Executors.newSingleThreadExecutor()
        val controller = AgentRunController()
        val completed = AtomicBoolean()
        server.createContext("/") { exchange ->
            exchange.use {
                it.requestBody.use { request -> check(request.readBytes().isNotEmpty()) }
                received.countDown()
                if (fault == "slow") release.await(15, TimeUnit.SECONDS)
                it.responseHeaders.add("Content-Type", if (fault == "html") "text/html" else "text/event-stream")
                it.responseHeaders.add("Retry-After", "7")
                it.sendResponseHeaders(fault.toIntOrNull() ?: 200, 0)
                it.responseBody.use { out -> out.write(body()) }
            }
        }
        server.start()
        try {
            val api = client()
            val vertex = api === VertexGenerateContentProvider
            val request = ProviderRequest(AgentModelClient.ModelConfig(
                baseUrl = "http://127.0.0.1:${server.address.port}/v1", apiKey = "fixture", systemPrompt = "",
                reasoningEffort = io.github.mangi.eta.data.model.ReasoningEffort.DEFAULT,
                model = if (vertex) "gemini-4-neon" else "gemini-3.8-flash",
                providerType = when {
                    vertex || endpoint.startsWith("GEMINI") -> ProviderTypes.GEMINI
                    api === AnthropicMessagesProvider -> ProviderTypes.ANTHROPIC
                    else -> ProviderTypes.OPENAI_COMPATIBLE
                },
                geminiEndpointMode = if (vertex) GeminiEndpointMode.VERTEX_AI else GeminiEndpointMode.AI_STUDIO,
                openAiEndpointMode = if (api === OpenAiResponsesProvider) OpenAiEndpointMode.RESPONSES else OpenAiEndpointMode.CHAT_COMPLETIONS,
            ), listOf(AgentMessage.userText("hello", isRunStart = true)))
            val attempt = worker.submit<Throwable?> {
                runCatching {
                    api.complete(request, controller) {
                        if (it is ProviderEvent.Completed || it is ProviderEvent.HostedToolStarted) completed.set(true)
                    }
                }.exceptionOrNull()
            }
            if (fault == "slow") {
                assertTrue(received.await(8, TimeUnit.SECONDS))
                controller.cancel()
            }
            val error = attempt.get(if (fault == "slow") 1L else 10L, TimeUnit.SECONDS)
            assertEquals("Did not reach fixture: $error", 0L, received.count)
            assertNotNull("Truncated response accepted", error)
            assertFalse(completed.get())
            if (fault != "slow") {
                val failure = AgentModelFailure.transport(error as Exception)
                assertNotNull(error.toString(), failure)
                assertFalse(failure!!.message.isNullOrBlank())
                fault.toIntOrNull()?.let { assertEquals("HTTP_$it", failure.code) }
                if (fault == "429" || fault == "503") assertEquals(7000L, failure.retryAfterMs)
            }
        } finally {
            release.countDown()
            worker.shutdownNow()
            server.stop(0)
        }
    }
}
