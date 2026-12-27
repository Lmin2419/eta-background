package io.github.mangi.eta.data.db

import android.database.Cursor
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert

@Dao
internal interface ConversationDao : ChunkedTextDao {
    @Query("SELECT id, substr(title, 1, 80) AS title FROM conversations WHERE deleted_at IS NULL AND archived_at IS NULL ORDER BY pinned_at IS NULL, pinned_at DESC, updated_at DESC, id LIMIT 3")
    fun recentLauncherConversations(): kotlinx.coroutines.flow.Flow<List<LauncherConversation>>

    @Query("SELECT id, substr(title, 1, 80) AS title FROM conversations WHERE deleted_at IS NULL AND archived_at IS NULL ORDER BY updated_at DESC, id LIMIT 2")
    fun recentWidgetConversations(): kotlinx.coroutines.flow.Flow<List<LauncherConversation>>

    @Query(
        "SELECT c.id, c.title, c.reasoning_effort, c.created_at, c.updated_at, c.model_id, c.archived_at, c.pinned_at, c.group_id, " +
            "(c.roleplay_json != '') AS has_roleplay, " +
            "m.id AS message_id, m.type AS message_type, m.tool_name, " +
            "COALESCE((SELECT substr(content, 1, 256) FROM agent_text_chunks " +
            "WHERE owner_table = 'conversation_messages' AND owner_id = m.id AND field = 'content' " +
            "AND chunk_index = 0), substr(m.content, 1, 256)) AS message_preview " +
            "FROM conversations c LEFT JOIN conversation_messages m ON m.conversation_id = c.id " +
            "AND m.sort_index = (SELECT MAX(sort_index) FROM conversation_messages WHERE conversation_id = c.id " +
            "AND NOT (type = 'system_notice' AND content = 'run_performance')) " +
            "WHERE (c.deleted_at IS NOT NULL) = :deleted ORDER BY c.updated_at DESC, c.id ASC"
    )
    suspend fun conversationIndex(deleted: Boolean = false): List<ConversationIndexRow>

    @Query("SELECT id, title, created_at, updated_at, archived_at, pinned_at, group_id FROM conversations WHERE deleted_at IS NULL")
    suspend fun conversationIdentities(): List<ConversationIdentity>

    /** 成品库用：每个对话的消息条数、最后一条的位置和正文总长，没变就不用重新扫。 */
    @Query("SELECT conversation_id AS conversationId, COUNT(*) AS messages, MAX(sort_index) AS lastIndex, " +
        "COALESCE(SUM(LENGTH(content)), 0) AS chars FROM conversation_messages GROUP BY conversation_id")
    suspend fun conversationStamps(): List<ConversationStamp>

    @Query("UPDATE conversations SET deleted_at = :timestamp WHERE id = :id AND deleted_at IS NULL")
    suspend fun moveToTrash(id: String, timestamp: Long)

    @Query("UPDATE conversations SET deleted_at = NULL WHERE id IN (:ids) AND deleted_at IS NOT NULL")
    suspend fun restoreFromTrash(ids: List<String>)

    @Query("DELETE FROM conversations WHERE deleted_at IS NOT NULL AND deleted_at <= :cutoff")
    suspend fun purgeTrash(cutoff: Long)

    /** 「最近删除」里彻底删掉；只动已在回收站的行，消息随外键一起删。 */
    @Query("DELETE FROM conversations WHERE deleted_at IS NOT NULL AND id IN (:ids)")
    suspend fun deleteFromTrash(ids: List<String>)

    @Query("SELECT id, title FROM conversations WHERE deleted_at IS NOT NULL ORDER BY deleted_at DESC, id")
    fun recentlyDeleted(): kotlinx.coroutines.flow.Flow<List<LauncherConversation>>

    @Query("UPDATE conversations SET archived_at = :archivedAt, pinned_at = CASE WHEN :archivedAt IS NULL THEN pinned_at ELSE NULL END WHERE id = :conversationId")
    suspend fun updateArchivedAt(conversationId: String, archivedAt: Long?)

    @Query("UPDATE conversations SET pinned_at = :pinnedAt WHERE id = :conversationId AND archived_at IS NULL")
    suspend fun updatePinnedAt(conversationId: String, pinnedAt: Long?)

