package io.github.mangi.eta.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlin.math.sign
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal fun GraphicsLayerScope.listLift(p: Float) {
    scaleX = 1f + .018f * p
    scaleY = scaleX
    shadowElevation = 5.dp.toPx() * p
}

/** Every visible header has its actual height. Do not count conversations or pinned rows. */
internal class GroupDrag {
    var active by mutableStateOf(false)
        private set
    var translation by mutableFloatStateOf(0f)
        private set

    fun begin() { active = true; translation = 0f }
    fun advance(dy: Float) { if (active) translation += dy }
    fun cancel() { active = false; translation = 0f }

    fun finish(origin: Float, headers: List<Float>, move: (Int) -> Unit) {
        val end = origin + translation
        val direction = translation.sign.toInt()
        val crossed = headers.count {
            (it - origin) * direction > 0f && (end - it) * direction >= 0f
        }
        cancel()
        // The pane callback supports adjacent moves. Keep using the same group ID for every step.
        repeat(crossed) { move(direction) }
    }
}

@Composable
internal fun Modifier.groupLift(drag: GroupDrag): Modifier {
    val motion = EtaTheme.motion
    val active = drag.active
    val lift = animateFloatAsState(if (active && !motion.reduceMotion) 1f else 0f, motion.calm(), label = "lift")
    val shape = RoundedCornerShape(12.dp)
    return fillMaxWidth().zIndex(if (active) 1f else 0f)
        .graphicsLayer {
            translationY = drag.translation
            this.shape = shape
            listLift(lift.value)
        }
        .then(if (active) Modifier.background(EtaTheme.colors.surfaceRaised, shape) else Modifier)
}

/** The chevron drags the whole header. Long-pressing its title still opens the menu. */
@Composable
internal fun GroupHandle(collapsed: Boolean, list: LazyListState, key: Any, drag: GroupDrag,
    move: (Int) -> Unit, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(move)
    val turn = animateFloatAsState(if (collapsed) 0f else 90f, EtaTheme.motion.calm(), label = "group")
    Box(Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp).pointerInput(key, list, drag) {
        var scroll: Job? = null
        fun cancel() { scroll?.cancel(); drag.cancel() }
        try {
            detectDragGesturesAfterLongPress(
                onDragStart = { drag.begin() },
                onDragEnd = {
                    scroll?.cancel()
                    val visible = list.layoutInfo.visibleItemsInfo
                    val origin = visible.firstOrNull { it.key == key }
                    if (origin == null) drag.cancel() else {
                        val headers = visible.mapNotNull {
                            if ((it.key as? String)?.startsWith("group:") == true) it.offset + it.size / 2f else null
                        }
                        drag.finish(origin.offset + origin.size / 2f, headers, latest)
                    }
                },
                onDragCancel = { cancel() },
            ) { change, delta ->
                change.consume()
                drag.advance(delta.y)
                val info = list.layoutInfo
                val row = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return@detectDragGesturesAfterLongPress
                val center = row.offset + row.size / 2f + drag.translation
                val edge = 48.dp.toPx()
                val atEdge = if (delta.y < 0) center < info.viewportStartOffset + edge
                    else center > info.viewportEndOffset - edge
                if (atEdge && scroll?.isActive != true) {
                    scroll = scope.launch { drag.advance(list.scrollBy(delta.y)) }
                }
            }
        } finally { cancel() }
    }, contentAlignment = Alignment.Center) {
        Box(Modifier.graphicsLayer { rotationZ = turn.value }) { content() }
    }
}
