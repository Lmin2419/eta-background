package io.github.mangi.eta.ui.components

import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlinx.coroutines.Dispatchers

/** The viewer owns its full-size image only for the life of the composition. */
internal object ChatImageCache {
    const val THUMBNAIL_PX = 768
    /** 缩略图按短边铺满 120dp 的方格。只看长边的话，手机长截图会缩成两百多像素宽，放回来发糊。 */
    const val THUMBNAIL_SHORT_PX = 360
    const val MAX_BYTES = 20 * 1024 * 1024
    /** 一张手机照片的 data 地址常有几十万到一百多万字，不收进来的话每次滚回来都要重新解码、闪一下。 */
    private const val MAX_SOURCE = 2 * 1024 * 1024
    val decoder = Dispatchers.IO.limitedParallelism(2)

    data class Key(val source: String, val maxDimensionPx: Int)

    private val cache = object : LruCache<Key, ImageBitmap>(MAX_BYTES) {
        override fun sizeOf(key: Key, value: ImageBitmap): Int = cost(key, value)
    }

    // Keep the existing string, never concatenate a second full copy of a data URL.
    fun key(source: String, maxDimensionPx: Int): Key? =
        if (maxDimensionPx > 1600 || source.length > MAX_SOURCE || source.startsWith("dsh-image:")) null
        else Key(source, maxDimensionPx)

    private fun cost(key: Key, image: ImageBitmap): Int =
        image.asAndroidBitmap().allocationByteCount + key.source.length

    fun get(key: Key?): ImageBitmap? = key?.let(cache::get)

    fun put(key: Key?, image: ImageBitmap) {
        if (key != null && cost(key, image) <= MAX_BYTES) cache.put(key, image)
    }

    // Compose may still draw a visible entry. Evict references without recycling live pixels.
    fun clear() = cache.evictAll()
    fun bytes(): Int = cache.size()
}

internal fun imageSamplingFactor(width: Int, height: Int, maxDimensionPx: Int): Int {
    val limit = maxDimensionPx.coerceAtLeast(256)
    // 缩略图要顾着短边；长边仍不超过大图的 1600。
    val short = if (maxDimensionPx == ChatImageCache.THUMBNAIL_PX) ChatImageCache.THUMBNAIL_SHORT_PX else 0
    var sample = 1
    while (width / sample > limit || height / sample > limit) {
        if (minOf(width, height) / (sample * 2) < short && maxOf(width, height) / sample <= 1600) break
        sample *= 2
    }
    return sample
}
