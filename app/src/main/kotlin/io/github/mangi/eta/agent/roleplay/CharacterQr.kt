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
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.Decoder
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlin.math.roundToInt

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
            return decode(binary, DecodeHintType.TRY_HARDER)
                ?: decode(binary, DecodeHintType.PURE_BARCODE)
                ?: readFromScreenshot(source)
        } finally {
            bitmap.recycle()
        }
    }
    private fun decode(binary: BinaryBitmap, hint: DecodeHintType): String? = try {
        QRCodeReader().decode(binary, mapOf(hint to true)).text
    } catch (_: ReaderException) {
        null
    }

    /** A dialog screenshot may surround the square symbol with text, controls and a dimmed page. */
    private fun readFromScreenshot(source: RGBLuminanceSource): String? {
        val width = source.width
        val height = source.height
        val luma = source.matrix
        fun changes(first: Int, second: Int): Boolean =
            kotlin.math.abs((luma[first].toInt() and 255) - (luma[second].toInt() and 255)) > 128

        // Printed code rows repeatedly alternate from black to white. Group nearby rows, allowing sparse lines.
        val bands = mutableListOf<IntRange>()
        var start = 0
        var last = -10
        for (y in 0 until height) {
            val row = y * width
            var transitions = 0
            for (x in 1 until width) {
                if (changes(row + x, row + x - 1) && ++transitions == 14) {
                    if (y - last > 8) {
                        if (last - start >= 40) bands.add(start..last)
                        start = y
                    }
                    last = y
                    break
                }
            }
        }
        if (last - start >= 40) bands.add(start..last)
        for (band in bands.sortedByDescending { it.last - it.first }.take(3)) {
            val side = band.last - band.first + 1
            var left = width
            var right = -1
            for (x in 0 until width) {
                var transitions = 0
                for (y in band.first + 1..band.last) {
                    val index = y * width + x
                    if (changes(index, index - width) && ++transitions == 8) {
                        left = minOf(left, x)
                        right = x
                        break
                    }
                }
            }
            if (right - left + 1 !in side * 9 / 10..side * 11 / 10) continue
            readScreenGrid(luma, width, left, band.first, right - left + 1, side)?.let { return it }
        }
        return null
    }

    private fun readScreenGrid(luma: ByteArray, stride: Int, left: Int, top: Int, width: Int, height: Int): String? {
        // The top edge of the corner finder spans seven modules. Older screens scale it fractionally.
        val row = (top + 1) * stride + left
        var finder = 0
        while (finder < width && (luma[row + finder].toInt() and 255) < 128) finder++
        if (finder < 4 || finder == width) return null
        val estimate = 21 + 4 * ((width * 7f / finder - 21) / 4).roundToInt()
        for (modules in intArrayOf(estimate, estimate - 4, estimate + 4)) {
            if (modules !in 21..177 || modules > minOf(width, height)) continue
            val grid = BitMatrix(modules)
            for (y in 0 until modules) {
                val sourceRow = (top + (2 * y + 1) * height / (2 * modules)) * stride
                for (x in 0 until modules) {
                    val pixel = sourceRow + left + (2 * x + 1) * width / (2 * modules)
                    if ((luma[pixel].toInt() and 255) < 128) grid.set(x, y)
                }
            }
            try {
                return Decoder().decode(grid).text
            } catch (_: ReaderException) {
                // A one-pixel difference in the finder can round to an adjacent QR version.
            }
        }
        return null
    }

}
