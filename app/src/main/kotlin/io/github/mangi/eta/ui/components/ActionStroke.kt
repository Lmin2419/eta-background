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

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

internal enum class StrokeKind { Send, Copy, Play, Favorite }

@Composable
internal fun ActionStroke(kind: StrokeKind, color: Color, modifier: Modifier, label: String?, progress: () -> Float) {
    Canvas(modifier.semantics { if (label != null) contentDescription = label }) {
        val p = progress().coerceIn(0f,1f)
        val s = size.minDimension / 24f
        fun point(x: Int, y: Int, u: Int, v: Int) = Offset((x+(u-x)*p)*s, (y+(v-y)*p)*s)
        fun trace(xy: List<Offset>, fill: Boolean = false) {
            val path = Path().apply {
                moveTo(xy.first().x, xy.first().y)
                for (i in 1..xy.lastIndex) lineTo(xy[i].x, xy[i].y)
                if (fill) close()
            }
            drawPath(path, color, style = if (fill) Fill else Stroke(2*s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        when (kind) {
            StrokeKind.Send -> trace(listOf(point(12,3,12,5),point(21,12,19,5),point(19,14,19,12),
                point(13,8,19,12),point(13,21,19,19),point(11,21,5,19),point(11,8,5,12),
                point(5,14,5,12),point(3,12,5,5)),fill=true)
            StrokeKind.Copy -> {
                trace(listOf(point(5,16,4,12),point(4,16,4,12),point(4,3,4,12),point(15,3,10,18)))
                trace(listOf(point(8,7,4,12),point(8,21,10,18),point(20,21,20,6),point(20,7,20,6),point(8,7,20,6)))
            }
            StrokeKind.Favorite -> {
                // One outline, filled from the centre. The outer contour stays in place.
                val star = Path()
                for (i in 0 until 10) {
                    val angle = (i - 2.5) * Math.PI / 5.0
                    val radius = if (i % 2 == 0) 10f else 5.1f + .6f * p
                    val x = (12f + kotlin.math.cos(angle).toFloat() * radius) * s
                    val y = (12.6f + kotlin.math.sin(angle).toFloat() * radius) * s
                    if (i == 0) star.moveTo(x, y) else star.lineTo(x, y)
                }
                star.close()
                if (p > 0f) scale(p, p) { drawPath(star, color) }
                drawPath(star, color, style = Stroke(2 * s, join = StrokeJoin.Round))
            }
            StrokeKind.Play -> {
                trace(listOf(point(5,3,5,4), point(12,7,10,4), point(12,17,10,20), point(5,21,5,20)),fill=true)
                trace(listOf(point(12,7,14,4),point(21,12,19,4),point(21,12,19,20),point(12,17,14,20)),fill=true)
            }
        }
    }
}

@Composable
internal fun ActionGlyph(kind: StrokeKind, end: Boolean, color: Color, modifier: Modifier, label: String? = null) {
    val progress = animateFloatAsState(if (end) 1f else 0f, EtaTheme.motion.calm(), label = "stroke")
    ActionStroke(kind, color, modifier, label) { progress.value }
}
