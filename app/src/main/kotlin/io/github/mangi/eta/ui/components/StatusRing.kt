package io.github.mangi.eta.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.StartOffsetType
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.model.TaskVisualStatus
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlin.math.cos

@Composable
fun TaskVisualStatus.color(): Color = when (this) {
    TaskVisualStatus.Running -> EtaTheme.colors.running
    TaskVisualStatus.Attention -> EtaTheme.colors.attention
    TaskVisualStatus.Paused -> EtaTheme.colors.paused
    TaskVisualStatus.Success -> EtaTheme.colors.success
    TaskVisualStatus.Failed -> EtaTheme.colors.danger
    TaskVisualStatus.Queued -> EtaTheme.colors.textTertiary
}

@Composable
fun TaskVisualStatus.textColor(): Color = when (this) {
    TaskVisualStatus.Attention -> EtaTheme.colors.attentionText
    TaskVisualStatus.Success -> EtaTheme.colors.successText
    TaskVisualStatus.Failed -> EtaTheme.colors.dangerText
    TaskVisualStatus.Running -> EtaTheme.colors.onAccentSoft
    else -> color()
}

@Composable
fun TaskVisualStatus.backgroundColor(): Color = when (this) {
    TaskVisualStatus.Running -> EtaTheme.colors.runningSoft
    TaskVisualStatus.Attention -> EtaTheme.colors.attentionSoft
    TaskVisualStatus.Paused, TaskVisualStatus.Queued -> EtaTheme.colors.surfaceSunken
    TaskVisualStatus.Success -> EtaTheme.colors.successSoft
    TaskVisualStatus.Failed -> EtaTheme.colors.dangerSoft
}

@Composable
fun TaskVisualStatus.label(): String = stringResource(when (this) {
    TaskVisualStatus.Running -> R.string.task_visual_running
    TaskVisualStatus.Attention -> R.string.task_visual_attention
    TaskVisualStatus.Paused -> R.string.task_visual_paused
    TaskVisualStatus.Success -> R.string.task_visual_success
    TaskVisualStatus.Failed -> R.string.task_visual_failed
    TaskVisualStatus.Queued -> R.string.task_visual_queued
})

/**
 * Pass visible=false for a retained, hidden surface. Clipped/offscreen and stopped owners
 * are also gated here. Frame values are read only during drawing, never composition.
 */
@Composable
fun StatusRing(
    status: TaskVisualStatus,
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    visible: Boolean = true,
    contentDescription: String? = status.label(),
    monochrome: Color? = null,
    /** 转到哪由钟决定：同时有两个圆环时转得一样，换着显示也看不出来。 */
    clocked: Boolean = false,
) {
    val motion = EtaTheme.motion
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val view = LocalView.current
    var inViewport by remember { mutableStateOf(false) }
    val animate = status == TaskVisualStatus.Running && visible && inViewport &&
        lifecycleState.isAtLeast(Lifecycle.State.STARTED) && !motion.reduceMotion
    Box(modifier.size(size).onGloballyPositioned { coordinates ->
        val bounds = coordinates.boundsInWindow()
        inViewport = bounds.width > 0f && bounds.height > 0f &&
            bounds.right > 0f && bounds.bottom > 0f && bounds.left < view.width && bounds.top < view.height
    }.semantics {
        contentDescription?.let { this.contentDescription = it }
    }) {
        // 状态切换：新图形从 0.6 放大淡入（运行圈 → 对勾像是「收拢」成结果），减少动画时只淡入淡出。
        AnimatedContent(
            targetState = status,
            transitionSpec = {
                // 360ms 淡入 + 带一点回弹的放大，结果「落定」而不是硬切。
                val enter = fadeIn(tween(motion.long, easing = motion.emphasizedDecelerate))
                (if (motion.reduceMotion) enter else enter + scaleIn(motion.pop(), initialScale = 0.6f)) togetherWith
                    fadeOut(motion.contentOut(motion.short))
            },
            label = "eta_status",
        ) { drawnStatus ->
            StatusGlyph(drawnStatus, animate && drawnStatus == status, monochrome, clocked)
        }
    }
}

/** 循环动画从钟走到的地方开始，不从头开始。 */
@Composable
internal fun clockOffset(period: Int, clocked: Boolean = true): StartOffset = remember(period, clocked) {
    if (clocked && period > 0) StartOffset((android.os.SystemClock.uptimeMillis() % period).toInt(), StartOffsetType.FastForward) else StartOffset(0)
}

