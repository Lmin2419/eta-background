package io.github.mangi.eta.agent.document

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.util.zip.ZipFile

internal class OfficeReader private constructor(private val archive: ZipFile) {
    companion object {
        fun read(
            file: File, ext: String, sel: DocumentSelection, out: Excerpt, progress: ReadingProgress,
        ): DocumentSlice {
            // A password-protected OOXML package is normally an OLE compound document.
            val signature = file.inputStream().buffered().use { it.read() shl 8 or it.read() }
            if (signature == 0xd0cf) reject(DocumentFailure.Encrypted)
            if (signature != 0x504b) reject(DocumentFailure.Invalid)
            return ZipFile(file).use { zip ->
                if (zip.size() > 5000) reject(DocumentFailure.TooLarge)
                var size = 0L
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val item = entries.nextElement()
                    if (item.size !in 0..(200L * 1024 * 1024 - size)) reject(DocumentFailure.TooLarge)
                    if (item.name.startsWith('/') || '\\' in item.name || ".." in item.name.split('/'))
                        reject(DocumentFailure.Unsafe)
                    size += item.size
                }
                progress(0, size)
                val doc = OfficeReader(zip)
                when (ext) {
                    "docx" -> doc.word(sel, out)
                    "pptx" -> doc.slides(sel, out)
                    else -> doc.table(sel, out)
                }
            }
        }
    }

    private fun has(path: String) = archive.getEntry(path) != null

    private fun xml(path: String, consume: (XmlPullParser, Int) -> Unit) {
        val entry = archive.getEntry(path) ?: reject(DocumentFailure.Invalid)
        archive.getInputStream(entry).use { input ->
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
            parser.setInput(input, null)
            while (true) {
                val event = parser.nextToken()
                if (event == XmlPullParser.END_DOCUMENT) break
                if (event == XmlPullParser.DOCDECL || parser.depth > 96) reject(DocumentFailure.Unsafe)
                if (event == XmlPullParser.ENTITY_REF && parser.text == null) reject(DocumentFailure.Unsafe)
                consume(parser, event)
            }
        }
    }

    private fun XmlPullParser.attr(name: String): String? = (0 until attributeCount).firstOrNull {
        getAttributeName(it) == name
    }?.let { getAttributeValue(it) }

    private fun Int.isText() = this == XmlPullParser.TEXT || this == XmlPullParser.CDSECT || this == XmlPullParser.ENTITY_REF

    private fun word(sel: DocumentSelection, out: Excerpt): DocumentSlice {
        var paragraph = 0
        var inside = false
        var heading: StringBuilder? = null
        val headings = mutableListOf<String>()
        val end = if (sel.page == sel.through) sel.page.toLong() + 19 else sel.through.toLong()
        fun emit(value: String) {
            if (paragraph >= sel.page && paragraph <= end) out.append(value)
            heading?.let { if (it.length < 96) it.append(value.take(96 - it.length)) }
        }
        xml("word/document.xml") { parser, event ->
            when {
                event == XmlPullParser.START_TAG -> when (parser.name) {
                    "p" -> { paragraph++; emit("¶$paragraph ") }
                    "pStyle" -> if (parser.attr("val")?.startsWith("Heading", true) == true) heading = StringBuilder()
                    "t" -> inside = true
                    "br", "cr" -> emit("\n")
                    "tab" -> emit("\t")
                }
                event == XmlPullParser.END_TAG && parser.name == "p" -> {
                    if (heading != null && headings.size < 24) headings += "$paragraph $heading"
                    heading = null
                    emit("\n")
                }
                event == XmlPullParser.END_TAG && parser.name == "t" -> inside = false
                event.isText() && inside -> emit(parser.text)
            }
        }
        if (paragraph == 0) reject(DocumentFailure.Invalid)
        if (sel.page > paragraph) reject(DocumentFailure.OutOfRange)
        // Word reflows with the installed fonts. Paragraph numbers remain stable across devices.
        return DocumentSlice(DocumentUnit.Paragraph, paragraph, out.toString(), headings, more = out.more || paragraph > end)
    }

    private fun relationships(dir: String, name: String, folder: String): Map<String, String> {
        val path = "$dir/_rels/$name.xml.rels"
        if (!has(path)) return emptyMap()
        val result = mutableMapOf<String, String>()
        xml(path) { parser, event ->
            if (event != XmlPullParser.START_TAG || parser.name != "Relationship") return@xml
            if (parser.attr("TargetMode") == "External") return@xml
            val target = parser.attr("Target")?.removePrefix("/$dir/") ?: return@xml
            if (!target.startsWith("$folder/")) return@xml
            if (".." in target.split('/') || '\\' in target) reject(DocumentFailure.Unsafe)
            if (result.size >= 5000) reject(DocumentFailure.TooLarge)
            parser.attr("Id")?.let { result[it] = "$dir/$target" }
        }
        return result
    }

    private fun slides(sel: DocumentSelection, out: Excerpt): DocumentSlice {
        val order = relationships("ppt", "presentation", "slides")
        val parts = mutableListOf<String>()
        if (has("ppt/presentation.xml") && order.isNotEmpty()) {
            xml("ppt/presentation.xml") { parser, event ->
                if (event == XmlPullParser.START_TAG && parser.name == "sldId") {
                    if (parts.size >= 5000) reject(DocumentFailure.TooLarge)
                    (0 until parser.attributeCount).firstNotNullOfOrNull { order[parser.getAttributeValue(it)] }
                        ?.let(parts::add)
                }
            }
        } else {
            val pattern = Regex("ppt/slides/slide([0-9]+)\\.xml")
            parts += archive.entries().asSequence().mapNotNull { pattern.matchEntire(it.name) }
                .sortedBy { it.groupValues[1].toInt() }.map { it.value }.toList()
        }
        if (parts.isEmpty()) reject(DocumentFailure.Invalid)
        if (sel.page > parts.size) reject(DocumentFailure.OutOfRange)
        val outline = mutableListOf<String>()
        parts.forEachIndexed { i, path ->
            val current = i + 1
            val show = current in sel.page..sel.through
            if (!show && i >= 16) return@forEachIndexed
            if (show) out.append("P$current\n")
            var inside = false
            val firstLine = StringBuilder()
            var complete = false
            xml(path) { parser, event ->
                if (event == XmlPullParser.START_TAG && parser.name == "t") inside = true
                if (event == XmlPullParser.END_TAG && parser.name == "t") inside = false
                if (event == XmlPullParser.END_TAG && parser.name == "p") {
                    if (show) out.append("\n")
                    complete = firstLine.isNotBlank()
                }
                if (inside && event.isText()) {
                    if (show) out.append(parser.text)
                    if (!complete && firstLine.length < 80) firstLine.append(parser.text.take(80 - firstLine.length))
                }
            }
            if (firstLine.isNotBlank()) outline += "$current $firstLine"
        }
        return DocumentSlice(DocumentUnit.Slide, parts.size, out.toString(), outline, more = out.more || sel.through < parts.size)
    }

    private data class Cell(val id: String, val type: String, val value: StringBuilder = StringBuilder(), var formula: Boolean = false)

    private fun table(sel: DocumentSelection, out: Excerpt): DocumentSlice {
        val links = relationships("xl", "workbook", "worksheets")
        val sheets = linkedMapOf<String, String>()
        xml("xl/workbook.xml") { parser, event ->
            if (event == XmlPullParser.START_TAG && parser.name == "sheet") {
                val name = parser.attr("name") ?: reject(DocumentFailure.Invalid)
                if (name.length > 128 || sheets.size >= 5000) reject(DocumentFailure.TooLarge)
                val path = links[parser.attr("id")] ?: "xl/worksheets/sheet${sheets.size + 1}.xml"
                sheets[name] = path
            }
        }
        val title = sel.sheet ?: sheets.keys.firstOrNull() ?: reject(DocumentFailure.Invalid)
        val path = sheets[title] ?: reject(DocumentFailure.OutOfRange)
        val window = CellWindow.parse(sel.range)
        val cells = mutableListOf<Cell>()
        val merges = mutableListOf<String>()
        var row = 0
        var col = 0
        var rows = 0
        var cols = 0
        var active: Cell? = null
        var value = false
        var chars = 0
        var limited = false
        xml(path) { parser, event ->
            when {
                event == XmlPullParser.START_TAG -> when (parser.name) {
                    "row" -> {
                        row = parser.attr("r")?.toIntOrNull() ?: row + 1
                        col = 0
                        rows = maxOf(rows, row)
                    }
                    "c" -> {
                        val id = parser.attr("r") ?: "${CellWindow.column(col + 1)}$row"
                        val pos = CellWindow.cell(id)
                        col = pos.first
                        rows = maxOf(rows, pos.second)
                        cols = maxOf(cols, col)
                        if (window.contains(col, pos.second)) {
                            if (cells.size >= 2048 || chars > 128_000) limited = true
                            else active = Cell(id, parser.attr("t").orEmpty()).also(cells::add)
                        }
                    }
                    "v", "t" -> value = true
                    "f" -> active?.formula = true
                    "mergeCell" -> parser.attr("ref")?.let { ref ->
                        if (merges.size < 64 && window.intersects(CellWindow.parse(ref))) merges += ref
                    }
                }
                event == XmlPullParser.END_TAG -> when (parser.name) {
                    "v", "t" -> value = false
                    "c" -> active = null
                }
                event.isText() && value -> active?.let { cell ->
                    if (cell.value.length + parser.text.length > 65_536) reject(DocumentFailure.TooLarge)
                    chars += parser.text.length
                    cell.value.append(parser.text)
                }
            }
        }
        val shared = cells.filter { it.type == "s" }.associate { it.value.toString().toInt() to StringBuilder() }
        if (shared.isNotEmpty()) {
            var index = -1
            var inside = false
            xml("xl/sharedStrings.xml") { parser, event ->
                if (event == XmlPullParser.START_TAG && parser.name == "si") index++
                if (event == XmlPullParser.START_TAG && parser.name == "t") inside = true
                if (event == XmlPullParser.END_TAG && parser.name == "t") inside = false
                if (event.isText() && inside) shared[index]?.let {
                    chars += parser.text.length
                    if (chars > 512_000) reject(DocumentFailure.TooLarge)
                    it.append(parser.text)
                }
            }
            if (shared.keys.any { it !in 0..index }) reject(DocumentFailure.Invalid)
        }
        cells.forEach { cell ->
            val content = when (cell.type) {
                "s" -> shared.getValue(cell.value.toString().toInt()).toString()
                "b" -> if (cell.value.toString() == "1") "TRUE" else "FALSE"
                else -> cell.value.toString()
            }
            out.append(cell.id + "=" + if (cell.formula && content.isEmpty()) "[no cached value]" else content)
            out.append("\n")
        }
        return DocumentSlice(DocumentUnit.Row, rows, out.toString(), sheets.keys.take(64), title, cols, merges,
            limited || out.more || rows > window.bottom || cols > window.right)
    }
}
