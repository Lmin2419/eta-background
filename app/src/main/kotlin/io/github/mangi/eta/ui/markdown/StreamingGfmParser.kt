package io.github.mangi.eta.ui.markdown

import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.LinkMap
import org.intellij.markdown.parser.MarkdownParser

/**
 * 面向追加式模型输出的 GFM 解析会话。
 *
 * 纯文本追加仅重算末段，其余提交在调用线程完成完整 GFM 解析，再转换为 [MarkdownDocument]；调用方应把
 * 会话限制在后台串行 dispatcher。完整解析让块级语法遵循同一套 CommonMark/GFM 规则，
 * 而不是由 UI 猜测节点类型。流尚未结束时，仅在虚拟 EOF 上补齐仍在等待闭合的结构，
 * 虚拟字符不会写回消息，也不会进入最终快照。
 */
internal class StreamingGfmParserSession(
    mathCache: MarkdownMathLayoutCache = markdownMathLayoutCache,
) {
    private val documentBuilder = MarkdownDocumentBuilder(mathCache)

    private var previous: StreamingGfmSnapshot? = null
    internal var parsedCharacters = 0
        private set

    private var previousWasPlain = false
    internal var checkedPlainCharacters = 0
        private set

    private fun plain(source: String, start: Int): Boolean {
        for (index in start until source.length) {
            checkedPlainCharacters++
            val c = source[index]
            if (!c.isLetterOrDigit() && c !in " ，。？！、\n") return false
        }
        return true
    }

    fun parse(
        source: String,
        isComplete: Boolean,
        style: MarkdownInlineStyle = MarkdownInlineStyle.Default,
    ): StreamingGfmSnapshot {
        val old = previous
        checkedPlainCharacters = 0
        if (!isComplete && old != null && source == old.originalSource && style == old.document.inlineStyle) {
            parsedCharacters = 0
            return old
        }
        val last = old?.document?.blocks?.lastOrNull() as? MarkdownParagraph
        // Only cut on an actual blank line in a run of plain paragraphs. A new
        // reference, list, fence, table or math delimiter falls back to full GFM.
        if (!isComplete && old != null && last != null && last.offset > 0 &&
            style == old.document.inlineStyle && source.startsWith(old.originalSource) &&
            source.startsWith("\n\n", last.offset - 2) && old.renderedSource == old.originalSource &&
            previousWasPlain && plain(source, old.originalSource.length)) {
            val tail = parseFull(source.substring(last.offset), false, style)
            if (tail.document.blocks.all { it is MarkdownParagraph } && tail.originalSource == tail.renderedSource) {
                val blocks = old.document.blocks.dropLast(1) + tail.document.blocks.map {
                    (it as MarkdownParagraph).copy(offset = last.offset + it.offset)
                }
                val keys = if (tail.document.blocks.size == 1 && blocks.last().offset == last.offset &&
                    last.text.isNotEmpty() && (blocks.last() as MarkdownParagraph).text.isNotEmpty()) {
                    old.document.revealKeys
                } else blocks.revealKeys()
                return StreamingGfmSnapshot(source, source, false,
                    MarkdownDocument(blocks, keys, style)).also { previous = it }
            }
        }
        return parseFull(source, isComplete, style).also {
            previous = if (isComplete) null else it
            previousWasPlain = !isComplete && it.document.blocks.all { block -> block is MarkdownParagraph } &&
                plain(source, 0)
        }
    }

    private fun parseFull(
        source: String,
        isComplete: Boolean,
        style: MarkdownInlineStyle = MarkdownInlineStyle.Default,
    ): StreamingGfmSnapshot {
        parsedCharacters = source.length
        val normalizedSource = TexMathDelimiters.normalize(source)
        val renderedSource = StreamingGfmProjection.project(
            source = normalizedSource,
            isComplete = isComplete,
        )
        val parser = MarkdownParser(
            flavour = ChatGfmFlavourDescriptor(originalSource = source),
            assertionsEnabled = false,
            cancellationToken = CancellationToken.NonCancellable,
        )
        val root = parser.buildMarkdownTreeFromString(renderedSource as CharSequence)
        // 引用式链接的定义可能出现在文末，只在终态整体解析一次；流式期间引用暂按原文显示。
        val links = if (isComplete) LinkMap.buildLinkMap(root, renderedSource) else null
        return StreamingGfmSnapshot(
            originalSource = source,
            renderedSource = renderedSource,
            isComplete = isComplete,
            document = documentBuilder.build(
                root = root,
                renderedSource = renderedSource,
                originalSource = source,
                links = links,
                style = style,
            ),
        )
    }
}

internal data class StreamingGfmSnapshot(
    val originalSource: String,
    val renderedSource: String,
    val isComplete: Boolean,
    val document: MarkdownDocument,
) {
    fun completedDocumentFor(content: String): MarkdownDocument? =
        document.takeIf { isComplete && originalSource == content }
}

