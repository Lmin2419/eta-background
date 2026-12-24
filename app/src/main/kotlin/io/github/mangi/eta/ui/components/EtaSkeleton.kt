package io.github.mangi.eta.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import io.github.mangi.eta.ui.theme.EtaTheme

@Composable
internal fun EtaSkeleton(modifier: Modifier = Modifier, visible: Boolean = true, lines: Int = 3) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val view = LocalView.current
    var inViewport by remember { mutableStateOf(false) }
    val animate = visible && inViewport && lifecycle.isAtLeast(Lifecycle.State.STARTED) && !EtaTheme.motion.reduceMotion
    val pulse = if (animate) rememberInfiniteTransition(label = "skeleton").animateFloat(0.5f, 1f,
        infiniteRepeatable(tween(EtaTheme.motion.skeletonPulse), RepeatMode.Reverse), label = "skeletonOpacity") else null
    val color = EtaTheme.colors.textSecondary.copy(alpha = .18f)
    val lineCount = lines.coerceIn(1, 3)
    Box(modifier.fillMaxWidth().height((lineCount * 24).dp).onGloballyPositioned {
        val bounds = it.boundsInWindow()
        inViewport = bounds.width > 0 && bounds.height > 0 && bounds.right > 0 && bounds.bottom > 0 &&
            bounds.left < view.width && bounds.top < view.height
    }.drawWithContent {
        drawContent()
        listOf(0.92f, 0.72f, 0.5f).take(lineCount).forEachIndexed { index, fraction ->
            drawRoundRect(color, Offset(0f, index * 24.dp.toPx()), Size(size.width * fraction, 12.dp.toPx()),
                CornerRadius(6.dp.toPx()), alpha = pulse?.value ?: 1f)
        }
    })
}

/**
 * 20 号方案 F6：列表页首次加载统一用骨架行（不再整页转圈）；按钮里、顶栏上的操作仍用小转圈。
 * [rows] 行，每行两条灰条（标题、摘要），左右留白和设置分组的行一致；读屏只读一次「正在加载」。
 */
@Composable
internal fun EtaListSkeleton(modifier: Modifier = Modifier, rows: Int = 4) {
    val opacity = delayedInk()
    LoadingRows(modifier, rows, opacity)
}

@Composable
private fun delayedInk(): () -> Float {
    val motion = EtaTheme.motion
    val pulse = remember { Animatable(0f) }
    LaunchedEffect(motion.reduceMotion) {
        kotlinx.coroutines.delay(motion.skeletonDelayMillis)
        pulse.animateTo(1f, motion.calm())
    }
    return { pulse.value }
}

@Composable
internal fun LoadingRows(modifier: Modifier, rows: Int, opacity: () -> Float) {
    val label = androidx.compose.ui.res.stringResource(io.github.mangi.eta.R.string.list_loading)
    androidx.compose.foundation.layout.Column(
        modifier.fillMaxWidth().graphicsLayer { alpha = opacity() }
            .clearAndSetSemantics { contentDescription = label }
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(20.dp),
    ) {
        repeat(rows.coerceIn(1, 8)) { EtaSkeleton(lines = 2) }
    }
}
