package io.github.mangi.eta.agent.document

import android.app.Application
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class OfficeLimits38Test {
    @get:Rule val folder = TemporaryFolder()

    private fun fixture(name: String, part: String, text: String): File = folder.newFile(name).apply {
        ZipOutputStream(outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry(part))
            zip.write(text.toByteArray())
            zip.closeEntry()
        }
    }

    @Test fun rejectDeclarationsAndAmbiguousEntryNames() {
        val cases = listOf(
            fixture("declaration.docx", "word/document.xml", "<!DOCTYPE doc><doc/>"),
            fixture("parent.docx", "word/../document.xml", "<doc/>"),
            fixture("root.docx", "/document.xml", "<doc/>"),
            fixture("windows.docx", "word\\document.xml", "<doc/>"),
        )
        for (file in cases) {
            val error = assertThrows(DocumentException::class.java) { DocumentReader.read(file) }
            assertTrue(file.name, error.reason in listOf(DocumentFailure.Unsafe, DocumentFailure.Invalid))
        }
    }

    @Test fun sizeEntryCountAndInflationBudget() {
        val large = folder.newFile("large.pdf")
        RandomAccessFile(large, "rw").use { it.setLength(DocumentReader.MAX_BYTES + 1L) }
        assertEquals(DocumentFailure.TooLarge, assertThrows(DocumentException::class.java) { DocumentReader.read(large) }.reason)
        val many = folder.newFile("entries.xlsx")
        ZipOutputStream(many.outputStream()).use { zip ->
            repeat(5001) { zip.putNextEntry(ZipEntry("sheet$it")); zip.closeEntry() }
        }
        assertEquals(DocumentFailure.TooLarge, assertThrows(DocumentException::class.java) { DocumentReader.read(many) }.reason)
        // Exercise the production counter with a tiny limit, without creating a giant archive on the worker.
        val compressed = fixture("compressed.docx", "word/document.xml", "x".repeat(4096))
        ZipFile(compressed).use { zip ->
            assertEquals(DocumentFailure.TooLarge, assertThrows(DocumentException::class.java) {
                OfficeLimits.verify(zip, { _, _ -> }, limit = 512)
            }.reason)
            var total = 0L
            OfficeLimits.verify(zip, { n, _ -> total = n }, limit = 4096)
            assertEquals(4096L, total)
        }
        assertEquals(200L * 1024 * 1024, OfficeLimits.MAX_EXPANDED)
    }
}
