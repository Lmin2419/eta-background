package io.github.mangi.eta.agent.model

import io.github.mangi.eta.R
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.agent.runtime.AgentEvent
import io.github.mangi.eta.agent.runtime.RetryWindows
import io.github.mangi.eta.agent.runtime.AgentRunController

/** 重试只包围模型请求；完整响应返回前不提交历史或执行本地工具。 */
internal class AgentModelRetry(
    private val maxRetries: Int = MAX_RETRIES,
    private val waitBeforeRetry: (AgentRunController, Long) -> Unit = { controller, delay ->
        controller.awaitRetryDelay(delay)
    },
) {
    data class Result(val round: Int, val response: ProviderResponse)

    fun complete(
        initialRound: Int,
        request: ProviderRequest,
        provider: AgentProviderClient,
        controller: AgentRunController,
        onEvent: (AgentEvent) -> Unit,
        onProviderEvent: (Int, ProviderEvent) -> Unit,
        discardAttemptReasoning: () -> Unit,
    ): Result {
        var round = initialRound
        var retries = 0
        while (true) {
            controller.throwIfCancelled()
            onEvent(AgentEvent.RoundStarted(round, request.messages.size))
            var hostedToolStarted = false
            var callbackFailed = false
            try {
                val response = provider.complete(request, controller) { event ->
                    if (event is ProviderEvent.HostedToolStarted) hostedToolStarted = true
                    try {
                        onProviderEvent(round, event)
                    } catch (failure: Exception) {
                        callbackFailed = true
                        throw failure
                    }
                }
                return Result(round, response)
            } catch (failure: Exception) {
                controller.throwIfCancelled()
                if (callbackFailed || Thread.currentThread().isInterrupted) throw failure
                val classified = AgentModelFailure.transport(failure) ?: throw failure
                if (hostedToolStarted) throw AgentModelFailure(
                    classified.code, false, classified.message.orEmpty(), classified,
                )
                if (!classified.retryable) throw classified
                val serverDelay = classified.retryAfterMs
                if (serverDelay != null && serverDelay > RetryAfter37.LIMIT_MS) {
                    val seconds = serverDelay / 1000 + if (serverDelay % 1000 == 0L) 0 else 1
                    throw AgentModelFailure(classified.code, false,
                        AppStrings.get(R.string.conversation_recovery_retry_later, "%1\$d 秒后再试，已保留此前的工具结果。", seconds),
                        classified, serverDelay)
                }
                val retryLimit = maxRetries.coerceAtLeast(0)
                if (retries == retryLimit) {
                    if (retryLimit == 0) throw classified
                    throw AgentModelFailure(
                        classified.code, false,
                        AppStrings.get(R.string.conversation_recovery_exhausted,
                            "%1\$s 已重试 %2\$d 次仍未恢复，已保留此前完成的工具结果。", classified.message.orEmpty(), retryLimit),
                        classified,
                    )
                }
                retries += 1
                // 2、4、8、16 秒后封顶 30 秒：服务忙时多等几轮，又不至于一次等太久（上游 54378acd）。
                val delayMs = serverDelay ?: minOf(BASE_DELAY_MS shl (retries - 1), MAX_DELAY_MS)
                val window = RetryWindows.open(controller, round, delayMs)
                try {
                    onEvent(AgentEvent.ModelRetryScheduled(round, retries, retryLimit, delayMs.toInt(), classified.code))
                    waitBeforeRetry(controller, delayMs)
                } finally {
                    window.close()
                }
                controller.throwIfCancelled()
                // 展示保留失败尝试，模型上下文与最终思考摘要只接纳成功尝试。
                discardAttemptReasoning()
                round += 1
            }
        }
    }

    companion object {
        internal const val MAX_RETRIES = 8
        private const val BASE_DELAY_MS = 2_000L
        private const val MAX_DELAY_MS = 30_000L
    }
}
