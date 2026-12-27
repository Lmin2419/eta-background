package io.github.mangi.eta.ui.components

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import io.github.mangi.eta.ui.components.coui.LocalEtaCouiBackdrop
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt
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
    replay: (() -> Float)? = null,
) {
    if (items.isEmpty()) return
    val motion = EtaTheme.motion
    val backdrop = LocalEtaCouiBackdrop.current?.layer
    if (replay == null && enabled && selectedIndex in items.indices && backdrop != null && !motion.reduceMotion &&
        !EtaTheme.colors.increasedContrast && LocalDensity.current.fontScale <= 1.3f) {
        top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow(tabs = items, selectedIndex = selectedIndex,
            onSelect = onSelectedIndexChange, backdrop = backdrop, modifier = modifier.fillMaxWidth(),
            height = 32.dp, trackColor = EtaTheme.colors.controlFill, indicatorColor = EtaTheme.colors.segmentSelection,
            selectedContentColor = EtaTheme.colors.textPrimary, contentColor = EtaTheme.colors.textSecondary)
        return
    }
    val direction = LocalLayoutDirection.current
    val grid = remember { intArrayOf(0) }
    var drag by remember(items, enabled) { mutableStateOf<Float?>(null) }
    val choose by rememberUpdatedState(onSelectedIndexChange)
    val current by rememberUpdatedState(selectedIndex)
    val position = animateFloatAsState(drag ?: selectedIndex.coerceIn(items.indices).toFloat(),
        if (drag != null) androidx.compose.animation.core.snap() else motion.settle(), label = "segmentPosition")
    // Multi-line labels keep their regular tab gestures and let the surrounding sheet scroll.
    val gestures = if (!enabled || replay != null) Modifier else Modifier.pointerInput(items, direction) {
        fun follow(x: Float) {
            if (grid[0] != items.size || size.width == 0) return
            val local = if (direction == LayoutDirection.Rtl) size.width - x else x
            drag = (local / size.width * items.size - .5f).coerceIn(0f, items.lastIndex.toFloat())
        }
        try {
            detectHorizontalDragGestures(
                onDragStart = { follow(it.x) },
                onDragCancel = { drag = null },
                onDragEnd = {
                    val next = drag?.roundToInt()
                    drag = null
                    if (next != null && next != current) choose(next)
                },
            ) { change, _ -> follow(change.position.x) }
        } finally { drag = null }
    }
    val shape = EtaTheme.shapes.radiusFull
    // 外框圆角固定 28：一行时就是胶囊，大字号分成几行时四角也不会切到选中的那格。
    Layout(modifier = modifier.fillMaxWidth().heightIn(min = 44.dp).clip(EtaTheme.shapes.radiusXl)
        .background(EtaTheme.colors.controlFill).padding(3.dp).then(gestures).selectableGroup(),
        content = {
            Box(Modifier.etaElevation(EtaElevation.E1, shape).background(EtaTheme.colors.segmentSelection, shape))
            items.forEachIndexed { index, label ->
                Box((if (enabled) Modifier.etaTouchScale() else Modifier).clip(shape).selectable(selected = index == selectedIndex, enabled = enabled,
                    role = Role.Tab, onClick = { onSelectedIndexChange(index) }).padding(horizontal = 8.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center) {
                    Text(label, style = EtaTheme.type.subhead.copy(fontWeight = FontWeight.Medium),
                        color = when {
                            !enabled -> EtaTheme.colors.textTertiary
                            index == selectedIndex -> EtaTheme.colors.textPrimary
                            else -> EtaTheme.colors.textSecondary
                        })
                }
            }
        }) { measurables, constraints ->
        // 一格放不下最长的那个词（大字号下的 ColorOS）时，宁可分成几行，也不把词从中间拆开。
        val widest = measurables.drop(1).maxOf { it.minIntrinsicWidth(Constraints.Infinity) }
        val columns = (items.size downTo 1).firstOrNull { items.size % it == 0 && constraints.maxWidth / it >= widest } ?: 1
        grid[0] = columns
        val rows = items.size / columns
        val cellWidth = constraints.maxWidth / columns
        val cells = measurables.drop(1).map { it.measure(Constraints(minWidth = cellWidth, maxWidth = cellWidth)) }
        val height = maxOf(cells.maxOf { it.height }, if (rows == 1) constraints.minHeight else 0)
        val indicator = measurables.first().measure(Constraints.fixed(cellWidth, height))
        layout(constraints.maxWidth, (height * rows).coerceIn(constraints.minHeight, constraints.maxHeight)) {
            val shown = replay?.invoke()?.times(items.lastIndex) ?: drag ?: position.value
            val from = shown.toInt().coerceIn(items.indices)
            val to = (from + 1).coerceAtMost(items.lastIndex)
            val t = shown - from
            fun x(index: Int) = index % columns * cellWidth
            fun y(index: Int) = index / columns * height
            indicator.placeRelative((x(from) + (x(to) - x(from)) * t).toInt(), (y(from) + (y(to) - y(from)) * t).toInt())
            cells.forEachIndexed { i, cell -> cell.placeRelative(x(i), y(i) + (height - cell.height) / 2) }
        }
    }
}
