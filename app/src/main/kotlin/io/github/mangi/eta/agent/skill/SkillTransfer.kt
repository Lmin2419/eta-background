package io.github.mangi.eta.agent.skill

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal object SkillTransfer {
    private const val PREFIX = "etax://skill/v1#"
    const val MAX_LINK_BYTES = 12 * 1024
    const val MAX_LINK_LENGTH = MAX_LINK_BYTES / 3 * 4 + 16

    fun encode(bytes: ByteArray): String? = if (bytes.size in 1..MAX_LINK_BYTES)
        PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes) else null

    fun decode(text: String): ByteArray? {
        if (!text.startsWith(PREFIX) || text.length !in PREFIX.length + 1..MAX_LINK_LENGTH) return null
        val bytes = try { Base64.getUrlDecoder().decode(text.substring(PREFIX.length)) }
            catch (_: IllegalArgumentException) { return null }
        return bytes.takeIf { encode(it) == text }
    }

    /** Export the installed file tree under the same size limits used when importing it. */
    fun writeArchive(root: File, target: File, limits: SkillPackageLimits = SkillPackageLimits()) {
        if (Files.isSymbolicLink(root.toPath()) || !File(root, "SKILL.md").isFile) throw IOException("Invalid skill directory")
        var entries = 0
        var total = 0L
        val buffer = ByteArray(16 * 1024)
        ZipOutputStream(target.outputStream().buffered()).use { zip ->
            Files.walk(root.toPath()).use { paths ->
                val files = paths.iterator()
                while (files.hasNext()) {
                    val file = files.next()
                    if (file == root.toPath()) continue
                    val relative = root.toPath().relativize(file)
                    if (++entries > limits.maxEntries || relative.nameCount > limits.maxPathDepth ||
                        Files.isSymbolicLink(file)) throw IOException("Unsupported skill tree")
                    if (Files.isDirectory(file, LinkOption.NOFOLLOW_LINKS)) continue
                    if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw IOException("Unsupported entry")
                    val name = relative.joinToString("/") { it.toString() }
                    zip.putNextEntry(ZipEntry(name).apply { time = 0L })
                    Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS).use { input ->
                        var size = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            size += count
                            total += count
                            if (size > limits.maxSingleFileBytes || total > limits.maxExtractedBytes)
                                throw IOException("Skill archive too large")
                            zip.write(buffer, 0, count)
                        }
                    }
                    zip.closeEntry()
                    if (target.length() > limits.maxArchiveBytes) throw IOException("Skill archive too large")
                }
            }
        }
        if (target.length() > limits.maxArchiveBytes) throw IOException("Skill archive too large")
    }
}
