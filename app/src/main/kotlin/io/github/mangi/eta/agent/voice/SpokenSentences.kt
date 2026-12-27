package io.github.mangi.eta.agent.voice

import io.github.mangi.eta.R
import io.github.mangi.eta.core.AppStrings

internal data class SpokenSentence(val text: String, val start: Int, val end: Int)

/**
 * 只提交完整句。位置用原文 UTF-16 下标记录，以便回答变长后仍能对上。
 * 未闭合的代码块、行内代码、链接和表格留到下一批再判，避免把内容先念出去。
 */
internal class SpokenSentences {
    private var previous = ""
    private var offset = 0
    private var done = false
    private var fence = ""
    private var table = false
    private var indented = false

    fun feed(source: String, final: Boolean): List<SpokenSentence> {
        if (done) return emptyList()
        if (!source.regionMatches(0, previous, 0, offset) || source.length > LIMIT) {
            done = true // 模型重写了已经读过的部分，不能从头拼接或重播。
            return emptyList()
        }
        previous = source
        done = final
        return buildList {
            while (offset < source.length) {
                val lineEnd = source.indexOf('\n', offset).takeIf { it >= 0 } ?: source.length
                val complete = lineEnd < source.length || final
                val next = minOf(lineEnd + 1, source.length)
                val line = source.substring(offset, lineEnd)
                val left = line.trimStart()
                val beginning = offset == 0 || source[offset - 1] == '\n'
                fun emit(speech: String, end: Int) {
                    if (speech.isNotBlank()) add(SpokenSentence(speech, offset, end))
                    offset = end
                }
                if (fence.isNotEmpty()) {
                    if (!complete) break
                    if (left.startsWith(fence) && left.trimEnd().all { it == fence.first() }) fence = ""
                    offset = next
                    continue
                }
                if (beginning && (left.startsWith("```") || left.startsWith("~~~"))) {
                    if (!complete) break
                    fence = left.takeWhile { it == left.first() }
                    emit(codeNotice(), next)
                    continue
                }
                if (beginning && (line.startsWith("    ") || line.startsWith('\t'))) {
                    if (!complete) break
                    emit(if (indented) "" else codeNotice(), next)
                    indented = true
                    continue
                }
                indented = false
                if (line.contains('|')) {
                    if (!complete) break
                    val following = source.substring(next).substringBefore('\n')
                    if (!table && !final && !source.substring(next).contains('\n')) break
                    val isTable = table || following.contains('|') && following.all { it in "-|: \t\r" }
                    if (isTable) {
                        emit(if (table) "" else AppStrings.get(R.string.voice_interruption_table, "给你列了张表。"), next)
                        table = true
                        continue
                    }
                }
                table = false
                var i = offset
                val text = StringBuilder()
                var blocked = false
                while (i < lineEnd) {
                    val ch = source[i]
                    val code = ch == '`'
                    val url = source.startsWith("https://", i, true) || source.startsWith("http://", i, true) ||
                        source.startsWith("www.", i, true)
                    if (code || url || ch == '[' || ch == '<') {
                        val end = when {
                            code -> {
                                var j = i + 1
                                while (j < lineEnd && source[j] == '`') j++
                                val close = source.indexOf(source.substring(i, j), j)
                                if (close < 0) -1 else close + (j - i)
                            }
                            ch == '[' -> {
                                val label = source.indexOf(']', i + 1)
                                when {
                                    label < 0 -> -1
                                    source.getOrNull(label + 1) == '(' -> source.indexOf(')', label + 2).let { if (it < 0) -1 else it + 1 }
                                    source.getOrNull(label + 1) == '[' -> source.indexOf(']', label + 2).let { if (it < 0) -1 else it + 1 }
                                    else -> label + 1
                                }
                            }
                            ch == '<' -> source.indexOf('>', i + 1).let { if (it < 0) -1 else it + 1 }
                            else -> {
                                var j = i + 1
                                while (j < lineEnd && !source[j].isWhitespace() && source[j] !in "，。！？；、）＞") j++
                                if (j == lineEnd && !complete) -1 else j
                            }
                        }
                        if (end < 0 && !complete) { blocked = true; break }
                        text.append(if (code) codeNotice() else AppStrings.get(R.string.voice_interruption_link, "附上了链接。"))
                        i = if (end < 0) lineEnd else end.coerceAtMost(lineEnd)
                    } else {
                        text.append(ch)
                        i++
                        if (ch in "。！？!?" || ch == '.' && source.getOrNull(i)?.isWhitespace() == true) break
                    }
                }
                if (blocked || i == lineEnd && !complete && text.lastOrNull() !in listOf('。','！','？','!','?')) break
                emit(SpeechText.readable(text.toString()), if (i == lineEnd) next else i)
            }
        }
    }

    private fun codeNotice() = AppStrings.get(R.string.voice_interruption_code, "写好了一段代码。")

    private companion object { const val LIMIT = 30_000 }
}
