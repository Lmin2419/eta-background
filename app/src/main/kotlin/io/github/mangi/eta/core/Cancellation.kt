package io.github.mangi.eta.core

import kotlinx.coroutines.CancellationException

/** 允许可选数据缺失，但不能让取消后的协程继续走默认值分支。 */
internal inline fun <T> catchUnlessCancelled(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Throwable) {
        Result.failure(failure)
    }
