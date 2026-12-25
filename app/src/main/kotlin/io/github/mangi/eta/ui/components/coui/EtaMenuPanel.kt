package io.github.mangi.eta.ui.components.coui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import io.github.mangi.eta.ui.components.EtaOverlayBackHandler
import io.github.mangi.eta.ui.components.glass.EtaGlassTokens
import io.github.mangi.eta.ui.theme.EtaMotion
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlin.math.max
import kotlin.math.min

internal const val ETA_MENU_TAG = "eta_menu"

internal val LocalMenuReady = staticCompositionLocalOf { false }

internal fun menuInkReady(show: Boolean, ink: Float) = show && ink >= .9f

/**
 * 菜单的底板（2026122301）：实色抬升面 + 一圈细边 + 阴影，深浅色都看得出边界。
 *
 * 以前画在 Miuix 的 `GlassPopup` 上，玻璃退役后描边、阴影、材质都传了空，真机上就剩一块和页面同色的底，
 * 看不出菜单在哪（用户反馈「没有框，和背景重复了」）。现在自己画，本机测试和真机是同一套画法。
 *
 * 从 [anchor] 处展开（0.64 → 1，变换原点在锚点一侧），收起原路返回；优先在锚点下方，放不下翻到上方。
 * [dim] 为真时（长按一整行、一个气泡）背后压暗一点，点按钮弹出的下拉不压暗。
 */
@Composable
internal fun EtaMenuPanel(
    show: Boolean,
    anchor: Rect,
    alignEnd: Boolean,
    dim: Boolean,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) = EtaMenuPanel(show, anchor, alignEnd, dim, onDismiss, replay = null, content = content)

/** Drive the production menu from a seek bar in the debug motion studio. */
@Composable
internal fun EtaMenuPanel(
    show: Boolean,
    anchor: Rect,
    alignEnd: Boolean,
    dim: Boolean,
    onDismiss: () -> Unit,
    replay: (() -> Float)?,
    onClosed: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val motion = EtaTheme.motion
    val colors = EtaTheme.colors
    val progress = remember { Animatable(0f) }
    val reduced = motion.reduceMotion
    val closed by rememberUpdatedState(onClosed)
    if (replay == null) LaunchedEffect(show, reduced) {
        if (reduced) progress.snapTo(if (show) 1f else 0f)
        else if (show) progress.animateTo(1f, motion.calm())
        else progress.animateTo(0f, tween(motion.exitDuration(motion.short), easing = motion.accelerate))
        if (!show) closed()
    }
    fun fraction() = (replay?.invoke() ?: progress.value).coerceIn(0f, 1f)
    // 只在越过可读阈值时重组。关闭、切换目标时立即封住旧项，包括读屏。
    val ready by remember(show, motion, replay) {
        derivedStateOf { menuInkReady(show, motion.panelInk(fraction())) }
    }
    val dismiss by rememberUpdatedState(onDismiss)
    if (replay == null) EtaOverlayBackHandler(show) { dismiss() }
    val insets = WindowInsets.safeDrawing
    val shape = RoundedCornerShape(EtaGlassTokens.MenuCorner)
    var below by remember { mutableStateOf(true) }
    var pivot by remember { mutableStateOf(TransformOrigin.Center) }
    // [anchor] 是窗口里的位置；小窗、DeX 的窗口上面有标题栏，这一层不从窗口左上角开始，要换算过来。
    var origin by remember { mutableStateOf(IntOffset.Zero) }
    Box(
        Modifier.fillMaxSize()
            .onGloballyPositioned { origin = it.positionInWindow().round() }
            .drawBehind { if (dim) drawRect(colors.scrim.copy(alpha = 1f), alpha = EtaMotion.ScrimAlpha * fraction()) }
            // 收起动画期间不再拦触摸，点按直接落到背后的页面。
            .then(if (show && replay == null) Modifier.pointerInput(Unit) { detectTapGestures { dismiss() } } else Modifier),
    ) {
        Layout(content = {
            Box(
                Modifier.graphicsLayer {
                    val p = fraction()
                    alpha = motion.panelAlpha(p)
                    val scale = motion.menuGrowth(p)
                    scaleX = scale; scaleY = scale
                    transformOrigin = pivot
                }
                    // 阴影画在这圈留白里：半透明的图层会按自己的大小裁一刀，不留就在淡入时看到阴影被切掉。
                    .padding(EtaGlassTokens.MenuShadowRoom)
                    .shadow(16.dp, shape, clip = false,
                        ambientColor = colors.shadow.copy(alpha = if (colors.isDark) 0.6f else 0.18f),
                        spotColor = colors.shadow.copy(alpha = if (colors.isDark) 0.6f else 0.22f))
                    .background(colors.surfaceRaised, shape)
                    .border(1.dp, colors.outlineStrong, shape)
                    .clip(shape)
                    .testTag(ETA_MENU_TAG)
                    .semantics { isTraversalGroup = true }
                    .pointerInput(Unit) { detectTapGestures { } },
            ) {
                Column(
                    Modifier.graphicsLayer { alpha = motion.panelInk(fraction()) }
                        .then(if (ready) Modifier else Modifier.clearAndSetSemantics { hideFromAccessibility() })
                        .widthIn(EtaGlassTokens.MenuMinWidth, EtaGlassTokens.MenuMaxWidth).width(IntrinsicSize.Max)
                        .verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                ) {
                    CompositionLocalProvider(LocalMenuReady provides ready) { content() }
                }
            }
        }) { measurables, constraints ->
            val at = anchor.translate(-origin.x.toFloat(), -origin.y.toFloat())
            val room = EtaGlassTokens.MenuShadowRoom.roundToPx()
            val edge = 8.dp.roundToPx()
            val gap = 6.dp.roundToPx()
            val left = insets.getLeft(this, layoutDirection) + edge
            val top = insets.getTop(this) + edge
            val right = constraints.maxWidth - insets.getRight(this, layoutDirection) - edge
            val bottom = constraints.maxHeight - insets.getBottom(this) - edge
            val space = (bottom - top).coerceAtLeast(0)
            val tallest = max((space * 0.7f).toInt(), min(space, 320.dp.roundToPx()))
            val card = measurables.single().measure(Constraints(
                maxWidth = (right - left).coerceAtLeast(0) + room * 2, maxHeight = tallest + room * 2))
            val width = card.width - room * 2
            val height = card.height - room * 2
            val spaceBelow = bottom - at.bottom - gap
            below = height <= spaceBelow || spaceBelow >= at.top - gap - top
            val x = (if (alignEnd) at.right.toInt() - width else at.left.toInt())
                .coerceIn(left, (right - width).coerceAtLeast(left))
            val y = (if (below) at.bottom.toInt() + gap else at.top.toInt() - gap - height)
                .coerceIn(top, (bottom - height).coerceAtLeast(top))
            pivot = TransformOrigin(
                ((at.center.x - x + room) / card.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                ((at.center.y - y + room) / card.height.coerceAtLeast(1)).coerceIn(0f, 1f))
            layout(constraints.maxWidth, constraints.maxHeight) { card.place(x - room, y - room) }
        }
    }
}
