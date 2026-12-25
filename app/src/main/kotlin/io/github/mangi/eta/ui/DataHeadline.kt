package io.github.mangi.eta.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text

/** 占比用总和，时间序列用最大值。先归一化再转 Float，防止大文件的和溢出。 */
internal fun chartFractions(values: List<Long>, columns: Boolean): List<Float> {
    val scale = if (columns) values.maxOrNull()?.toDouble() ?: 0.0
    else values.sumOf { it.coerceAtLeast(0).toDouble() }
    if (scale <= 0.0) return emptyList()
    return values.map { (it.coerceAtLeast(0) / scale).toFloat() }
}

/** 第一眼给结论和趋势，明细与操作仍在同页。图形只是辅助，数字用可读的正文列出。 */
@Composable
internal fun DataHeadline(
    title: String,
    values: List<Long>,
    note: String? = null,
    columns: Boolean = false,
    positive: Boolean = false,
) {
    val colors = EtaTheme.colors
    val fractions = chartFractions(values, columns)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = EtaTheme.type.tabular(EtaTheme.type.title2), color = colors.textPrimary)
        if (fractions.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().height(if (columns) 48.dp else 8.dp),
                verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                fractions.forEachIndexed { index, fraction ->
                    if (columns || fraction > 0f) {
                        val fill = when {
                            columns -> if (index == fractions.lastIndex) colors.textPrimary else colors.textSecondary
                            positive -> if (index == 0) colors.success else colors.outline
                            else -> if (index == 0) colors.textPrimary else colors.outline
                        }
                        Box(Modifier.weight(if (columns) 1f else fraction)
                            .fillMaxHeight(if (columns) fraction else 1f)
                            .background(fill, EtaTheme.shapes.radiusSm))
                    }
                }
            }
        }
        if (note != null) Text(note, style = EtaTheme.type.tabular(EtaTheme.type.subhead), color = colors.textSecondary)
    }
}
