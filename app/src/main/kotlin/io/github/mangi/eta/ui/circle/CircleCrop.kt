package io.github.mangi.eta.ui.circle

import android.graphics.Bitmap

/**
 * Local selection preview only. Caller must supply a user-selected image that the
 * platform already made available. This helper neither captures nor sends anything.
 */
internal object CircleCrop {
    fun preview(image: Bitmap?, box: CircleBox): Bitmap? {
        if (image == null || image.isRecycled) return null
        val fit = CircleImageFit(image.width, image.height, image.width.toFloat(), image.height.toFloat())
        if (!fit.valid(box)) return null
        return Bitmap.createBitmap(image, box.left, box.top, box.width, box.height)
    }
}
