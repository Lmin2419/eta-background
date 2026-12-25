package io.github.mangi.eta.agent.document

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.SystemClock
import java.io.File

/** Run on the smoke driver's worker, outside the UI thread, with synthetic pages only. */
internal fun documentSmoke38(context: Context): String {
    fun sample(count: Int, scanned: Boolean): File {
        val input = File.createTempFile("sample-", ".pdf", context.cacheDir)
        val pdf = PdfDocument()
        try {
            val ink = Paint().apply { color = Color.BLACK; textSize = 18f }
            repeat(count) { i ->
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(612, 792, i + 1).create())
                if (scanned) page.canvas.drawRect(12f, 24f, 320f, 42f, ink)
                else page.canvas.drawText("Document page ${i + 1}", 24f, 48f, ink)
                pdf.finishPage(page)
            }
            input.outputStream().use(pdf::writeTo)
        } finally {
            pdf.close()
        }
        return input
    }
    val file = sample(100, false)
    val scan = sample(1, true)
    try {
        val ref = DocumentShelf.allocate("hundred.pdf")
        val begin = SystemClock.elapsedRealtime()
        file.inputStream().use { DocumentShelf.copy(context, ref, it, file.length()) }
        val first = DocumentIntake.preview(context, ref.absolutePath)
        val elapsed = SystemClock.elapsedRealtime() - begin
        check(first.count == 100 && (first.image != null || first.text.isNotBlank()))
        if (Build.VERSION.SDK_INT < 35) check(first.image != null)
        check(DocumentReader.read(scan).image != null)
        DocumentIntake.remove(context, ref)
        return "document38 sdk=${Build.VERSION.SDK_INT} pages=${first.count} previewMs=$elapsed image=${first.image != null} scan=true"
    } finally {
        file.delete()
        scan.delete()
    }
}
