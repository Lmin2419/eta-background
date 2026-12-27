package io.github.mangi.eta.data.repository

import io.github.mangi.eta.agent.model.AgentFileReferencePromptCodec
import io.github.mangi.eta.ui.model.AgentChatHomeUiState
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import android.content.Context
import androidx.room.withTransaction
import io.github.mangi.eta.data.db.ConversationDao
import io.github.mangi.eta.data.db.MessageSearchIndex
import io.github.mangi.eta.data.db.ChunkedTextDao
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.db.openTextStream
import java.io.Reader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException

/** 只返回命中的会话标识，搜索不把未打开会话的正文带回界面状态。 */
internal object ConversationSearchRepository {
    suspend fun search(context: Context, query: String, matchingNoticeCodes: List<String>): Set<String> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptySet()
        val database = EtaDatabase.get(context.applicationContext)
        database.withTransaction {
            val dao = database.conversationDao()
            // 引用与分块共享读快照；内存仅保留当前块和跨块匹配所需的后缀。
            searchMessageStreams(dao, query) + dao.searchSystemNotices(matchingNoticeCodes)
        }
    }

    data class Title(val id: String, val text: String)

    suspend fun titles(context: Context, query: String, noticeCodes: List<String> = emptyList()): List<Title> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val database = EtaDatabase.get(context.applicationContext)
        database.withTransaction {
            val dao = database.conversationDao()
            val notices = if (noticeCodes.isEmpty()) emptyList() else dao.searchSystemNotices(noticeCodes)
            val messageHits = searchMessageStreams(dao, query) + notices
            dao.conversationIdentities().asSequence()
                .filter { it.archivedAt == null && (it.id in messageHits || it.title.contains(query, ignoreCase = true)) }
                .sortedByDescending { it.updatedAt }
                .map { Title(it.id, it.title) }.toList()
        }
    }

    data class Hit(val id: String, val excerpt: String, val fromUser: Boolean)

    private fun hit(id: String, text: String, fromUser: Boolean, query: String): Hit? {
        val body = if (fromUser) AgentFileReferencePromptCodec.parse(text).request else text
        val index = body.indexOf(query, ignoreCase = true)
        if (index < 0) return null
        val start = (index - 28).coerceAtLeast(0)
        val end = (index + query.length + 64).coerceAtMost(body.length)
        return Hit(id, body.substring(start, end), fromUser)
    }

    suspend fun messages(context: Context, id: String, loaded: AgentChatHomeUiState,
        query: String, limit: Int): List<Hit> = withContext(Dispatchers.IO) {
        if (query.isBlank() || limit <= 0) return@withContext emptyList()
        val matches = mutableListOf<Hit>()
        for (message in loaded.messages.asReversed()) {
            ensureActive()
            val match = when (message) {
                is UserMessageUi -> hit(message.id, message.content, true, query)
                is AgentMessageUi -> hit(message.id, message.content, false, query)
                else -> null
            }
            if (match != null) matches += match
            if (matches.size >= limit) return@withContext matches
        }
        if (loaded.hasEarlierMessages) {
            val db = EtaDatabase.get(context.applicationContext)
            db.withTransaction {
                val dao = db.conversationDao()
                dao.conversationTextCandidates(id, loaded.messageStartIndex, MessageSearchIndex.query(query)).use { rows ->
                    while (matches.size < limit && rows.moveToNext()) {
                        ensureActive()
                        val key = rows.getString(0)
                        val text = dao.restoreText("conversation_messages", key, "content", rows.getString(3))
                        hit(key, text, rows.getString(2) == "user", query)?.let(matches::add)
                    }
                }
            }
        }
        matches
    }

    private suspend fun searchMessageStreams(dao: ConversationDao, query: String): Set<String> {
        val matches = mutableSetOf<String>()
        val cancellation = currentCoroutineContext()
        dao.messageSearchCursor(MessageSearchIndex.query(query)).use { cursor ->
            while (cursor.moveToNext()) {
                cancellation.ensureActive()
                val conversationId = cursor.getString(1)
                if (conversationId in matches) continue
                val type = cursor.getString(2)
                val stored = cursor.getString(3)
                val contentMatches = type in textMessageTypes && if (stored.startsWith(ChunkedTextDao.REFERENCE_PREFIX)) {
                    dao.openTextStream("conversation_messages", cursor.getString(0), "content", stored)
                        .reader(Charsets.UTF_8).use { it.containsText(query, cancellation::ensureActive) }
                } else stored.contains(query, ignoreCase = true)
                val detailMatches = when (type) {
                    "tool" -> (4..6).any { column -> cursor.getString(column)?.contains(query, ignoreCase = true) == true }
                    "system_notice" -> cursor.getString(6)?.contains(query, ignoreCase = true) == true
                    "tool_summary" -> toolNamesMatch(cursor.getString(7), query)
                    else -> false
                }
                if (contentMatches || detailMatches) {
                    matches += conversationId
                }
            }
        }
        return matches
    }

    private fun toolNamesMatch(stored: String, query: String): Boolean {
        val names = try { JSONArray(stored) } catch (_: JSONException) { return false }
        return (0 until names.length()).any { names.optString(it).contains(query, ignoreCase = true) }
    }

    private fun Reader.containsText(query: String, checkCancelled: () -> Unit): Boolean {
        val buffer = CharArray(DEFAULT_BUFFER_SIZE)
        var overlap = ""
        while (true) {
            checkCancelled()
            val count = read(buffer)
            if (count < 0) return false
            val candidate = overlap + String(buffer, 0, count)
            if (candidate.contains(query, ignoreCase = true)) return true
            overlap = candidate.takeLast(query.length - 1)
        }
    }

    private val textMessageTypes = setOf("user", "assistant", "thinking", "tool")
}
