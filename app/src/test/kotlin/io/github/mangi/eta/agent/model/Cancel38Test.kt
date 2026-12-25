package io.github.mangi.eta.agent.model

import com.sun.net.httpserver.HttpServer
import io.github.mangi.eta.data.model.OpenAiEndpointMode
import io.github.mangi.eta.agent.runtime.AgentRunController
import java.net.InetSocketAddress
import java.util.concurrent.*
import org.junit.Test
import org.junit.Assert.*

class Cancel38Test {
    @Test fun stopEachProtocolWhileWaitingForHeaders() {
        val failures = mutableListOf<String>()
        for (provider in listOf(OpenAiChatCompletionsProvider, OpenAiResponsesProvider, AnthropicMessagesProvider,
            GeminiInteractionsProvider, GeminiGenerateContentProvider, VertexGenerateContentProvider)) {
            val started = CountDownLatch(1)
            val release = CountDownLatch(1)
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            val worker = Executors.newSingleThreadExecutor()
            val controller = AgentRunController()
            try {
                server.createContext("/") {
                    it.requestBody.use { body -> body.readBytes() }
                    started.countDown()
                    release.await(6, TimeUnit.SECONDS)
                    it.close()
                }
                server.start()
                val config = AgentModelClient.ModelConfig(baseUrl = "http://127.0.0.1:${server.address.port}",
                    model = "gemini-4-argon", vertexProject = "eta-fixture",
                    reasoningEffort = io.github.mangi.eta.data.model.ReasoningEffort.DEFAULT,
                    openAiEndpointMode = if (provider === OpenAiResponsesProvider) OpenAiEndpointMode.RESPONSES
                        else OpenAiEndpointMode.CHAT_COMPLETIONS, apiKey = "unused", systemPrompt = "fixture")
                val future = worker.submit<Throwable?> {
                    runCatching { provider.complete(ProviderRequest(config, listOf(AgentMessage.userText("hi"))), controller) }
                        .exceptionOrNull()
                }
                if (!started.await(5, TimeUnit.SECONDS)) {
                    failures += provider.id + " no request " + if (future.isDone) future.get()?.message else "pending"
                    continue
                }
                val at = System.nanoTime()
                controller.cancel()
                val error = runCatching { future.get(2, TimeUnit.SECONDS) }.getOrNull()
                val ms = (System.nanoTime() - at) / 1_000_000
                println("cancel ${provider.id} ${ms}ms ${error?.javaClass?.simpleName}")
                if (ms > 1000 || error !is io.github.mangi.eta.agent.runtime.AgentRunCancelledException) failures += provider.id
            } finally {
                release.countDown()
                worker.shutdownNow()
                server.stop(0)
            }
        }
        assertTrue(failures.toString(), failures.isEmpty())
    }
}