/**
 * 为真实 EOF 和“暂时没有更多字符”的流式 EOF 建立不同语义。
 *
 * - 表格在分隔行确认前不发布候选表头，避免先按普通段落显示竖线。
 * - 未闭合链接保留在解析器缓冲区，避免把半截目标地址暴露给 UI。
 * - 已确认开始的围栏代码、代码 span 和强调结构使用只存在于解析快照中的
 *   虚拟闭合符，使其从第一次可判定时就保持同一种节点类型。
 */
internal object StreamingGfmProjection {
    fun project(source: String, isComplete: Boolean): String {
        if (isComplete || source.isEmpty()) return source

        val tableSafeEnd = ambiguousTableStart(source) ?: source.length
        var projected = source.substring(0, tableSafeEnd)

        val (openFence, tailStart) = fenceState(projected)
        if (openFence != null) {
            if (!projected.endsWith('\n')) projected += "\n"
            return projected + openFence.marker.toString().repeat(openFence.length)
        }

        // A closed fence is a hard block boundary. Never treat the closing row of
        // tildes as inline strikethrough, or a bracket in code as a pending link.
        val tail = projected.substring(tailStart)
        val pendingLinkStart = findPendingLinkStart(tail)
        if (pendingLinkStart != null) {
            projected = projected.substring(0, tailStart + pendingLinkStart)
        }

        val inlineClosures = findInlineClosures(projected.substring(tailStart))
        return projected + inlineClosures
    }

    private fun ambiguousTableStart(source: String): Int? {
        if (inCodeOrDisplayMath(source)) return null
        val lines = source.toLineSlices()
        // The final slice can still become a delimiter. Only a completed blank line ends a block.
        val blockStart = lines.subList(0, lines.lastIndex).indexOfLast { it.text.isBlank() } + 1
        val current = lines.last()
        val previous = lines.getOrNull(lines.lastIndex - 1)
        val pending = when {
            previous != null && previous.text.trimStart().startsWith('|') &&
                (current.text.isBlank() || isTableDelimiterCandidate(current.text)) -> previous.start
            current.text.trimStart().startsWith('|') -> current.start
            else -> return null // Keep inline pipes in prose and code visible.
        }
        for (index in blockStart + 1 until lines.size) {
            if (isValidTableDelimiter(lines[index - 1].text, lines[index].text)) return null
        }
        return pending
    }

    private fun fenceState(source: String): Pair<Fence?, Int> {
        var openFence: Fence? = null
        var tailStart = 0
        source.toLineSlices().forEach { line ->
            val marker = line.fenceMarker() ?: return@forEach
            val current = openFence
            if (current == null) {
                openFence = marker
            } else if (
                marker.marker == current.marker &&
                marker.length >= current.length &&
                marker.isClosing
            ) {
                openFence = null
                tailStart = line.start + line.text.length
            }
        }
        return openFence to tailStart
    }

    private fun findPendingLinkStart(source: String): Int? {
        val bracketStack = ArrayDeque<Int>()
        var inlineCodeTicks = 0
        var openLinkStart: Int? = null
        var linkParenthesisDepth = 0
        var lastClosedBracketStart: Int? = null
        var lastClosedBracketEnd = -1
        var index = 0

        while (index < source.length) {
            if (source.isUnclosedTexMathTailAt(index)) break
            if (source[index] == '\\') {
                index += 2
                continue
            }
            if (source[index] == '`') {
                val runLength = source.runLengthAt(index, '`')
                inlineCodeTicks = when {
                    inlineCodeTicks == 0 -> runLength
                    inlineCodeTicks == runLength -> 0
                    else -> inlineCodeTicks
                }
                index += runLength
                continue
            }
            if (inlineCodeTicks != 0) {
                index += 1
                continue
            }
            if (source[index] == '$' && openLinkStart == null) {
                val mathEnd = source.consumeMathSpanOrTailAt(index)
                if (mathEnd < 0) break
                if (mathEnd > index) {
                    index = mathEnd
                    continue
                }
            }

            val char = source[index]
            if (openLinkStart != null) {
                when (char) {
                    '(' -> linkParenthesisDepth += 1
                    ')' -> {
                        linkParenthesisDepth -= 1
                        if (linkParenthesisDepth == 0) {
                            openLinkStart = null
                        }
                    }
                }
                index += 1
                continue
            }

            when (char) {
                '[' -> bracketStack.addLast(index)
                ']' -> if (bracketStack.isNotEmpty()) {
                    lastClosedBracketStart = bracketStack.removeLast()
                    lastClosedBracketEnd = index
                }
                '(' -> if (lastClosedBracketEnd == index - 1) {
                    openLinkStart = lastClosedBracketStart
                    linkParenthesisDepth = 1
                }
            }
            index += 1
        }

        val pendingStart = openLinkStart ?: bracketStack.lastOrNull()
        return pendingStart?.let { start ->
            if (start > 0 && source[start - 1] == '!') start - 1 else start
        }
    }

