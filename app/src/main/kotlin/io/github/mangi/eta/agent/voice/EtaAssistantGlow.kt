package io.github.mangi.eta.agent.voice

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.EtaGlow
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.GlowStops
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.sin

/*
 * 长按电源键唤起时的光（2026122205 重做，34 号第 2 节）。
 *
 * 以前是贴着屏幕边缘走的一圈细线，常驻时两侧还留着光边：线太硬，又和任务流光长得一样。
 * 现在是一道没有边界的柔光：从电源键那里落下来，到底部往里拐，沿面板上沿一路走过去；
 * 它经过哪里，哪里就漫开一团光。面板从这片光里长出来，之后光在面板背后慢慢漂，说话时跟着音量涨一点。
 *
 * 只用径向渐变加画布变换，不用模糊：入场时每帧二十来个小渐变，常驻时四个，软件画布上也画得动。
 * 颜色取流光配色（EtaGlow）浅、中、主三档，不用最深那档（在浅色底上发灰）；换配色当场重画。
 * 减弱动效和横屏时没有下落那段，直接是铺好的样子；减弱动效时也不漂。
 */

/** 电源键在屏幕右边缘的高度（从上往下的比例）。 */
private const val POWER_BUTTON_HEIGHT_RATIO = 0.358f
/** 光头从电源键走到面板左上角要多久。 */
private const val FALL_SECONDS = 0.50f
/** 光尾：往回看多少步、每步隔多久。用时间取点，走得快就拖得长，停下来自然收短。 */
private const val TAIL_STEPS = 22
private const val TAIL_STEP_SECONDS = 0.008f
/** 一团光从冒出来到铺开要多久。 */
private const val BLOOM_SECONDS = 0.42f
private const val ENTRANCE_SECONDS = 0.64f
/** 面板从光里长出来的时刻：光头刚拐到底部。 */
internal const val ASSISTANT_PANEL_RISE_MS = 150L
/** 面板还没量到高度时，光停在离底边多高的地方。 */
private const val FALLBACK_PANEL_DP = 150f

/** 一团光：停在哪、多宽（都是屏宽的比例）、多高、什么时候冒出来（光头经过那里的时刻）、漂动的周期和相位、取哪档颜色。 */
private class Pool(val rest: Float, val spread: Float, val heightDp: Float, val at: Float, val period: Float, val phase: Float,
    val color: (GlowStops) -> Color)

private val POOLS = listOf(
    Pool(0.98f, 0.44f, 104f, 0.17f, 6.7f, 4.4f) { it.light },
    Pool(0.70f, 0.46f, 78f, 0.21f, 6.1f, 0.0f) { it.main },
    Pool(0.36f, 0.50f, 96f, 0.27f, 7.3f, 1.7f) { it.light },
    Pool(0.04f, 0.42f, 74f, 0.33f, 5.7f, 3.1f) { it.mid },
)

/**
 * [level]：说话的音量，0 到 1；[panelHeight]：面板上沿离屏幕底边多高（像素，0 表示还没量到）。
 * 两个都只在绘制时读，不引起重组。
 */
@Composable
internal fun EtaAssistantGlow(
    active: Boolean,
    onEntranceFinished: () -> Unit,
    modifier: Modifier = Modifier,
    strength: Float = 1f,
    level: () -> Float = { 0f },
    panelHeight: () -> Int = { 0 },
) {
    val motion = EtaTheme.motion
    val dark = EtaTheme.colors.isDark
    var arrived by remember { mutableStateOf(false) }
    val finished by rememberUpdatedState(onEntranceFinished)
    val opacity = animateFloatAsState(
        targetValue = if (active || !arrived) 1f else 0f,
        animationSpec = tween(if (active || !arrived) motion.short else motion.long, easing = motion.standard),
        label = "assistant_glow",
    )
    var seconds by remember { mutableFloatStateOf(0f) }
    val clock = remember { longArrayOf(0L) }
    val voice = remember { floatArrayOf(0f) }
    val moving = active || opacity.value > 0f
    LaunchedEffect(moving, motion.reduceMotion) {
        if (motion.reduceMotion) {
            seconds = ENTRANCE_SECONDS
            if (!arrived) { arrived = true; finished() }
            return@LaunchedEffect
        }
        if (!moving) return@LaunchedEffect
        while (isActive) withFrameNanos { now ->
            if (clock[0] == 0L) clock[0] = now
            seconds = (now - clock[0]) / 1_000_000_000f
            // 音量一秒只报几次，这里抹平：涨得快、落得慢。
            val target = level().coerceIn(0f, 1f)
            voice[0] += (target - voice[0]) * if (target > voice[0]) 0.22f else 0.06f
            if (!arrived && seconds >= ENTRANCE_SECONDS) { arrived = true; finished() }
        }
    }
    Canvas(modifier.fillMaxSize()) {
        val alpha = (opacity.value * strength).coerceIn(0f, 1f)
        if (alpha <= 0f) return@Canvas
        val falls = !motion.reduceMotion && size.height > size.width
        val top = size.height - (panelHeight().takeIf { it > 0 }?.toFloat() ?: FALLBACK_PANEL_DP.dp.toPx())
        val stops = EtaGlow.stops
        val peak = alpha * if (dark) 0.50f else 0.54f
        drawPools(stops, if (falls) seconds else Float.MAX_VALUE, if (motion.reduceMotion) 0f else seconds, top, voice[0], peak)
        if (falls && seconds < FALL_SECONDS) drawFall(stops, seconds, top, peak)
    }
}

