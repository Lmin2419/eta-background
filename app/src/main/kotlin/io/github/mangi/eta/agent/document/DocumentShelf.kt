package io.github.mangi.eta.agent.document

import java.io.FilterInputStream
import android.content.Context
import io.github.mangi.eta.agent.device.BoundedFileCopy
import io.github.mangi.eta.agent.model.AgentFileReference
import io.github.mangi.eta.agent.model.AgentFileReferenceKind
import java.io.File
import java.io.InputStream
import java.util.UUID

/** Only snapshots created by the picker can acquire a conversation owner. No caller supplies a filesystem path. */
internal object DocumentShelf {
    const val PREFIX = "/attachments/"
    private val name = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.[a-z0-9]{1,12}")
    fun alias(path: String): String? = path.removePrefix(PREFIX).takeIf { path.startsWith(PREFIX) && name.matches(it) }
    private fun directory(context: Context) = File(context.cacheDir, "chat-documents38")
    private fun file(context: Context, path: String): File {
        val id = alias(path) ?: reject(DocumentFailure.Unavailable)
        val dir = directory(context)
        val target = File(dir, id)
        if (dir.canonicalFile.parentFile != context.cacheDir.canonicalFile || target.canonicalFile != File(dir.canonicalFile, id))
            reject(DocumentFailure.Unsafe)
        return target
    }

    fun allocate(label: String): AgentFileReference {
        val clean = label.substringAfterLast('/').substringAfterLast('\\').filterNot { it.isISOControl() }.trim().take(240)
        val ext = clean.substringAfterLast('.', "").lowercase()
        val suffix = ext.takeIf { Regex("[a-z0-9]{1,12}").matches(it) } ?: "bin"
        return AgentFileReference(clean.ifBlank { "file.bin" }, "$PREFIX${UUID.randomUUID()}.$suffix", AgentFileReferenceKind.File)
    }

    fun copy(context: Context, ref: AgentFileReference, input: InputStream, size: Long?, progress: ReadingProgress = { _, _ -> }) {
        val target = file(context, ref.absolutePath)
        if (size != null && size > DocumentReader.MAX_BYTES) reject(DocumentFailure.TooLarge)
        val dir = target.parentFile ?: reject(DocumentFailure.Unavailable)
        if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) reject(DocumentFailure.Unavailable)
        val temp = File.createTempFile("pick-", ".part", dir)
        try {
            val source = object : FilterInputStream(input) {
                private var seen = 0L
                override fun read(buffer: ByteArray, off: Int, len: Int): Int {
                    val n = super.read(buffer, off, len)
                    if (n > 0) {
                        seen += n
                        if (seen > DocumentReader.MAX_BYTES) reject(DocumentFailure.TooLarge)
                        progress(seen, size ?: 0L)
                    }
                    return n
                }
            }
            temp.outputStream().use {
                BoundedFileCopy.copyWithStorageReserve(source, it, dir, size ?: -1L)
            }
            if (target.exists() || !temp.renameTo(target)) reject(DocumentFailure.Unavailable)
        } finally {
            temp.delete()
        }
    }

    fun snapshot(context: Context, path: String): File =
        file(context, path).takeIf { it.isFile } ?: reject(DocumentFailure.Unavailable)

    // Local provenance is separate from model-authored text. The owner check must
    // precede every lookup, even when the draft is restored in another conversation.
    private fun source(target: File) = File(target.parentFile, target.name + ".source")

    fun rememberSource(context: Context, ref: AgentFileReference, sourcePath: String) {
        val target = snapshot(context, ref.absolutePath)
        val local = source(target)
        if (!owner(target).exists() && local.createNewFile()) local.writeText(sourcePath)
    }

    fun original(context: Context, path: String, conversationId: String): String? {
        if (!owns(context, path, conversationId)) return null
        val target = file(context, path)
        val local = source(target)
        if (local.canonicalFile != File(target.canonicalFile.parentFile, local.name) ||
            !local.isFile || local.length() !in 1..4096) return null
        return local.readText().takeIf { it.startsWith('/') && it.none(Char::isISOControl) }
    }

    private fun owner(target: File) = File(target.parentFile, target.name + ".owner")

    @Synchronized
    fun grant(context: Context, ref: AgentFileReference, conversationId: String) {
        if (conversationId.isBlank() || ref.kind != AgentFileReferenceKind.File) reject(DocumentFailure.Unavailable)
        val target = snapshot(context, ref.absolutePath)
        val owner = owner(target)
        if (owner.createNewFile()) owner.writeText(conversationId)
        if (!owns(context, ref.absolutePath, conversationId)) reject(DocumentFailure.Unavailable)
    }

    fun owns(context: Context, path: String, conversationId: String): Boolean {
        if (conversationId.isBlank() || alias(path) == null) return false
        val target = file(context, path)
        val grant = owner(target)
        return target.isFile && grant.isFile && grant.canonicalFile == File(target.canonicalFile.parentFile, grant.name) &&
            grant.length() in 1..1024 && grant.readText() == conversationId
    }

    fun available(context: Context, conversationId: String): Boolean =
        directory(context).list()?.any { name -> alias(PREFIX + name) != null && owns(context, PREFIX + name, conversationId) } == true

    fun discardDraft(context: Context, ref: AgentFileReference) {
        if (alias(ref.absolutePath) == null) return
        val target = file(context, ref.absolutePath)
        if (!owner(target).exists()) {
            source(target).delete()
            target.delete()
        }
    }
}
