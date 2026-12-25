package io.github.mangi.eta.ui.artifact

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text
import kotlin.math.*

private fun Double.shortForm() = if (this == toLong().toDouble()) toLong().toString() else toString()

@Composable
internal fun ChartPreview(chart: Chart, export: GraphicsLayer? = null) {
    val palette = EtaTheme.colors
    if (export == null) {
        var table by remember(chart) { mutableStateOf(false) }
        ChartBody(chart, table)
        ChartToggle(chart, table) { table = !table }
        return
    }
    var table by remember(chart) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().drawWithContent {
        export.record { this@drawWithContent.drawContent() }
        drawLayer(export)
    }.background(palette.canvas).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (chart.title.isNotBlank()) Text(chart.title, color = palette.textPrimary)
        ChartBody(chart, table)
    }
    ChartToggle(chart, table) { table = !table }
}

@Composable
private fun ChartBody(chart: Chart, table: Boolean) {
    val palette = EtaTheme.colors
    val colors = listOf(palette.textPrimary, palette.accent, palette.successText, palette.attentionText,
        palette.textSecondary, palette.dangerText)
    val marks = chart.points
    var index by remember(chart) { mutableIntStateOf(0) }

    val total = marks.sumOf { it.value }
    val read = marks[index]
    if (chart.kind == ChartKind.NUMBER) {
        Text(read.value.shortForm(), color = palette.textPrimary, style = EtaTheme.type.rowTitle)
        Text(read.label, color = palette.textSecondary)
        return
    }
    if (table) {
        marks.forEachIndexed { n, mark ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${n + 1}. ${mark.label}", Modifier.weight(1f), color = palette.textPrimary)
                Text(mark.value.shortForm(), color = palette.textPrimary, style = EtaTheme.type.mono)
            }
        }
    } else {
        Canvas(Modifier.fillMaxWidth().height(148.dp).padding(8.dp).pointerInput(chart) {
            detectTapGestures { touch ->
                index = if (chart.kind == ChartKind.SHARE) {
                    val angle = (atan2(touch.y - size.height / 2, touch.x - size.width / 2)
                        .toDouble() / (2 * PI) + 1.25) % 1.0
                    var sum = 0.0
                    marks.indexOfFirst { sum += it.value; sum > angle * total }.coerceAtLeast(0)
                } else (touch.x * marks.size / size.width.coerceAtLeast(1)).toInt().coerceIn(marks.indices)
            }
        }) {
            val column = size.width / marks.size
            val top = marks.maxOf { it.value }.coerceAtLeast(0.0)
            val bottom = marks.minOf { it.value }.coerceAtMost(0.0)
            fun y(v: Double) = ((top - v) / ((top - bottom).takeIf { it > 0.0 } ?: 1.0)).toFloat() * size.height
            fun at(i: Int) = Offset((i + .5f) * column, y(marks[i].value))
            val baseline = y(0.0)
            if (chart.kind != ChartKind.SHARE) {
                drawLine(palette.outlineStrong, Offset(0f, baseline), Offset(size.width, baseline), 1.dp.toPx())
            }
            when (chart.kind) {
                ChartKind.SHARE -> {
                    val radius = size.minDimension / 2f
                    var angle = -90f
                    marks.forEachIndexed { i, point ->
                        val r = if (index == i) radius else radius * .88f
                        val arc = (point.value * 360 / total).toFloat()
                        drawArc(colors[i], angle, arc, true, center - Offset(r, r), Size(r * 2, r * 2))
                        val a = Math.toRadians(angle.toDouble())
                        drawLine(palette.surfaceRaised, center, center + Offset(cos(a).toFloat(), sin(a).toFloat()) * r, 2.dp.toPx())
                        angle += arc
                    }
                }
                ChartKind.BAR -> marks.indices.forEach { i ->
                    val pt = at(i)
                    drawRect(if (i == index) palette.accent else palette.textSecondary,
                        Offset(pt.x - column * .32f, min(pt.y, baseline)),
                        Size(column * .64f, abs(pt.y - baseline).coerceAtLeast(1f)))
                    if (i == index) drawCircle(palette.textPrimary, 3.dp.toPx(), pt)
                }
                ChartKind.LINE, ChartKind.AREA -> {
                    if (chart.kind == ChartKind.AREA) {
                        val path = Path().apply {
                            moveTo(at(0).x, baseline)
                            marks.indices.forEach { lineTo(at(it).x, at(it).y) }
                            lineTo(at(marks.lastIndex).x, baseline)
                            close()
                        }
                        drawPath(path, palette.accentSoft)
                    }
                    for (i in 1..marks.lastIndex) drawLine(palette.textPrimary, at(i-1), at(i), 2.dp.toPx())
                    drawCircle(palette.accent, 5.dp.toPx(), at(index))
                }
                ChartKind.NUMBER -> Unit
            }
        }
        Text("${index + 1}. ${read.label}   ${read.value.shortForm()}", color = palette.textPrimary)
    }
}

@Composable
private fun ChartToggle(chart: Chart, table: Boolean, onChange: () -> Unit) {
    if (chart.kind == ChartKind.NUMBER) return
    EtaButton(stringResource(if (table) R.string.artifact_view_chart else R.string.artifact_view_table),
        onChange)
}