    private fun findInlineClosures(source: String): String {
        var inlineCodeTicks = 0
        val delimiterStack = ArrayDeque<String>()
        var index = 0

        while (index < source.length) {
            if (source.isUnclosedTexMathTailAt(index)) break
            if (source[index] == '\\') {
                index += 2
                continue
            }

            if (source[index] == '`') {
                val runLength = source.runLengthAt(index, '`')
                inlineCodeTicks = when {
                    inlineCodeTicks == 0 -> runLength
                    inlineCodeTicks == runLength -> 0
                    else -> inlineCodeTicks
                }
                index += runLength
                continue
            }
            if (inlineCodeTicks != 0) {
                index += 1
                continue
            }
            if (source[index] == '$') {
                val mathEnd = source.consumeMathSpanOrTailAt(index)
                if (mathEnd < 0) break
                if (mathEnd > index) {
                    index = mathEnd
                    continue
                }
            }

            val delimiter = source.delimiterAt(index)
            if (delimiter == null) {
                index += 1
                continue
            }

            val previous = source.getOrNull(index - 1)
            val next = source.getOrNull(index + delimiter.length)
            val canOpen = next != null && !next.isWhitespace()
            val canClose = previous != null && !previous.isWhitespace()
            val intrawordUnderscore = delimiter.contains('_') &&
                previous?.isLetterOrDigit() == true &&
                next?.isLetterOrDigit() == true

            when {
                canClose && delimiterStack.lastOrNull() == delimiter -> delimiterStack.removeLast()
                canOpen && !intrawordUnderscore -> delimiterStack.addLast(delimiter)
            }
            index += delimiter.length
        }

        return buildString {
            if (inlineCodeTicks != 0) {
                append("`".repeat(inlineCodeTicks))
            }
            delimiterStack.reversed().forEach(::append)
        }
    }

    private fun String.delimiterAt(index: Int): String? = when {
        startsWith("**", index) -> "**"
        startsWith("__", index) -> "__"
        startsWith("~~", index) -> "~~"
        this[index] == '*' -> "*"
        this[index] == '_' -> "_"
        else -> null
    }

    private fun String.runLengthAt(start: Int, char: Char): Int {
        var end = start
        while (end < length && this[end] == char) end += 1
        return end - start
    }

    private fun headerColumns(line: String): Int {
        val header = line.trim()
        var escaped = false
        var columns = 1
        var hasPipe = false
        header.forEachIndexed { index, char ->
            when {
                escaped -> escaped = false
                char == '\\' -> escaped = true
                char == '|' -> {
                    hasPipe = true
                    if (index != 0 && index != header.lastIndex) columns++
                }
            }
        }
        return if (hasPipe) columns else 0
    }

    private fun isTableDelimiterCandidate(line: String): Boolean {
        val trimmed = line.trim()
        return trimmed.isNotEmpty() &&
            trimmed.all { char -> char == '|' || char == ':' || char == '-' || char.isWhitespace() }
    }

    private fun isValidTableDelimiter(header: String, line: String): Boolean {
        if ('|' !in line || '-' !in line) return false
        val trimmed = line.trim().removePrefix("|").removeSuffix("|")
        val cells = trimmed.split('|').map(String::trim)
        return cells.size == headerColumns(header) && cells.all { cell ->
            val withoutColons = cell.removePrefix(":").removeSuffix(":")
            withoutColons.isNotEmpty() && withoutColons.all { it == '-' }
        }
    }

    private fun String.toLineSlices(): List<LineSlice> {
        val result = mutableListOf<LineSlice>()
        var start = 0
        for (index in indices) {
            if (this[index] != '\n') continue
            val end = if (index > start && this[index - 1] == '\r') index - 1 else index
            result += LineSlice(start = start, text = substring(start, end))
            start = index + 1
        }
        result += LineSlice(start = start, text = substring(start))
        return result
    }

    private fun LineSlice.fenceMarker(): Fence? {
        var index = 0
        while (index < text.length && index < 4 && text[index] == ' ') index += 1
        if (index > 3) return null
        val marker = text.getOrNull(index)?.takeIf { it == '`' || it == '~' } ?: return null
        val runLength = text.runLengthAt(index, marker)
        if (runLength < 3) return null
        val suffix = text.substring(index + runLength)
        return Fence(
            marker = marker,
            length = runLength,
            isClosing = suffix.isBlank(),
        )
    }

    private data class LineSlice(
        val start: Int,
        val text: String,
    )

