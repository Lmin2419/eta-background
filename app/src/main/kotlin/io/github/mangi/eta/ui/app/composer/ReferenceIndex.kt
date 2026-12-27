package io.github.mangi.eta.ui.app.composer

/** 每次打开 @ 只分组一次。没展开的组查到第六项（说明还有更多）就停。 */
internal class ReferenceIndex(choices: List<ReferenceChoice>) {
    private val groups = choices.groupBy { it.kind }
    private val small = choices.size <= 4096 && choices.sumOf { it.title.length.toLong() + it.alias.length } <= 96 * 1024

    /** 限制同步扫描的字符量。长记忆、长路径或展开后的全量查询仍交给后台。 */
    fun immediate(query: String, expanded: Set<ReferenceKind>) =
        expanded.isEmpty() && (query.isBlank() || (small && query.length <= 2 && query.all { it.code >= 0x3000 }))

    fun search(query: String, expanded: Set<ReferenceKind>): List<Section> {
        val needle = query.trim()
        val simple = needle.length == 1 && needle[0].code in 0x4e00..0x9fff
        return groups.mapNotNull { (kind, rows) ->
            val limit = if (kind in expanded) Int.MAX_VALUE else PREVIEW
            val visible = ArrayList<ReferenceChoice>(minOf(limit, rows.size))
            for (row in rows) {
                if (needle.isNotEmpty() && !row.title.contains(needle, ignoreCase = !simple) &&
                    !row.alias.contains(needle, ignoreCase = !simple)) continue
                if (visible.size == limit) return@mapNotNull Section(kind, visible, true)
                visible.add(row)
            }
            if (visible.isEmpty()) null else Section(kind, visible, false)
        }
    }

    data class Section(val kind: ReferenceKind, val rows: List<ReferenceChoice>, val more: Boolean)
    private companion object { const val PREVIEW = 5 }
}
