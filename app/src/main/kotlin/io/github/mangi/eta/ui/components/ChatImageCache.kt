package io.github.mangi.eta.ui.components

import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlinx.coroutines.Dispatchers

/** The viewer owns its full-size image only for the life of the composition. */
internal object ChatImageCache {
    const val THUMBNAIL_PX = 768
    const val MAX_BYTES = 16 * 1024 * 1024
    val decoder = Dispatchers.IO.limitedParallelism(2)

    data class Key(val source: String, val maxDimensionPx: Int)

    private val cache = object : LruCache<Key, ImageBitmap>(MAX_BYTES) {
        override fun sizeOf(key: Key, value: ImageBitmap): Int = cost(key, value)
    }

    // Keep the existing string, never concatenate a second full copy of a data URL.
    fun key(source: String, maxDimensionPx: Int): Key? =
        if (maxDimensionPx > 1600 || source.length > 512 * 1024 || source.startsWith("dsh-image:")) null
        else Key(source, maxDimensionPx)

    private fun cost(key: Key, image: ImageBitmap): Int =
        image.asAndroidBitmap().allocationByteCount + key.source.length * 2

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
    var sample = 1
    while (width / sample > limit || height / sample > limit) sample *= 2
    return sample
}
