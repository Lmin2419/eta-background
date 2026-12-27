package io.github.mangi.eta.ui.navigation

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationEventState
import io.github.mangi.eta.ui.theme.EtaMotion
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.delay

/*
 * 20 号方案 20.1：同一个路由里的两层（首页 ↔ 对话页、对话首页 ↔ 全部对话）用和二级页同一套推入。
 * - 下一层从右边整屏推进来，上一层往左让 25%、暗到 90%（Miuix 默认过渡的参数，和二级页一样）。
 * - 点击进出：480ms 页面曲线；返回手势：跟手预览，松手后弹簧收尾，没松手前可以反悔。
 * - 上一层被盖住后保持组合（返回时不用重建）：不画、不收触摸、对读屏隐藏，
 *   里面的返回处理读 [LocalEtaLevelCovered] 自己关掉。
 */

/** 这一层是不是被上面一层盖住了（含外面套的那一层）。盖住时里面的返回处理应当关掉。 */
internal val LocalEtaLevelCovered = compositionLocalOf { false }

/** 下面这一层还露不全：上一层盖着，或者正在退出。画在页面外面的东西（首页的编辑框）要等它走完再出现。 */
internal val LocalEtaLevelCoveredOrLeaving = compositionLocalOf { false }

/** 二级页推入的几何：上一层让出的比例、暗下去的比例（和 Miuix 默认过渡一致）。 */
internal object EtaLevelGeometry {
    const val CoveredShift = 0.30f
    const val CoveredDim = 0.1f

    /** 下一层的横向位移（占宽度的比例，正数往右）；[progress] 为 1 表示完全进来。 */
    fun topOffset(progress: Float): Float = 1f - progress.coerceIn(0f, 1f)

    /** 上一层的横向位移（占宽度的比例，负数往左）。 */
    fun baseOffset(progress: Float): Float = -CoveredShift * progress.coerceIn(0f, 1f)

    fun baseAlpha(progress: Float): Float = 1f - CoveredDim * progress.coerceIn(0f, 1f)
}

/**
 * 两层页面：[deep] 为真时显示 [top]，否则显示 [base]。
 * [backState] 是 [top] 里返回处理用的状态（`NavigationBackHandler(state, ...)`），给了就有预测返回预览；
 * [previewBack] 为假时（这次返回不是回到 [base]，比如回到另一个对话）不预览。
 * [baseColor]、[topColor] 是两层各自的底色（层里的内容本身没铺满底色时用）。
 */
