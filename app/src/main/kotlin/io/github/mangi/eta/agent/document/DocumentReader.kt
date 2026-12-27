package io.github.mangi.eta.agent.document

import java.io.FilterInputStream
import java.io.InputStreamReader
import java.io.Reader
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.concurrent.CancellationException

internal enum class DocumentFailure { Legacy, Encrypted, Invalid, Unsupported, TooLarge, Unsafe, OutOfRange, Unavailable }

internal class DocumentException(val reason: DocumentFailure) : IOException(reason.name)

internal fun reject(reason: DocumentFailure): Nothing = throw DocumentException(reason)

internal data class DocumentSelection(
    val page: Int = 1,
    val through: Int = page,
    val sheet: String? = null,
    val range: String? = null,
    val offset: Int = 0,
) {
    init {
        if (page < 1 || through < page || through.toLong() - page > 9 || offset !in 0..DocumentReader.MAX_BYTES)
            reject(DocumentFailure.OutOfRange)
    }
}

internal enum class DocumentUnit { Page, Slide, Paragraph, Line, Row, Image }

/** Preview text is bounded even for a single very long line. Numbers refer to the source, starting at one. */
internal data class DocumentSlice(
    val unit: DocumentUnit,
    val count: Int,
    val text: String,
    val outline: List<String> = emptyList(),
    val sheet: String? = null,
    val columns: Int = 0,
    val merged: List<String> = emptyList(),
    val more: Boolean = false,
    val image: ByteArray? = null,
    val nextOffset: Int? = null,
)

internal class Excerpt(private val offset: Int, private val budget: Int) {
    private val out = StringBuilder()
    private var skipped = 0
    var more = false
        private set

    fun append(value: String) {
        val drop = minOf(offset - skipped, value.length)
        skipped += drop
        val take = minOf(value.length - drop, budget - out.length)
        out.append(value, drop, drop + take)
        if (drop + take < value.length) more = true
    }

    // Trimmed whitespace still consumes source characters. Retain a split surrogate for the next read.
    fun consumed(): Int = out.length - if (out.lastOrNull()?.isHighSurrogate() == true) 1 else 0

    fun continuationText(): String = out.substring(0, consumed())

    override fun toString(): String = out.toString().trimEnd().dropLastWhile { it.isHighSurrogate() }
}

internal typealias ReadingProgress = (completed: Long, total: Long) -> Unit

/** Called on a worker. Every parser reads from an app-owned snapshot, never a model-supplied path. */
internal object DocumentReader {
    const val MAX_BYTES = 50 * 1024 * 1024
    private val textFormats = setOf(
        "txt", "text", "log", "md", "markdown", "json", "jsonl", "xml", "html", "htm", "yaml", "yml", "toml",
        "ini", "conf", "properties", "rst", "tex", "css", "js", "mjs", "jsx", "ts", "tsx", "vue", "py", "go",
        "java", "kt", "kts", "rs", "rb", "php", "c", "h", "cpp", "hpp", "cc", "cs", "swift", "sql", "sh",
        "scala", "dart", "gradle", "lua", "r", "bat", "ps1", "zsh", "m", "mm", "ipynb", "srt", "vtt",
    )

    fun supports(ext: String): Boolean = ext in textFormats || when (ext) {
        "pdf", "docx", "xlsx", "pptx", "csv", "tsv", "png", "jpg", "jpeg", "webp" -> true
        else -> false
    }

