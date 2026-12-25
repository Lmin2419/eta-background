package io.github.mangi.eta.ui.artifact

import io.github.mangi.eta.ui.markdown.MarkdownTable

/** Use the parsed cells so escaped pipes, formatting and empty cells follow the visible table. */
internal fun MarkdownTable.asCsvArtifact(): Artifact {
    val csv = (sequenceOf(header) + rows.asSequence()).joinToString("\r\n") { row ->
        row.joinToString(",") { cell -> "\"" + cell.text.text.replace("\"", "\"\"") + "\"" }
    }
    val title = header.take(3).map { it.text.text }.filter { it.isNotBlank() }.joinToString(" · ").take(64)
    return Artifact(ArtifactType.CSV, csv, title, complete = true)
}
