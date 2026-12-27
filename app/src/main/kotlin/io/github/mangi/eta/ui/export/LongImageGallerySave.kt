package io.github.mangi.eta.ui.export

import io.github.mangi.eta.core.compat.readAtMost
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.CancellationException

/**
 * Only an explicitly clicked Save action may invoke this process. It copies the already-rendered
 * private preview pages; it never renders or fetches another file, uploads, or shares anything.
 *
 * All pages are written pending before publication. A failed/cancelled attempt removes only the
 * rows it created; failure to clean up is reported rather than represented as successful rollback.
 */
internal object LongImageGallerySave {
    const val MAX_BYTES = 32L * 1024 * 1024
    private const val MAX_PAGES = 300
    sealed interface Outcome {
        data class Saved(val pages: Int) : Outcome
        data class Cancelled(val cleanupComplete: Boolean) : Outcome
        data class Failed(val cleanupComplete: Boolean) : Outcome
    }

    interface Destination<T> {
        fun insertPending(page: Int): T
        fun open(target: T): OutputStream
        fun publish(targets: List<T>)
        fun remove(target: T): Boolean
    }

    // Contract matches LongImagePreviewStage in the integration branch. Do not accept caller paths
    // outside app-private preview storage or infer paths from titles/URLs.
    private fun validated(cacheDir: File, files: List<File>): List<File> {
        if (files.isEmpty() || files.size > MAX_PAGES) throw IOException("Invalid preview")
        val root = File(cacheDir.canonicalFile, "conversation-long-image-preview")
        if (root.canonicalFile != root) throw IOException("Invalid preview root")
        val directory = files.first().parentFile?.canonicalFile ?: throw IOException("Invalid preview")
        if (directory.parentFile != root || !directory.name.startsWith("preview39-")) throw IOException("Invalid preview")
        var total = 0L
        return files.mapIndexed { index, file ->
            val canonical = file.canonicalFile
            if (canonical != File(directory, "page-${index + 1}.png") || !canonical.isFile ||
                canonical.length() <= 8L || canonical.length() > MAX_BYTES - total) throw IOException("Invalid preview")
            total += canonical.length()
            canonical
        }
    }

    fun <T> save(
        cacheDir: File,
        files: List<File>,
        destination: Destination<T>,
        cancelled: () -> Boolean = { false },
    ): Outcome {
        val pending = mutableListOf<T>()
        fun check() { if (cancelled()) throw CancellationException() }
        fun cleanup(): Boolean {
            var complete = true
            pending.asReversed().forEach { target ->
                try { if (!destination.remove(target)) complete = false }
                catch (_: Exception) { complete = false }
            }
            return complete
        }
        return try {
            check()
            val pages = validated(cacheDir, files)
            val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
            var remaining = MAX_BYTES
            pages.forEachIndexed { index, file ->
                check()
                val expected = file.length()
                file.inputStream().buffered().use { input ->
                    val prefix = input.readAtMost(8)
                    if (!prefix.contentEquals(pngHeader)) throw IOException("Invalid PNG")
                    val target = destination.insertPending(index + 1)
                    pending.add(target)
                    destination.open(target).use { output ->
                        output.write(prefix)
                        var copied = prefix.size.toLong()
                        val buffer = ByteArray(8192)
                        while (true) {
                            check()
                            val size = input.read(buffer)
                            if (size < 0) break
                            copied += size
                            if (copied > expected || copied > remaining) throw IOException("Preview changed")
                            output.write(buffer, 0, size)
                        }
                        if (copied != expected || copied > remaining) throw IOException("Incomplete copy")
                        remaining -= copied
                    }
                }
            }
            check()
            // Commit boundary: no cancellation check after a successful publication. A cancel
            // racing with this synchronous step must not turn a completed save into "cancelled".
            destination.publish(pending.toList())
            Outcome.Saved(pending.size)
        } catch (_: CancellationException) {
            Outcome.Cancelled(cleanup())
        } catch (_: Exception) {
            Outcome.Failed(cleanup())
        } catch (fatal: Error) {
            cleanup()
            throw fatal
        }
    }
}
