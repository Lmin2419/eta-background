package io.github.mangi.eta.ui.artifact

import io.github.mangi.eta.R

/** Only explicit fenced formats become cards. Never inspect the clipboard or load a URL. */
internal enum class ArtifactType(val label: Int) {
    HTML(R.string.artifact_html), SVG(R.string.artifact_svg), CSV(R.string.artifact_csv), CHART(R.string.artifact_chart)
}

internal data class Artifact(val type: ArtifactType, val body: String, val title: String, val complete: Boolean) {
    companion object {
        private val heading = Regex("""<title\b[^>]*>([^<]{1,180})</title\s*>""", RegexOption.IGNORE_CASE)
        private val html = Regex("""^\s*(?:<!doctype\s+html\s*>\s*)?<html(?:\s|>)""", RegexOption.IGNORE_CASE)
        fun read(language: String?, body: String, streaming: Boolean): Artifact? {
            if (body.isBlank() || body.length > 320_000) return null
            val type = when (language?.trim()?.lowercase()) {
                "html", "htm" -> ArtifactType.HTML
                "svg" -> ArtifactType.SVG
                "csv", "tsv" -> ArtifactType.CSV
                "chart" -> ArtifactType.CHART
                else -> return null
            }
            // A tab can represent an empty outer cell. Only skip empty lines when sampling a table.
            val value = if (type == ArtifactType.CSV) body.trim('\r', '\n') else body.trim()
            val ready = when (type) {
                ArtifactType.HTML -> html.containsMatchIn(value) && value.endsWith("</html>", true)
                ArtifactType.SVG -> value.startsWith("<svg", true) && value.getOrNull(4) in listOf(' ', '>', '\n', '\t') &&
                    value.endsWith("</svg>", true)
                ArtifactType.CSV -> value.lineSequence().take(9).count() >= 9 && value.lineSequence().take(9).all { ',' in it || '\t' in it }
                ArtifactType.CHART -> Chart.parse(value, "") != null
            }
            if (!ready && !streaming) return null
            val title = if (type == ArtifactType.CHART) Chart.parse(value, "")?.title.orEmpty() else if (type == ArtifactType.CSV) value.lineSequence().first().take(64)
                else heading.find(value)?.groupValues?.get(1).orEmpty().trim().take(64)
            return Artifact(type, if (type == ArtifactType.CSV) body else value, title, ready)
        }
    }
}
