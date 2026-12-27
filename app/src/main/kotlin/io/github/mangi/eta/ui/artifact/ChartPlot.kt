package io.github.mangi.eta.ui.artifact

import io.github.mangi.eta.ui.theme.EtaShapes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.EtaTypography
import java.util.Locale
import kotlin.math.*

internal fun Double.shortForm() = if (this == toLong().toDouble()) toLong().toString() else toString()

/** Tick labels can be abbreviated. The selected value and the data table retain full precision. */
internal fun Double.axisLabel(): String = if (shortForm().length <= 7) shortForm()
    else String.format(Locale.ROOT, "%.2g", this)

internal fun chartTicks(points: List<Mark>): List<Double> {
    val high = points.maxOf { it.value }.coerceAtLeast(0.0)
    val low = points.minOf { it.value }.coerceAtMost(0.0)
    if (high == low) return listOf(0.0, 1.0, 2.0)
    val unit = 10.0.pow(floor(log10((high - low) / 3.0)))
    if (unit == 0.0) return listOf(low, high)
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).first { it * unit >= (high - low) / 3.0 } * unit
    return (floor(low / step).toInt()..ceil(high / step).toInt()).map { it * step }
}

@Composable
internal fun ChartPlot(chart: Chart, selected: Int, choose: (Int) -> Unit) {
    val colors = EtaTheme.colors
    val points = chart.points
    val ticks = remember(chart) { chartTicks(points) }
    val measurer = rememberTextMeasurer()
    val style = EtaTypography.tabular(EtaTheme.type.caption)
    val tickText = remember(ticks, style, measurer) { ticks.map { measurer.measure(it.axisLabel(), style) } }
    val margin = tickText.maxOf { it.size.width }
    val rowHeight = tickText.maxOf { it.size.height }
    val height = with(LocalDensity.current) { 142.dp + rowHeight.toDp() * 4 }
    Canvas(Modifier.fillMaxWidth().height(height).pointerInput(chart, margin) {
        detectTapGestures { p ->
            val left = (margin + 10.dp.toPx()).coerceAtMost(size.width * .32f)
            choose(((p.x - left) / (size.width - left) * points.size).toInt().coerceIn(points.indices))
        }
    }) {
        val gutter = (margin + 10.dp.toPx()).coerceAtMost(size.width * .32f)
        val width = size.width - gutter
        if (width <= 0f) return@Canvas
        val step = width / points.size
        val heightPx = size.height - rowHeight * 4f
        fun y(value: Double) = rowHeight * 1.5f +
            ((ticks.last() - value) / (ticks.last() - ticks.first())).toFloat() * heightPx
        fun at(i: Int) = Offset(gutter + (i + .5f) * step, y(points[i].value))
        val base = y(0.0)
        val stroke = 1.dp.roundToPx().coerceAtLeast(1).toFloat()
        val inset = 6.dp.toPx()
        ticks.forEachIndexed { i, value ->
            val line = y(value).roundToInt() + if (stroke.toInt() % 2 == 1) .5f else 0f
            drawLine(if (value == 0.0) colors.outlineStrong else colors.outline,
                Offset(gutter, line), Offset(size.width, line), stroke)
            val label = tickText[i]
            if (label.size.width <= gutter - inset) drawText(label, color = colors.textSecondary,
                topLeft = Offset(gutter - inset - label.size.width, line - rowHeight / 2f))
        }
        if (chart.kind == ChartKind.AREA) {
            val fill = Path().apply {
                moveTo(at(0).x, base)
                points.indices.forEach { lineTo(at(it).x, at(it).y) }
                lineTo(at(points.lastIndex).x, base)
                close()
            }
            drawPath(fill, colors.accent.copy(alpha = .16f))
        }
        val bar = chart.kind == ChartKind.BAR
        if (!bar) for (i in 1..points.lastIndex) {
            drawLine(colors.accent, at(i - 1), at(i), 2.dp.toPx(), cap = StrokeCap.Round)
        }
        val labelWidth = step.toInt().coerceAtLeast(1)
        val skip = ceil(max(34.dp.toPx(), rowHeight * 1.8f) / step).toInt().coerceAtLeast(1)
        points.forEachIndexed { i, point ->
            val p = at(i)
            val active = i == selected
            if (bar) {
                val w = min(step * .60f, 44.dp.toPx())
                val h = abs(base - p.y)
                val r = minOf(EtaShapes.xs.toPx(), w / 2, h / 2)
                drawRoundRect(if (active) colors.accent else colors.textSecondary,
                    Offset(p.x - w / 2, min(base, p.y)), Size(w, h), CornerRadius(r, r))
            } else if (active || step >= 11.dp.toPx()) {
                drawCircle(colors.surfaceRaised, if (active) 6.dp.toPx() else 4.dp.toPx(), p)
                drawCircle(colors.accent, if (active) 4.5.dp.toPx() else 2.5.dp.toPx(), p)
            }
            if (i % skip != min(skip, points.size) / 2) return@forEachIndexed
            val room = if (skip == 1) labelWidth else min(step * skip, min(p.x - gutter, size.width - p.x) * 2).toInt()
            if (room < rowHeight) return@forEachIndexed
            fun center(text: String, top: Float, ink: Color) {
                val label = measurer.measure(text, style, overflow = TextOverflow.Ellipsis,
                    maxLines = 1, constraints = Constraints(maxWidth = room))
                drawText(label, color = ink, topLeft = Offset(p.x - label.size.width / 2f, top))
            }
            center(point.label, size.height - rowHeight.toFloat(), colors.textSecondary)
            val value = point.value.axisLabel()
            if (measurer.measure(value, style).size.width <= room) {
                val top = if (point.value >= 0) p.y - rowHeight - inset else p.y + inset
                center(value, top, colors.textPrimary)
            }
        }
    }
}

@Composable
internal fun SharePlot(chart: Chart, selected: Int, swatches: List<Color>, choose: (Int) -> Unit) {
    val total = chart.points.sumOf { it.value }
    Canvas(Modifier.fillMaxWidth().height(148.dp).pointerInput(chart) {
        detectTapGestures { p ->
            val dx = p.x - size.width / 2f
            val dy = p.y - size.height / 2f
            val radius = min(size.width, size.height) / 2f
            if (hypot(dx, dy) !in radius * .45f..radius) return@detectTapGestures
            val angle = (atan2(dy, dx).toDouble() / (2 * PI) + 1.25) % 1.0
            var sum = 0.0
            val hit = chart.points.indexOfFirst { sum += it.value; sum > angle * total }
            if (hit >= 0) choose(hit)
        }
    }) {
        val radius = size.minDimension * .36f
        var angle = -90f
        chart.points.forEachIndexed { i, point ->
            val arc = (point.value / total * 360.0).toFloat()
            val gap = if (point.value == total) 0f else min(2.5f, arc * .08f)
            drawArc(swatches[i], angle + gap / 2f, arc - gap, false,
                center - Offset(radius, radius), Size(radius * 2, radius * 2),
                style = Stroke(width = radius * if (selected == i) .72f else .55f))
            angle += arc
        }
    }
}
