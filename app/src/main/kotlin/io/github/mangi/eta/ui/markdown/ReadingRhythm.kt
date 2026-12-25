package io.github.mangi.eta.ui.markdown

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/** Keep the type-based rhythm at large font scales, with a section break of at least 24dp. */
internal fun Density.readingGap(previous: MarkdownBlock?, block: MarkdownBlock, tone: MarkdownTone): Dp {
    val gap = markdownBlockGap(previous, block, tone).toDp()
    return if (tone == MarkdownTone.Answer && block is MarkdownHeading &&
        previous != null && previous !is MarkdownHeading) maxOf(gap, 24.dp) else gap
}

private val unitSuffix = Regex("(?:[mkcµn]?m|[mk]?g|[mµn]?s|[kmMG]?Hz|[KMGT]?B|[mk]?W|[mM]?L|kg|km/h|°[CF]|dp|px|sp)(?![A-Za-z0-9])")
private val boundary = SpanStyle(letterSpacing = .25.em)
private fun Char.isHan() = this in '㐀'..'鿿'
private fun Char.isLatinOrDigit() = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9'

/** Use tracking instead of inserting spaces. Selection, links, math and reveal offsets stay intact. */
internal fun AnnotatedString.readableBoundaries(math: List<InlineMathSpec> = emptyList()): AnnotatedString {
    // Avoid a regex matcher for each digit of numbers, dates and list indices.
    if (length < 2) return this
    val source = text
    var result: AnnotatedString.Builder? = null
    val skip by lazy(LazyThreadSafetyMode.NONE) {
        BooleanArray(length).also { protected ->
            spanStyles.filter { it.item.fontFamily != null }.forEach { protected.fill(true, it.start, it.end) }
            math.forEach { protected.fill(true, it.rangeStart, it.rangeEnd) }
            getLinkAnnotations(0, length).forEach { protected.fill(true, it.start, it.end) }
        }
    }
    var previous = source[0]
    var previousHan = previous.isHan()
    for (i in 1 until length) {
        val left = previous
        val right = source[i]
        previous = right
        val leftHan = previousHan
        val rightHan = right.isHan()
        previousHan = rightHan
        if (leftHan && rightHan) continue
        if ((leftHan && right.isLatinOrDigit()) || (rightHan && left.isLatinOrDigit()) ||
            (left in '0'..'9' && right in "mkcµngsMGHzKTBWL°dp" && unitSuffix.matchesAt(source, i))) {
            if (skip[i] || skip[i - 1]) continue
            if (result == null) result = AnnotatedString.Builder(this)
            result.addStyle(boundary, i - 1, i)
        }
    }
    return result?.toAnnotatedString() ?: this
}
