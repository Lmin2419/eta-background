package io.github.mangi.eta.agent.document

import java.io.File
import java.io.PushbackReader

internal data class CellWindow(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    fun contains(col: Int, row: Int) = col in left..right && row in top..bottom
    fun intersects(other: CellWindow) =
        other.left <= right && other.right >= left && other.top <= bottom && other.bottom >= top

    companion object {
        private val address = Regex("([A-Za-z]{1,3})([1-9][0-9]{0,7})")
        fun cell(id: String): Pair<Int, Int> {
            val fields = address.matchEntire(id)?.groupValues ?: reject(DocumentFailure.OutOfRange)
            val col = fields[1].uppercase().fold(0) { acc, c -> acc * 26 + (c - 'A' + 1) }
            val row = fields[2].toInt()
            if (col > 16384 || row > 1_048_576) reject(DocumentFailure.OutOfRange)
            return col to row
        }

        fun parse(range: String?): CellWindow {
            if (range == null) return CellWindow(1, 1, 20, 8)
            val (left, top) = cell(range.substringBefore(':'))
            val (right, bottom) = cell(range.substringAfter(':'))
            if (right < left || bottom < top) reject(DocumentFailure.OutOfRange)
            return CellWindow(left, top, right, bottom)
        }

        fun column(n: Int): String {
            var v = n
            val name = StringBuilder()
            while (v > 0) {
                v--
                name.append('A' + (v % 26))
                v /= 26
            }
            return name.reverse().toString()
        }
    }
}

internal fun readDelimited(
    file: File, ext: String, sel: DocumentSelection, out: Excerpt, progress: ReadingProgress,
): DocumentSlice {
    val separator = if (ext == "tsv") '\t' else ','
    val window = CellWindow.parse(sel.range)
    var row = 1
    var col = 1
    var columns = 0
    var quoted = false
    var beginning = true
    var started = false
    val field = StringBuilder()
    fun include() = !out.more && window.contains(col, row)
    fun flush() {
        if (field.isNotEmpty()) out.append(field.toString())
        field.clear()
    }
    fun finishCell() {
        if (include()) {
            if (beginning) out.append("${CellWindow.column(col)}$row=")
            flush()
            out.append("\n")
        }
        field.clear()
        columns = maxOf(columns, col)
        col++
        beginning = true
    }
    PushbackReader(file.textReader(progress)).use { input ->
        while (true) {
            val code = input.read()
            if (code == -1) break
            val c = code.toChar()
            if (c == '\u0000') reject(DocumentFailure.Invalid)
            started = true
            if (!quoted && (c == separator || c == '\r' || c == '\n')) {
                finishCell()
                if (c != separator) {
                    if (c == '\r') {
                        val next = input.read()
                        if (next >= 0 && next != 10) input.unread(next)
                    }
                    row++
                    col = 1
                    started = false
                }
                continue
            }
            if (beginning && include()) out.append("${CellWindow.column(col)}$row=")
            if (quoted && c == '"') {
                val next = input.read()
                if (next == 34) {
                    if (include()) field.append('"')
                } else {
                    if (next >= 0) input.unread(next)
                    quoted = false
                }
            } else if (beginning && c == '"') quoted = true
            else if (include()) field.append(c)
            if (field.length >= 4096) flush()
            beginning = false
        }
    }
    if (quoted) reject(DocumentFailure.Invalid)
    if (started) { finishCell(); row++ }
    if (window.top >= row || window.left > columns) reject(DocumentFailure.OutOfRange)
    return DocumentSlice(DocumentUnit.Row, row - 1, out.toString(), columns = columns,
        more = out.more || row - 1 > window.bottom || columns > window.right)
}
