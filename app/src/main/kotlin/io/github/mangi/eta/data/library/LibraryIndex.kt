package io.github.mangi.eta.data.library

import android.content.Context
import androidx.core.util.AtomicFile
import io.github.mangi.eta.agent.imagegen.GeneratedImageActivityPayload
import io.github.mangi.eta.agent.imagegen.ImageGenToolCatalog
import io.github.mangi.eta.agent.terminal.FileActivityPayload
import io.github.mangi.eta.data.db.ConversationMessageEntity
import io.github.mangi.eta.data.db.ChunkedTextDao
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.ui.artifact.Artifact
import io.github.mangi.eta.ui.artifact.ArtifactType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser
import java.io.File

@Serializable
internal enum class LibraryKind { WEB, GRAPHIC, CHART, TABLE, IMAGE, FILE }

@Serializable
internal data class LibraryReference(
    val messageId: String,
    val sortIndex: Int,
    val slot: Int,
)

@Serializable
internal data class LibraryEntry(
    val conversationId: String,
    val kind: LibraryKind,
    val title: String,
    val time: Long,
    val versions: List<LibraryReference>,
) {
    val id: String get() = "$conversationId:${versions.first().messageId}:${versions.first().slot}"
    val latest: LibraryReference get() = versions.last()
}

internal sealed interface LibraryOriginal {
    data class Card(val artifact: Artifact) : LibraryOriginal
    data class Image(val item: GeneratedImageActivityPayload.GeneratedImageItem) : LibraryOriginal
    data class WrittenFile(val payload: FileActivityPayload) : LibraryOriginal
}

/** Interpret only completed explicit cards and successful structured tools. No text guessing or URL fetch. */
internal object LibraryMessageReader {
    const val MAX_CARD_MESSAGE = 660_000
    private val revise = Regex("调整|調整|改为|改為|改成|改一下|换成|換成|一点|一點|改回|上一版|上个版本|上個版本|修改|修订|修訂|revise|change the|make it", RegexOption.IGNORE_CASE)
    fun revisionRequest(row: ConversationMessageEntity) = row.type == "user" && revise.containsMatchIn(row.content.take(160))

    fun read(row: ConversationMessageEntity): List<LibraryOriginal> {
        if (row.type == "assistant" && row.renderMarkdown != false) {
            if (row.content.length > MAX_CARD_MESSAGE || !row.content.contains("```") && !row.content.contains("~~~")) return emptyList()
            val source = row.content.replace("\r\n", "\n")
            return MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(source).children.mapNotNull { fence ->
                if (fence.type != MarkdownElementTypes.CODE_FENCE || fence.children.none { it.type == MarkdownTokenTypes.CODE_FENCE_END }) return@mapNotNull null
                val language = fence.children.firstOrNull { it.type == MarkdownTokenTypes.FENCE_LANG }
                    ?.let { source.substring(it.startOffset, it.endOffset).trim().substringBefore(' ') }
                val body = StringBuilder()
                var started = false
                for (node in fence.children) when (node.type) {
                    MarkdownTokenTypes.CODE_FENCE_END -> break
                    MarkdownTokenTypes.EOL -> if (started) body.append('\n') else started = true
                    MarkdownTokenTypes.CODE_FENCE_CONTENT -> if (started) body.append(source.substring(node.startOffset, node.endOffset))
                }
                Artifact.read(language, body.toString().removeSuffix("\n"), false)?.let { LibraryOriginal.Card(it) }
            }
        }
        if (row.type != "tool" || row.toolStatus != "Success" || row.content.length > MAX_CARD_MESSAGE) return emptyList()
        return when (row.toolName) {
            ImageGenToolCatalog.TOOL_NAME -> GeneratedImageActivityPayload.decode(row.content)?.images.orEmpty()
                .take(4).map { LibraryOriginal.Image(it) }
            "write_file", "edit_file" -> listOfNotNull(FileActivityPayload.decode(row.content)
                ?.takeIf { it.tool == row.toolName && it.path.isNotBlank() }?.let { LibraryOriginal.WrittenFile(it) })
            else -> emptyList()
        }
    }

