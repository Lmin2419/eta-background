package io.github.mangi.eta.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.*

internal class DraftAnchor {
    var bounds: Rect? = null
    var origin: Rect? = null
}
internal val LocalDraftAnchor = staticCompositionLocalOf<DraftAnchor?> { null }

@Composable
internal fun ReplyMark(modifier: Modifier, phase: () -> Float, collapse: () -> Float) {
    val color = EtaTheme.colors.textSecondary
    fun foot(sign: Float) = PawPose(padAppear = {
        .86f + sign * .14f * kotlin.math.sin(phase() * 6.283185f)
    })
    val left = remember(phase) { foot(1f) }
    val right = remember(phase) { foot(-1f) }
    Canvas(modifier) {
        val p = collapse().coerceIn(0f, 1f)
        if (p < 1f) scale(1 - p) { drawTwoPaws(left, right) }
        if (p > 0f) drawLine(color.copy(alpha = p), center.copy(y = size.height * .22f),
            center.copy(y = size.height * .78f), 2.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
internal fun FirstWord(waiting: Boolean, content: @Composable () -> Unit) {
    val motion = EtaTheme.motion
    val collapse = remember { Animatable(if (waiting) 0f else 1f) }
    var mark by remember { mutableStateOf(waiting) }
    LaunchedEffect(waiting, motion) {
        if (waiting) { collapse.snapTo(0f); mark = true }
        else if (mark) { collapse.animateTo(1f, motion.calm()); mark = false }
    }
    Box {
        if (!waiting) content()
        if (mark) {
            val beat = if (waiting && !motion.reduceMotion)
                rememberInfiniteTransition(label = "steps").animateFloat(0f, 1f,
                    infiniteRepeatable(tween(motion.pawPeriod, easing = LinearEasing)), label = "pulse") else null
            ReplyMark(Modifier.padding(top = 4.dp).size(22.dp).graphicsLayer {
                translationX = -size.width * .72f * collapse.value
            }, { beat?.value ?: 0f }, { collapse.value })
        }
    }
}

@Composable
internal fun StepTrack(modifier: Modifier, color: Color, failed: Boolean, turn: () -> Float, finish: () -> Float, stopped: Boolean = false) {
    Canvas(modifier) {
        val p = finish().coerceIn(0f, 1f)
        val w = 1.6.dp.toPx()
        val inset = Offset(w, w)
        val box = Size(size.width - 2*w, size.height - 2*w)
        if (stopped) {
            drawArc(color, turn() * 360f, 265f + 95f * p, false, inset, box, style = Stroke(w, cap = StrokeCap.Round))
            if (p > 0f) {
                val radius = Offset(size.width * .21f * p, 0f)
                drawLine(color, center - radius, center + radius, w, StrokeCap.Round)
            }
            return@Canvas
        }
        if (p < 1f) drawArc(color, turn() * 360f, (1-p)*265f, false, inset, box, style = Stroke(w, cap = StrokeCap.Round))
        if (p > 0f) {
            val a = if (failed) Offset(.5f, .20f) else Offset(.2f,.51f)
            val b = if (failed) Offset(.5f,.59f) else Offset(.42f,.73f)
            val end = if (failed) Offset(.5f,.78f) else Offset(.82f,.29f)
            fun pt(v: Offset) = Offset(v.x * size.width, v.y * size.height)
            drawLine(color, pt(a), pt(a + (b-a) * (2*p).coerceAtMost(1f)), w, StrokeCap.Round)
            if (p > .5f) {
                if (failed) drawCircle(color, w * .58f, pt(end))
                else drawLine(color, pt(b), pt(b + (end-b) * (2*p-1)), w, StrokeCap.Round)
            }
        }
    }
}

@Composable
internal fun StepFinish(tone: WorkNodeTone, tint: Color, modifier: Modifier) {
    val motion = EtaTheme.motion
    val running = tone == WorkNodeTone.Running
    val end = animateFloatAsState(if (running) 0f else 1f, motion.calm(), label = "step")
    val turn = if (running && !motion.reduceMotion)
        rememberInfiniteTransition(label = "work").animateFloat(0f,1f,
            infiniteRepeatable(tween(motion.ringRotationMillis, easing = LinearEasing)), label = "step-spin") else null
    StepTrack(modifier, tint, tone == WorkNodeTone.Failed, { turn?.value ?: 0f }, { end.value })
}
