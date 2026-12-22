package io.github.mangi.eta.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.*
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun EtaSegmented(
    items: List<String>, selectedIndex: Int, onSelectedIndexChange: (Int) -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true,
) {
    if (items.isEmpty()) return
    val motion = EtaTheme.motion
    val backdrop = io.github.mangi.eta.ui.components.coui.LocalEtaCouiBackdrop.current?.layer
    if (enabled && selectedIndex in items.indices && backdrop != null && !motion.reduceMotion &&
        !EtaTheme.colors.increasedContrast && androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.3f) {
        top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow(tabs = items, selectedIndex = selectedIndex,
            onSelect = onSelectedIndexChange, backdrop = backdrop, modifier = modifier.fillMaxWidth(),
            height = 32.dp, trackColor = EtaTheme.colors.controlFill, indicatorColor = EtaTheme.colors.surfaceRaised,
            selectedContentColor = EtaTheme.colors.textPrimary, contentColor = EtaTheme.colors.textSecondary)
        return
    }
    val position = animateFloatAsState(selectedIndex.coerceIn(items.indices).toFloat(),
        if (motion.reduceMotion) androidx.compose.animation.core.snap() else spring(dampingRatio = motion.dampingRatio, stiffness = motion.stiffness),
        label = "segmentPosition")
    val shape = EtaTheme.shapes.radiusFull
    // 外框圆角固定 28：一行时就是胶囊，大字号分成几行时四角也不会切到选中的那格。
    Layout(modifier = modifier.fillMaxWidth().heightIn(min = 44.dp).clip(EtaTheme.shapes.radiusXl)
        .background(EtaTheme.colors.controlFill).padding(3.dp).selectableGroup(),
        content = {
            Box(Modifier.etaElevation(EtaElevation.E1, shape).background(EtaTheme.colors.surfaceRaised, shape))
            items.forEachIndexed { index, label ->
                Box(Modifier.clip(shape).selectable(selected = index == selectedIndex, enabled = enabled,
                    role = Role.Tab, onClick = { onSelectedIndexChange(index) }).padding(horizontal = 8.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center) {
                    Text(label, style = EtaTheme.type.subhead.copy(fontWeight = FontWeight.Medium),
                        color = (if (index == selectedIndex) EtaTheme.colors.textPrimary else EtaTheme.colors.textSecondary)
                            .copy(alpha = if (enabled) 1f else 0.38f))
                }
            }
        }) { measurables, constraints ->
        // 一格放不下最长的那个词（大字号下的 ColorOS）时，宁可分成几行，也不把词从中间拆开。
        val widest = measurables.drop(1).maxOf { it.minIntrinsicWidth(Constraints.Infinity) }
        val columns = (items.size downTo 1).firstOrNull { items.size % it == 0 && constraints.maxWidth / it >= widest } ?: 1
        val rows = items.size / columns
        val cellWidth = constraints.maxWidth / columns
        val cells = measurables.drop(1).map { it.measure(Constraints(minWidth = cellWidth, maxWidth = cellWidth)) }
        val height = maxOf(cells.maxOf { it.height }, if (rows == 1) constraints.minHeight else 0)
        val indicator = measurables.first().measure(Constraints.fixed(cellWidth, height))
        layout(constraints.maxWidth, (height * rows).coerceIn(constraints.minHeight, constraints.maxHeight)) {
            val from = position.value.toInt().coerceIn(items.indices)
            val to = (from + 1).coerceAtMost(items.lastIndex)
            val t = position.value - from
            fun x(index: Int) = index % columns * cellWidth
            fun y(index: Int) = index / columns * height
            indicator.placeRelative((x(from) + (x(to) - x(from)) * t).toInt(), (y(from) + (y(to) - y(from)) * t).toInt())
            cells.forEachIndexed { i, cell -> cell.placeRelative(x(i), y(i) + (height - cell.height) / 2) }
        }
    }
}
