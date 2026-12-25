package io.github.mangi.eta.ui.markdown

/** Preserve useful space for the moving columns even on a narrow cover display. */
internal fun tableColumnWidths(natural: IntArray, viewport: Int, minimum: Int, maximum: Int): IntArray {
    require(natural.isNotEmpty() && viewport >= 0)
    val widths = IntArray(natural.size) { natural[it].coerceIn(minimum, maximum) }
    if (widths.size == 1) return intArrayOf(viewport)
    if (widths.sum() > viewport) {
        widths[0] = minOf(widths.first(), maxOf(1, viewport * 2 / 5))
    }
    val total = widths.sum()
    if (total == 0 || total >= viewport) return widths
    var assigned = 0
    for (i in widths.indices) {
        val share = if (i == widths.lastIndex) viewport - assigned
            else (viewport.toLong() * widths[i] / total).toInt()
        widths[i] = share
        assigned += share
    }
    return widths
}

private val numberAndUnit = Regex("""[+−-]?[¥￥$€£]?\s*\d[\d,.]*(?:\s*(?:[%％]|[a-zA-Z]+|元|万|亿|个|分钟|小时|天|秒|公里))?""")
internal fun numericCell(value: String): Boolean = numberAndUnit.matches(value.trim())
