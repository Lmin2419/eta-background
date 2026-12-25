package io.github.mangi.eta.data.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import io.github.mangi.eta.agent.imagegen.GeneratedImageStore
import io.github.mangi.eta.ui.artifact.ArtifactType
import io.github.mangi.eta.ui.artifact.Chart
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal sealed interface LibraryPreview {
    data class Plot(val chart: Chart) : LibraryPreview
    data class Rows(val cells: List<List<String>>) : LibraryPreview
    data class Photo(val bitmap: Bitmap, val source: String) : LibraryPreview
    data object LocalFile : LibraryPreview
    data object ExternalFile : LibraryPreview
    data object OpenOriginal : LibraryPreview
    data object Missing : LibraryPreview
}

/** One preview at a time. Only generated image pixels are cached; index, cards and exports remain separate. */
internal class LibraryPreviewLoader(
    private val context: Context,
    private val repository: LibraryRepository,
    private val cache: File = File(context.cacheDir, "artifact-library-thumbs"),
) {
    private val mutex = Mutex()
    suspend fun load(entry: LibraryEntry, other: String): LibraryPreview = mutex.withLock {
        withContext(Dispatchers.IO) {
            when (val source = repository.original(entry, entry.latest)) {
                is LibraryOriginal.Card -> when (source.artifact.type) {
                    ArtifactType.CHART -> Chart.parse(source.artifact.body, other)?.let { LibraryPreview.Plot(it) }
                        ?: LibraryPreview.Missing
                    ArtifactType.CSV -> LibraryPreview.Rows(tableSample(source.artifact.body))
                    // The existing interactive viewer runs in :artifact. Do not instantiate
                    // an untrusted WebView in the main process to make a thumbnail.
                    else -> LibraryPreview.OpenOriginal
                }
                is LibraryOriginal.Image -> {
                    val file = File(source.item.filePath)
                    if (file.nameWithoutExtension != source.item.id || !GeneratedImageStore.isManagedGeneratedFile(context, file)) {
                        discard(entry)
                        LibraryPreview.Missing
                    } else thumbnail(entry, file)?.let { LibraryPreview.Photo(it, file.absolutePath) } ?: LibraryPreview.Missing
                }
                is LibraryOriginal.WrittenFile -> {
                    val payload = source.payload
                    if (payload.environment != "android" || !payload.path.startsWith('/')) LibraryPreview.ExternalFile
                    else if (File(payload.path).isFile) LibraryPreview.LocalFile else LibraryPreview.Missing
                }
                null -> {
                    discard(entry)
                    LibraryPreview.Missing
                }
            }
        }
    }

    private fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.encodeToByteArray()).joinToString("") { "%02x".format(it) }

    private fun prefix(entry: LibraryEntry) = digest(entry.conversationId + ":" +
        entry.latest.messageId + ":" + entry.latest.slot)

    private fun discard(entry: LibraryEntry) {
        val prefix = prefix(entry) + "-"
        cache.listFiles()?.filter { it.isFile && it.name.startsWith(prefix) }?.forEach { it.delete() }
    }

    /** Cache pixels belong to live source references, not separate library copies. */
    suspend fun retainActive(entries: List<LibraryEntry>) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val active = entries.filter { it.kind == LibraryKind.IMAGE }.mapTo(HashSet()) { prefix(it) }
            cache.listFiles()?.filter { it.isFile && it.name.endsWith(".png") && it.name.substringBefore('-') !in active }
                ?.forEach { it.delete() }
        }
    }

    private fun thumbnail(entry: LibraryEntry, source: File): Bitmap? {
        val key = prefix(entry) + "-" + digest("${source.absolutePath}:${source.length()}:${source.lastModified()}")
        val target = File(cache, "$key.png")
        if (target.isFile) {
            val cachedBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(target.path, cachedBounds)
            if (cachedBounds.outWidth in 1..384 && cachedBounds.outHeight in 1..384) {
                BitmapFactory.decodeFile(target.path)?.let { target.setLastModified(System.currentTimeMillis()); return it }
            }
            target.delete()
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while ((maxOf(bounds.outWidth, bounds.outHeight).toLong() + sample - 1) / sample > 384) sample *= 2
        val result = BitmapFactory.decodeFile(source.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        runCatching {
            if (!cache.exists()) check(cache.mkdirs())
            discard(entry)
            val staged = File.createTempFile("thumb-", ".tmp", cache)
            try {
                staged.outputStream().use { check(result.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                check(staged.renameTo(target))
            } finally { staged.delete() }
            val files = cache.listFiles()?.filter { it.isFile && it.name.endsWith(".png") }.orEmpty()
            var bytes = files.sumOf { it.length() }
            for (file in files.sortedBy { it.lastModified() }) {
                if (bytes <= MAX_CACHE_BYTES) break
                val length = file.length()
                if (file.delete()) bytes -= length
            }
        }
        return result
    }

    companion object { private const val MAX_CACHE_BYTES = 16L * 1024L * 1024L }
}

/** A bounded CSV/TSV preview preserves quoted delimiters, quotes and embedded newlines. */
internal fun tableSample(body: String, rows: Int = 4, columns: Int = 3): List<List<String>> {
    require(rows > 0 && columns > 0)
    val header = body.lineSequence().firstOrNull().orEmpty()
    var inQuote = false
    val separator = if (header.any { c -> if (c == '"') inQuote = !inQuote; c == '\t' && !inQuote }) '\t' else ','
    val result = mutableListOf<List<String>>()
    val cells = mutableListOf<String>()
    val cell = StringBuilder()
    var field = 0
    var quoted = false
    var i = 0
    fun endCell() {
        if (field < columns) cells += cell.toString()
        field++
        cell.setLength(0)
    }
    fun endRow() {
        endCell()
        result += cells.toList()
        cells.clear()
        field = 0
    }
    while (i < body.length && result.size < rows) {
        val c = body[i++]
        when {
            c == '"' && quoted && body.getOrNull(i) == '"' -> { if (cell.length < 72) cell.append('"'); i++ }
            c == '"' -> quoted = !quoted
            !quoted && c == separator -> endCell()
            !quoted && c == '\n' -> endRow()
            !quoted && c == '\r' -> Unit
            field < columns && cell.length < 72 -> cell.append(c)
        }
    }
    if (result.size < rows && (cell.isNotEmpty() || field > 0)) endRow()
    return result
}