    @Query("UPDATE conversations SET group_id = :groupId WHERE id = :conversationId")
    suspend fun updateGroupId(conversationId: String, groupId: String?)

    /** 这条对话所在的项目（分组）；运行时据此找工作目录和项目说明。 */
    @Query("SELECT group_id FROM conversations WHERE id = :conversationId")
    suspend fun conversationGroupId(conversationId: String): String?

    @Query("SELECT * FROM conversation_groups ORDER BY sort_order ASC, id ASC")
    suspend fun conversationGroups(): List<ConversationGroupEntity>

    @Upsert
    suspend fun insertConversationGroups(groups: List<ConversationGroupEntity>)

    @Query("DELETE FROM conversation_groups")
    suspend fun clearConversationGroups()

    @Query("UPDATE conversations SET group_id = NULL WHERE group_id = :id")
    suspend fun clearConversationGroupReferences(id: String)

    @Query("DELETE FROM conversation_groups WHERE id = :id")
    suspend fun deleteConversationGroupRow(id: String)

    @Transaction
    suspend fun deleteConversationGroup(id: String) {
        clearConversationGroupReferences(id)
        deleteConversationGroupRow(id)
    }

    @Query("UPDATE conversations SET title = :title, updated_at = :updatedAt WHERE id = :conversationId")
    suspend fun updateConversationTitle(conversationId: String, title: String, updatedAt: Long)

    @Query(
        "SELECT id, title, thinking_enabled, reasoning_effort, " +
            "applied_runtime_run_ids_json, roleplay_json, revisions_json, created_at, updated_at, model_id, archived_at, pinned_at, group_id " +
            "FROM conversations WHERE deleted_at IS NULL AND id = :conversationId"
    )
    suspend fun conversationMetadataRow(conversationId: String): ConversationMetadata?

    @Transaction
    suspend fun conversation(conversationId: String): ConversationMetadata? =
        conversationMetadataRow(conversationId)?.let { restoreMetadata(it) }

    @Query(
        "SELECT id, title, thinking_enabled, reasoning_effort, " +
            "applied_runtime_run_ids_json, roleplay_json, revisions_json, created_at, updated_at, model_id, archived_at, pinned_at, group_id " +
            "FROM conversations WHERE deleted_at IS NULL ORDER BY updated_at DESC"
    )
    suspend fun conversationMetadataRows(): List<ConversationMetadata>

    @Transaction
    suspend fun conversations(): List<ConversationMetadata> = conversationMetadataRows().map { restoreMetadata(it) }

    @Query(
        "SELECT id, title, thinking_enabled, reasoning_effort, " +
            "applied_runtime_run_ids_json, roleplay_json, revisions_json, created_at, updated_at, model_id, archived_at, pinned_at, group_id " +
            "FROM conversations WHERE deleted_at IS NULL ORDER BY updated_at DESC LIMIT :limit OFFSET :offset"
    )
    suspend fun conversationMetadataPage(limit: Int, offset: Int): List<ConversationMetadata>

    @Transaction
    suspend fun conversationsPage(limit: Int, offset: Int): List<ConversationMetadata> =
        conversationMetadataPage(limit, offset).map { restoreMetadata(it) }

    suspend fun restoreMetadata(row: ConversationMetadata) = row.copy(
        appliedRuntimeRunIdsJson = restoreText("conversations", row.id, "runs", row.appliedRuntimeRunIdsJson),
        roleplayJson = restoreText("conversations", row.id, "roleplay", row.roleplayJson),
        revisionsJson = restoreText("conversations", row.id, "revisions", row.revisionsJson),
    )

    @Query("SELECT roleplay_json FROM conversations WHERE id = :conversationId")
    suspend fun roleplayJsonRow(conversationId: String): String?

    @Transaction
    suspend fun roleplayJson(conversationId: String): String? = roleplayJsonRow(conversationId)?.let {
        restoreText("conversations", conversationId, "roleplay", it)
    }

    @Query("SELECT * FROM conversation_messages ORDER BY conversation_id ASC, sort_index ASC")
    suspend fun messageRows(): List<ConversationMessageEntity>

    @Transaction
    suspend fun messages(): List<ConversationMessageEntity> = messageRows().map { restoreMessage(it) }