@Composable
private fun StatusGlyph(status: TaskVisualStatus, animate: Boolean, monochrome: Color?, clocked: Boolean) {
    val colors = EtaTheme.colors
    val color = status.color()
    val motion = EtaTheme.motion
    val transition = if (animate) rememberInfiniteTransition(label = "eta_status_running") else null
    val rotation = transition?.animateFloat(0f, 360f,
        infiniteRepeatable(tween(motion.ringRotationMillis, easing = LinearEasing), initialStartOffset = clockOffset(motion.ringRotationMillis, clocked)), label = "eta_status_rotation")
    val breath = transition?.animateFloat(0f, 1f,
        infiniteRepeatable(tween(motion.ringBreathMillis, easing = LinearEasing), initialStartOffset = clockOffset(motion.ringBreathMillis, clocked)), label = "eta_status_breath")
    Box(Modifier.fillMaxSize().drawWithCache {
        val stroke = 2.dp.toPx().coerceAtMost(size.minDimension / 6f)
        val radius = (size.minDimension - stroke) / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        val origin = center - Offset(radius, radius)
        val arcSize = Size(radius * 2, radius * 2)
        // 头要比尾巴显眼：深色底上头更亮，浅色底上头更深。
        val (bright, deep) = colors.aurora.honey to colors.aurora.rose
        val comet = CometRing(monochrome ?: if (colors.isDark) deep else bright, monochrome ?: if (colors.isDark) bright else deep,
            (monochrome ?: colors.textPrimary).copy(alpha = 0.10f), center, radius, stroke)
        onDrawBehind {
            when (status) {
                TaskVisualStatus.Running -> with(comet) { draw(rotation?.value ?: 0f, breath?.value ?: CometRing.STILL) }
                TaskVisualStatus.Queued -> repeat(8) { index ->
                    drawArc(color, index * 45f, 24f, false, origin, arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Round))
                }
                TaskVisualStatus.Paused -> {
                    drawCircle(color, radius, style = Stroke(stroke))
                    glyphLine(color, stroke, 0.40f, 0.35f, 0.40f, 0.65f)
                    glyphLine(color, stroke, 0.60f, 0.35f, 0.60f, 0.65f)
                }
                else -> {
                    drawCircle(color, radius + stroke / 2f)
                    when (status) {
                        TaskVisualStatus.Attention -> {
                            glyphLine(colors.statusGlyph, stroke, 0.5f, 0.27f, 0.5f, 0.53f)
                            drawCircle(colors.statusGlyph, stroke / 2f, Offset(size.width * 0.5f, size.height * 0.72f))
                        }
                        TaskVisualStatus.Success -> {
                            glyphLine(colors.statusGlyph, stroke, 0.27f, 0.50f, 0.44f, 0.67f)
                            glyphLine(colors.statusGlyph, stroke, 0.44f, 0.67f, 0.74f, 0.34f)
                        }
                        TaskVisualStatus.Failed -> {
                            glyphLine(colors.statusGlyph, stroke, 0.34f, 0.34f, 0.66f, 0.66f)
                            glyphLine(colors.statusGlyph, stroke, 0.66f, 0.34f, 0.34f, 0.66f)
                        }
                    }
                }
            }
        }
    })
}

/**
 * 运行中的圆环（2026122301 重做）：一圈很淡的轨道，上面一颗拖着尾巴的光——头亮尾淡，转着的同时慢慢伸长、收短。
 * 伸长时头往前赶、尾巴拖后，收短时尾巴追上来，快慢是连着变的，不会一顿一顿。
 * 颜色只建一次，每一帧只改转多少度、画多长。
 */
internal class CometRing(tail: Color, head: Color, private val track: Color, private val center: Offset, private val radius: Float,
    private val width: Float) {
    // 渐变从尾巴（透明）到头（最亮）绕一圈；头停在 HEAD 度，留一点给圆头，接缝藏在头的前面。
    private val brush = Brush.sweepGradient(0f to tail.copy(alpha = 0f), 0.22f to tail.copy(alpha = 0f), 0.62f to tail.copy(alpha = tail.alpha * 0.75f),
        HEAD / 360f to head, 0.985f to head, 1f to head.copy(alpha = 0f), center = center)
    private val stroke = Stroke(width, cap = StrokeCap.Round)
    private val line = Stroke(width)
    private val origin = center - Offset(radius, radius)
    private val arc = Size(radius * 2, radius * 2)

    /** [turn] 转到多少度，[breath] 一伸一缩走到哪（0 到 1 是一个来回）。 */
    fun DrawScope.draw(turn: Float, breath: Float) {
        val wave = (1f - cos(breath * 2 * Math.PI).toFloat()) / 2
        val length = SHORT + (LONG - SHORT) * wave
        drawCircle(track, radius, center, style = line)
        // 以这段弧的中点为准匀速转：伸长时两头各让一半，头和尾的快慢自然错开。
        rotate(turn - 90f + length / 2 - HEAD, center) {
            drawArc(brush, HEAD - length, length, false, origin, arc, style = stroke)
        }
    }

    companion object {
        /** 减弱动效时停在伸到最长的样子。 */
        const val STILL = 0.5f
        private const val HEAD = 336f
        private const val SHORT = 70f
        private const val LONG = 250f
    }
}

private fun DrawScope.glyphLine(color: Color, width: Float, x1: Float, y1: Float, x2: Float, y2: Float) {
    drawLine(color, Offset(size.width * x1, size.height * y1),
        Offset(size.width * x2, size.height * y2), width, StrokeCap.Round)
}
