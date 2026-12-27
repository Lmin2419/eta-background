package io.github.mangi.eta.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

/** 用按钮自己的单行宽度决定是否竖排，字号、翻译、按钮内边距都算在内。 */
@Composable
internal fun EtaButtonPair(
    modifier: Modifier = Modifier,
    first: @Composable () -> Unit,
    second: @Composable () -> Unit,
) {
    Layout(modifier = modifier.fillMaxWidth(), content = {
        Box(propagateMinConstraints = true) { first() }
        Box(propagateMinConstraints = true) { second() }
    }) { items, constraints ->
        val gap = 8.dp.roundToPx()
        val width = constraints.maxWidth
        val half = (width - gap) / 2
        val stacked = items.any { it.maxIntrinsicWidth(Constraints.Infinity) > half }
        val child = Constraints.fixedWidth(if (stacked) width else half)
        val left = items[0].measure(child)
        val right = items[1].measure(child)
        val height = if (stacked) left.height + gap + right.height else maxOf(left.height, right.height)
        layout(width, height) {
            if (stacked) {
                left.placeRelative(0, 0)
                right.placeRelative(0, left.height + gap)
            } else {
                left.placeRelative(0, (height - left.height) / 2)
                right.placeRelative(width - right.width, (height - right.height) / 2)
            }
        }
    }
}
