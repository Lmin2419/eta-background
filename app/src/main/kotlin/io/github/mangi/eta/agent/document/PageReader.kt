package io.github.mangi.eta.agent.document

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import java.io.ByteArrayOutputStream
import java.io.File

private const val LONG_EDGE = 1440

private fun Bitmap.encodePage(): ByteArray {
    try {
        return ByteArrayOutputStream().use { data ->
            if (!compress(Bitmap.CompressFormat.JPEG, 86, data)) reject(DocumentFailure.Invalid)
            data.toByteArray()
        }
    } finally {
        recycle()
    }
}

internal fun readPicture(file: File): DocumentSlice {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, options)
    if (options.outWidth <= 0 || options.outHeight <= 0) reject(DocumentFailure.Invalid)
    options.inJustDecodeBounds = false
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > LONG_EDGE) {
        options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
    }
    val image = BitmapFactory.decodeFile(file.path, options) ?: reject(DocumentFailure.Invalid)
    return DocumentSlice(DocumentUnit.Image, 1, "", image = image.encodePage())
}

internal fun readPdf(file: File, sel: DocumentSelection, out: Excerpt, render: Boolean): DocumentSlice {
    val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    val renderer = try {
        PdfRenderer(descriptor)
    } catch (failure: Exception) {
        descriptor.close()
        throw failure
    }
    return renderer.use { pdf ->
        val count = pdf.pageCount
        if (count < 1) reject(DocumentFailure.Invalid)
        if (sel.page > count) reject(DocumentFailure.OutOfRange)
        var picture: ByteArray? = null
        val last = minOf(count, sel.through)
        for (number in sel.page..last) {
            if (out.more || picture != null) break
            pdf.openPage(number - 1).use { page ->
                if (page.width < 1 || page.height < 1) reject(DocumentFailure.Invalid)
                // PdfRenderer.Page.getTextContents is a platform API starting at Android 15.
                var found = false
                if (Build.VERSION.SDK_INT >= 35) {
                    for (part in page.textContents) {
                        if (part.text.isBlank()) continue
                        if (!found) out.append("P$number\n")
                        found = true
                        out.append(part.text)
                        out.append("\n")
                        if (out.more) break
                    }
                }
                if (render || !found) {
                    val scale = LONG_EDGE.toDouble() / maxOf(page.width, page.height)
                    val bitmap = createBitmap((page.width * scale).toInt().coerceAtLeast(1),
                        (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    try {
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        picture = bitmap.encodePage()
                    } finally {
                        if (!bitmap.isRecycled) bitmap.recycle()
                    }
                    if (!found) out.append("P$number [image]\n")
                }
            }
        }
        DocumentSlice(DocumentUnit.Page, count, out.toString(),
            more = out.more || last < count || (picture != null && sel.page < last), image = picture)
    }
}