    private data class Fence(
        val marker: Char,
        val length: Int,
        val isClosing: Boolean,
    )

    private fun inCodeOrDisplayMath(source: String): Boolean {
        var openFence: Fence? = null
        var openDisplayMath = false
        for (line in source.toLineSlices()) {
            val marker = line.fenceMarker()
            if (marker != null) {
                val current = openFence
                if (current == null && !openDisplayMath) {
                    openFence = marker
                    continue
                } else if (
                    current != null &&
                    marker.marker == current.marker &&
                    marker.length >= current.length &&
                    marker.isClosing
                ) {
                    openFence = null
                    continue
                }
            }
            if (openFence != null) continue

            val trimmedStart = line.text.trimStart(' ')
            val indent = line.text.length - trimmedStart.length
            if (!openDisplayMath) {
                if (indent <= 3 && trimmedStart.startsWith("\\[")) return true
                if (indent <= 3 && trimmedStart.startsWith("$$") && !trimmedStart.startsWith("$$$")) {
                    val afterOpen = trimmedStart.substring(2)
                    if (!afterOpen.endsWithUnescapedDoubleDollar()) {
                        openDisplayMath = true
                    }
                }
            } else if (line.text.endsWithUnescapedDoubleDollar()) {
                openDisplayMath = false
            }
        }
        return openDisplayMath || openFence != null
    }

    private fun String.isUnclosedTexMathTailAt(index: Int): Boolean {
        if (!startsWith("\\(", index) && !startsWith("\\[", index)) return false
        if (index > 0 && this[index - 1] == '\\') return false
        if (startsWith("\\[", index)) {
            val lineStart = lastIndexOf('\n', index - 1) + 1
            return substring(lineStart, index).isBlank()
        }
        var cursor = index + 2
        while (cursor < length) {
            if (this[cursor] == '\n') {
                val nextEnd = indexOf('\n', cursor + 1).let { if (it < 0) length else it }
                if (substring(cursor + 1, nextEnd).isBlank()) return false
            }
            cursor += 1
        }
        return true
    }

    /**
     * 返回跳过已闭合数学公式后的下一个下标；若命中末尾正在流式输入的未闭合公式则返回 `-1`。
     */
    private fun String.consumeMathSpanOrTailAt(index: Int): Int {
        val run = runLengthAt(index, '$')
        if (run > 2) return index + run
        if (run == 2) {
            var cursor = index + 2
            while (cursor + 1 < length) {
                if (this[cursor] == '\\') {
                    cursor += 2
                    continue
                }
                if (this[cursor] == '$' && this[cursor + 1] == '$' && getOrNull(cursor + 2) != '$') {
                    return if (substring(index + 2, cursor).isNotBlank()) cursor + 2 else index + 2
                }
                cursor += 1
            }
            return -1
        }

        val prev = getOrNull(index - 1)
        val next = getOrNull(index + 1)
        if (next == null || next.isWhitespace() || prev.isAsciiWordOrDollar()) {
            return index + 1
        }
        var cursor = index + 1
        while (cursor < length) {
            if (this[cursor] == '\\') {
                cursor += 2
                continue
            }
            if (this[cursor] == '\n') {
                val nextEnd = indexOf('\n', cursor + 1).let { if (it < 0) length else it }
                if (substring(cursor + 1, nextEnd).isBlank()) return index + 1
            }
            if (this[cursor] == '$') {
                val closeRun = runLengthAt(cursor, '$')
                if (closeRun != 1) return index + 1
                val closePrev = getOrNull(cursor - 1)
                val closeNext = getOrNull(cursor + 1)
                val canClose = closePrev != null && !closePrev.isWhitespace() && !closeNext.isAsciiWordOrDollar()
                return if (canClose && substring(index + 1, cursor).isNotBlank()) cursor + 1 else index + 1
            }
            cursor += 1
        }
        val tail = substring(index + 1)
        val looksLikeStreamingFormula = '\n' !in tail && tail.any {
            it == '\\' || it == '^' || it == '_' || it == '{' || it == '[' || it == '='
        }
        return if (looksLikeStreamingFormula) -1 else index + 1
    }

    private fun String.endsWithUnescapedDoubleDollar(): Boolean {
        val trimmed = trimEnd(' ', '\t', '\r')
        if (trimmed.length < 2 || !trimmed.endsWith("$$") || trimmed.endsWith("$$$")) return false
        var backslashes = 0
        var cursor = trimmed.length - 3
        while (cursor >= 0 && trimmed[cursor] == '\\') {
            backslashes += 1
            cursor -= 1
        }
        return backslashes % 2 == 0
    }

    private fun Char?.isAsciiWordOrDollar(): Boolean =
        this != null && (this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9' || this == '_' || this == '$')
}
