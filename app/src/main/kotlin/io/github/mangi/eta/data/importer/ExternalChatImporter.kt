package io.github.mangi.eta.data.importer

import androidx.room.withTransaction
import io.github.mangi.eta.agent.model.AgentConversationCodec
import io.github.mangi.eta.agent.model.AgentModelClient.ConversationMessage
import io.github.mangi.eta.data.db.ConversationEntity
import io.github.mangi.eta.data.db.ConversationMessageEntity
import io.github.mangi.eta.data.db.EtaDatabase
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/** 把 ChatGPT / Claude 导出的一段对话写成本机对话：保留原来的时间，之后可以接着聊。只新增，不改已有的。 */
internal object ExternalChatImporter {
    private const val TITLE_CHARS = 60

    /** 同一段对话每次算出同一个编号，重复导入不会多出一份。 */
    fun conversationId(chat: ExternalChatReader.Chat): String =
        "import-" + UUID.nameUUIDFromBytes("${chat.source}:${chat.id}".encodeToByteArray())

    /** 边读文件边写库，一次只在内存里放一段；读文件是同步的，所以占一条 IO 线程等写库。[added] 每写成一段叫一次。 */
    suspend fun importAll(
        database: EtaDatabase, preview: ExternalChatPreview, selected: Set<ExternalChatPreview.Key>,
        added: () -> Unit, onProgress: (Int) -> Unit,
    ): ExternalChatPreview.Receipt = withContext(Dispatchers.IO) {
        val job = coroutineContext
        val now = System.currentTimeMillis()
        var done = 0
        preview.applySelection(selected, job::ensureActive) { chat ->
            val written = runBlocking { write(database, chat, now) }
            if (written) added()
            onProgress(++done)
            written
        }
    }

    /** 已经在列表里的返回 false；删进回收站的当作没有，重新写一份。 */
    suspend fun write(database: EtaDatabase, chat: ExternalChatReader.Chat, now: Long): Boolean = database.withTransaction {
        val dao = database.conversationDao()
        val id = conversationId(chat)
        if (chat.messages.isEmpty() || dao.conversationMetadataRow(id) != null) return@withTransaction false
        dao.deleteFromTrash(listOf(id))
        val created = (chat.createdAt ?: chat.updatedAt ?: now).coerceAtMost(now)
        val title = chat.title.ifBlank { chat.messages.first().text }.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().trim()
        dao.insertConversations(listOf(ConversationEntity(
            id = id, title = title.take(TITLE_CHARS), thinkingEnabled = false,
            createdAt = created, updatedAt = (chat.updatedAt ?: created).coerceIn(created, now),
        )))
        val rows = chat.messages.mapIndexed { index, message -> ConversationMessageEntity(
            id = "$id-$index", conversationId = id, sortIndex = index, type = message.role, content = message.text,
            renderMarkdown = if (message.role == "assistant") true else null,
        ) }
        dao.insertMessages(rows)
        // 接着聊时模型看到的就是这份历史；太长由现有的压缩处理。
        val history = AgentConversationCodec.encodeTranscriptForStorage(
            rows.map { ConversationMessage(role = it.type, content = it.content, messageId = it.id) },
        )
        dao.updateContextCheckpoint(id, history, history)
        true
    }
}
