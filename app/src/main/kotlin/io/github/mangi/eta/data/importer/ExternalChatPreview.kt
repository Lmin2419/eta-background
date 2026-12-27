package io.github.mangi.eta.data.importer

import java.io.IOException
import java.util.zip.ZipFile
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.util.concurrent.CancellationException

/**
 * Freeze the explicitly selected stream in app-private storage, then fully validate it before
 * exposing a preview. A second pass only reads the frozen file, never a changed document provider.
 * Callers own lifecycle and must close on dismissal. No database or model access here.
 */
internal class ExternalChatPreview private constructor(
    private val staged: File,
    private val limits: ExternalChatReader.Limits,
    val items: List<Item>,
    /** 太长或结构不对、读不出来的对话数。 */
    val unreadable: Int = 0,
) : Closeable {
    data class Key(val source: ExternalChatReader.Source, val id: String)
    data class Item(val key: Key, val title: String, val createdAt: Long?, val updatedAt: Long?, val messageCount: Int)
    data class Receipt(val imported: Int, val skipped: Int, val cancelled: Boolean)

    private var closed = false
    private var applied = false

    /**
     * Explicitly selected keys only. Writer must commit each chat atomically, never execute its text,
     * and return true only after durable insertion (false for an already imported stable identity).
     * This method is synchronous, intended for a single worker thread, and does not own DB semantics.
     */
    fun applySelection(
        selected: Set<Key>,
        check: () -> Unit = {},
        writeOne: (ExternalChatReader.Chat) -> Boolean,
    ): Receipt {
        kotlin.check(!closed && !applied)
        val keys = items.mapTo(HashSet()) { it.key }
        require(keys.containsAll(selected))
        applied = true
        var imported = 0
        var skipped = 0
        try {
            if (selected.isNotEmpty()) staged.inputStream().buffered().use { input ->
                ExternalChatReader.read(input, limits, check) { chat ->
                    if (Key(chat.source, chat.id) in selected) {
                        check()
                        if (writeOne(chat)) imported++ else skipped++
                    }
                }
            }
            return Receipt(imported, skipped, false)
        } catch (_: CancellationException) {
            return Receipt(imported, skipped, true)
        } finally {
            close()
        }
    }

    override fun close() {
        if (!closed) {
            closed = true
            staged.delete()
        }
    }

    companion object {
        /** [directory] is supplied by the app as private cache; never use shared storage. */
        fun stage(
            directory: File,
            input: InputStream,
            limits: ExternalChatReader.Limits = ExternalChatReader.Limits(),
            check: () -> Unit = {},
        ): ExternalChatPreview {
            require(directory.isDirectory)
            val file = File.createTempFile("external-chat-", ".private", directory)
            try {
                file.outputStream().buffered().use { output ->
                    val buffer = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        check()
                        val size = input.read(buffer)
                        if (size < 0) break
                        total += size
                        if (total > limits.bytes) throw ExternalChatReader.Rejected(ExternalChatReader.Problem.LIMIT)
                        output.write(buffer, 0, size)
                    }
                }
                // A streaming ZIP reader can see valid local entries even when the archive
                // has lost its central directory. Validate the frozen archive before previewing.
                val isZip = file.inputStream().use { raw -> raw.read() == 80 && raw.read() == 75 }
                if (isZip) {
                    try {
                        ZipFile(file).use { archive ->
                            if (archive.size() > limits.entries) {
                                throw ExternalChatReader.Rejected(ExternalChatReader.Problem.LIMIT)
                            }
                        }
                    } catch (failure: IOException) {
                        throw ExternalChatReader.invalid(failure)
                    }
                }
                val items = ArrayList<Item>()
                val unreadable = file.inputStream().buffered().use { frozen ->
                    ExternalChatReader.read(frozen, limits, check) { chat ->
                        items.add(Item(Key(chat.source, chat.id), chat.title, chat.createdAt, chat.updatedAt, chat.messages.size))
                    }
                }
                return ExternalChatPreview(file, limits, items.toList(), unreadable)
            } catch (failure: Throwable) {
                file.delete()
                throw failure
            }
        }
    }
}
