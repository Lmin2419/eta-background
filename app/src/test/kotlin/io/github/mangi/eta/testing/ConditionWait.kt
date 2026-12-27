@file:JvmName("ConditionWait")

package io.github.mangi.eta.testing

import java.util.concurrent.TimeUnit
import java.util.function.BooleanSupplier
import java.util.concurrent.locks.LockSupport

/** 只在后台工作还没完成时让出处理器。pump 可推进 Robolectric 的虚拟时钟，超时用真实单调时钟。 */
internal inline fun awaitUntil(deadlineNanos: Long, ready: () -> Boolean, pump: () -> Unit = {}): Boolean {
    var backoff = 100_000L
    while (!ready()) {
        if (deadlineNanos - System.nanoTime() <= 0) return false
        pump()
        if (ready()) return true
        val remaining = deadlineNanos - System.nanoTime()
        if (remaining <= 0) return false
        LockSupport.parkNanos(minOf(backoff, remaining))
        if (Thread.interrupted()) throw InterruptedException()
        backoff = minOf(backoff * 2, 4_000_000L)
    }
    return true
}

internal inline fun awaitFor(timeoutMs: Long, ready: () -> Boolean, pump: () -> Unit = {}): Boolean =
    awaitUntil(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs), ready, pump)

@Throws(InterruptedException::class)
internal fun waitFor(timeoutMs: Long, ready: BooleanSupplier): Boolean =
    awaitFor(timeoutMs, ready::getAsBoolean)
