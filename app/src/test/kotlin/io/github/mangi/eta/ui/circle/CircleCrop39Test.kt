package io.github.mangi.eta.ui.circle

import android.app.Application
import android.graphics.Color
import androidx.core.graphics.createBitmap
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CircleCrop39Test {
    @Test fun checkerboardCropUsesOnlySelectedPixelsAcrossWindowShapes() {
        val original = createBitmap(480, 640)
        try {
            for (y in 0 until original.height) for (x in 0 until original.width) {
                original.setPixel(x, y, if ((x / 20 + y / 20) % 2 == 0) Color.WHITE else Color.BLACK)
            }
            val source = CircleBox(101, 163, 303, 401)
            for ((w, h) in listOf(360f to 800f, 800f to 360f, 250f to 600f, 720f to 880f, 360f to 400f)) {
                val fit = CircleImageFit(original.width, original.height, w, h)
                val stroke = listOf(CirclePoint(101f, 163f), CirclePoint(303f, 401f)).map(fit::view)
                val box = requireNotNull(fit.selection(stroke, 8f, emptyList()))
                assertEquals(source, box)
                val cropped = requireNotNull(CircleCrop.preview(original, box))
                try {
                    assertNotSame(original, cropped)
                    assertEquals(source.width, cropped.width)
                    assertEquals(source.height, cropped.height)
                    for (y in 0 until cropped.height) for (x in 0 until cropped.width) {
                        assertEquals(original.getPixel(source.left + x, source.top + y), cropped.getPixel(x, y))
                    }
                } finally { cropped.recycle() }
            }
        } finally { original.recycle() }
    }

    @Test fun absentRecycledOrWholeImageHasNoPreview() {
        val image = createBitmap(80, 100)
        val box = CircleBox(10, 10, 20, 20)
        assertNull(CircleCrop.preview(null, box))
        assertNull(CircleCrop.preview(image, CircleBox(0, 0, 80, 100)))
        assertNull(CircleCrop.preview(image, CircleBox(70, 90, 85, 105)))
        image.recycle()
        assertNull(CircleCrop.preview(image, box))
    }
}