    @Query("SELECT * FROM conversations ORDER BY updated_at ASC")
    suspend fun conversationEntityRows(): List<ConversationEntity>

    @Transaction
    suspend fun conversationEntities(): List<ConversationEntity> = conversationEntityRows().map { row ->
        restoreConversation(row)
    }

    @Query("SELECT * FROM conversations ORDER BY updated_at ASC, id ASC LIMIT :limit OFFSET :offset")
    suspend fun conversationEntityRowsPage(limit: Int, offset: Int): List<ConversationEntity>

    suspend fun restoreConversation(row: ConversationEntity) = row.copy(
        appliedRuntimeRunIdsJson = restoreText("conversations", row.id, "runs", row.appliedRuntimeRunIdsJson),
        roleplayJson = restoreText("conversations", row.id, "roleplay", row.roleplayJson),
        revisionsJson = restoreText("conversations", row.id, "revisions", row.revisionsJson),
    )

    @Query("SELECT * FROM conversation_messages ORDER BY conversation_id ASC, sort_index ASC LIMIT :limit OFFSET :offset")
    suspend fun allMessageRowsPage(limit: Int, offset: Int): List<ConversationMessageEntity>

    @Query("SELECT * FROM conversation_context_checkpoints ORDER BY conversation_id ASC")
    suspend fun contextCheckpointRows(): List<ConversationContextCheckpointEntity>

    @Transaction
    suspend fun contextCheckpoints(): List<ConversationContextCheckpointEntity> = contextCheckpointRows().map { restoreCheckpoint(it) }

    @Query("SELECT * FROM conversation_context_checkpoints ORDER BY conversation_id ASC LIMIT :limit OFFSET :offset")
    suspend fun contextCheckpointRowsPage(limit: Int, offset: Int): List<ConversationContextCheckpointEntity>

    @Query("SELECT id, sort_index AS sortIndex, type, (trim(content) != '') AS hasContent, " +
        "CASE WHEN type = 'system_notice' THEN content ELSE '' END AS noticeCode " +
        "FROM conversation_messages WHERE conversation_id = :conversationId ORDER BY sort_index ASC")
    suspend fun branchMessages(conversationId: String): List<io.github.mangi.eta.data.model.ConversationBranchMessage>

    @Query("SELECT * FROM conversation_messages WHERE conversation_id = :conversationId " +
        "AND sort_index > :after AND sort_index <= :through ORDER BY sort_index ASC LIMIT :limit")
    suspend fun branchMessageRows(conversationId: String, after: Int, through: Int, limit: Int): List<ConversationMessageEntity>

    @Query("SELECT * FROM conversation_messages WHERE conversation_id = :conversationId ORDER BY sort_index ASC LIMIT :limit OFFSET :offset")
    suspend fun messageRowsPage(conversationId: String, limit: Int, offset: Int): List<ConversationMessageEntity>

    @Query("SELECT * FROM conversation_messages WHERE conversation_id = :conversationId AND type IN ('user', 'assistant') " +
        "ORDER BY sort_index ASC LIMIT :limit OFFSET :offset")
    suspend fun legacyMessageRowsPage(conversationId: String, limit: Int, offset: Int): List<ConversationMessageEntity>

    @Transaction
    suspend fun messagesPage(conversationId: String, limit: Int, offset: Int): List<ConversationMessageEntity> =
        messageRowsPage(conversationId, limit, offset).map { restoreMessage(it) }

    @Query("SELECT * FROM conversation_messages WHERE conversation_id = :conversationId AND sort_index < :before " +
        "ORDER BY sort_index DESC LIMIT :limit")
    suspend fun messageRowsBefore(conversationId: String, before: Int, limit: Int): List<ConversationMessageEntity>

    @Transaction
    suspend fun messagesBefore(conversationId: String, before: Int, limit: Int): List<ConversationMessageEntity> =
        messageRowsBefore(conversationId, before, limit).asReversed().map { restoreMessage(it) }

    @Query("SELECT EXISTS(SELECT 1 FROM conversation_messages WHERE conversation_id = :conversationId AND sort_index < :before)")
    suspend fun hasMessagesBefore(conversationId: String, before: Int): Boolean

