package io.github.mangi.eta.agent.document

import androidx.core.net.toUri

/** A citation selects a place in one already granted snapshot, never an Android content URI or a disk path. */
internal data class DocumentCitation(
    val path: String,
    val selection: DocumentSelection = DocumentSelection(),
    val title: String? = null,
    val highlight: Boolean = true,
) {
    fun url(): String {
        val alias = DocumentShelf.alias(path) ?: reject(DocumentFailure.Unavailable)
        val builder = (ROOT + alias).toUri().buildUpon()
        if (selection.range == null) builder.appendQueryParameter("page", selection.page.toString())
        selection.sheet?.let { builder.appendQueryParameter("sheet", it) }
        selection.range?.let { builder.appendQueryParameter("range", it) }
        return builder.build().toString()
    }

    companion object {
        // Reserved .invalid origin identifies inline Markdown links intercepted inside the answer.
        const val ROOT = "https://files.pang.invalid/"
        fun parse(url: String): DocumentCitation? {
            if (url.length > 1024 || !url.startsWith(ROOT)) return null
            val uri = url.toUri()
            if (uri.fragment != null || uri.pathSegments.size != 1) return null
            val path = DocumentShelf.PREFIX + uri.pathSegments.single()
            if (DocumentShelf.alias(path) == null) return null
            val query = uri.queryParameterNames
            if (query.any { it !in setOf("page", "sheet", "range") || uri.getQueryParameters(it).size != 1 }) return null
            val page = (uri.getQueryParameter("page") ?: "1").toIntOrNull()?.takeIf { it in 1..50_000_000 } ?: return null
            val range = uri.getQueryParameter("range")
            if (range != null && runCatching { CellWindow.parse(range) }.isFailure) return null
            val sheet = uri.getQueryParameter("sheet")
            if (sheet != null && (sheet.length !in 1..128 || sheet.any(Char::isISOControl))) return null
            return DocumentCitation(path, DocumentSelection(page, sheet = sheet, range = range))
        }
    }
}
