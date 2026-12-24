package io.github.mangi.eta.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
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
        placementSpec = if (motion.reduceMotion) null else spring(motion.dampingRatio, motion.stiffness),
        fadeOutSpec = tween(motion.exitDuration(260), easing = motion.accelerate),
    )
}

/**
 * 新出现的条目从下方升起（[active] 只在条目首次出现时为真，历史条目不分配动画）。
 * [sent] 是你刚发出去的那条：从输入条那边（右下）带着一点点缩放飞上来，像是输入条里的字变成了气泡（34 号第 3 节）。
 * 只改绘制层，不影响布局；减少动画时不动。
 */
@Composable
internal fun Modifier.etaRiseIn(active: Boolean, sent: Boolean = false): Modifier {
    val motion = EtaTheme.motion
    if (!active || motion.reduceMotion) return this
    val progress = remember { Animatable(1f) }
    LaunchedEffect(progress) { progress.animateTo(0f, if (sent) motion.morph() else motion.follow()) }
    val distance = with(LocalDensity.current) { (if (sent) 72.dp else 24.dp).toPx() }
    val anchor = LocalDraftAnchor.current
    val origin = remember { if (sent) anchor?.origin else null }
    androidx.compose.runtime.SideEffect { if (sent && anchor?.origin === origin) anchor?.origin = null }
    val target = remember { androidx.compose.runtime.mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    return onGloballyPositioned { if (origin != null && target.value == null) target.value = it.boundsInRoot() }.graphicsLayer {
        val to = target.value
        if (origin != null && to != null && !origin.isEmpty && !to.isEmpty) {
            transformOrigin = TransformOrigin(0f, 0f)
            translationY = (origin.top - to.top) * progress.value
            translationX = (origin.left - to.left) * progress.value
            scaleX = 1f + (origin.width / to.width - 1f) * progress.value
            scaleY = 1f + (origin.height / to.height - 1f) * progress.value
            return@graphicsLayer
        }
        translationY = progress.value * distance
        if (sent) {
            scaleX = 1f - 0.08f * progress.value
            scaleY = scaleX
            transformOrigin = TransformOrigin(1f, 1f)
        }
    }
}
