package io.github.mangi.eta.ui.components

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** A swipe reveals an action; executing it always needs a separate tap or accessibility action. */
@Composable
internal fun EtaSwipeRow(trailing: String, onTrailing: () -> Unit, modifier: Modifier = Modifier,
    leading: String? = null, onLeading: (() -> Unit)? = null, enabled: Boolean = true, content: @Composable () -> Unit) {
    var dx by remember(enabled, leading, trailing) { mutableFloatStateOf(0f) }
    val limit = with(LocalDensity.current) { 96.dp.toPx() }
    val screenActions = if (!enabled) emptyList() else buildList {
        add(CustomAccessibilityAction(trailing) { dx = 0f; onTrailing(); true })
        if (leading != null && onLeading != null) add(CustomAccessibilityAction(leading) { dx = 0f; onLeading(); true })
    }
    Box(modifier.fillMaxWidth().clipToBounds().semantics { customActions = screenActions }) {
        if (enabled && dx != 0f) {
            val isLeading = dx > 0f
            Box(Modifier.align(if (isLeading) androidx.compose.ui.AbsoluteAlignment.CenterLeft else androidx.compose.ui.AbsoluteAlignment.CenterRight).width(96.dp),
                contentAlignment = Alignment.Center) {
                EtaButton(if (isLeading) leading.orEmpty() else trailing, {
                    dx = 0f
                    if (isLeading) onLeading?.invoke() else onTrailing()
                }, kind = EtaButtonKind.Ghost)
            }
        }
        Box(Modifier.fillMaxWidth().absoluteOffset { IntOffset(if (enabled) dx.roundToInt() else 0, 0) }
            .pointerInput(enabled, limit, leading != null) {
                if (enabled) detectHorizontalDragGestures(onDragCancel = { dx = 0f },
                    onDragEnd = { dx = when { dx <= -limit / 2 -> -limit; dx >= limit / 2 -> limit; else -> 0f } }) { change, delta ->
                    change.consume()
                    dx = (dx + delta).coerceIn(-limit, if (leading == null) 0f else limit)
                }
            }) { content() }
    }
}
