package io.github.mangi.eta.agent.overlay

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp

/**
 * 某一刻岛的样子，横坐标从窗口中线量起。
 *
 * @param drop 滴下来的那一块；还缩在岛里时为 null
 * @param neck 岛和它之间还连着多少：1 完全连着，0 已经断开
 */
internal data class IslandShape(val island: Rect, val drop: Rect?, val neck: Float, val radius: Float)

/**
 * [born] 岛从摄像头里往两边长出来；[said] 滴出一句话；[open] 滴出整张卡片。都是 0 到 1，弹簧可以冲过一点。
 * [bulge] 手指按着时岛鼓起来一点。
 *
 * 滴下来分三段，中间没有停顿：先从岛的下沿鼓出来（还和岛一样窄），越过状态栏时细脖子断开，落稳了才往两边张开。
 * 顺序不能换——在状态栏里就张开，会盖住时间和图标（2026-12-22 用户反馈）。
 */
internal fun IslandPlan.shape(wing: Int, born: Float, line: IntSize, said: Float, card: IntSize, open: Float, radius: Float,
    bulge: Float = 0f): IslandShape {
    val small = small(wing)
    val swell = bulge * 3 * density
    val island = Rect(lerp(seed.left, small.left, born) - swell, 0f, lerp(seed.right, small.right, born) + swell, band + swell / 2)
    val drops = listOfNotNull(
        dropOf(small, line, said).takeIf { said > 0f && line.height > 0 },
        dropOf(small, card, open).takeIf { open > 0f && card.height > 0 },
    )
    if (drops.isEmpty()) return IslandShape(island, null, 0f, 0f)
    // 正说着话时点开：两滴并成一滴，从那句话的大小长成卡片，不先缩回去。
    val drop = Rect(drops.minOf { it.left }, drops.maxOf { it.top }, drops.maxOf { it.right }, drops.maxOf { it.bottom })
    val neck = 1f - ((drop.top - band) / (dropTop - band)).coerceIn(0f, 1f)
    return IslandShape(island, drop, neck, minOf(radius, drop.height / 2))
}

private fun IslandPlan.dropOf(small: IslandSpan, size: IntSize, progress: Float): Rect {
    val fall = smooth((progress - 0.05f) / 0.45f)
    val grow = ((progress - 0.28f) / 0.72f).coerceAtLeast(0f)
    val spread = ((progress - 0.45f) / 0.55f).coerceAtLeast(0f)
    val top = lerp(band * 0.1f, dropTop.toFloat(), fall)
    val height = lerp(band * 0.8f, size.height.toFloat(), grow)
    val end = under(size.width)
    val narrow = small.width * NARROW
    val width = lerp(narrow, end.width.toFloat(), spread)
    val center = lerp(holeX.toFloat(), (end.left + end.right) / 2f, spread)
    return Rect(center - width / 2, top, center + width / 2, top + height)
}

/** 刚鼓出来时占岛的几成宽：两边落在岛下沿的平直段上，接缝才圆得起来。 */
private const val NARROW = 0.58f

private fun smooth(value: Float): Float = value.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

/** [middle] 是窗口中线在画布上的位置。 */
internal fun DrawScope.drawIsland(shape: IslandShape, middle: Float, fill: Color, edge: Color, scratch: Path) {
    val island = shape.island.translate(middle, 0f)
    drawRoundRect(fill, island.topLeft, island.size, CornerRadius(island.height / 2))
    val drop = shape.drop?.translate(middle, 0f) ?: return
    val x = (island.center.x + drop.center.x) / 2
    val foot = island.bottom - 0.5f
    if (drop.top <= island.bottom) {
        // 还没离开岛：从下沿鼓出一个水滴，两边平滑接回岛上，没有接缝。
        if (drop.bottom <= foot) return
        val half = drop.width / 2 + 6 * density
        scratch.reset()
        scratch.moveTo(x - half, foot)
        scratch.cubicTo(x - half * 0.55f, foot, x - half * 0.8f, drop.bottom, x, drop.bottom)
        scratch.cubicTo(x + half * 0.8f, drop.bottom, x + half * 0.55f, foot, x + half, foot)
        scratch.close()
        drawPath(scratch, fill)
        return
    }
    drawRoundRect(fill, drop.topLeft, drop.size, CornerRadius(shape.radius))
    if (shape.neck > 0.12f) {
        // 刚离开：一根细脖子连着，两头张开，越拉越细，最后断掉。
        val reach = drop.width / 2 * 0.7f
        val waist = reach * shape.neck * shape.neck
        val middleY = (foot + drop.top) / 2
        val end = drop.top + shape.radius * 0.3f
        scratch.reset()
        scratch.moveTo(x - waist - 5 * density, foot)
        scratch.quadraticTo(x - waist, foot, x - waist, middleY)
        scratch.quadraticTo(x - waist, drop.top, x - reach, end)
        scratch.lineTo(x + reach, end)
        scratch.quadraticTo(x + waist, drop.top, x + waist, middleY)
        scratch.quadraticTo(x + waist, foot, x + waist + 5 * density, foot)
        scratch.close()
        drawPath(scratch, fill)
    }
    // 断开以后描一道很淡的边：后面的应用也是黑底时还看得出卡片在哪。
    val line = 0.75f * density
    if (shape.neck < 0.5f) drawRoundRect(edge.copy(alpha = edge.alpha * (1f - 2 * shape.neck)), drop.topLeft + Offset(line / 2, line / 2),
        Size((drop.width - line).coerceAtLeast(0f), (drop.height - line).coerceAtLeast(0f)), CornerRadius(shape.radius), Stroke(line))
}

/** 里面的字按水滴这会儿的样子裁：还没张开时不会露到外面。 */
internal data class DropClip(val bounds: Rect, val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(bounds, CornerRadius(radius)))
}
