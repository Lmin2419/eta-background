package io.github.mangi.eta.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.EtaTheme

/** Uses the existing lazy item node; reduced motion never animates its placement. */
@Composable
internal fun LazyItemScope.etaAnimateItem(): Modifier {
    val motion = EtaTheme.motion
    return Modifier.animateItem(
        fadeInSpec = tween(motion.medium, easing = motion.emphasizedDecelerate),
        placementSpec = if (motion.reduceMotion) null else motion.settle(),
        fadeOutSpec = tween(motion.exitDuration(motion.medium), easing = motion.accelerate),
    )
}

/**
 * 新出现的条目从下方升起（[active] 只在条目首次出现时为真，历史条目不分配动画）。
 * [sent] 是你刚发出去的那条：从输入条那边（右下）保持字号飞上来，像是输入条里的字变成了气泡（34 号第 3 节）。
 * 只改绘制层，不影响布局；减少动画时不动。
 */
@Composable
internal fun Modifier.etaRiseIn(active: Boolean, sent: Boolean = false): Modifier {
    val motion = EtaTheme.motion
    if (!active || motion.reduceMotion) return this
    val progress = remember { Animatable(1f) }
    LaunchedEffect(progress) { progress.animateTo(0f, motion.settle()) }
    val distance = with(LocalDensity.current) { (if (sent) 72.dp else 24.dp).toPx() }
    val anchor = LocalDraftAnchor.current
    val origin = remember { if (sent) anchor?.origin else null }
    androidx.compose.runtime.SideEffect { if (sent && anchor?.origin === origin) anchor?.origin = null }
    if (origin == null || origin.isEmpty) return graphicsLayer { translationY = progress.value * distance }

    // 记录未变换的位置而非投影后的边界。键盘收起和列表滚动都可能在飞行中移走终点。
    val target = remember { androidx.compose.runtime.mutableStateOf<Offset?>(null) }
    val inset = with(LocalDensity.current) { Offset(16.dp.toPx(), 11.dp.toPx()) }
    return onGloballyPositioned {
        if (progress.value > 0f) target.value = it.positionInRoot() + inset
    }.layout { child, constraints ->
        val bubble = child.measure(constraints)
        layout(bubble.width, bubble.height) { bubble.place(0, 0) }
    }.graphicsLayer {
        val to = target.value
        if (to == null && progress.value > 0f) {
            alpha = 0f
        } else {
            alpha = 1f
            val delta = sentTextDelta(origin.topLeft, to ?: origin.topLeft, progress.value)
            translationX = delta.x
            translationY = delta.y
        }
    }
}

internal fun sentTextDelta(from: Offset, target: Offset, remaining: Float): Offset =
    (from - target) * remaining.coerceIn(0f, 1f)
