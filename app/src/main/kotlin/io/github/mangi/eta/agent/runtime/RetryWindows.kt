package io.github.mangi.eta.agent.runtime

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch

/** A notice can shorten just its own live wait. There is no replay of an archived operation. */
internal object RetryWindows {
    private val active = ConcurrentHashMap<String, Window>()

    class Window(
        private val controller: AgentRunController,
        val id: String?,
        val started: Long,
        val duration: Long,
    ) {
        val latch = CountDownLatch(1)
        val remainingMs: Long get() = (duration - (System.nanoTime() - started) / 1_000_000L).coerceAtLeast(0)

        fun now(): Boolean {
            if (id == null || controller.isPaused || controller.isCancelled || !active.remove(id, this)) return false
            latch.countDown()
            return true
        }

        fun close() {
            if (id != null) active.remove(id, this)
            if (controller.retryWindow === this) controller.retryWindow = null
        }
    }

    fun open(controller: AgentRunController, round: Int, delayMs: Long): Window {
        val key = controller.runtimeRunId?.let { "assistant-$it-retry-$round" }
        val window = Window(controller, key, System.nanoTime(), delayMs)
        controller.retryWindow = window
        if (key != null) active[key] = window
        return window
    }

    fun live(id: String) = active[id]
}
