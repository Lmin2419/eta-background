package io.github.mangi.eta.agent.overlay

import android.view.WindowManager
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal class CapsuleDrag(expanded: Boolean) {
    var value by mutableFloatStateOf(if (expanded) 1f else 0f)
    var dragging by mutableStateOf(false)
    var release by mutableIntStateOf(0)

    fun move(delta: Float, travel: Float) {
        value = (value + delta / travel.coerceAtLeast(1f)).coerceIn(0f, 1f)
    }

    fun target(dpPerSecond: Float): Boolean = when {
        dpPerSecond >= 560f -> true
        dpPerSecond <= -560f -> false
        else -> value >= .5f
    }
}

@Composable
internal fun rememberCapsuleDrag(
    expanded: Boolean,
    prime: () -> Unit,
    settled: () -> Unit,
): CapsuleDrag {
    val state = remember { CapsuleDrag(expanded) }
    val motion = EtaTheme.motion
    val enlarge by rememberUpdatedState(prime)
    val collapse by rememberUpdatedState(settled)
    LaunchedEffect(state.dragging, expanded, state.release, motion) {
        if (state.dragging) {
            // 长按时续期，窗口档位不变。取消或者外部收回立即停止续期。
            while (!expanded) {
                enlarge()
                delay(CapsuleFrame.PRIME_MS / 2)
            }
        } else {
            val target = if (expanded) 1f else 0f
            if (state.value == target && state.release == 0) return@LaunchedEffect
            // 外部点击到缩窗只有 500 ms。关闭用有限时长，让低帧率折叠屏也留出重排时间。
            val spec = if (expanded || motion.reduceMotion) motion.capsuleFold(expanded)
                else androidx.compose.animation.core.tween<Float>(motion.short, easing = motion.standard)
            animate(state.value, target, animationSpec = spec) { value, _ ->
                if (!state.dragging) state.value = value.coerceIn(0f, 1f)
            }
            if (!expanded && !state.dragging) collapse()
        }
    }
    return state
}

/** Only the top handle competes for vertical motion. The editor and task list keep their scroll. */
@Composable
internal fun Modifier.dragCapsule(
    state: CapsuleDrag,
    expanded: Boolean,
    toggle: () -> Unit,
): Modifier {
    val release by rememberUpdatedState(toggle)
    return pointerInput(state, expanded) {
        val tracker = VelocityTracker()
        val travel = 180.dp.toPx()
        fun finish() {
            state.dragging = false
            state.release++
        }
        try {
            detectVerticalDragGestures(
                onDragStart = { state.dragging = true; tracker.resetTracking() },
                onDragCancel = ::finish,
                onDragEnd = {
                    val target = state.target(tracker.calculateVelocity().y / density)
                    finish()
                    if (target != expanded) release()
                },
            ) { change, amount ->
                tracker.addPosition(change.uptimeMillis, change.position)
                state.move(amount, travel)
                change.consume()
            }
        } finally {
            if (state.dragging) finish()
        }
    }
}

/** Do not claim the extra window space prepared on press. Never change an Activity's hit region. */
@Composable
internal fun Modifier.pillTouches(): Modifier {
    val host = LocalView.current
    val previous = remember(host) { arrayOfNulls<IntRect>(1) }
    return onGloballyPositioned { coordinates ->
        val type = (host.rootView.layoutParams as? WindowManager.LayoutParams)?.type
        if (type == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY) {
            val box = coordinates.boundsInWindow()
            val area = IntRect(box.left.roundToInt(), box.top.roundToInt(), box.right.roundToInt(), box.bottom.roundToInt())
            if (area != previous[0]) {
                previous[0] = area
                host.limitTouches(listOf(area))
            }
        }
    }
}
