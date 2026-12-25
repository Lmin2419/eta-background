package io.github.mangi.eta.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.draw.drawWithCache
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
    fun foot(sign: Float) = PawPose(padAppear = {
        .86f + sign * .14f * kotlin.math.sin(phase() * 6.283185f)
    })
    val left = remember(phase) { foot(1f) }
    val right = remember(phase) { foot(-1f) }
    Canvas(modifier.graphicsLayer { alpha = 1f - collapse().coerceIn(0f, 1f) }) {
        drawTwoPaws(left, right)
    }
}

// 共享同一条时间轴，前段只减淡脚印，后段才在原位显字。
private const val FirstWordHandoff = .45f

internal fun firstWordMarkFade(progress: Float) = (progress / FirstWordHandoff).coerceIn(0f, 1f)

internal fun firstWordTextAlpha(progress: Float) =
    ((progress - FirstWordHandoff) / (1f - FirstWordHandoff)).coerceIn(0f, 1f)

@Composable
internal fun FirstWord(waiting: Boolean, content: @Composable () -> Unit) {
    val motion = EtaTheme.motion
    val fade = remember { Animatable(0f) }
    var mark by remember { mutableStateOf(false) }
    LaunchedEffect(waiting, motion) {
        if (waiting) {
            if (!mark) kotlinx.coroutines.delay(motion.skeletonDelayMillis)
            fade.snapTo(0f)
            mark = true
        } else if (mark) {
            if (!motion.reduceMotion) fade.animateTo(1f, tween(EtaMotion.FirstWordFadeMillis, easing = LinearEasing))
            mark = false
        }
    }
    val handoff = mark && !motion.reduceMotion
    val line = with(androidx.compose.ui.platform.LocalDensity.current) { EtaTheme.type.body.lineHeight.toDp() }
    Box(Modifier.heightIn(min = line)) {
        if (!waiting) {
            // Keep a single layout node while the last frame of paw ink clears.
            Box(Modifier.graphicsLayer { alpha = if (handoff) firstWordTextAlpha(fade.value) else 1f }) { content() }
        }
        if (mark && (waiting || handoff)) {
            val beat = if (waiting && !motion.reduceMotion)
                rememberInfiniteTransition(label = "steps").animateFloat(0f, 1f,
                    infiniteRepeatable(tween(motion.pawPeriod, easing = LinearEasing)), label = "pulse") else null
            ReplyMark(Modifier.padding(top = 2.dp).size(22.dp), { beat?.value ?: 0f },
                { if (waiting) 0f else firstWordMarkFade(fade.value) })
        }
    }
}

/** Grow only the background, leaving every line of the sent message at its final width. */
@Composable
internal fun Modifier.sentBackground(sent: Boolean, color: Color, shape: Shape): Modifier {
    val motion = EtaTheme.motion
    // The first home turn already exists when the new chat composes, so it is not a fresh
    // insertion in the list. Only its own user row can claim the home field as its origin.
    val trip = LocalArrivingDraft.current?.trip
    val home = remember(trip) {
        trip?.takeIf { it.sending && !it.landed && !it.bubbleClaimed && !it.from.isEmpty }
            ?.also { it.bubbleClaimed = true }
    }
    if (home != null && !motion.reduceMotion) {
        var target by remember { mutableStateOf(Offset.Zero) }
        return onGloballyPositioned { target = it.positionInRoot() }.drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            onDrawWithContent {
                val p = home.bubble.value
                val start = home.from.topLeft - target
                translate(start.x * (1f - p), start.y * (1f - p)) {
                    scale(.85f + .15f * p, .6f + .4f * p, Offset(size.width, size.height)) {
                        drawOutline(outline, color, alpha = p)
                    }
                    this@onDrawWithContent.drawContent()
                }
            }
        }
    }
    if (!sent || motion.reduceMotion) return background(color, shape)
    val anchor = LocalDraftAnchor.current
    val entry = remember { Animatable(0f) }
    LaunchedEffect(entry) {
        anchor?.origin = null
        entry.animateTo(1f, motion.calm())
    }
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        onDrawBehind {
            val p = entry.value.coerceIn(0f, 1f)
            scale(.85f + .15f * p, .6f + .4f * p, Offset(size.width, size.height)) {
                drawOutline(outline, color, alpha = p)
            }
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
