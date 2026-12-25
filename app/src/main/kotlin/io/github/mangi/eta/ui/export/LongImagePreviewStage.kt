package io.github.mangi.eta.ui.export

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.UUID

/** App-private temporary preview only. No external path, publication or network operation. */
internal object LongImagePreviewStage {
    const val MAX_BYTES = 32L * 1024 * 1024
    class Result internal constructor(private val directory: File, val files: List<File>) : Closeable {
        override fun close() { directory.deleteRecursively() }
    }

    @Synchronized
    fun prepare(
        cacheDir: File,
        blocks: List<ConversationLongImage.Block>,
        labels: ConversationLongImage.Labels,
        palette: ConversationLongImage.Palette,
        cancelled: () -> Boolean = { false },
        byteLimit: Long = MAX_BYTES,
    ): Result {
        require(byteLimit in 1L..MAX_BYTES)
        val root = File(cacheDir, "conversation-long-image-preview")
        if (!root.isDirectory && !root.mkdirs()) throw IOException("Preview directory unavailable")
        var bytes = root.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val directory = File(root, "preview39-${UUID.randomUUID()}")
        if (bytes >= byteLimit || !directory.mkdir()) throw IOException("Preview storage unavailable")
        val files = mutableListOf<File>()
        try {
            val pages = ConversationLongImage.render("", blocks, labels, palette,
                ConversationLongImage.LayoutStyle.ARTICLE, width = 1080, maxHeight = ConversationLongImage.MAX_PAGE_HEIGHT,
                cancelled = cancelled) { page ->
                val file = File(directory, "page-${page.number}.png")
                files.add(file)
                val sink = file.outputStream()
                object : OutputStream() {
                    fun reserve(count: Int) {
                        if (cancelled()) throw IOException("Preview cancelled")
                        if (count.toLong() > byteLimit - bytes) throw IOException("Preview storage limit")
                        bytes += count
                    }
                    override fun write(value: Int) { reserve(1); sink.write(value) }
                    override fun write(buffer: ByteArray, offset: Int, length: Int) {
                        reserve(length); sink.write(buffer, offset, length)
                    }
                    override fun close() = sink.close()
                }
            }
            if (cancelled() || pages.isEmpty() || pages.size != files.size ||
                files.any { !it.isFile || it.length() == 0L }) throw IOException("Incomplete preview")
            return Result(directory, files.toList())
        } catch (failure: Throwable) {
            directory.deleteRecursively()
            throw failure
        }
    }
}
