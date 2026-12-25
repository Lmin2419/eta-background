package io.github.mangi.eta.agent.document

import android.app.Application
import java.io.File
import java.util.zip.ZipEntry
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
class DocumentPaging38Test {
    @get:Rule val folder = TemporaryFolder()

    private fun read(file: File, start: PreviewPosition) =
        DocumentReader.read(file, start.selection, budget = 16_000, render = true)

    private fun walk(file: File): List<Pair<DocumentSelection, String>> {
        val visits = mutableListOf<Pair<DocumentSelection, String>>()
        var position = PreviewPosition(DocumentSelection())
        while (true) {
            check(visits.size < 20)
            val slice = read(file, position)
            visits += position.selection to slice.text
            position = position.adjacent(slice, true) ?: break
        }
        for (expected in visits.asReversed()) {
            val slice = read(file, position)
            assertEquals(expected, position.selection to slice.text)
            val previous = position.adjacent(slice, false)
            if (expected == visits.first()) assertNull(previous)
            else position = checkNotNull(previous)
        }
        return visits
    }

    @Test fun singleLinePreservesSpacesAndEmojiAcrossChunks() {
        val text = "a".repeat(15_995) + "  " + "b".repeat(15_999) + "😀" + "c".repeat(58_000) + "END"
        val visits = walk(folder.newFile("single.log").apply { writeText(text) })
        assertEquals(listOf(0, 16_000, 31_999, 47_999, 63_999, 79_999), visits.map { it.first.offset })
        assertTrue(visits.all { it.first.page == 1 })
        assertEquals("L1 $text", visits.joinToString("") { it.second })
    }

    @Test fun exactBudgetHasNoEmptyContinuation() {
        val visits = walk(folder.newFile("exact.txt").apply { writeText("a".repeat(15_997)) })
        assertEquals(16_000, visits.single().second.length)
    }

    @Test fun linesFinishCurrentWindowBeforeJumpingToLine101() {
        val lines = listOf("a".repeat(17_000)) + (2..101).map { "line$it" }
        val visits = walk(folder.newFile("lines.txt").apply { writeText(lines.joinToString("\n")) })
        assertEquals(listOf(DocumentSelection(), DocumentSelection(offset = 16_000), DocumentSelection(101)),
            visits.map { it.first })
        assertEquals((1..100).joinToString("\n") { "L$it " + lines[it - 1] }, visits[0].second + visits[1].second)
        assertEquals("L101 line101", visits.last().second)
    }

    @Test fun paragraphsFinishCurrentWindowBeforeJumpingToParagraph21() {
        val paragraphs = (1..21).map { "start$it" + "x".repeat(900) + "end$it" }
        val xml = """<w:document xmlns:w="urn:w"><w:body>""" +
            paragraphs.joinToString("") { "<w:p><w:r><w:t>$it</w:t></w:r></w:p>" } +
            "</w:body></w:document>"
        val file = folder.newFile("word.docx")
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(xml.toByteArray())
            zip.closeEntry()
        }
        val visits = walk(file)
        assertEquals(listOf(DocumentSelection(), DocumentSelection(offset = 16_000), DocumentSelection(21)),
            visits.map { it.first })
        assertEquals((1..20).joinToString("\n") { "¶$it " + paragraphs[it - 1] }, visits[0].second + visits[1].second)
        assertEquals("¶21 " + paragraphs.last(), visits.last().second)
    }

    @Test fun tableAndRenderedPagesIgnoreTextOffsets() {
        val sheet = PreviewPosition(DocumentSelection(sheet = "Sales"))
        val row = DocumentSlice(DocumentUnit.Row, 50, "A1=value", sheet = "Sales", nextOffset = 16_000)
        assertEquals(DocumentSelection(sheet = "Sales", range = "A9"), sheet.adjacent(row, true)?.selection)
        val start = PreviewPosition(DocumentSelection())
        val pdf = DocumentSlice(DocumentUnit.Page, 2, "P1", image = byteArrayOf(1), nextOffset = 300)
        assertEquals(DocumentSelection(2), start.adjacent(pdf, true)?.selection)
        assertNull(start.adjacent(pdf.copy(unit = DocumentUnit.Image, count = 1), true))
    }
}