    fun read(
        file: File,
        selection: DocumentSelection = DocumentSelection(),
        budget: Int = 6_000,
        render: Boolean = false,
        progress: ReadingProgress = { _, _ -> },
    ): DocumentSlice {
        val ext = file.extension.lowercase()
        val length = file.length()
        if (!file.isFile || !file.canRead()) reject(DocumentFailure.Unavailable)
        if (length > MAX_BYTES) reject(DocumentFailure.TooLarge)
        if (ext in setOf("doc", "xls", "ppt")) reject(DocumentFailure.Legacy)
        if (length == 0L) reject(DocumentFailure.Invalid)
        val out = Excerpt(selection.offset, budget.coerceIn(1, 16_000))
        return try {
            progress(0, length)
            val slice = when (ext) {
                "pdf" -> readPdf(file, selection, out, render)
                "docx", "xlsx", "pptx" -> OfficeReader.read(file, ext, selection, out, progress)
                "csv", "tsv" -> readDelimited(file, ext, selection, out, progress)
                "png", "jpg", "jpeg", "webp" -> readPicture(file)
                in textFormats -> readLines(file, ext, selection, out, progress)
                else -> reject(DocumentFailure.Unsupported)
            }
            progress(length, length)
            val next = selection.offset + out.consumed()
            if (out.more && next > selection.offset && next <= MAX_BYTES) {
                // 下一段从实际消耗的字符数开始，保留截断处的空格和换行。
                val text = if (render && (slice.unit == DocumentUnit.Line || slice.unit == DocumentUnit.Paragraph))
                    out.continuationText() else slice.text
                slice.copy(text = text, nextOffset = next)
            } else slice
        } catch (e: DocumentException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            reject(if (ext == "pdf") DocumentFailure.Encrypted else DocumentFailure.Unavailable)
        } catch (_: Exception) {
            reject(DocumentFailure.Invalid)
        }
    }
}

internal fun File.textReader(progress: ReadingProgress): Reader {
    val size = length()
    val stream = inputStream().buffered()
    stream.mark(4)
    val a = stream.read()
    val b = stream.read()
    val charset = when {
        a == 0xff && b == 0xfe -> StandardCharsets.UTF_16LE
        a == 0xfe && b == 0xff -> StandardCharsets.UTF_16BE
        else -> {
            if (a != 0xef || b != 0xbb || stream.read() != 0xbf) stream.reset()
            StandardCharsets.UTF_8
        }
    }
    val input = object : FilterInputStream(stream) {
        var bytes = 0L
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = super.read(b, off, len)
            if (n > 0) {
                bytes += n
                if (bytes > DocumentReader.MAX_BYTES) reject(DocumentFailure.TooLarge)
                progress(bytes, size)
            }
            return n
        }
    }
    return InputStreamReader(input, charset.newDecoder()).buffered()
}

private fun readLines(file: File, ext: String, sel: DocumentSelection, out: Excerpt, progress: ReadingProgress): DocumentSlice {
    val html = ext == "htm" || ext == "html"
    val outline = mutableListOf<String>()
    val tag = StringBuilder()
    var inTag = false
    var hidden: String? = null
    var line = 1
    val last = if (sel.through == sel.page) sel.page.toLong() + 99 else sel.through.toLong()
    var written = false
    var previousCR = false
    val part = StringBuilder()
    fun flush(end: Boolean) {
        val text = part.toString()
        if (!written && (text.startsWith("# ") || text.startsWith("## ")) && outline.size < 24)
            outline += "$line " + text.trim().take(96)
        if (line >= sel.page && line <= last && !out.more) {
            if (!written) {
                if (line > sel.page) out.append("\n")
                out.append("L$line ")
            }
            out.append(text)
        }
        part.clear()
        written = !end
        if (end) line++
    }
    file.textReader(progress).use { reader ->
        val chunk = CharArray(8192)
        while (true) {
            val count = reader.read(chunk)
            if (count < 0) break
            for (i in 0 until count) {
                val c = chunk[i]
                if (c == '\u0000') reject(DocumentFailure.Invalid)
                if (html && (c == '<' || inTag)) {
                    if (c == '>') {
                        val key = tag.toString().trim().substringBefore(' ').lowercase()
                        if (key == "/$hidden") hidden = null
                        if (key == "script" || key == "style") hidden = key
                        if (key in setOf("br", "br/", "/p", "/div", "/tr", "/h1", "/h2", "/li")) flush(true)
                        tag.clear()
                        inTag = false
                    } else if (c == '<') inTag = true
                    else if (tag.length < 32) tag.append(c)
                    continue
                }
                if (hidden != null) continue
                if (c == '\r' || c == '\n') {
                    if (!previousCR || c != '\n') flush(true)
                } else if (line <= last || outline.size < 24) {
                    part.append(c)
                    if (part.length >= 4096) flush(false)
                } else written = true
                previousCR = c == '\r'
            }
        }
        if (written || part.isNotEmpty()) flush(true)
    }
    if (sel.page >= line) reject(DocumentFailure.OutOfRange)
    return DocumentSlice(DocumentUnit.Line, line - 1, out.toString(), outline, more = out.more || line - 1 > last)
}
