package io.github.mangi.eta.agent.poker

import android.content.Context
import android.os.SystemClock
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.model.ProviderClientFactory
import io.github.mangi.eta.agent.operate.QuickScreenModel
import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** 向用户的默认模型要一步棋：一个不思考的小请求，等不到就返回 null，由本机顶上。 */
internal class PokerModel(
    private val offline: () -> Boolean,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
    private val ask: (AgentRunController, String, String) -> String,
) {
    private var misses = 0
    private var restUntil = 0L

    suspend fun reply(question: String): String? {
        // 老系统打牌时整机断网，问不出去就别等。
        if (clock() < restUntil || offline()) return null
        val controller = AgentRunController()
        return coroutineScope {
            val work = async(Dispatchers.IO) { runCatching { ask(controller, PokerAdvisor.PROMPT, question) } }
            val result = try { work.await() } catch (cancelled: CancellationException) { controller.cancel(); throw cancelled }
            result.onSuccess { misses = 0 }.onFailure { failure ->
                AndroidAgentLogger.warn("poker model failed: type=${failure.safeLogType()}")
                // 连着几次都不行就歇一会儿，免得每一手都白等。
                if (++misses >= MISSES) { misses = 0; restUntil = clock() + REST_MS }
            }.getOrNull()
        }
    }

    companion object {
        const val WAIT_MS = 3_500L
        const val MISSES = 3
        const val REST_MS = 60_000L

        fun of(context: Context, config: AgentModelClient.ModelConfig) = PokerModel({ PokerSession.phoneOffline(context) }) { controller, system, user ->
            QuickScreenModel(config, ProviderClientFactory.getClient(config), controller, timeoutMs = WAIT_MS).ask(system, user, emptyList())
        }
    }
}