/** 面板背后的光。[since]：入场走到第几秒；[drift]：漂动的时钟；[top]：面板上沿的位置。 */
private fun DrawScope.drawPools(stops: GlowStops, since: Float, drift: Float, top: Float, voice: Float, alpha: Float) {
    for (pool in POOLS) {
        val open = settle(((since - pool.at) / BLOOM_SECONDS).coerceIn(0f, 1f))
        if (open <= 0f) continue
        val sway = sin(2f * PI.toFloat() * drift / pool.period + pool.phase)
        val center = Offset(size.width * pool.rest + sway * 20.dp.toPx(), top + 14.dp.toPx() + sway * 7.dp.toPx() - voice * 10.dp.toPx())
        val rx = size.width * pool.spread * (0.35f + 0.65f * open)
        val ry = (pool.heightDp + voice * 44f).dp.toPx() * (0.45f + 0.55f * open)
        drawGlowSpot(center, rx, ry, pool.color(stops), alpha * open * (0.88f + 0.12f * voice))
    }
}

/** 落下来的那道光：沿一条弧线取一串挨着的点，越往后越小越淡，连起来是一条尾巴。 */
private fun DrawScope.drawFall(stops: GlowStops, seconds: Float, top: Float, alpha: Float) {
    val from = Offset(size.width, size.height * POWER_BUTTON_HEIGHT_RATIO)
    val corner = Offset(size.width, top + 26.dp.toPx())
    val to = Offset(size.width * 0.06f, top + 4.dp.toPx())
    val fade = 1f - smooth(((seconds / FALL_SECONDS - 0.55f) / 0.45f).coerceIn(0f, 1f))
    val rise = (seconds / 0.05f).coerceAtMost(1f)
    for (step in TAIL_STEPS downTo 0) {
        val t = (seconds - step * TAIL_STEP_SECONDS) / FALL_SECONDS
        if (t < 0f) continue
        val back = 1f - step / (TAIL_STEPS + 1f)
        val radius = (14f + 48f * back).dp.toPx()
        drawGlowSpot(curve(from, corner, to, travel(t)), radius, radius, lerp(stops.mid, stops.main, back), alpha * fade * rise * 0.34f * back)
    }
}

/** 一团光：从中心按钟形淡到没有，看不出边界。 */
private fun DrawScope.drawGlowSpot(center: Offset, rx: Float, ry: Float, color: Color, alpha: Float) {
    if (rx <= 0f || ry <= 0f || alpha <= 0f) return
    val brush = Brush.radialGradient(
        0f to color, 0.15f to color.copy(alpha = 0.91f), 0.30f to color.copy(alpha = 0.69f), 0.45f to color.copy(alpha = 0.43f),
        0.60f to color.copy(alpha = 0.21f), 0.75f to color.copy(alpha = 0.075f), 0.88f to color.copy(alpha = 0.018f), 1f to color.copy(alpha = 0f),
        center = center, radius = rx,
    )
    withTransform({ if (ry != rx) scale(1f, ry / rx, center) }) { drawCircle(brush, rx, center, alpha) }
}

private fun curve(a: Offset, b: Offset, c: Offset, t: Float): Offset {
    val u = 1f - t
    return Offset(u * u * a.x + 2f * u * t * b.x + t * t * c.x, u * u * a.y + 2f * u * t * b.y + t * t * c.y)
}

/** 光头走的快慢：一开始就有速度，中段最快，到头软软停住。 */
private fun travel(t: Float): Float = t.coerceIn(0f, 1f).let { 0.35f * settle(it) + 0.65f * smooth(it) }

/** 起步快、收尾软。 */
private fun settle(t: Float): Float = 1f - (1f - t) * (1f - t) * (1f - t)

private fun smooth(t: Float): Float = t * t * (3f - 2f * t)
