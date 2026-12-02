package io.github.mangi.eta.core

import java.io.File

/** User-visible items and their bytes, excluding bookkeeping and in-flight writes. */
internal data class StorageUsage(val items: Int, val bytes: Long) {
    companion object {
        fun of(files: List<File>) = StorageUsage(files.size, files.sumOf { it.length() })
    }
}