    @Query(
        "SELECT id, sort_index, type, " +
            "CASE " +
            "WHEN type = 'system_notice' THEN content " +
            "WHEN type = 'tool' AND tool_name = 'subagent' AND input_tokens IS NULL AND output_tokens IS NULL AND cached_tokens IS NULL THEN content " +
            "ELSE '' " +
            "END AS content, " +
            "tool_name, " +
            "CASE WHEN type = 'system_notice' THEN result_summary ELSE NULL END AS result_summary, " +
            "CASE WHEN type = 'system_notice' AND content = 'context_compaction' THEN arguments_summary ELSE NULL END AS compaction_payload, " +
            "context_tokens, input_tokens, output_tokens, reasoning_tokens, " +
            "cached_tokens, cache_write_tokens, compaction_archive_id, " +
            "step_count, llm_ms, tool_ms, ttft_ms, ttft_steps, decode_ms, decode_tokens " +
            "FROM conversation_messages " +
            "WHERE conversation_id = :conversationId AND sort_index > :after AND sort_index < :before " +
            "AND (" +
            "type = 'system_notice' " +
            "OR (type = 'tool' AND tool_name = 'subagent') " +
            "OR (type = 'assistant' AND (" +
            "context_tokens IS NOT NULL OR input_tokens IS NOT NULL OR output_tokens IS NOT NULL OR " +
            "reasoning_tokens IS NOT NULL OR cached_tokens IS NOT NULL OR cache_write_tokens IS NOT NULL OR " +
            "step_count IS NOT NULL OR llm_ms IS NOT NULL OR tool_ms IS NOT NULL OR " +
            "ttft_ms IS NOT NULL OR decode_ms IS NOT NULL" +
            "))" +
            ") " +
            "ORDER BY sort_index ASC LIMIT :limit",
    )
    suspend fun statsRowsPage(
        conversationId: String,
        after: Int,
        before: Int,
        limit: Int,
    ): List<ConversationStatsRow>

    @Query("SELECT COALESCE(MAX(sort_index) + 1, 0) FROM conversation_messages WHERE conversation_id = :conversationId")
    suspend fun nextMessageIndex(conversationId: String): Int

    @Query("SELECT DISTINCT m.conversation_id FROM conversation_messages m JOIN conversations c ON c.id = m.conversation_id " +
        "WHERE c.deleted_at IS NULL AND m.type = 'system_notice' AND m.content IN (:codes)")
    suspend fun searchSystemNotices(codes: List<String>): List<String>

    @Query("SELECT m.id, m.conversation_id, m.type, m.content, m.tool_name, m.arguments_summary, m.result_summary, m.tools_json " +
        "FROM message_search_fts f JOIN conversation_messages m ON m.id = f.message_id JOIN conversations c ON c.id = m.conversation_id " +
        "WHERE f.terms MATCH :query AND c.deleted_at IS NULL " +
        "UNION ALL SELECT m.id, m.conversation_id, m.type, m.content, m.tool_name, m.arguments_summary, m.result_summary, m.tools_json " +
        "FROM message_search_fts f JOIN conversation_messages m ON m.id = f.message_id JOIN conversations c ON c.id = m.conversation_id " +
        "WHERE f.terms MATCH 'overflow' AND c.deleted_at IS NULL")
    fun messageSearchCursor(query: String): Cursor

    @Query("SELECT m.id, m.sort_index, m.type, m.content FROM conversation_messages m " +
        "WHERE m.conversation_id = :conversation AND m.sort_index < :before AND m.type IN ('user','assistant') " +
        "AND m.id IN (SELECT message_id FROM message_search_fts WHERE terms MATCH :query " +
        "UNION SELECT message_id FROM message_search_fts WHERE terms MATCH 'overflow') ORDER BY m.sort_index DESC")
    fun conversationTextCandidates(conversation: String, before: Int, query: String): Cursor


    @Query("UPDATE message_search_fts SET terms = :terms WHERE rowid IN (SELECT rowid FROM message_search_fts WHERE lookup MATCH :lookup)")
    suspend fun setSearchTerms(lookup: String, terms: String): Int

    @Insert
    suspend fun insertSearchEntry(entry: MessageSearchEntry)

