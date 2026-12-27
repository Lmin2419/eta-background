package io.github.mangi.eta.agent.overlay

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp

/**
 * 某一刻岛的样子，横坐标从窗口中线量起。岛和它长出来的那一块始终是同一块黑，中间不断开。
 *
 * @param drop 从岛的下沿长出来的那一块；还缩在岛里时为 null。它的上边在状态栏里时一定和岛一样宽
 * @param radius [drop] 下面两个角的圆角
 */
internal data class IslandShape(val island: Rect, val drop: Rect?, val radius: Float)

/**
 * [born] 岛从摄像头里往两边长出来；[said] 长出一句话；[open] 长出整张卡片。都是 0 到 1，弹簧可以冲过一点。
 * [bulge] 手指按着时岛鼓起来一点。
 *
 * 2026122301 起岛和卡片连成一块（用户反馈「大窗和悬浮窗分开了，不优雅」）：岛先原样往下伸，伸过状态栏以后往两边化开，
 * 高和宽一起长；收起时原路缩回去。状态栏那一截永远只有岛那么宽，时间和图标盖不到（2026-12-22 用户反馈）。
 */
internal fun IslandPlan.shape(wing: Int, born: Float, line: IntSize, said: Float, card: IntSize, open: Float, radius: Float,
    bulge: Float = 0f): IslandShape {
    val small = small(wing)
    val swell = bulge * 3 * density
    val island = Rect(lerp(seed.left, small.left, born) - swell, 0f, lerp(seed.right, small.right, born) + swell, band + swell / 2)
    val drops = listOfNotNull(
        dropOf(island, line, said).takeIf { said > 0f && line.height > 0 },
        cardOf(island, card, open).takeIf { open > 0f && card.height > 0 },
    )
    if (drops.isEmpty()) return IslandShape(island, null, 0f)
    // 正说着话时点开：从那句话的大小接着长成卡片，不先缩回去。
    val drop = Rect(drops.minOf { it.left }, drops.maxOf { it.top }, drops.maxOf { it.right }, drops.maxOf { it.bottom })
    // 刚伸出来时下面还是岛自己的圆头，长高了再过渡到卡片的圆角。
    val rounded = if (open > 0f) lerp(island.height / 2f, radius, open.coerceIn(0f, 1f))
        else minOf(radius, maxOf(island.height / 2, drop.height / 2))
    return IslandShape(island, drop, rounded)
}

private fun IslandPlan.cardOf(island: Rect, size: IntSize, progress: Float): Rect {
    val end = under(size.width)
    if (progress <= .15f) return Rect(island.left, island.bottom, island.right,
        lerp(island.bottom, dropTop.toFloat(), progress / .15f))
    val spread = CapsuleGrowth.width((progress - .15f) * 1.5f)
    return Rect(lerp(island.left, end.left.toFloat(), spread), dropTop.toFloat(),
        lerp(island.right, end.right.toFloat(), spread), dropTop + size.height * CapsuleGrowth.height(progress))
}

private fun IslandPlan.dropOf(island: Rect, size: IntSize, progress: Float): Rect {
    val bottom = lerp(island.bottom, (dropTop + size.height).toFloat(), progress)
    // 露出状态栏的部分够放下岛的圆头了，才往两边化开。
    val head = dropTop + island.height / 2
    val start = ((head - island.bottom) / (dropTop + size.height - island.bottom)).coerceIn(0f, 0.95f)
    val spread = ((progress - start) / (1 - start)).coerceAtLeast(0f)
    if (bottom <= dropTop) return Rect(island.left, island.bottom, island.right, bottom)
    val end = under(size.width)
    return Rect(lerp(island.left, end.left.toFloat(), spread), dropTop.toFloat(), lerp(island.right, end.right.toFloat(), spread), bottom)
}