    fun kind(original: LibraryOriginal): LibraryKind = when (original) {
        is LibraryOriginal.Card -> when (original.artifact.type) {
            ArtifactType.HTML -> LibraryKind.WEB
            ArtifactType.SVG -> LibraryKind.GRAPHIC
            ArtifactType.CSV -> LibraryKind.TABLE
            ArtifactType.CHART -> LibraryKind.CHART
        }
        is LibraryOriginal.Image -> LibraryKind.IMAGE
        is LibraryOriginal.WrittenFile -> LibraryKind.FILE
    }

    fun title(original: LibraryOriginal): String = when (original) {
        is LibraryOriginal.Card -> original.artifact.title
        is LibraryOriginal.Image -> "" // Do not copy the image prompt into the index.
        is LibraryOriginal.WrittenFile -> original.payload.fileName
    }.replace(Regex("[\\r\\n\\t]"), " ").take(96)
}

/** Incremental builder. The only durable results are source identifiers, labels and dates. */
internal class ConversationLibraryBuilder(private val conversationId: String, private val time: Long) {
    private val entries = mutableListOf<LibraryEntry>()
    private val files = mutableMapOf<Pair<String, String>, Int>()
    private var priorCard: Int? = null
    private var revision = false

    fun add(row: ConversationMessageEntity) {
        if (row.conversationId != conversationId) return
        if (row.type == "user") {
            revision = LibraryMessageReader.revisionRequest(row)
            return
        }
        val originals = LibraryMessageReader.read(row)
        val previous = priorCard
        val loneCard = originals.singleOrNull() is LibraryOriginal.Card
        originals.forEachIndexed { slot, original ->
            val kind = LibraryMessageReader.kind(original)
            val title = LibraryMessageReader.title(original)
            val ref = LibraryReference(row.id, row.sortIndex, slot)
            val fileKey = (original as? LibraryOriginal.WrittenFile)?.payload?.let { it.environment to it.path }
            val edited = if (fileKey != null) files[fileKey] else previous?.takeIf {
                loneCard && revision && entries[it].kind == kind && (entries[it].title == title ||
                    entries[it].title.isBlank() || title.isBlank())
            }
            if (edited != null) {
                val old = entries[edited]
                entries[edited] = old.copy(title = title.ifBlank { old.title }, versions = old.versions + ref)
                if (loneCard) priorCard = edited
            } else {
                val index = entries.size
                entries += LibraryEntry(conversationId, kind, title, time, listOf(ref))
                if (fileKey != null) files[fileKey] = index
                if (loneCard) priorCard = index
            }
        }
        if (row.type == "assistant") {
            if (!loneCard) priorCard = null
            revision = false
        }
    }

    fun result(): List<LibraryEntry> = entries.toList()
}

@Serializable
internal data class LibrarySnapshot(val format: Int = 1, val entries: List<LibraryEntry> = emptyList())

/** A disposable cache. Atomic replace; unreadable/oversized/corrupted cache does not touch the database. */
internal class LibraryIndexFile(file: File) {
    private val atomic = AtomicFile(file)
    private val json = Json { ignoreUnknownKeys = false }
    fun read(): List<LibraryEntry> = synchronized(lock) { runCatching {
        val bytes = atomic.openRead().use { input -> input.readNBytes(MAX_INDEX_BYTES + 1) }
        if (bytes.size > MAX_INDEX_BYTES) return emptyList()
        val snapshot = json.decodeFromString<LibrarySnapshot>(bytes.decodeToString())
        if (snapshot.format != 1 || snapshot.entries.any { it.versions.isEmpty() }) emptyList() else snapshot.entries
    }.getOrDefault(emptyList()) }

    fun replace(entries: List<LibraryEntry>): Boolean = synchronized(lock) { runCatching {
        val bytes = json.encodeToString(LibrarySnapshot(entries = entries)).encodeToByteArray()
        if (bytes.size > MAX_INDEX_BYTES) return false
        val output = atomic.startWrite()
        try {
            output.write(bytes)
            atomic.finishWrite(output)
        } catch (failure: Exception) {
            atomic.failWrite(output)
            throw failure
        }
        true
    }.getOrDefault(false) }

    companion object {
        private const val MAX_INDEX_BYTES = 8 * 1024 * 1024
        private val lock = Any()
    }
}

internal data class LibraryState(val entries: List<LibraryEntry> = emptyList(), val scanning: Boolean = true, val failed: Boolean = false)

