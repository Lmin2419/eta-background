package io.github.mangi.eta.agent.voice

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import io.github.mangi.eta.ui.components.StatusRing
import io.github.mangi.eta.ui.model.TaskVisualStatus
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.EtaGlow
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 听写时输入条里的波形：说的话从右边进来、往左走，静音时是一排小圆点。
 * 识别或处理时，波形沿圆周聚拢，交给与灵动岛相同的状态环并停止采样。
 * 音量一秒只报几次，这里逐帧抹平；只在绘制时读，不引起重组。
 */
@Composable
internal fun AssistantWaveform(listening: Boolean, level: () -> Float, modifier: Modifier = Modifier) {
    val motion = EtaTheme.motion
    val started by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val still = motion.reduceMotion || !started.isAtLeast(Lifecycle.State.STARTED)
    val period = motion.voiceColumnNanos
    val collapse = androidx.compose.animation.core.animateFloatAsState(if (listening) 0f else 1f, motion.unfold(!listening), label = "wave-ring")
    val folded by remember { androidx.compose.runtime.derivedStateOf { collapse.value >= .999f } }
    val mixed by remember { androidx.compose.runtime.derivedStateOf { collapse.value >= .8f } }
    Box(modifier, contentAlignment = Alignment.Center) {
        if (!folded) WaveBars(listening, level, still, period) { collapse.value }
        if (mixed) StatusRing(TaskVisualStatus.Running, Modifier.graphicsLayer {
            alpha = ((collapse.value - .80f) * 5f).coerceIn(0f, 1f)
        }, size = 22.dp)
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.WaveBars(listening: Boolean, level: () -> Float, still: Boolean, period: Long, collapse: () -> Float) {
    val latestLevel by rememberUpdatedState(level)
    val hears by rememberUpdatedState(listening)
    val history = remember { FloatArray(96) }
    val state = remember { longArrayOf(0L, 0L) } // 开始的时刻、已经走过的根数
    val envelope = remember { floatArrayOf(0f) }
    var now by remember { mutableLongStateOf(0L) }
    LaunchedEffect(still) {
        if (still) return@LaunchedEffect
        while (isActive) withFrameNanos { time ->
            if (state[0] == 0L) state[0] = time
            // 音量和听感差不多是对数关系，开方后小声说话也看得见起伏。
            val heard = if (hears) sqrt(latestLevel().coerceIn(0f, 1f)) else 0f
            envelope[0] += (heard - envelope[0]) * if (heard > envelope[0]) 0.35f else 0.12f
            val columns = (time - state[0]) / period
            state[1] = maxOf(state[1], columns - history.size)
            while (state[1] < columns) {
                state[1]++
                history[(state[1] % history.size).toInt()] = envelope[0] * jitter(state[1])
            }
            now = time
        }
    }
    Canvas(Modifier.matchParentSize()) {
        val stops = EtaGlow.stops
        val bar = 3.dp.toPx()
        val step = 6.dp.toPx()
        val count = (size.width / step).toInt().coerceAtMost(history.size - 2)
        val seconds = if (still) 0f else (now - state[0]) / 1_000_000_000f
        val slide = if (still) 0f else ((now - state[0]) % period) / period.toFloat()
        for (i in 0..count) {
            // i = 0 是最右边、刚进来的那一根。
            val x = size.width - bar - (i + slide - 1f) * step
            if (x < -bar || x > size.width - bar) continue
            val column = state[1] - i
            val loud = when {
                still -> 0.35f * jitter(i.toLong())
                !listening -> 0.10f * (1f + sin(seconds * 5f - i * 0.45f))
                column < 0 -> 0f
                else -> history[(column % history.size).toInt()]
            }
            val p = collapse().coerceIn(0f, 1f)
            val height = bar + (size.height - bar) * loud.coerceIn(0f, 1f) * (1f - p)
            val ring = wavePosition(x, size.width, size.height, p, seconds)
            // 往左越走越淡，最后两根像消失在边上。
            val age = (x / size.width).coerceIn(0f, 1f)
            drawRoundRect(
                color = lerp(stops.mid, stops.main, age),
                topLeft = Offset(ring.x - bar/2, ring.y - height/2),
                size = Size(bar, height),
                cornerRadius = CornerRadius(bar / 2f),
                alpha = (1f - ((p - .80f) * 5f).coerceIn(0f, 1f)) * (0.25f + 0.75f * age) * (x / (step * 2)).coerceIn(0f, 1f),
            )
        }
    }
}

/** 每一根自己的高低：同一根永远一样，走动时不会闪。 */
private fun jitter(column: Long): Float {
    val a = sin(column * 1.9 + 0.7) * 0.5 + sin(column * 0.73 * PI) * 0.5
    return (0.72 + 0.28 * a).toFloat()
}

internal fun wavePosition(x: Float, width: Float, height: Float, p: Float, seconds: Float): Offset {
    val theta = (x / width.coerceAtLeast(1f) * 2f * PI).toFloat() + seconds
    val radius = minOf(width, height) * .37f
    return Offset(x + (width / 2f + radius * kotlin.math.cos(theta) - x) * p,
        height / 2f + radius * sin(theta) * p)
}