/** [middle] 是窗口中线在画布上的位置。[edge] 是张开以后沿着整块轮廓的一道细边，后面的应用也是黑底时还看得出它在哪。 */
internal fun DrawScope.drawIsland(shape: IslandShape, middle: Float, fill: Color, edge: Color, scratch: Path) {
    val island = shape.island.translate(middle, 0f)
    val drop = shape.drop?.translate(middle, 0f)
    if (drop == null) {
        drawRoundRect(fill, island.topLeft, island.size, CornerRadius(island.height / 2))
        return
    }
    val shown = (maxOf(drop.right - island.right, island.left - drop.left) / (32 * density)).coerceIn(0f, 1f)
    // 先用边的颜色画一遍，再缩进一点用黑色盖住：两遍都是实色，几块拼在一起也没有接缝。
    if (shown > 0f) {
        drawJoined(island, drop, shape.radius, 0f, lerp(fill, edge, shown), scratch)
        drawJoined(island, drop, shape.radius, 0.75f * density, fill, scratch)
    } else drawJoined(island, drop, shape.radius, 0f, fill, scratch)
}

/**
 * 一整块：上面是岛（圆头朝上、直着往下），下面是卡片，相接的两个内角用一段弧化开。[inset] 往里缩多少。
 * 拆成几个圆角矩形和两小块弧来画，不画一条大路径：圆角矩形显卡直接画，大路径每一帧都要先在处理器上描一遍。
 */
private fun DrawScope.drawJoined(island: Rect, drop: Rect, radius: Float, inset: Float, fill: Color, scratch: Path) {
    val head = island.height / 2 - inset
    val stemLeft = island.left + inset
    val stemRight = island.right - inset
    val left = minOf(drop.left + inset, stemLeft)
    val right = maxOf(drop.right - inset, stemRight)
    val bottom = drop.bottom - inset
    val reachLeft = stemLeft - left
    val reachRight = right - stemRight
    if (reachLeft <= 0.5f && reachRight <= 0.5f) {
        // 还没往两边张开：就是岛被拉长了一截。
        drawRoundRect(fill, Offset(stemLeft, inset), Size(stemRight - stemLeft, bottom - inset), CornerRadius(head))
        return
    }
    val top = drop.top + inset
    val low = (radius - inset).coerceIn(0f, bottom - top)
    // 肩膀的圆角跟着张开的宽度长大，和下面那段弧各占一份，谁也不压谁。
    fun shoulder(reach: Float) = minOf(radius - inset, reach * 0.6f, bottom - top - low).coerceAtLeast(0f)
    fun flare(reach: Float) = minOf(FLARE_DP * density, reach * 0.4f) + inset
    drawBlock(fill, scratch, RoundRect(stemLeft, inset, stemRight, top + 1f, CornerRadius(head), CornerRadius(head), CornerRadius.Zero, CornerRadius.Zero))
    drawBlock(fill, scratch, RoundRect(left, top, right, bottom,
        CornerRadius(shoulder(reachLeft)), CornerRadius(shoulder(reachRight)), CornerRadius(low), CornerRadius(low)))
    val rise = minOf(RISE_DP * density + inset, top - head - inset).coerceAtLeast(0f)
    drawFlare(fill, scratch, stemRight, top, flare(reachRight), rise, 1f)
    drawFlare(fill, scratch, stemLeft, top, flare(reachLeft), rise, -1f)
}

private fun DrawScope.drawBlock(fill: Color, scratch: Path, block: RoundRect) {
    scratch.reset()
    scratch.addRoundRect(block)
    drawPath(scratch, fill)
}

/** 岛的侧边和卡片上沿之间的内角：竖着离开、横着到达，像水滴化开。 */
private fun DrawScope.drawFlare(fill: Color, scratch: Path, x: Float, y: Float, reach: Float, rise: Float, side: Float) {
    if (reach <= 0.5f || rise <= 0.5f) return
    scratch.reset()
    scratch.moveTo(x - side, y - rise)
    scratch.lineTo(x, y - rise)
    scratch.cubicTo(x, y - rise * 0.38f, x + side * reach * 0.38f, y, x + side * reach, y)
    scratch.lineTo(x + side * reach, y + 1f)
    scratch.lineTo(x - side, y + 1f)
    scratch.close()
    drawPath(scratch, fill)
}

/** 内角那段弧往外伸多远、往上爬多高：最高也只到状态栏最下面那一点，碰不到时间和图标。 */
private const val FLARE_DP = 18
private const val RISE_DP = 11

/** 里面的字按这一块这会儿的样子裁：还没张开时不会露到外面。 */
internal data class DropClip(val bounds: Rect, val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(bounds, CornerRadius(radius)))
}
