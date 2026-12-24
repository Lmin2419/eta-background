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

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

internal fun GraphicsLayerScope.listLift(p: Float) {
    scaleX = 1f + .018f * p
    scaleY = scaleX
    shadowElevation = 5.dp.toPx() * p
}

/** Only the chevron is a handle. A long press on the title still opens the group menu. */
@Composable
internal fun GroupHandle(collapsed: Boolean, list: LazyListState, key: Any, move: (Int) -> Unit, content: @Composable () -> Unit) {
    val motion = EtaTheme.motion
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(move)
    val turn = animateFloatAsState(if (collapsed) 0f else 90f, motion.calm(), label = "group")
    var y by remember(key) { mutableFloatStateOf(0f) }
    val lift = animateFloatAsState(if (y != 0f) 1f else 0f, motion.calm(), label = "lift")
    Box(Modifier.offset { IntOffset(0, y.roundToInt()) }.graphicsLayer {
        listLift(lift.value)
    }.pointerInput(key, list) {
        detectDragGesturesAfterLongPress(onDragEnd = {
            val direction = when { y > 36.dp.toPx() -> 1; y < -36.dp.toPx() -> -1; else -> 0 }
            y = 0f
            if (direction != 0) latest(direction)
        }, onDragCancel = { y = 0f }) { change, delta ->
            change.consume()
            y += delta.y
            val info = list.layoutInfo
            val pos = info.visibleItemsInfo.firstOrNull { it.key == key }?.offset ?: return@detectDragGesturesAfterLongPress
            val edge = 48.dp.toPx()
            if (pos + y < info.viewportStartOffset + edge || pos + y > info.viewportEndOffset - edge)
                scope.launch { list.scrollBy(delta.y) }
        }
    }) { Box(Modifier.graphicsLayer { rotationZ = turn.value }) { content() } }
}
