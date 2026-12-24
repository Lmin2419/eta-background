package io.github.mangi.eta.agent.runtime

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.ArrayDeque
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

internal class AgentRunController {
    @Volatile internal var retryWindow: RetryWindows.Window? = null
    @Volatile internal var runtimeRunId: String? = null
    private val resources = CopyOnWriteArraySet<CancellableResource>()
    private val pauseListeners = CopyOnWriteArraySet<(Boolean) -> Unit>()

    @Volatile
    private var cancelled = false

    val isCancelled: Boolean
        get() = cancelled

    private val lock = ReentrantLock()
    private val pauseCondition = lock.newCondition()
    private val inputsDrained = lock.newCondition()
    private var activeInputs = 0
    private var manualOwner: String? = null

    /** Count the actual transport call, never a checkpoint waiting for resume. */
    fun <T> withScreenOperation(block: () -> T): T {
        lock.withLock {
            try { while (paused && !cancelled) pauseCondition.await() }
            catch (_: InterruptedException) { Thread.currentThread().interrupt(); throw AgentRunCancelledException() }
            if (cancelled) throw AgentRunCancelledException()
            activeInputs++
        }
        try { return block() } finally {
            lock.withLock { activeInputs--; inputsDrained.signalAll() }
        }
    }

    /** Pausing and admission share one lock: a new input cannot slip past the drain. */
    fun acquireManual(owner: String, timeoutMs: Long = 2500): Boolean = lock.withLock {
        if (cancelled || manualOwner != null && manualOwner != owner) return false
        manualOwner = owner
        pause(forAppTakeover = true)
        var remaining = TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        try { while (activeInputs > 0 && remaining > 0 && !cancelled) remaining = inputsDrained.awaitNanos(remaining) }
        catch (_: InterruptedException) { manualOwner = null; Thread.currentThread().interrupt(); return false }
        if (activeInputs != 0 || cancelled) { manualOwner = null; return false }
        true
    }

    fun releaseManual(owner: String) = lock.withLock {
        if (manualOwner == owner) manualOwner = null
        // Closing a preview never resumes a task.
    }
    private val steeringMessages = ArrayDeque<String>()
    private var acceptingSteering = true
    @Volatile
    private var paused = false
    @Volatile var pausedForAppTakeover: Boolean = false
        private set
    @Volatile var pausedForPreview: Boolean = false
        private set

    val isPaused: Boolean
        get() = paused

    @Volatile var resumeGeneration: Long = 0
        private set

    @Volatile var cancellationReason: String = "已停止"
        private set

    fun cancel(reason: String = "已停止") {
        lock.withLock { markCancelled(reason) }
        cancelResources()
    }

    private fun markCancelled(reason: String) {
        if (!cancelled) cancellationReason = reason
        cancelled = true
        acceptingSteering = false
        steeringMessages.clear()
        paused = false
        pausedForAppTakeover = false
        pausedForPreview = false
        pauseCondition.signalAll()
        inputsDrained.signalAll()
    }

    private fun cancelResources() {
        resources.forEach { resource ->
            runCatching { resource.cancel() }
        }
    }

    /**
     * 将补充指令排入下一个 turn。steering 不取消当前模型请求或工具批次。
     */
    fun steer(text: String): Boolean {
        val prompt = text.trim()
        if (prompt.isBlank()) return false
        lock.withLock {
            if (cancelled || !acceptingSteering) return false
            steeringMessages.addLast(prompt)
        }
        return true
    }

    /** 默认逐条消费，避免后来的补充指令越过前一条的模型回合。 */
    fun pollSteeringMessage(): String? =
        lock.withLock { steeringMessages.pollFirst() }

    /**
     * 自然结束前原子地消费最后一条 steering；若队列为空则永久关闭本 run 的接收入口。
     * 这样 Service 不会在 loop 已返回后仍把补充指令误报为已接收。
     */
    fun pollSteeringOrSeal(): String? =
        lock.withLock {
            steeringMessages.pollFirst()?.let { return it }
            acceptingSteering = false
            null
        }

    val hasPendingSteering: Boolean
        get() = lock.withLock { steeringMessages.isNotEmpty() }

    /**
     * 暂停执行：后续 [throwIfCancelled] 调用会阻塞挂起，直到 [resume] 或 [cancel]。
     * 在工作线程的检查点调用，不会阻塞调用方线程。
     */
    fun pause(forAppTakeover: Boolean = false) {
        lock.withLock {
            paused = true
            pausedForAppTakeover = forAppTakeover
            pausedForPreview = manualOwner != null
            pauseListeners.forEach { it(true) }
        }
    }

    /**
     * 恢复执行：唤醒被 [throwIfCancelled] 阻塞的工作线程，从挂起点继续。
     */
    fun resume(): Boolean = lock.withLock {
        if (manualOwner != null || cancelled) return false
        if (paused) resumeGeneration++
        paused = false
        pausedForAppTakeover = false
        pausedForPreview = false
        pauseListeners.forEach { it(false) }
        pauseCondition.signalAll()
        true
    }

    /** Child model calls obey the parent's screen-off/manual pause without sharing steering. */
    fun observePause(listener: (Boolean) -> Unit): ResourceBinding {
        pauseListeners.add(listener)
        return ResourceBinding { pauseListeners.remove(listener) }
    }

    fun linkChild(child: AgentRunController): ResourceBinding {
        val cancellation = register { child.cancel(cancellationReason) }
        val listener: (Boolean) -> Unit = { if (it) child.pause() else child.resume() }
        lock.withLock {
            pauseListeners.add(listener)
            if (paused) child.pause()
        }
        return ResourceBinding {
            lock.withLock { pauseListeners.remove(listener) }
            cancellation.close()
        }
    }

    /**
     * 检查点：若已取消则抛异常；若已暂停则阻塞挂起直到恢复或取消。
     * 在 agent 循环的每轮/每步调用，实现暂停可恢复、取消即终止。
     */
    fun throwIfCancelled() {
        try {
            lock.withLock {
                try {
                    while (paused && !cancelled) pauseCondition.await()
                } catch (e: InterruptedException) {
                    // Close admission and wake other waiters before releasing the lock.
                    markCancelled(cancellationReason)
                    throw e
                }
            }
        } catch (_: InterruptedException) {
            // Transport callbacks and child cancellation may acquire other locks.
            try {
                cancelResources()
            } finally {
                Thread.currentThread().interrupt()
            }
            throw AgentRunCancelledException()
        }
        if (cancelled) throw AgentRunCancelledException()
    }

    fun awaitRetryDelay(delayMs: Long) {
        throwIfCancelled()
        val cancelledLatch = retryWindow?.latch ?: CountDownLatch(1)
        val binding = register { cancelledLatch.countDown() }
        try {
            cancelledLatch.await(delayMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw AgentRunCancelledException()
        } finally {
            binding.close()
        }
        throwIfCancelled()
    }

    fun register(cancel: () -> Unit): ResourceBinding {
        val resource = CancellableResource(cancel)
        resources.add(resource)
        if (cancelled) resource.cancel()
        return ResourceBinding { resources.remove(resource) }
    }

    inner class ResourceBinding internal constructor(private val closeBlock: () -> Unit) {
        fun close() {
            closeBlock()
        }
    }

    private class CancellableResource(private val cancelBlock: () -> Unit) {
        private val cancelled = AtomicBoolean(false)

        @Volatile var cancellationReason: String = "已停止"
        private set

    fun cancel(reason: String = "已停止") {
            if (cancelled.compareAndSet(false, true)) cancelBlock()
        }
    }
}

internal class AgentRunCancelledException : RuntimeException("Agent run cancelled")
