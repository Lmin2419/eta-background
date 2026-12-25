package io.github.mangi.eta.ui.artifact

import org.json.JSONObject
import kotlin.math.abs

internal enum class ChartKind { BAR, LINE, AREA, SHARE, NUMBER }
internal data class Mark(val label: String, val value: Double)
internal data class Chart(val kind: ChartKind, val title: String, val points: List<Mark>) {
    companion object {
        // Same data powers the chart, accessible readout and table. No HTML is evaluated.
        fun parse(text: String, other: String): Chart? = runCatching {
            require(text.length <= 24_000)
            var depth = 0
            var quoted = false
            var escaped = false
            for (c in text) {
                if (quoted) {
                    if (escaped) escaped = false
                    else if (c == '\\') escaped = true
                    else if (c == '"') quoted = false
                    continue
                }
                if (c == '"') {
                    quoted = true
                    continue
                }
                if (c == '[' || c == '{') require(++depth <= 6)
                if (c == ']' || c == '}') require(--depth >= 0)
            }
            require(!quoted && depth == 0)
            val data = JSONObject(text)
            require(data.keys().asSequence().all { it in setOf("kind", "title", "data") })
            val kind = ChartKind.valueOf(data.getString("kind").uppercase())
            val rows = data.getJSONArray("data")
            require(rows.length() in 1..256 && (kind != ChartKind.NUMBER || rows.length() == 1))
            val marks = (0 until rows.length()).map {
                val pair = rows.getJSONArray(it)
                require(pair.length() == 2 && pair.get(0) is String && pair.get(1) is Number)
                val value = pair.getDouble(1)
                val name = pair.getString(0).trim()
                require(name.length in 1..80 && value.isFinite() && abs(value) <= 1e15)
                if (kind == ChartKind.SHARE) require(value >= 0)
                Mark(name, value)
            }
            if (kind == ChartKind.SHARE) require(marks.any { it.value > 0 })
            val displayed = if (marks.size <= 6 || kind == ChartKind.LINE || kind == ChartKind.AREA) marks
                else marks.take(5) + Mark(other, marks.drop(5).sumOf { it.value })
            Chart(kind, data.optString("title").take(80), displayed)
        }.getOrNull()
    }
}
