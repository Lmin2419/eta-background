package io.github.mangi.eta.agent.document

import java.util.concurrent.CancellationException
import java.util.zip.CRC32
import java.util.zip.ZipFile

/** Check the directory and the bytes actually returned, including parts not selected for display. Never extract paths. */
internal object OfficeLimits {
    const val MAX_ENTRIES = 5000
    const val MAX_EXPANDED = 200L * 1024 * 1024

    fun verify(archive: ZipFile, progress: ReadingProgress, limit: Long = MAX_EXPANDED) {
        if (archive.size() > MAX_ENTRIES) reject(DocumentFailure.TooLarge)
        val names = hashSetOf<String>()
        var total = 0L
        for (part in archive.entries().asSequence()) {
            if (part.size !in 0L..(limit - total)) reject(DocumentFailure.TooLarge)
            val name = part.name
            if (name.length > 1024 || name.isEmpty() || name.startsWith('/') || '\\' in name || ':' in name ||
                name.any { it.isISOControl() } || !names.add(name) ||
                name.removeSuffix("/").split('/').any { it == "." || it == ".." || it.isEmpty() }) reject(DocumentFailure.Unsafe)
            total += part.size
        }
        var expanded = 0L
        val buffer = ByteArray(32 * 1024)
        progress(0, total)
        for (part in archive.entries().asSequence()) {
            val crc = CRC32()
            val xml = if (part.name.endsWith(".xml", true) || part.name.endsWith(".rels", true)) MarkupGuard() else null
            var bytes = 0L
            archive.getInputStream(part).use { input ->
                while (true) {
                    if (Thread.currentThread().isInterrupted) throw CancellationException()
                    val count = input.read(buffer)
                    if (count < 0) break
                    bytes += count
                    expanded += count
                    if (expanded > limit || bytes > part.size) reject(DocumentFailure.TooLarge)
                    crc.update(buffer, 0, count)
                    xml?.check(buffer, count)
                    progress(expanded, total)
                }
            }
            if (bytes != part.size || crc.value != part.crc) reject(DocumentFailure.Invalid)
        }
    }

    // Check before the XML parser allocates token buffers. Skip UTF-16 zero bytes while matching keywords.
    private class MarkupGuard {
        private var token = 0
        private var doc = 0
        private var entity = 0
        fun check(buffer: ByteArray, n: Int) {
            for (i in 0 until n) {
                val c = buffer[i].toInt().toChar()
                if (c == '\u0000') continue
                if (c == '<' || c == '>') token = 0 else if (++token > 1_048_576) reject(DocumentFailure.TooLarge)
                doc = if (c == "<!DOCTYPE"[doc]) doc + 1 else if (c == '<') 1 else 0
                entity = if (c == "<!ENTITY"[entity]) entity + 1 else if (c == '<') 1 else 0
                if (doc == 9 || entity == 8) reject(DocumentFailure.Unsafe)
            }
        }
    }
}