    /** 输入框的 @ 菜单需要窗口外的附件，但不应把整个会话及所有分块读进内存。 */
    @Query("""
        SELECT m.id, m.content
        FROM conversation_messages m JOIN conversations c ON c.id = m.conversation_id
        WHERE m.conversation_id = :conversationId AND c.deleted_at IS NULL AND m.type = 'user'
          AND (substr(m.content, 1, length(:prefix)) = :prefix OR
            (substr(m.content, 1, length(:chunks)) = :chunks AND EXISTS (
                SELECT 1 FROM agent_text_chunks t
                WHERE t.owner_table = 'conversation_messages' AND t.owner_id = m.id
                  AND t.field = 'content' AND t.chunk_index = 0
                  AND substr(t.content, 1, length(:prefix)) = :prefix
            )))
        ORDER BY m.sort_index DESC
    """)
    suspend fun filePromptRows(conversationId: String, prefix: String, chunks: String): List<ConversationMessageContent>

    @Query("SELECT id, content FROM conversation_messages WHERE conversation_id = :conversationId AND id IN (:messageIds)")
    suspend fun messageContents(conversationId: String, messageIds: List<String>): List<ConversationMessageContent>

    @Query("SELECT type FROM conversation_messages WHERE conversation_id = :conversationId AND id = :messageId")
    suspend fun messageType(conversationId: String, messageId: String): String?

    @Query("UPDATE conversation_messages SET content = :content, is_edited = CASE WHEN type = 'user' THEN 1 ELSE is_edited END " +
        "WHERE conversation_id = :conversationId AND id = :messageId")
    suspend fun updateMessageContentRow(conversationId: String, messageId: String, content: String)

    @Transaction
    suspend fun updateMessageContent(conversationId: String, messageId: String, content: String): Boolean {
        val type = messageType(conversationId, messageId) ?: return false
        val stored = storeText("conversation_messages", messageId, "content", content)
        updateMessageContentRow(conversationId, messageId, stored)
        if (type == "user" || type == "assistant" || type == "thinking") {
            setSearchTerms(MessageSearchIndex.lookup(messageId), MessageSearchIndex.terms(type, stored, null, null, null, "[]"))
        }
        return true
    }

    @Query("SELECT COUNT(*) FROM conversation_messages WHERE conversation_id = :conversationId")
    suspend fun messageCount(conversationId: String): Int

    @Query("SELECT EXISTS(SELECT 1 FROM conversation_messages WHERE conversation_id = :conversationId AND id = :messageId AND type = 'assistant')")
    suspend fun hasAssistantMessage(conversationId: String, messageId: String): Boolean

    @Query(
        "SELECT * FROM conversation_messages WHERE conversation_id = :conversationId " +
            "AND type = 'user' AND images_json != '[]' AND images_json != '' " +
            "ORDER BY sort_index DESC LIMIT 1",
    )
    suspend fun latestUserMessageWithImagesRow(conversationId: String): ConversationMessageEntity?

    @Transaction
    suspend fun latestUserMessageWithImages(conversationId: String): ConversationMessageEntity? =
        latestUserMessageWithImagesRow(conversationId)?.let { restoreMessage(it) }

    @Query(
        "SELECT * FROM conversation_messages WHERE conversation_id = :conversationId " +
            "AND type = 'tool' AND tool_name = :toolName AND tool_status = 'Success' " +
            "ORDER BY sort_index DESC LIMIT 1",
    )
    suspend fun latestSuccessfulToolMessageRow(conversationId: String, toolName: String): ConversationMessageEntity?

    @Transaction
    suspend fun latestSuccessfulToolMessage(conversationId: String, toolName: String): ConversationMessageEntity? =
        latestSuccessfulToolMessageRow(conversationId, toolName)?.let { restoreMessage(it) }

    @Query("SELECT * FROM conversation_context_checkpoints WHERE conversation_id = :conversationId")
    suspend fun contextCheckpointRow(conversationId: String): ConversationContextCheckpointEntity?

    @Transaction
    suspend fun contextCheckpoint(conversationId: String): ConversationContextCheckpointEntity? =
        contextCheckpointRow(conversationId)?.let { restoreCheckpoint(it) }

    suspend fun restoreCheckpoint(row: ConversationContextCheckpointEntity) = row.copy(
        historyJson = restoreText("conversation_context_checkpoints", row.conversationId, "history", row.historyJson),
        journalJson = restoreText("conversation_context_checkpoints", row.conversationId, "journal", row.journalJson),
    )

