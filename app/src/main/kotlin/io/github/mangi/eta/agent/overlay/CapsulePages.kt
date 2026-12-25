package io.github.mangi.eta.agent.overlay

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import io.github.mangi.eta.ui.theme.EtaMotion
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 展开的卡片这会儿翻到哪一页。[depth] 越大越靠里。 */
internal enum class CapsulePage(val depth: Int) { Main(0), Supplement(1), More(1), Confirm(2) }

/**
 * 卡片里翻页（2026122602，用户反馈「点开三个点没有过渡动画」）。以前几页直接互换，卡片一下子变高变矮。
 *
 * 现在旧的一页先淡下去，新的一页接着显出来，卡片的下沿用弹簧从旧的高度走到新的高度，下沿走到哪一行，哪一行才显。
 * 半路上又点回去，从当时的样子接着走。
 *
 * 岛的动画每一帧只能改绘制（见 [TaskIsland]），所以翻页时两页叠着排好、按高的那页占位，每一帧只变 [trim]：
 * 占的位置比这会儿该露出来的多多少，由画黑底的那一层扣掉。窗口也因此只在翻页开始和结束时各变一次。
 */
@Stable
internal class CapsuleTurn {
    internal class Leaf(val page: CapsulePage, ink: Float) {
        val ink = Animatable(ink)
        val height = mutableIntStateOf(0)
    }

    internal val leaves = mutableStateListOf<Leaf>()
    /** 翻页途中卡片这一截的下沿；没在翻页时为 null。 */
    private var edge by mutableStateOf<Animatable<Float, AnimationVector1D>?>(null)
    private val laid = mutableIntStateOf(0)

    val turning: Boolean get() = edge != null
    val trim: Float get() = edge?.let { (laid.intValue - it.value).coerceAtLeast(0f) } ?: 0f

    /** 在组合里调：新的一页当场就位（还没显出来），第一帧不会闪。 */
    internal fun aim(page: CapsulePage, animate: Boolean) = Snapshot.withoutReadObservation {
        if (leaves.lastOrNull()?.page == page) return@withoutReadObservation
        if (!animate || leaves.isEmpty() || laid.intValue == 0) {
            leaves.clear()
            leaves += Leaf(page, 1f)
            edge = null
            return@withoutReadObservation
        }
        if (edge == null) edge = Animatable(laid.intValue.toFloat())
        val leaf = leaves.firstOrNull { it.page == page }?.also { leaves.remove(it) } ?: Leaf(page, 0f)
        leaves += leaf
    }

    internal suspend fun run(motion: EtaMotion) {
        val edge = edge ?: return
        val next = leaves.last()
        coroutineScope {
            for (leaf in leaves.toList()) launch {
                if (leaf === next) leaf.ink.animateTo(1f, tween(motion.short, if (leaf.ink.value > 0f) 0 else motion.pageInkDelay, motion.standard))
                else leaf.ink.animateTo(0f, tween(motion.micro, easing = motion.accelerate))
            }
            launch {
                // 走的时候那一页自己又变高了（补充的话换了行），接着走到新的高度。
                do {
                    val goal = snapshotFlow { next.height.intValue }.first { it > 0 }
                    edge.animateTo(goal.toFloat(), motion.cardEdge())
                } while (goal != next.height.intValue)
            }
        }
        settle()
    }

    internal fun settle() {
        if (edge == null) return
        leaves.removeRange(0, leaves.lastIndex)
        edge = null
    }

    internal fun placed(tallest: Int) { if (laid.intValue != tallest) laid.intValue = tallest }

    /** 往里翻时新页从上面落下来，往外翻时原路退回去：同一条路正着走和倒着走。 */
    internal fun shift(leaf: Leaf): Float {
        val deepest = leaves.maxOf { it.page.depth }
        return (1f - leaf.ink.value) * if (leaf.page.depth == deepest) -1f else 1f
    }

