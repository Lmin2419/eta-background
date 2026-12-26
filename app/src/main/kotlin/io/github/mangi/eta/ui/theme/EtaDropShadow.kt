package io.github.mangi.eta.ui.theme

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.util.LruCache
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.createBitmap
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 投影。看起来和 Compose 自带的 `dropShadow` 一样，画法不同：自带的那个给每种大小的卡片各算一张
 * 整卡大小的模糊图，而且一直留在内存里。一张卡片是几兆像素，列表滚到新卡片、卡片展开收起、输入框长高时，
 * 都要在主线程现算现传，滑动就顿一下（2026-12-26 用户反馈）。
 *
 * 这里只算四个角那么大的一张小图，中间拉伸：同样圆角的卡片，不管多大、多少张，都共用一张。
 */
internal fun Modifier.etaDropShadow(shape: Shape, blur: Dp, color: Color, offsetY: Dp): Modifier = drawWithCache {
    val width = ceil(size.width).toInt()
    val height = ceil(size.height).toInt()
    if (width <= 0 || height <= 0) return@drawWithCache onDrawBehind { }
    val outline = shape.createOutline(size, layoutDirection, this)
    val stamp = ShadowStamp.of(outline, width, height, blur.toPx())
    // 对齐到整像素：九块拼起来不留缝。
    val top = offsetY.toPx().roundToInt()
    val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { this.color = color.toArgb() }
    onDrawBehind {
        drawIntoCanvas { canvas -> stamp.draw(canvas.nativeCanvas, width, height, top, paint) }
    }
}

/** 一张投影小图，外加四边各留多少不拉伸。 */
internal class ShadowStamp private constructor(
    val bitmap: Bitmap, private val pad: Int,
    private val left: Int, private val top: Int, private val right: Int, private val bottom: Int,
) {
    fun draw(canvas: Canvas, width: Int, height: Int, offsetY: Int, paint: Paint) {
        val sourceX = stops(bitmap.width, left, right)
        val sourceY = stops(bitmap.height, top, bottom)
        val targetX = stops(width + 2 * pad, left, right)
        val targetY = stops(height + 2 * pad, top, bottom)
        val source = Rect()
        val target = Rect()
        for (row in 0..2) for (column in 0..2) {
            target.set(targetX[column] - pad, targetY[row] - pad + offsetY, targetX[column + 1] - pad, targetY[row + 1] - pad + offsetY)
            if (target.isEmpty) continue
            if (row == 1 && column == 1) {
                // 正中间是实心的，不用贴图。
                canvas.drawRect(target, paint)
                continue
            }
            source.set(sourceX[column], sourceY[row], sourceX[column + 1], sourceY[row + 1])
            // 要拉伸的那一格只取正中一个像素，旁边几个像素颜色一样，放大后不会带进圆角。
            if (column == 1) { source.left = source.centerX(); source.right = source.left + 1 }
            if (row == 1) { source.top = source.centerY(); source.bottom = source.top + 1 }
            canvas.drawBitmap(bitmap, source, target, paint)
        }
    }

    private fun stops(length: Int, start: Int, end: Int) = intArrayOf(0, start, length - end, length)

    private data class Key(val width: Int, val height: Int, val blur: Float, val corners: List<Float>)

    companion object {
        /** 中间留这么宽给人拉伸。 */
        private const val STRETCH = 5
        private const val MAX_BYTES = 4 * 1024 * 1024

        private val cache = object : LruCache<Key, ShadowStamp>(MAX_BYTES) {
            override fun sizeOf(key: Key, value: ShadowStamp) = value.bitmap.byteCount
        }

        fun of(outline: Outline, width: Int, height: Int, blur: Float): ShadowStamp {
            // 按路径画的形状（现在没有）没法拉伸，照原样算一整张，跟着这个控件走，不进缓存。
            if (outline is Outline.Generic) return render(outline.path.asAndroidPath(), width, height, blur, width + 1, 0, height + 1, 0)
            val round = (outline as? Outline.Rounded)?.roundRect
            fun of(radius: CornerRadius?) = listOf(radius?.x ?: 0f, radius?.y ?: 0f)
            val corners = of(round?.topLeftCornerRadius) + of(round?.topRightCornerRadius) +
                of(round?.bottomRightCornerRadius) + of(round?.bottomLeftCornerRadius)
            // 模糊会往里渗两个半径，再往里才是均匀的一片。
            val bleed = ceil(2 * blur).toInt() + 1
            fun inset(a: Float, b: Float) = ceil(max(a, b)).toInt() + bleed
            val left = inset(corners[0], corners[6]); val right = inset(corners[2], corners[4])
            val top = inset(corners[1], corners[3]); val bottom = inset(corners[5], corners[7])
            // 太小的一边（胶囊、滑块）凑不出能拉伸的地方，那一边就按原尺寸画。
            val stretchX = width >= left + right + STRETCH
            val stretchY = height >= top + bottom + STRETCH
            val w = if (stretchX) left + right + STRETCH else width
            val h = if (stretchY) top + bottom + STRETCH else height
            val key = Key(w, h, blur, corners)
            cache.get(key)?.let { return it }
            val path = Path().apply { addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), corners.toFloatArray(), Path.Direction.CW) }
            return render(path, w, h, blur, if (stretchX) left else w, if (stretchX) right else 0, if (stretchY) top else h, if (stretchY) bottom else 0)
                .also { cache.put(key, it) }
        }

        private fun render(path: Path, width: Int, height: Int, blur: Float, left: Int, right: Int, top: Int, bottom: Int): ShadowStamp {
            val pad = ceil(blur).toInt()
            val bitmap = createBitmap(width + 2 * pad, height + 2 * pad, Bitmap.Config.ALPHA_8)
            Canvas(bitmap).apply {
                translate(pad.toFloat(), pad.toFloat())
                drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { if (blur > 0f) maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL) })
            }
            // 不拉伸的一边：整张都算「开头那一格」。
            return ShadowStamp(bitmap, pad,
                if (left >= width) bitmap.width else left + pad, if (top >= height) bitmap.height else top + pad,
                if (left >= width) 0 else right + pad, if (top >= height) 0 else bottom + pad)
        }
    }
}
