package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.runtime.AgentRunCancelledException
import io.github.mangi.eta.agent.runtime.AgentRunController
import java.io.IOException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLHandshakeException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AgentModelRetryTest {
    @Test
    fun disconnectedRequestDoesNotRetryWhilePausedAndResumesOnlyOnUserAction() {
        val controller = AgentRunController()
        val entered = java.util.concurrent.CountDownLatch(1)
        val calls = java.util.concurrent.atomic.AtomicInteger()
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        try {
            val result = executor.submit<Result<Unit>> {
                runCatching {
                    complete(AgentModelRetry { _, _ -> }, provider { _, _ ->
                        if (calls.incrementAndGet() == 1) {
                            controller.pause()
                            entered.countDown()
                            throw IOException("network unavailable while screen is off")
                        }
                        response()
                    }, controller)
                    Unit
                }
            }
            assertTrue(entered.await(2, java.util.concurrent.TimeUnit.SECONDS))
            assertThrows(java.util.concurrent.TimeoutException::class.java) {
                result.get(150, java.util.concurrent.TimeUnit.MILLISECONDS)
            }
            assertEquals(1, calls.get())
            controller.resume()
            result.get(2, java.util.concurrent.TimeUnit.SECONDS).getOrThrow()
            assertEquals(2, calls.get())
        } finally { controller.cancel(); executor.shutdownNow() }
    }

    @Test
    fun retriesAreBoundedAndBackoffIsPerModelRound() {
        val delays = mutableListOf<Long>()
        val retry = AgentModelRetry { _, delay -> delays += delay }
        var calls = 0
        val failure = assertThrows(AgentModelFailure::class.java) {
            complete(retry, provider { _, _ -> calls++; throw SocketTimeoutException("timeout") })
        }
        assertEquals(9, calls)
        assertEquals(listOf(2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L, 30_000L, 30_000L), delays)
        assertTrue(failure.message.orEmpty().contains("已重试 8 次"))
        delays.clear()
        calls = 0
        val result = complete(retry, provider { _, _ ->
            if (calls++ == 0) throw IOException("connection reset")
            response()
        })
        assertEquals(2, result.round)
        assertEquals(listOf(2_000L), delays)
    }

    @Test
    fun cancellationDuringBackoffStopsBeforeAnotherRequest() {
        val controller = AgentRunController()
        var calls = 0
        assertThrows(AgentRunCancelledException::class.java) {
            complete(
                AgentModelRetry { control, _ -> control.cancel() },
                provider { _, _ -> calls++; throw SocketTimeoutException() },
                controller,
            )
        }
        assertEquals(1, calls)
    }

    @Test
    fun callbackFailuresAndHostedToolFailuresDoNotReplayProvider() {
        val noRetry = AgentModelRetry { _, _ -> fail("不应重试") }
        val callbackFailure = IOException("checkpoint write failed")
        val thrown = assertThrows(IOException::class.java) {
            complete(noRetry, provider { _, emit ->
                emit(ProviderEvent.RequestStarted)
                response()
            }, onProviderEvent = { _, _ -> throw callbackFailure })
        }
        assertSame(callbackFailure, thrown)
        assertThrows(AgentModelFailure::class.java) {
            complete(noRetry, provider { _, emit ->
                emit(ProviderEvent.HostedToolStarted("search-1", "web_search"))
                throw SocketTimeoutException()
            })
        }
    }

    @Test
    fun classifiesTransientFailuresWithoutRetryingPermanentFailures() {
        for (status in listOf(408, 429, 500, 502, 503, 504, 529)) {
            assertTrue(AgentModelFailure.http(status, "").retryable)
        }
        for (status in listOf(400, 401, 403, 404)) {
            assertFalse(AgentModelFailure.http(status, "").retryable)
        }
        assertFalse(AgentModelFailure.http(429, """{"error":{"code":"insufficient_quota"}}""").retryable)
        assertNull(AgentModelFailure.transport(SSLHandshakeException("certificate")))
        assertNull(AgentModelFailure.transport(org.json.JSONException("invalid JSON")))
        assertTrue(AgentModelFailure.stream(JSONObject().put("type", "overloaded_error"), "过载").retryable)
        assertTrue(AgentModelFailure.stream(JSONObject().put("type", "service_unavailable_error"), "服务暂不可用").retryable)
        assertTrue(AgentModelFailure.stream(JSONObject().put("code", "SERVICE_UNAVAILABLE"), "服务不可用").retryable)
        assertTrue(AgentModelFailure.stream(JSONObject().put("type", "Overloaded"), "过载").retryable)
        assertTrue(AgentModelFailure.stream(JSONObject().put("code", "internal_server_error"), "内部错误").retryable)
        assertTrue(
            AgentModelFailure.stream(
                JSONObject().put("message", "The service is temporarily unavailable. Please retry your request."),
                "暂不可用",
            ).retryable,
        )
        assertTrue(
            AgentModelFailure.stream(
                JSONObject().put("message", "stream disconnected before completion"),
                "断流",
            ).retryable,
        )
        assertFalse(
            AgentModelFailure.stream(
                JSONObject().put("type", "service_unavailable_error").put("code", "insufficient_quota"),
                "额度不足",
            ).retryable,
        )
        assertFalse(
            AgentModelFailure.stream(
                JSONObject().put("type", "FreeUsageLimitError").put("message", "The service is temporarily unavailable"),
                "套餐限额",
            ).retryable,
        )
        assertFalse(AgentModelFailure.stream(JSONObject().put("type", "authentication_error"), "认证失败").retryable)
        assertEquals("HTTP_413", AgentModelFailure.http(413, "").code)
        assertEquals(
            "CONTEXT_OVERFLOW",
            AgentModelFailure.http(400, """{"error":{"message":"decoded body exceeds 50331648 bytes"}}""").code,
        )
        // 限流文案中出现 "Too many tokens" 不得误判为 CONTEXT_OVERFLOW，而应保留 429 可重试属性。
        val throttled = AgentModelFailure.http(
            429,
            """{"error":{"message":"ThrottlingException: Too many tokens, please wait before trying again."}}""",
        )
        assertEquals("HTTP_429", throttled.code)
        assertTrue(throttled.retryable)
        assertFalse(AgentModelFailure.http(503, "secret request text").message.orEmpty().contains("secret"))
    }

    @Test
    fun busyThrottledAndPartialRepliesRetryTheModelOnly() {
        val failures = listOf(
            AgentModelFailure.stream(JSONObject().put("type", "Overloaded"), "忙"),
            AgentModelFailure.http(429, """{"error":{"message":"Too many tokens"}}""", retryAfter = "3"),
            AgentModelFailure.stream(JSONObject().put("message", "stream disconnected before completion"), "断流"),
        )
        for ((index, failure) in failures.withIndex()) {
            var calls = 0
            val waits = mutableListOf<Long>()
            val result = complete(AgentModelRetry { _, ms -> waits += ms }, provider { _, emit ->
                if (calls++ == 0) {
                    if (index == 2) emit(ProviderEvent.BlockDelta(AssistantBlockKind.TEXT, 0, "一半"))
                    throw failure
                }
                response()
            })
            assertEquals(2, result.round)
            assertEquals(2, calls)
            assertEquals(listOf(if (index == 1) 3_000L else 2_000L), waits)
        }
        assertTrue(AgentModelFailure.stream(
            JSONObject().put("type", "rate_limit_error").put("message", "Too many tokens"), "限流",
        ).retryable)
    }

    private fun complete(
        retry: AgentModelRetry,
        provider: AgentProviderClient,
        controller: AgentRunController = AgentRunController(),
        onProviderEvent: (Int, ProviderEvent) -> Unit = { _, _ -> },
    ) = retry.complete(
        initialRound = 1,
        request = ProviderRequest(
            AgentModelClient.ModelConfig(
                baseUrl = "https://example.invalid",
                apiKey = "test-key",
                model = "test-model",
                systemPrompt = "",
            ),
            emptyList(),
        ),
        provider = provider,
        controller = controller,
        onEvent = {},
        onProviderEvent = onProviderEvent,
        discardAttemptReasoning = {},
    )

    private fun response() = ProviderResponse(AgentMessage.assistant(content = "完成", rawStopReason = "stop"))

    private fun provider(action: (ProviderRequest, (ProviderEvent) -> Unit) -> ProviderResponse) =
        object : AgentProviderClient {
            override val id = "test"
            override val capabilities = ProviderCapabilities(EndpointKind.CHAT_COMPLETIONS, toolResultImages = false)
            override fun complete(
                request: ProviderRequest,
                runController: AgentRunController,
                onEvent: (ProviderEvent) -> Unit,
            ) = action(request, onEvent)
        }
}
