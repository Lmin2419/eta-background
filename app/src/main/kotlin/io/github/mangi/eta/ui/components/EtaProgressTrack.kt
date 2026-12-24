package io.github.mangi.eta.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.progressSemantics
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.EtaTheme

/** Keep the same arc when total first arrives. Dock it at twelve o'clock along the shorter route. */
@Composable
internal fun EtaProgressTrack(fraction: Float?, modifier: Modifier = Modifier, ring: Boolean = false) {
    val motion = EtaTheme.motion
    val value = fraction?.takeIf(Float::isFinite)?.coerceIn(0f, 1f)
    val portion = animateFloatAsState(value ?: .24f, motion.calm(), label = "fraction")
    val angle = remember { Animatable(0f) }
    val waiting = value == null
    LaunchedEffect(waiting, motion.reduceMotion) {
        if (motion.reduceMotion) angle.snapTo(0f)
        else if (waiting) {
            val origin = angle.value
            angle.animateTo(origin + 360f, infiniteRepeatable(tween(motion.ringRotationMillis, easing = LinearEasing)))
        } else {
            angle.snapTo((angle.value + 180f) % 360f - 180f)
            angle.animateTo(0f, motion.calm())
        }
    }
    val semantics = if (value == null) Modifier.progressSemantics() else Modifier.progressSemantics(value)
    ProgressInk(modifier.then(semantics), ring || waiting, { portion.value }, { angle.value })
}

@Composable
internal fun ProgressInk(modifier: Modifier, ring: Boolean, fraction: () -> Float, degrees: () -> Float) {
    val colors = EtaTheme.colors
    val track = colors.outlineStrong.copy(alpha = .28f)
    val tint = colors.accent
    Canvas(if (ring) modifier.size(22.dp) else modifier.fillMaxWidth().height(5.dp)) {
        val p = fraction().coerceIn(0f, 1f)
        if (ring) {
            val w = size.minDimension / 9f
            val diameter = size.minDimension - w
            val origin = center - Offset(diameter/2, diameter/2)
            val bounds = Size(diameter, diameter)
            drawArc(track, 0f, 360f, false, origin, bounds, style = Stroke(w))
            if (p > 0) drawArc(tint, degrees() - 90f, 360f*p, false, origin, bounds, style = Stroke(w, cap = StrokeCap.Round))
        } else {
            val w = size.minDimension
            val start = Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - w/2 else w/2, center.y)
            val end = Offset(size.width-start.x, center.y)
            drawLine(track, start, end, w, StrokeCap.Round)
            if (p > 0) drawLine(tint, start, start + (end-start)*p, w, StrokeCap.Round)
        }
    }
}