    /** 新的一页里，从 [top] 开始、高 [height] 的一行该显多少。[slack] 是最后一行到卡片下沿的留白。 */
    internal fun opacity(leaf: Leaf, top: Float, height: Float, slack: Float): Float {
        val now = edge ?: return 1f
        if (leaf !== leaves.last()) return 1f
        return CapsuleGrowth.opacity(CapsuleGrowth.fit(now.value + slack, top, height))
    }
}

/** 一页在卡片里的位置，给页里的每一行算自己离下沿多远。 */
internal class PagePlace(private val turn: CapsuleTurn, private val leaf: CapsuleTurn.Leaf) {
    /** 这一页的上边在整块内容里的位置，不含翻页时的那一点挪动。 */
    var top by mutableFloatStateOf(0f)
    var origin: LayoutCoordinates? = null
    fun opacity(rowTop: Float, height: Float, slack: Float) = turn.opacity(leaf, rowTop, height, slack)
}

internal val LocalPagePlace = staticCompositionLocalOf<PagePlace?> { null }

/** 卡片里会翻的那一截。[live] 为 false（卡片收着）时直接换，不留动画。 */
@Composable
internal fun CapsulePages(turn: CapsuleTurn, page: CapsulePage, live: Boolean, content: @Composable (CapsulePage) -> Unit) {
    val motion = EtaTheme.motion
    turn.aim(page, animate = live && !motion.reduceMotion)
    LaunchedEffect(turn, page, motion) { turn.run(motion) }
    DisposableEffect(turn) { onDispose(turn::settle) }
    val region = LocalReveal.current
    Layout(content = {
        turn.leaves.forEachIndexed { index, leaf ->
            key(leaf.page) {
                val place = remember(turn, leaf) { PagePlace(turn, leaf) }
                CompositionLocalProvider(LocalPagePlace provides place) {
                    Box(
                        Modifier.layoutId(leaf)
                            .onPlaced { at -> region?.origin?.takeIf { it.isAttached }?.let { place.top = it.localPositionOf(at, Offset.Zero).y } }
                            // 正在退场的一页点不到、读屏也读不到。
                            .then(if (index == turn.leaves.lastIndex) Modifier else Modifier.leaving())
                            .graphicsLayer {
                                alpha = leaf.ink.value
                                translationY = PAGE_SHIFT_DP.dp.toPx() * turn.shift(leaf)
                            }
                            .onPlaced { place.origin = it },
                    ) { content(leaf.page) }
                }
            }
        }
    }) { measurables, constraints ->
        val pages = measurables.map { measurable ->
            measurable.measure(constraints.copy(minHeight = 0)).also { (measurable.layoutId as CapsuleTurn.Leaf).height.intValue = it.height }
        }
        val tallest = pages.maxOfOrNull { it.height } ?: 0
        turn.placed(tallest)
        layout(pages.maxOfOrNull { it.width } ?: constraints.minWidth, tallest) { pages.forEach { it.place(0, 0) } }
    }
}

private fun Modifier.leaving() = clearAndSetSemantics { }.pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
}

/**
 * 卡片右上角：平时是三个点（更多），翻到里面几页时三个点拉成一个叉（返回）。
 * 左右两个点各拉成一笔，越过中间变成叉，中间那个点被盖住。每一帧只重画。
 */
@Composable
internal fun MoreGlyph(open: Boolean, tint: Color, modifier: Modifier = Modifier) {
    val turn = animateFloatAsState(if (open) 1f else 0f, EtaTheme.motion.morph(), label = "capsule_more")
    Canvas(modifier.size(24.dp)) {
        val p = turn.value
        val stroke = lerp(3.5f, 1.9f, p).dp.toPx()
        fun at(x: Float, y: Float) = center + Offset(x.dp.toPx(), y.dp.toPx())
        for (side in floatArrayOf(-1f, 1f)) {
            drawLine(tint, at(lerp(6f * side, 5.25f * side, p), lerp(0f, -5.25f, p)), at(lerp(6f * side, -5.25f * side, p), lerp(0f, 5.25f, p)),
                stroke, StrokeCap.Round)
        }
        if (p < 1f) drawCircle(tint, stroke / 2 * (1f - p).coerceIn(0f, 1f), center)
    }
}

private const val PAGE_SHIFT_DP = 8
