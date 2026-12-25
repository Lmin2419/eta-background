package io.github.mangi.eta.ui.markdown

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import io.github.mangi.eta.ui.theme.EtaColors

private const val PreviewLines = 20

/** Stop at the first hidden line even for very large pasted logs. */
internal fun codePreviewEnd(code: String): Int {
    var start = 0
    repeat(PreviewLines) {
        val end = code.indexOf('\n', start)
        if (end < 0) return code.length
        start = end + 1
    }
    return start - 1
}

private val keywords = setOf(
    "as", "async", "await", "break", "by", "case", "catch", "class", "const", "continue", "def", "do",
    "else", "enum", "false", "for", "from", "fun", "function", "if", "import", "in", "interface",
    "let", "new", "null", "object", "override", "package", "private", "public", "return", "static",
    "this", "throw", "true", "try", "val", "var", "void", "when", "while", "where", "select", "order",
    "group", "limit", "desc", "asc", "join", "on", "and", "or",
)

/** A single forward scan. Avoid an unbounded number of spans on generated files. */
internal fun codeInk(source: String, language: String?, palette: EtaColors): AnnotatedString {
    if (source.length > 32_768 || language == null) return AnnotatedString(source)
    val lineComment = when (language.lowercase()) {
        "py", "python", "sh", "bash", "shell", "yaml", "yml", "ruby" -> "#"
        "sql", "lua" -> "--"
        else -> "//"
    }
    val control = SpanStyle(color = palette.attentionText, fontWeight = FontWeight.Medium)
    val string = SpanStyle(color = palette.successText)
    val comment = SpanStyle(color = palette.textSecondary)
    val number = SpanStyle(color = palette.accent)
    val out = AnnotatedString.Builder(source)
    var i = 0
    while (i < source.length) {
        val start = i
        val token = source[i++]
        val style = when {
            source.startsWith(lineComment, start) -> {
                while (i < source.length && source[i] != '\n') i++
                comment
            }
            token == '"' || token == '\'' -> {
                while (i < source.length && source[i] != '\n') {
                    val next = source[i++]
                    if (next == token) break
                    if (next == '\\' && i < source.length) i++
                }
                string
            }
            token.isDigit() -> {
                while (i < source.length && (source[i].isDigit() || source[i] == '.')) i++
                number
            }
            token.isLetter() || token == '_' -> {
                while (i < source.length && (source[i].isLetterOrDigit() || source[i] == '_')) i++
                if (source.substring(start, i).lowercase() !in keywords) continue
                control
            }
            else -> continue
        }
        out.addStyle(style, start, i)
    }
    return out.toAnnotatedString()
}
