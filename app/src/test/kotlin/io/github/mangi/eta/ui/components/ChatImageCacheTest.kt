package io.github.mangi.eta.ui.components

import android.app.Application
import android.graphics.Bitmap
import android.util.Base64
import androidx.compose.ui.graphics.asAndroidBitmap
import java.io.ByteArrayOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatImageCacheTest {
    @After fun clear() = ChatImageCache.clear()

    private fun largePng(): String {
        val bitmap = Bitmap.createBitmap(2048, 1536, Bitmap.Config.ARGB_8888)
        try {
            val output = ByteArrayOutputStream()
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
            return "data:image/png;base64," + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
        } finally {
            bitmap.recycle()
        }
    }

    @Test fun thirtyLargeImagesAreSampledAndTheOldestThumbnailLeavesTheCache() {
        val data = largePng()
        val px = ChatImageCache.THUMBNAIL_PX
        repeat(30) { index ->
            val image = checkNotNull(decodeDataUrlBitmap(data, px))
            assertEquals(512, image.width)
            assertEquals(384, image.height)
            val key = ChatImageCache.key("fixture-$index", px)
            ChatImageCache.put(key, image)
            assertSame(image, ChatImageCache.get(key))
            assertTrue(ChatImageCache.bytes() <= ChatImageCache.MAX_BYTES)
        }
        assertNull(ChatImageCache.get(ChatImageCache.key("fixture-0", px)))
        val current = checkNotNull(ChatImageCache.get(ChatImageCache.key("fixture-29", px)))
        ChatImageCache.clear()
        assertEquals(0, ChatImageCache.bytes())
        assertFalse(current.asAndroidBitmap().isRecycled)
    }

    @Test fun phoneScreenshotsKeepEnoughWidthForTheSquareThumbnail() {
        val px = ChatImageCache.THUMBNAIL_PX
        for ((width, height) in listOf(1080 to 2400, 1440 to 3200, 1968 to 2184, 2400 to 1080, 4000 to 3000)) {
            val sample = imageSamplingFactor(width, height, px)
            assertTrue("$width x $height", minOf(width, height) / sample >= ChatImageCache.THUMBNAIL_SHORT_PX)
            assertTrue("$width x $height", maxOf(width, height) / sample <= 1600)
        }
        // 特别长的拼接图仍以长边为准，不为了短边撑大内存。
        assertTrue(20_000 / imageSamplingFactor(1080, 20_000, px) <= 1600)
        assertEquals(2, imageSamplingFactor(1080, 2400, 1600))
    }

    @Test fun previewPixelsAndLongUrlsAreNotHeldAfterLeavingTheViewer() {
        val data = largePng()
        val image = checkNotNull(decodeDataUrlBitmap(data, 2560))
        assertEquals(2048, image.width)
        assertEquals(1536, image.height)
        ChatImageCache.put(ChatImageCache.key(data, 2560), image)
        assertEquals(0, ChatImageCache.bytes())
        assertNull(ChatImageCache.key("dsh-image:fixture", 768))
        // 手机照片的地址常超过 512KB，要能进缓存；再大的才不收。
        assertNotNull(ChatImageCache.key("data:" + "a".repeat(1_200_000), 768))
        assertNull(ChatImageCache.key("data:" + "a".repeat(2 * 1024 * 1024), 768))
        assertNull(decodeDataUrlBitmap("data:image/png;base64,YQ==", 1600))
    }
}
