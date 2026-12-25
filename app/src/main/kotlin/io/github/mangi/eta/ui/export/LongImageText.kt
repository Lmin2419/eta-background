package io.github.mangi.eta.ui.export

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.LeadingMarginSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import io.github.mangi.eta.ui.artifact.Artifact
import org.intellij.markdown.MarkdownElementTypes as Element
import org.intellij.markdown.MarkdownTokenTypes as Token
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.parser.MarkdownParser

/**
 * 长图里的回答：把 Markdown 换成带样式的文字，不出现 `**`、`##`、`|` 这些记号。
 * 表格在窄图里排不下整行，改成一行一条：第一格加粗，其余「表头：值」。
 */
internal class LongImageText(private val indent: Int, private val secondary: Int) {
    private lateinit var source: String
    private val out = SpannableStringBuilder()

    fun styled(markdown: String): CharSequence {
        source = markdown.replace("\r\n", "\n")
        MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(source).children.forEach { block(it, 0) }
        while (out.isNotEmpty() && out.last().isWhitespace()) out.delete(out.length - 1, out.length)
        return out
    }

    private fun raw(node: ASTNode) = source.substring(node.startOffset, node.endOffset)

    /** 和上文隔 [lines] 个换行；开头不留空。 */
    private fun gap(lines: Int) {
        while (out.isNotEmpty() && (out.last() == '\n' || out.last() == ' ')) out.delete(out.length - 1, out.length)
        if (out.isEmpty()) return
        repeat(lines) { out.append('\n') }
        // 段落之间空半行，不空一整行。
        if (lines > 1) out.setSpan(RelativeSizeSpan(0.5f), out.length - 1, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private inline fun mark(vararg spans: Any, write: () -> Unit) {
        val start = out.length
        write()
        if (out.length > start) spans.forEach { out.setSpan(it, start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
    }

    private fun block(node: ASTNode, depth: Int) {
        when (node.type) {
            Element.ATX_1, Element.SETEXT_1 -> heading(node, 1.3f)
            Element.ATX_2, Element.SETEXT_2 -> heading(node, 1.2f)
            Element.ATX_3, Element.ATX_4, Element.ATX_5, Element.ATX_6 -> heading(node, 1.08f)
            Element.PARAGRAPH -> { gap(2); inline(node) }
            Element.UNORDERED_LIST, Element.ORDERED_LIST -> list(node, depth)
            Element.BLOCK_QUOTE -> {
                gap(2)
                mark(ForegroundColorSpan(secondary), LeadingMarginSpan.Standard(indent)) {
                    var first = true
                    for (child in node.children) {
                        if (child.type == Element.PARAGRAPH && first) { inline(child); first = false }
                        else if (child.type != Token.BLOCK_QUOTE) block(child, depth)
                    }
                }
            }
            Element.CODE_FENCE -> fence(node)
            Element.CODE_BLOCK -> code(raw(node).trimIndent())
            GFMElementTypes.TABLE -> table(node)
            Element.HTML_BLOCK -> raw(node).replace(TAGS, "").trim().takeIf { it.isNotEmpty() }?.let { gap(2); out.append(it) }
            Token.HORIZONTAL_RULE, Element.LINK_DEFINITION, Token.EOL, Token.WHITE_SPACE -> Unit
            else -> if (node.children.isEmpty()) { gap(2); out.append(raw(node)) } else node.children.forEach { block(it, depth) }
        }
    }

    private fun heading(node: ASTNode, scale: Float) {
        gap(2)
        mark(StyleSpan(Typeface.BOLD), RelativeSizeSpan(scale)) {
            node.children.filter { it.type == Token.ATX_CONTENT || it.type == Token.SETEXT_CONTENT }.forEach { inline(it) }
        }
    }

    private fun list(node: ASTNode, depth: Int) {
        var number = node.children.firstOrNull { it.type == Element.LIST_ITEM }?.children
            ?.firstOrNull { it.type == Token.LIST_NUMBER }?.let { raw(it).trim().dropLast(1).toIntOrNull() } ?: 1
        for ((index, item) in node.children.filter { it.type == Element.LIST_ITEM }.withIndex()) {
            gap(if (index == 0 && depth == 0) 2 else 1)
            val done = item.children.firstOrNull { it.type == GFMTokenTypes.CHECK_BOX }?.let { 'x' in raw(it).lowercase() }
            var first = true
            fun lead(write: () -> Unit) = mark(LeadingMarginSpan.Standard(indent * depth, indent * (depth + 1))) {
                if (first) out.append(when {
                    done != null -> if (done) "✓ " else "○ "
                    node.type == Element.ORDERED_LIST -> "$number. "
                    depth % 2 == 0 -> "• "
                    else -> "– "
                })
                first = false
                write()
            }
            for (child in item.children) when (child.type) {
                Token.LIST_BULLET, Token.LIST_NUMBER, GFMTokenTypes.CHECK_BOX, Token.EOL, Token.WHITE_SPACE -> Unit
                Element.PARAGRAPH -> { if (!first) gap(1); lead { inline(child) } }
                Element.UNORDERED_LIST, Element.ORDERED_LIST -> list(child, depth + 1)
                else -> { if (first) lead {}; block(child, depth + 1) }
            }
            number++
        }
    }

    private fun fence(node: ASTNode) {
        val language = node.children.firstOrNull { it.type == Token.FENCE_LANG }?.let { raw(it).trim().substringBefore(' ') }
        val body = StringBuilder()
        var started = false
        for (child in node.children) when (child.type) {
            Token.CODE_FENCE_END -> break
            Token.EOL -> if (started) body.append('\n') else started = true
            Token.CODE_FENCE_CONTENT -> if (started) body.append(raw(child))
        }
        // 网页、图表这些在对话里是卡片，长图里不把源码铺出来。
        val card = Artifact.read(language, body.toString().removeSuffix("\n"), false)
        if (card != null) {
            gap(2)
            mark(ForegroundColorSpan(secondary)) { out.append("[").append(card.title.ifBlank { language.orEmpty() }).append("]") }
        } else code(body.toString())
    }

    private fun code(text: String) {
        if (text.isBlank()) return
        gap(2)
        mark(TypefaceSpan("monospace"), RelativeSizeSpan(0.84f), LeadingMarginSpan.Standard(indent), ForegroundColorSpan(secondary)) {
            out.append(text.trimEnd('\n'))
        }
    }

    private fun table(node: ASTNode) {
        fun cells(row: ASTNode) = row.children.filter { it.type == GFMTokenTypes.CELL }
        val header = node.children.firstOrNull { it.type == GFMElementTypes.HEADER }?.let(::cells).orEmpty()
        val rows = node.children.filter { it.type == GFMElementTypes.ROW }.map(::cells)
        /** 格子里的文字两头常有对齐用的空格。 */
        fun cell(node: ASTNode) {
            val start = out.length
            inline(node)
            while (out.length > start && out[start].isWhitespace()) out.delete(start, start + 1)
            while (out.length > start && out.last().isWhitespace()) out.delete(out.length - 1, out.length)
        }
        gap(2)
        if (rows.isEmpty()) header.forEachIndexed { index, name -> if (index > 0) out.append("　"); cell(name) }
        rows.forEachIndexed { index, row ->
            if (index > 0) gap(if (header.size > 2) 2 else 1)
            mark(StyleSpan(Typeface.BOLD)) { row.firstOrNull()?.let(::cell) }
            for (column in 1 until row.size) {
                if (row.size == 2) {
                    out.append("：")
                    cell(row[1])
                } else {
                    gap(1)
                    mark(LeadingMarginSpan.Standard(indent)) {
                        header.getOrNull(column)?.takeIf { raw(it).isNotBlank() }?.let { name ->
                            mark(ForegroundColorSpan(secondary)) { cell(name); out.append("：") }
                        }
                        cell(row[column])
                    }
                }
            }
        }
    }

    private fun inline(node: ASTNode) {
        fun children(vararg skip: org.intellij.markdown.IElementType) = node.children.filter { it.type !in skip }.forEach { inline(it) }
        when (node.type) {
            Element.STRONG -> mark(StyleSpan(Typeface.BOLD)) { children(Token.EMPH) }
            Element.EMPH -> children(Token.EMPH)
            GFMElementTypes.STRIKETHROUGH -> mark(StrikethroughSpan()) { children(GFMTokenTypes.TILDE) }
            Element.CODE_SPAN -> mark(TypefaceSpan("monospace"), RelativeSizeSpan(0.92f)) {
                out.append(raw(node).trim('`').trim())
            }
            Element.IMAGE, Token.BLOCK_QUOTE -> Unit
            Element.INLINE_LINK, Element.FULL_REFERENCE_LINK, Element.SHORT_REFERENCE_LINK ->
                (node.children.firstOrNull { it.type == Element.LINK_TEXT } ?: node.children.firstOrNull { it.type == Element.LINK_LABEL })
                    ?.children?.filter { it.type != Token.LBRACKET && it.type != Token.RBRACKET }?.forEach { inline(it) }
            Element.AUTOLINK -> out.append(raw(node).removeSurrounding("<", ">"))
            Token.HTML_TAG -> if (raw(node).startsWith("<br", ignoreCase = true)) out.append('\n')
            Token.EOL, Token.HARD_LINE_BREAK -> if (out.isNotEmpty() && out.last() != '\n') out.append('\n')
            Token.WHITE_SPACE -> if (out.isNotEmpty() && !out.last().isWhitespace()) out.append(' ')
            else -> if (node.children.isEmpty()) out.append(raw(node).replace(ESCAPED, "$1"))
                else node.children.forEach { inline(it) }
        }
    }

    private companion object {
        val TAGS = Regex("<[^>]*>")
        val ESCAPED = Regex("""\\([!-/:-@\[-`{-~])""")
    }
}
