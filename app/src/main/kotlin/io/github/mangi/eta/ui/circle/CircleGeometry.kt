package io.github.mangi.eta.ui.circle

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Geometry only. Coordinates use the explicitly supplied image, never a live screen. */
internal data class CirclePoint(val x: Float, val y: Float)

internal data class CircleBox(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    fun contains(point: CirclePoint) = point.x >= left && point.x < right &&
        point.y >= top && point.y < bottom
    fun includes(other: CircleBox) = other.left >= left && other.right <= right &&
        other.top >= top && other.bottom <= bottom
}

internal data class CircleImageFit(
    val imageWidth: Int,
    val imageHeight: Int,
    val viewWidth: Float,
    val viewHeight: Float,
) {
    init {
        require(imageWidth > 0 && imageHeight > 0 && viewWidth.isFinite() && viewHeight.isFinite())
        require(viewWidth > 0 && viewHeight > 0)
    }
    val scale = min(viewWidth / imageWidth, viewHeight / imageHeight)
    val left = (viewWidth - imageWidth * scale) / 2f
    val top = (viewHeight - imageHeight * scale) / 2f

    fun onImage(point: CirclePoint): Boolean =
        point.x.isFinite() && point.y.isFinite() &&
            point.x in left..(left + imageWidth * scale) &&
            point.y in top..(top + imageHeight * scale)

    fun source(point: CirclePoint) = CirclePoint(
        ((point.x - left) / scale).coerceIn(0f, imageWidth.toFloat()),
        ((point.y - top) / scale).coerceIn(0f, imageHeight.toFloat()),
    )

    fun view(point: CirclePoint) = CirclePoint(left + point.x * scale, top + point.y * scale)

    fun selection(stroke: List<CirclePoint>, tapRadiusPx: Float, regions: List<CircleBox>): CircleBox? {
        if (stroke.isEmpty() || !onImage(stroke.first()) || stroke.any { !it.x.isFinite() || !it.y.isFinite() }) return null
        val points = stroke.map(::source)
        val x0 = points.minOf { it.x }
        val x1 = points.maxOf { it.x }
        val y0 = points.minOf { it.y }
        val y1 = points.maxOf { it.y }
        if (max(x1 - x0, y1 - y0) * scale <= tapRadiusPx) {
            // Only regions already supplied with this exact image may be selected.
            return regions.filter { valid(it) && it.contains(points.last()) }
                .minByOrNull { it.width.toLong() * it.height }?.takeIf(::valid)
        }
        return CircleBox(x0.roundToInt(), y0.roundToInt(), x1.roundToInt(), y1.roundToInt())
            .takeIf(::valid)
    }

    fun resize(box: CircleBox, corner: CircleCorner, point: CirclePoint): CircleBox? {
        if (!valid(box) || !point.x.isFinite() || !point.y.isFinite()) return null
        val p = source(point)
        val x = p.x.roundToInt()
        val y = p.y.roundToInt()
        val changed = when (corner) {
            CircleCorner.TopLeft -> box.copy(left = min(x, box.right - 1), top = min(y, box.bottom - 1))
            CircleCorner.TopRight -> box.copy(right = max(x, box.left + 1), top = min(y, box.bottom - 1))
            CircleCorner.BottomLeft -> box.copy(left = min(x, box.right - 1), bottom = max(y, box.top + 1))
            CircleCorner.BottomRight -> box.copy(right = max(x, box.left + 1), bottom = max(y, box.top + 1))
        }
        return changed.takeIf(::valid)
    }

    fun valid(box: CircleBox): Boolean =
        box.left >= 0 && box.top >= 0 && box.right <= imageWidth && box.bottom <= imageHeight &&
            box.width > 0 && box.height > 0 &&
            // A crop is not a whole-screen attachment. Leave a real selection boundary.
            (box.width != imageWidth || box.height != imageHeight)
}

internal enum class CircleCorner { TopLeft, TopRight, BottomLeft, BottomRight }
