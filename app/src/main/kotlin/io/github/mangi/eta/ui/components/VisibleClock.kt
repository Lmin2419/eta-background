package io.github.mangi.eta.ui.components

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.shareIn

/** 本机任务用单调时钟，电脑发来的时间用墙上时钟。看不见时不轮询，回来直接按时间差补齐。 */
internal data class TimeSample(val elapsedMs: Long = SystemClock.elapsedRealtime(), val wallMs: Long = System.currentTimeMillis())

internal class VisibleClock(scope: CoroutineScope, read: () -> TimeSample = { TimeSample() }) {
    private val ticks = flow {
        while (true) {
            emit(read())
            delay(1_000L)
        }
    }.shareIn(scope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), replay = 1)

    @Composable
    fun now(): TimeSample {
        val sample by ticks.collectAsStateWithLifecycle(initialValue = remember { TimeSample() })
        return sample
    }
}

/** 状态只活在有订阅者的一秒内；最后一个可见计时器离开时立刻停。 */
internal val visibleClock by lazy { VisibleClock(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) }