    @Query("SELECT * FROM conversation_state WHERE id = :id")
    suspend fun state(id: String = ConversationStateEntity.SINGLETON_ID): ConversationStateEntity?

    @Upsert
    suspend fun insertConversationRow(conversation: ConversationEntity)

    @Transaction
    suspend fun insertConversations(conversations: List<ConversationEntity>) {
        conversations.forEach { row ->
            insertConversationRow(row.copy(
                appliedRuntimeRunIdsJson = storeText("conversations", row.id, "runs", row.appliedRuntimeRunIdsJson),
                roleplayJson = storeText("conversations", row.id, "roleplay", row.roleplayJson),
                revisionsJson = storeText("conversations", row.id, "revisions", row.revisionsJson),
            ))
        }
    }

    @Upsert
    suspend fun insertMessageRow(message: ConversationMessageEntity)

    @Transaction
    suspend fun insertMessages(messages: List<ConversationMessageEntity>) {
        messages.forEach { row ->
            val stored = row.copy(
                content = storeText("conversation_messages", row.id, "content", row.content),
                imagesJson = storeText("conversation_messages", row.id, "images", row.imagesJson),
            )
            insertMessageRow(stored)
            val lookup = MessageSearchIndex.lookup(row.id)
            val terms = MessageSearchIndex.terms(stored.type, stored.content, stored.toolName, stored.argumentsSummary, stored.resultSummary, stored.toolsJson)
            if (setSearchTerms(lookup, terms) == 0) insertSearchEntry(MessageSearchEntry(lookup, row.id, terms))
        }
    }

    suspend fun restoreMessage(row: ConversationMessageEntity) = row.copy(
        content = restoreText("conversation_messages", row.id, "content", row.content),
        imagesJson = restoreText("conversation_messages", row.id, "images", row.imagesJson),
    )

    @Upsert
    suspend fun insertContextCheckpointRow(checkpoint: ConversationContextCheckpointEntity)

    @Transaction
    suspend fun insertContextCheckpoints(checkpoints: List<ConversationContextCheckpointEntity>) {
        checkpoints.forEach { row ->
            insertContextCheckpointRow(row.copy(
                historyJson = storeText("conversation_context_checkpoints", row.conversationId, "history", row.historyJson),
                journalJson = storeText("conversation_context_checkpoints", row.conversationId, "journal", row.journalJson),
            ))
        }
    }

    @Transaction
    suspend fun updateContextCheckpoint(conversationId: String, historyJson: String?, journalJson: String?) {
        val previous = contextCheckpointRow(conversationId)
            ?: ConversationContextCheckpointEntity(conversationId, "[]")
        insertContextCheckpointRow(previous.copy(
            historyJson = historyJson?.let { storeText("conversation_context_checkpoints", conversationId, "history", it) }
                ?: previous.historyJson,
            journalJson = journalJson?.let { storeText("conversation_context_checkpoints", conversationId, "journal", it) }
                ?: previous.journalJson,
        ))
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertState(state: ConversationStateEntity)

    @Query("DELETE FROM conversations")
    suspend fun deleteConversations()

    @Query("DELETE FROM conversations WHERE id = :conversationId")
    suspend fun deleteConversation(conversationId: String)

    @Query("DELETE FROM conversation_messages")
    suspend fun deleteMessages()

    @Query("DELETE FROM conversation_messages WHERE conversation_id = :conversationId AND sort_index >= :fromIndex")
    suspend fun deleteMessagesFrom(conversationId: String, fromIndex: Int)

    @Query("DELETE FROM conversation_context_checkpoints")
    suspend fun deleteContextCheckpoints()

    @Query("DELETE FROM conversation_state")
    suspend fun deleteState()

    @Transaction
    suspend fun replaceAll(
        conversations: List<ConversationEntity>,
        messages: List<ConversationMessageEntity>,
        contextCheckpoints: List<ConversationContextCheckpointEntity> = emptyList(),
        state: ConversationStateEntity?,
    ) {
        deleteMessages()
        deleteContextCheckpoints()
        deleteConversations()
        deleteState()
        insertConversations(conversations)
        insertContextCheckpoints(contextCheckpoints)
        insertMessages(messages)
        state?.let { insertState(it) }
    }
}
