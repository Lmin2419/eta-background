package io.github.mangi.eta.ui.screens.desktop

/** Bound the amount of monospaced text measured per lazy row, including logs with no newlines. */
internal fun desktopOutputBlocks(text: String): List<String> {
    if (text.isEmpty()) return listOf("")
    return buildList {
        var start = 0
        while (start < text.length) {
            var end = start
            var lines = 0
            while (end < text.length && end - start < 4096 && lines < 48) {
                if (text[end++] == '\n') lines++
            }
            if (end < text.length && text[end - 1].isHighSurrogate() && text[end].isLowSurrogate()) end++
            add(text.substring(start, end))
            start = end
        }
    }
}
