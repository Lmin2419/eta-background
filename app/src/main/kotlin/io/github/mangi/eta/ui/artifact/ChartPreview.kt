package io.github.mangi.eta.ui.artifact

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Alignment
import io.github.mangi.eta.ui.theme.EtaShapes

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
    val marks = chart.points
    var index by remember(chart) { mutableIntStateOf(0) }
    val read = marks[index]
    if (chart.kind == ChartKind.NUMBER) {
        Text(read.value.shortForm(), Modifier.horizontalScroll(rememberScrollState()),
            color = palette.textPrimary, style = EtaTheme.type.tabular(EtaTheme.type.display), maxLines = 1)
        Text(read.label, color = palette.textSecondary, style = EtaTheme.type.subhead)
        return
    }
    val share = chart.kind == ChartKind.SHARE
    val colors = if (share) marks.indices.map { i ->
        if (i == index) palette.accent else palette.textPrimary.copy(alpha = .88f - .11f * i)
    } else emptyList()
    if (!table) {
        if (share) SharePlot(chart, index, colors) { index = it }
        else ChartPlot(chart, index) { index = it }
    }
    if (table || share) {
        Column(Modifier.fillMaxWidth()) {
            marks.forEachIndexed { i, point ->
                if (i != 0) Box(Modifier.height(1.dp).fillMaxWidth().background(palette.outline))
                val select = if (!table) Modifier.clickable { index = i }.heightIn(min = 44.dp) else Modifier
                Row(Modifier.fillMaxWidth().then(select).padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!table) Box(Modifier.size(10.dp).background(colors[i], EtaShapes.radiusFull))
                    ChartDatum(point, numbered = i + 1)
                }
            }
        }
    } else {
        Row(Modifier.fillMaxWidth().background(palette.controlFill, EtaShapes.radiusSm)
            .padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChartDatum(read)
        }
    }
}

@Composable
private fun RowScope.ChartDatum(point: Mark, numbered: Int? = null) {
    val ink = EtaTheme.colors.textPrimary
    val label = if (numbered == null) point.label else "$numbered. ${point.label}"
    val value = point.value.shortForm()
    val labelStyle = EtaTheme.type.subhead
    val valueStyle = EtaTheme.type.tabular(EtaTheme.type.headline)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.weight(1f)) {
        // Reserve enough room for the label before letting a long value take a row.
        // In a narrow window (or with large text), keep both instead of squeezing
        // the label. The scrollable value still retains every digit.
        val fitsSideBySide = with(LocalDensity.current) {
            val valueWidth = measurer.measure(value, valueStyle, maxLines = 1).size.width.toDp()
            val firstLabelWidth = measurer.measure(label.take(4), labelStyle, maxLines = 1).size.width.toDp()
            valueWidth + 8.dp + firstLabelWidth.coerceAtMost(72.dp * fontScale) <= maxWidth
        }
        if (fitsSideBySide) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(label, Modifier.weight(1f).alignByBaseline(), style = labelStyle, color = ink)
                Text(value, Modifier.alignByBaseline(), style = valueStyle, color = ink)
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(label, style = labelStyle, color = ink)
                Text(value, Modifier.horizontalScroll(rememberScrollState()),
                    style = valueStyle, color = ink, maxLines = 1)
            }
        }
    }
}

@Composable
private fun ChartToggle(chart: Chart, table: Boolean, onChange: () -> Unit) {
    if (chart.kind == ChartKind.NUMBER) return
    EtaButton(stringResource(if (table) R.string.artifact_view_chart else R.string.artifact_view_table),
        onChange)
}