/** Scope this flow to the visible page. The Room identity list excludes trash and non-persisted chats.
 * Revalidate the durable cache against the original conversation identities, then rebuild in little batches.
 * No permanent worker, extra writes to Room, or reads of files referred to by a tool.
 */
internal class LibraryRepository(
    context: Context,
    private val db: EtaDatabase = EtaDatabase.get(context),
    indexFile: File = File(context.applicationContext.filesDir, "artifact-library-index.json"),
) {
    private val dao = db.conversationDao()
    private val store = LibraryIndexFile(indexFile)
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(): Flow<LibraryState> = db.invalidationTracker.createFlow("conversations", "conversation_messages", "agent_text_chunks")
        .transformLatest {
            val identities = dao.conversationIdentities().sortedByDescending { it.updatedAt }
            val byId = identities.associateBy { it.id }
            val cached = store.read().filter { byId[it.conversationId]?.updatedAt == it.time }
                .groupBy { it.conversationId }.flatMap { (id, items) ->
                    val sources = dao.branchMessages(id).associateBy { it.id }
                    items.filter { entry -> entry.versions.all { sources[it.messageId]?.sortIndex == it.sortIndex } }
                }
            emit(LibraryState(cached.sortedByDescending { it.time }))
            val entries = ArrayList<LibraryEntry>()
            for ((index, identity) in identities.withIndex()) {
                currentCoroutineContext().ensureActive()
                val builder = ConversationLibraryBuilder(identity.id, identity.updatedAt)
                var after = -1
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val rows = dao.branchMessageRows(identity.id, after, Int.MAX_VALUE, 12)
                    if (rows.isEmpty()) break
                    for (row in rows) {
                        builder.add(relevantContent(row))
                    }
                    after = rows.last().sortIndex
                }
                entries.addAll(builder.result())
                if ((index + 1) % 4 == 0) {
                    val remaining = identities.drop(index + 1).mapTo(HashSet()) { it.id }
                    emit(LibraryState((entries + cached.filter { it.conversationId in remaining }).sortedByDescending { it.time }))
                }
            }
            val sorted = entries.sortedByDescending { it.time }
            store.replace(sorted)
            emit(LibraryState(sorted, scanning = false))
        }.catch { error ->
            if (error !is Exception || error is kotlinx.coroutines.CancellationException) throw error
            emit(LibraryState(scanning = false, failed = true))
        }.flowOn(Dispatchers.IO)

    private suspend fun relevantContent(row: ConversationMessageEntity): ConversationMessageEntity {
        val raw = row.content
        if (row.type !in setOf("assistant", "user", "tool")) return row.copy(content = "")
        if (!raw.startsWith(ChunkedTextDao.REFERENCE_PREFIX)) {
            val limit = if (row.type == "user") 160 else LibraryMessageReader.MAX_CARD_MESSAGE
            return row.copy(content = if (row.type == "user") raw.take(limit) else raw.takeIf { it.length <= limit }.orEmpty())
        }
        if (row.type == "user") {
            val first = dao.textChunks("conversation_messages", row.id, "content", 1, 0).firstOrNull()
            return row.copy(content = first?.content.orEmpty().take(160))
        }
        val length = raw.substringAfterLast(':').toIntOrNull()
        if (length == null || length !in 1..LibraryMessageReader.MAX_CARD_MESSAGE) return row.copy(content = "")
        val text = try {
            dao.restoreText("conversation_messages", row.id, "content", raw)
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (_: Exception) {
            ""
        }
        return row.copy(content = text)
    }

    suspend fun searchTitles(query: String): List<LibraryEntry> {
        val term = query.trim()
        if (term.isEmpty()) return emptyList()
        return observe().first { !it.scanning }.entries.filter { it.title.contains(term, ignoreCase = true) }
    }

    suspend fun original(entry: LibraryEntry, ref: LibraryReference): LibraryOriginal? =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            if (ref !in entry.versions || dao.conversationMetadataRow(entry.conversationId) == null) return@withContext null
            val row = dao.branchMessageRows(entry.conversationId, ref.sortIndex - 1, ref.sortIndex, 1).singleOrNull()
                ?.takeIf { it.id == ref.messageId } ?: return@withContext null
            LibraryMessageReader.read(relevantContent(row)).getOrNull(ref.slot)
                ?.takeIf { LibraryMessageReader.kind(it) == entry.kind }
        }
}
