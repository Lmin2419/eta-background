package io.github.mangi.eta.agent.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import android.util.Base64
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 相机竖拍的照片只在 EXIF 里标方向：发给模型、做预览前都要转正，不然对方看到的是横的。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageExifOrientationTest {
    /** 横图 80×40：左半红、右半蓝，EXIF 标「顺时针转 90°」。 */
    private fun sidewaysPhoto(orientation: Int): File {
        val bitmap = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888)
        for (x in 0 until 80) for (y in 0 until 40) bitmap.setPixel(x, y, if (x < 40) Color.RED else Color.BLUE)
        val file = File.createTempFile("exif-", ".jpg", RuntimeEnvironment.getApplication().cacheDir)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        bitmap.recycle()
        ExifInterface(file.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
            saveAttributes()
        }
        return file
    }

    private fun decode(reference: String): Bitmap {
        val bytes = Base64.decode(reference.substringAfter("base64,"), Base64.DEFAULT)
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }

    private fun isRed(color: Int) = Color.red(color) > 180 && Color.blue(color) < 80
    private fun isBlue(color: Int) = Color.blue(color) > 180 && Color.red(color) < 80

    @Test
    fun aPhotoTaggedRotate90IsSentUpright() {
        val image = AgentModelImageEncoder.encodeFileForModel(sidewaysPhoto(ExifInterface.ORIENTATION_ROTATE_90), source = "user_attach")!!
        val decoded = decode(image.reference)
        // 转正后是竖图；顺时针转 90° 后原来的左半（红）到了上半。
        assertEquals(40, decoded.width)
        assertEquals(80, decoded.height)
        assertEquals(true, isRed(decoded.getPixel(20, 10)))
        assertEquals(true, isBlue(decoded.getPixel(20, 70)))
    }

    @Test
    fun theChatPreviewIsUprightToo() {
        val file = sidewaysPhoto(ExifInterface.ORIENTATION_ROTATE_270)
        val staged = AgentImageCodec.fromReference(RuntimeEnvironment.getApplication(), file.absolutePath, source = "user_attach", preserveOriginal = true)!!
        val preview = AgentModelImageEncoder.preview(RuntimeEnvironment.getApplication(), staged)!!
        val decoded = decode(preview.reference)
        assertEquals(true, decoded.height > decoded.width)
        // 逆时针转 90°：原来的右半（蓝）到了上半。
        assertEquals(true, isBlue(decoded.getPixel(decoded.width / 2, decoded.height / 8)))
    }

    @Test
    fun aNormalPhotoIsLeftAlone() {
        val bitmap = Bitmap.createBitmap(4, 2, Bitmap.Config.ARGB_8888)
        assertSame(bitmap, AgentModelImageEncoder.uprightByExif(bitmap, ExifInterface.ORIENTATION_NORMAL))
        assertSame(bitmap, AgentModelImageEncoder.uprightByExif(bitmap, ExifInterface.ORIENTATION_UNDEFINED))
        val image = AgentModelImageEncoder.encodeFileForModel(sidewaysPhoto(ExifInterface.ORIENTATION_NORMAL), source = "user_attach")!!
        val decoded = decode(image.reference)
        assertEquals(80, decoded.width)
        assertEquals(40, decoded.height)
    }

    @Test
    fun mirroredOrientationsSwapAndFlip() {
        val bitmap = Bitmap.createBitmap(4, 2, Bitmap.Config.ARGB_8888)
        bitmap.setPixel(0, 0, Color.RED)
        val transposed = AgentModelImageEncoder.uprightByExif(bitmap, ExifInterface.ORIENTATION_TRANSPOSE)
        assertEquals(2, transposed.width)
        assertEquals(4, transposed.height)
        // 转置：左上角还在左上角。
        assertEquals(true, isRed(transposed.getPixel(0, 0)))
    }
}
