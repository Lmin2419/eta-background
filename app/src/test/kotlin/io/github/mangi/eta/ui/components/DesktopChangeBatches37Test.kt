package io.github.mangi.eta.ui.components

import org.junit.Assert.*
import org.junit.Test

class DesktopChangeBatches37Test {
    @Test fun eachBatchKeepsAbsoluteDiffIndicesAndHandlesShortLastPage() {
        for (size in listOf(0, 1, 39, 40, 41, 999, 1000)) {
            val files = List(size) { "src/$it.kt" }
            val shown = mutableListOf<String>()
            var limit = 0
            repeat((size + 39) / 40) {
                val last = limit
                limit = nextFileLimit(limit, size)
                assertEquals(minOf(last + 40, size), limit)
                for (index in last until limit) shown.add(files[index])
            }
            assertEquals(files, shown)
            assertEquals(size, nextFileLimit(limit, size))
        }
    }
}
