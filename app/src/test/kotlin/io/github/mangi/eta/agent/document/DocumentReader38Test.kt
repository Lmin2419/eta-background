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
class DocumentReader38Test {
    @get:Rule val folder = TemporaryFolder()
    private fun text(name: String, value: String) = folder.newFile(name).apply { writeText(value) }
    private fun office(name: String, vararg entries: Pair<String, String>) = folder.newFile(name).apply {
        ZipOutputStream(outputStream()).use { zip ->
            for ((part, data) in entries) {
                zip.putNextEntry(ZipEntry(part))
                zip.write(data.toByteArray())
                zip.closeEntry()
            }
        }
    }

    @Test fun textFixtures() {
        val samples = listOf(
            Triple("中文.txt", "初夏\r\n风起", "L2 风起"),
            Triple("notes.md", "# West coast\nRain", "West coast"),
            Triple("array.json", """{"天气":"晴"}""", "天气"),
            Triple("page.html", "<script>omit()</script><p>hello</p>", "hello"),
            Triple("main.kt", "val t = 2", "val t"),
            Triple("app.py", "print('猫')", "猫"),
            Triple("table.csv", "\ufeff城市,人口\r\n合肥,50", "B2=50"),
            Triple("quotes.csv", "a,\"two,\"\"three\"\"\"", "B1=two,\"three\""),
            Triple("lines.csv", "\"a\nb\",c\n1,2", "A2=1"),
            Triple("tab.tsv", "id\tkey\n6\tjoined", "B2=joined"),
            Triple("empty.csv", ",,\r\n4,5,", "C2="),
            Triple("long.log", "abc".repeat(30_000), "abc"),
        )
        for ((name, contents, part) in samples) {
            val preview = DocumentReader.read(text(name, contents))
            assertTrue(name + preview.text.take(90), part in preview.text)
            assertFalse(name, "omit()" in preview.text)
            assertTrue(name, preview.text.length <= 6000)
        }
        val file = folder.newFile("unicode.txt")
        file.writeBytes(byteArrayOf(-1, -2) + "甲乙".toByteArray(Charsets.UTF_16LE))
        assertTrue(DocumentReader.read(file).text.endsWith("甲乙"))
    }

    @Test fun wordRunsAndHeading() {
        val doc = office("draft.docx", "word/document.xml" to """
            <w:document xmlns:w="urn:w"><w:body><w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr>
            <w:r><w:t>计划</w:t></w:r><w:r><w:t>表</w:t></w:r></w:p>
            <w:p><w:r><w:t>R&amp;D</w:t></w:r></w:p></w:body></w:document>""")
        val input = DocumentReader.read(doc, DocumentSelection(page = 2))
        assertEquals(2, input.count)
        assertEquals("¶2 R&D", input.text)
        assertEquals("1 计划表", input.outline.single())
    }

    @Test fun presentationFollowsSlideRelationships() {
        val slides = office("deck.pptx",
            "ppt/presentation.xml" to """<p xmlns:r="urn:r"><sldId id="16" r:id="b"/><sldId id="23" r:id="a"/></p>""",
            "ppt/_rels/presentation.xml.rels" to """<r><Relationship Id="a" Target="slides/slide1.xml"/><Relationship Id="b" Target="slides/slide9.xml"/></r>""",
            "ppt/slides/slide1.xml" to "<s><p><t>last</t></p></s>",
            "ppt/slides/slide9.xml" to "<s><p><t>第一张</t></p></s>")
        val input = DocumentReader.read(slides)
        assertEquals(2, input.count)
        assertEquals("P1\n第一张", input.text)
        assertEquals("P2\nlast", DocumentReader.read(slides, DocumentSelection(page = 2)).text)
    }

    @Test fun sheetNumbersSharedStringsMergesAndCachedValue() {
        val table = office("sales.xlsx",
            "xl/workbook.xml" to """<workbook><sheet name="前言"/><sheet name="销售表"/></workbook>""",
            "xl/worksheets/sheet1.xml" to """<sheet><row><c r="A1"><v>0</v></c></row></sheet>""",
            "xl/sharedStrings.xml" to "<sst><si><t>二季度</t></si></sst>",
            "xl/worksheets/sheet2.xml" to """
                <sheet><row r="10"><c r="B10" t="s"><v>0</v></c></row>
                <row r="12"><c r="B12"><f>3+4</f><v>7</v></c><c r="D12" t="inlineStr"><is><t>omit</t></is></c></row>
                <mergeCells><mergeCell ref="B10:C10"/></mergeCells></sheet>""")
        val input = DocumentReader.read(table, DocumentSelection(sheet = "销售表", range = "B10:B12"))
        assertEquals("B10=二季度\nB12=7", input.text)
        assertEquals(12, input.count)
        assertEquals(4, input.columns)
        assertEquals(listOf("B10:C10"), input.merged)
        assertEquals(listOf("前言", "销售表"), input.outline)
    }

    @Test fun largeTableShowsOnlyTheRequestedRows() {
        val big = text("big.csv", buildString { repeat(50_000) { appendLine("row$it,$it") } })
        val first = DocumentReader.read(big)
        assertEquals(50_000, first.count)
        assertTrue(first.more)
        assertFalse("A9=" in first.text)
        assertEquals("B50000=49999", DocumentReader.read(big, DocumentSelection(range = "B50000")).text)
        assertEquals("XFD", CellWindow.column(16_384))
        assertEquals(16_384 to 1_048_576, CellWindow.cell("XFD1048576"))
    }

    @Test fun explainLegacyEncryptedAndMalformedData() {
        for (name in listOf("old.doc", "old.xls", "old.ppt", "bad.pptx", "bad.xlsx", "bad.docx", "bad.csv", "bad.txt", "raw.bin")) {
            val input = text(name, if (name.endsWith("csv")) "\"broken" else "\u0000")
            val failure = assertThrows(DocumentException::class.java) { DocumentReader.read(input) }
            val expected = when {
                name.startsWith("old") -> DocumentFailure.Legacy
                name.endsWith("bin") -> DocumentFailure.Unsupported
                else -> DocumentFailure.Invalid
            }
            assertEquals(name, expected, failure.reason)
        }
        val encrypted = folder.newFile("password.xlsx").apply { writeBytes(byteArrayOf(0xd0.toByte(), 0xcf.toByte())) }
        assertEquals(DocumentFailure.Encrypted, assertThrows(DocumentException::class.java) { DocumentReader.read(encrypted) }.reason)
    }
}
