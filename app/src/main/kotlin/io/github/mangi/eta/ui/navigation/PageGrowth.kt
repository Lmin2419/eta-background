package io.github.mangi.eta.ui.navigation

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.geometry.lerp as interpolate
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import io.github.mangi.eta.ui.theme.EtaShapes

/** The path is a function of position only. Returning or reversing doesn't change the curve. */
internal object PageGrowth {
    fun usable(bounds: Rect, viewport: Rect): Boolean = bounds.isFinite && bounds.width > 1f &&
        bounds.height > 1f && viewport.isFinite && viewport.intersect(bounds) == bounds

    fun same(a: Rect, b: Rect) = kotlin.math.abs(a.left - b.left) <= 1f &&
        kotlin.math.abs(a.right - b.right) <= 1f && kotlin.math.abs(a.top - b.top) <= 1f &&
        kotlin.math.abs(a.bottom - b.bottom) <= 1f

    fun bounds(start: Rect, end: Rect, progress: Float, media: Boolean = false): Rect {
        val p = progress.coerceIn(0f, 1f)
        if (p == 0f) return start
        if (p == 1f) return end
        if (media) return interpolate(start, end, p)
        // A row reaches both sides first. A photo instead keeps its crop centred throughout.
        val x = (p / .64f).coerceAtMost(1f).let { it * (2f - it) }
        val y = ((p - .2f) / .55f).coerceIn(0f, 1f)
        return Rect(start.left + (end.left - start.left) * x, start.top + (end.top - start.top) * y,
            start.right + (end.right - start.right) * x, start.bottom + (end.bottom - start.bottom) * y)
    }

    fun corner(radius: Float, progress: Float) = radius * (1f - progress.coerceIn(0f, 1f))
    fun siblings(p: Float) = (1f - p / .40f).coerceIn(0f, 1f)
    fun pullScale(distance: Float, height: Float): Float =
        1f - .28f * (distance / height.coerceAtLeast(1f)).coerceIn(0f, 1f)
    // The row label stays at the endpoint until the page title takes its place.
    // Only one text layer owns the baseline, including on a reversed gesture.
    fun title(p: Float) = if (p < .78f) 1f else 0f
    fun content(p: Float) = if (p < .78f) 0f else .80f + .20f * ((p - .78f) / .16f).coerceIn(0f, 1f)
}

internal fun Modifier.growingPage(
    source: () -> Rect?, progress: () -> Float, from: Color, to: Color,
) = drawWithCache {
    val mask = Path()
    val destination = Rect(0f, 0f, size.width, size.height)
    val radius = EtaShapes.md.toPx()
    onDrawWithContent {
        val start = source()
        val p = progress()
        if (start != null && p <= 0f) return@onDrawWithContent
        if (start == null || p >= 1f) {
            drawContent()
        } else {
            val box = PageGrowth.bounds(start, destination, p)
            mask.reset()
            mask.addRoundRect(RoundRect(box, CornerRadius(PageGrowth.corner(radius, p))))
            clipPath(mask) {
                drawRect(lerp(from, to, p))
                this@onDrawWithContent.drawContent()
            }
        }
    }
}