@Composable
internal fun EtaLevelHost(
    deep: Boolean,
    modifier: Modifier = Modifier,
    backState: NavigationEventState<*>? = null,
    previewBack: Boolean = true,
    destination: String? = null,
    captureRows: Boolean = false,
    composerArrival: Boolean = false,
    baseColor: Color = Color.Unspecified,
    topColor: Color = Color.Unspecified,
    base: @Composable () -> Unit,
    top: @Composable () -> Unit,
) {
    val motion = EtaTheme.motion
    val flight = remember { RowFlight() }
    val host = remember { arrayOfNulls<LayoutCoordinates>(1) }
    var flying by remember { mutableStateOf<Rect?>(null) }
    var label by remember { mutableStateOf("") }
    var window by remember { mutableStateOf(IntSize.Zero) }
    val face = EtaTheme.colors.surfaceRaised
    val page = if (topColor.isSpecified) topColor else EtaTheme.colors.canvas
    val outerCovered = LocalEtaLevelCovered.current
    val progress = remember { Animatable(if (deep) 1f else 0f) }
    var dragging by remember { mutableStateOf(false) }
    // 上一次变化来自返回手势：松手后用弹簧接住手指的速度，而不是再走一遍 480ms。
    val fromGesture = remember { BooleanArray(1) }
    val currentDeep by rememberUpdatedState(deep)
    val currentPreview by rememberUpdatedState(previewBack)
    if (backState != null) {
        LaunchedEffect(backState, motion.reduceMotion) {
            snapshotFlow { backState.transitionState }.collect { state ->
                if (state is NavigationEventTransitionState.InProgress && currentDeep && currentPreview && !motion.reduceMotion) {
                    dragging = true
                    fromGesture[0] = true
                    progress.snapTo(1f - state.latestEvent.progress.coerceIn(0f, 1f))
                } else {
                    dragging = false
                }
            }
        }
    }
    LaunchedEffect(deep, dragging, motion.reduceMotion, destination, previewBack) {
        if (deep && (!previewBack || flight.id != destination)) {
            flying = null
            label = ""
        }
        if (!deep && !dragging && progress.value == 0f) {
            flight.clear()
            flying = null
            label = ""
        }
        if (deep && !dragging && progress.value == 0f && !motion.reduceMotion) {
            flying = flight.visibleIn(host[0], destination, previewBack)
            label = flight.title
        }
        if (motion.reduceMotion) { progress.snapTo(if (deep) 1f else 0f); flying = null; return@LaunchedEffect }
        if ((!deep || dragging) && flying != null) {
            val current = flight.visibleIn(host[0], flight.id, previewBack)
            if (current == null || !PageGrowth.same(checkNotNull(flying), current)) flying = null
        }
        if (dragging) return@LaunchedEffect
        val target = if (deep) 1f else 0f
        if (progress.value == target) {
            fromGesture[0] = false
            return@LaunchedEffect
        }
        val spec = when {
            composerArrival && !fromGesture[0] -> motion.beat(EtaMotion.Beat.Follow)
            flying != null -> motion.sharedPage(deep)
            fromGesture[0] -> motion.returnGesture()
            else -> motion.navigate(deep)
        }
        fromGesture[0] = false
        progress.animateTo(target, spec)
        if (!deep) { flight.clear(); flying = null; label = "" }
    }

    // 上一层：第一次需要它时才组合（冷启动直接进对话页时晚一点再组合，不跟首帧抢），之后一直留着。
    val baseNeeded by remember { derivedStateOf { progress.value < 1f } }
    var baseWarm by remember { mutableStateOf(!deep) }
    LaunchedEffect(baseNeeded) {
        if (baseNeeded) baseWarm = true
        else if (!baseWarm) {
            delay(BaseWarmUpDelayMillis)
            baseWarm = true
        }
    }
    val topShown by remember { derivedStateOf { progress.value > 0f } }
    val baseSettledUnder by remember { derivedStateOf { progress.value >= 1f } }
    val showTop = deep || topShown
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val direction = if (rtl) -1f else 1f
    val reduce = motion.reduceMotion

    Box(modifier.fillMaxSize().onGloballyPositioned {
        if (window != it.size) {
            if (window != IntSize.Zero) {
                flight.clear()
                flying = null
            }
            window = it.size
        }
        host[0] = it
    }.drawBehind {
        // 过渡中上一层变暗：透出下面的黑底。
        val p = progress.value
        if (!reduce && p > 0f && p < 1f) drawRect(if (flying == null && !composerArrival) Color.Black else if (baseColor.isSpecified) baseColor else page)
    }) {
        if (baseWarm || baseNeeded) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (!reduce) {
                            val p = progress.value
                            translationX = if (flying != null || composerArrival && !dragging) 0f else direction * EtaLevelGeometry.baseOffset(p) * size.width
                            alpha = if (composerArrival && !dragging) 1f - p
                                else if (flying == null) EtaLevelGeometry.baseAlpha(p) else PageGrowth.siblings(p)
                        }
                    }
                    // 完全盖住、没在过渡时：不量、不放、不画（里面的玻璃录制也跟着停），只留组合。
                    .layout { measurable, constraints ->
                        if (baseSettledUnder) layout(constraints.maxWidth, constraints.maxHeight) {}
                        else measurable.measure(constraints).let { placeable -> layout(placeable.width, placeable.height) { placeable.place(0, 0) } }
                    }
                    .then(if (deep) Modifier.clearAndSetSemantics { hideFromAccessibility() }.pointerInput(Unit) {
                        // 进入动画期间露出来的那一截也不收触摸。
                        awaitPointerEventScope {
                            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                        }
                    } else Modifier)
                    .then(if (baseColor.isSpecified) Modifier.background(baseColor) else Modifier),
            ) {
                CompositionLocalProvider(
                    LocalEtaLevelCovered provides (deep || outerCovered),
                    LocalEtaLevelCoveredOrLeaving provides (showTop || outerCovered),
                    LocalRowFlight provides if (captureRows) flight else LocalRowFlight.current,
                ) { base() }
            }
        }
        if (showTop) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = progress.value
                        val source = flying
                        if (reduce || composerArrival && !dragging) alpha = p
                        else if (source == null) translationX = direction * EtaLevelGeometry.topOffset(p) * size.width
                    }
                    .growingPage({ flying }, { progress.value }, face, page)
                    // 上面这一层总是接住触摸，下面那一层永远收不到。
                    // 退出动画期间它已经不算当前页：不响应点击、对读屏隐藏。
                    .pointerInput(deep, composerArrival) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (!deep || composerArrival && !baseSettledUnder) event.changes.forEach { it.consume() }
                            }
                        }
                    }
                    .then(if (!deep) Modifier.clearAndSetSemantics { hideFromAccessibility() } else Modifier)
                    .then(if (topColor.isSpecified && (flying == null || baseSettledUnder)) Modifier.background(topColor) else Modifier),
            ) {
                Box(Modifier.fillMaxSize().graphicsLayer {
                    alpha = if (flying == null) 1f else PageGrowth.content(progress.value)
                }) { CompositionLocalProvider(LocalEtaLevelCovered provides outerCovered) { top() } }
            }
        }
        val origin = flying
        if (origin != null && showTop && label.isNotBlank() && !baseSettledUnder) {
            RowFlightTitle(label, origin) { progress.value }
        }
    }
}

/** 冷启动直接进对话页时，首页晚这么久再组合，返回手势一开始就能看到它。 */
private const val BaseWarmUpDelayMillis = 700L
