package io.github.mangi.eta.agent.roleplay

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.ReaderException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.WriterException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

internal object CharacterQr {
    private const val MAX_DECODE_SIDE = 2048
    private const val MAX_DECODE_PIXELS = 2_000_000L
    private const val PIXELS_PER_MODULE = 5

    fun render(text: String): Bitmap? {
        val matrix = try {
            QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0,
                mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 4))
        } catch (_: WriterException) {
            return null
        }
        val size = matrix.width * PIXELS_PER_MODULE
        val pixels = IntArray(size * size) { index ->
            if (matrix[index % size / PIXELS_PER_MODULE, index / size / PIXELS_PER_MODULE]) Color.BLACK else Color.WHITE
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }

    fun fittedSide(bitmapWidth: Int, availablePixels: Int): Int {
        val modules = bitmapWidth / PIXELS_PER_MODULE
        return if (availablePixels < modules) availablePixels else availablePixels / modules * modules
    }

    fun isJpeg(bytes: ByteArray): Boolean = bytes.size >= 3 &&
        bytes[0] == 0xff.toByte() && bytes[1] == 0xd8.toByte() && bytes[2] == 0xff.toByte()

    fun read(bytes: ByteArray): String? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0 || width.toLong() * height > 64_000_000L) return null
        var sample = 1
        while (maxOf(width, height) / sample > MAX_DECODE_SIDE ||
            width.toLong() * height / sample / sample > MAX_DECODE_PIXELS) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        try {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            val source = RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
            val binary = BinaryBitmap(HybridBinarizer(source))
            val reader = QRCodeReader()
            return try {
                reader.decode(binary, mapOf(DecodeHintType.TRY_HARDER to true)).text
            } catch (_: ReaderException) {
                // A pristine, square share image can defeat finder-pattern detection on a dense card.
                reader.decode(binary, mapOf(DecodeHintType.PURE_BARCODE to true)).text
            }
        } catch (_: ReaderException) {
            return null
        } finally {
            bitmap.recycle()
        }
    }
}
