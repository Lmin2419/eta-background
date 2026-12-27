package io.github.mangi.eta.ui.app

import io.github.mangi.eta.data.db.LegacySnapshotRead
import org.json.JSONObject
import android.content.Context
import android.util.JsonReader
import android.util.JsonToken
import androidx.room.withTransaction
import io.github.mangi.eta.agent.model.AgentConversationCodec
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.roleplay.RoleplayBinding
import io.github.mangi.eta.agent.roleplay.RoleplayMessageState
import io.github.mangi.eta.agent.runtime.AgentTokenUsage
import io.github.mangi.eta.agent.subagent.AgentSubagentToolCatalog
import io.github.mangi.eta.agent.subagent.SubagentActivitySnapshot
import io.github.mangi.eta.data.db.ChunkedTextDao
import io.github.mangi.eta.data.db.ConversationContextCheckpointEntity
import io.github.mangi.eta.data.db.ConversationGroupEntity
import io.github.mangi.eta.data.db.ConversationEntity
import io.github.mangi.eta.data.db.ConversationMetadata
import io.github.mangi.eta.data.db.ConversationDao
import io.github.mangi.eta.data.db.ConversationMessageEntity
import io.github.mangi.eta.data.db.ConversationStateEntity
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.db.openTextStream
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.repository.ConversationSearchRepository
import io.github.mangi.eta.agent.terminal.FileActivityPayload
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.core.safeStackTrace
import io.github.mangi.eta.ui.model.AgentChatHomeUiState
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.CompactionOutcome
import io.github.mangi.eta.ui.model.MessageSourceUi
import io.github.mangi.eta.ui.model.SessionStatsFold
import io.github.mangi.eta.ui.model.SessionStatsPrefixState
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.RetryProgress
import io.github.mangi.eta.ui.model.SystemNoticeCode
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.model.TokenUsageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.ToolActivityStatusUi
import io.github.mangi.eta.ui.model.ToolSummaryMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.app.composer.ReferenceTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONArray

internal object AgentConversationStore {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    data class Snapshot(
        val selectedConversationId: String?,
        val conversationsById: Map<String, AgentChatHomeUiState>,
        val titles: Map<String, String>,
        val updatedAt: Map<String, Long>,
        /**
         * 加载后列表下标与库中 sort_index 不一致的会话。流式占位等未入库消息会在排序中留下空洞，
         * 重启后列表被压紧；增量保存按下标截断后缀，这些会话必须先整段重写一次。
         */
        val unalignedConversationIds: Set<String> = emptySet(),
        val groups: List<ConversationGroupEntity> = emptyList(),
    )

    internal const val trashRetentionMillis = 30L * 24 * 60 * 60 * 1000

    suspend fun trashed(context: Context): Snapshot = withContext(Dispatchers.IO) {
        loadSnapshot(context.applicationContext, deleted = true)
    }

    private val saveMutex = Mutex()

    /** 从「最近删除」里彻底删掉。和保存共用一把锁，免得与正在进行的恢复交错。 */
    suspend fun deleteForever(context: Context, ids: Set<String>) {
        if (ids.isEmpty()) return
        val appContext = context.applicationContext
        saveMutex.withLock {
            withContext(Dispatchers.IO) {
                val dao = EtaDatabase.get(appContext).conversationDao()
                ids.chunked(500).forEach { dao.deleteFromTrash(it) }
            }
        }
    }

    /** 启动或重载时先选中哪个对话（28.3，跟上游 c2c3a306）。 */
    sealed interface InitialSelection {
        /** 库里记的上次选中；没有记录（退出前停在新建空对话上）就是空对话。 */
        data object Persisted : InitialSelection

        /** 直接进空对话，不解码任何历史正文。 */
        data object Blank : InitialSelection

        /** 指定对话（系统在后台杀掉进程后恢复）；不存在就是空对话。 */
        data class Specific(val conversationId: String) : InitialSelection
    }

    fun load(context: Context, initialSelection: InitialSelection = InitialSelection.Persisted): Snapshot =
        LegacySnapshotRead.await { loadAsync(context, initialSelection) }

    suspend fun loadAsync(
        context: Context,
        initialSelection: InitialSelection = InitialSelection.Persisted,
    ): Snapshot = withContext(Dispatchers.IO) {
        loadSnapshot(context.applicationContext, initialSelection = initialSelection)
    }

    suspend fun save(
        context: Context,
        selectedConversationId: String?,
        conversationsById: Map<String, AgentChatHomeUiState>,
        titles: Map<String, String>,
        updatedAt: Map<String, Long>,
    ) = AgentConversationPersistence().save(
        context, Snapshot(selectedConversationId, conversationsById, titles, updatedAt),
    )

    internal suspend fun saveChanges(
        context: Context,
        selectedConversationId: String?,
        current: Map<String, AgentConversationPersistence.Content>,
        previous: Map<String, AgentConversationPersistence.Content>,
        groups: List<ConversationGroupEntity>,
    ) {
        val appContext = context.applicationContext
        saveMutex.withLock {
            withContext(Dispatchers.IO) {
                var phase = "read_metadata"
                try {
                    val database = EtaDatabase.get(appContext)
                    val dao = database.conversationDao()
                    database.withTransaction {
                        val storedGroups = dao.conversationGroups().associateBy { it.id }
                        val groupIds = groups.mapTo(hashSetOf()) { it.id }
                        (storedGroups.keys - groupIds).forEach { dao.deleteConversationGroup(it) }
                        val changedGroups = groups.filter { storedGroups[it.id] != it }
                        if (changedGroups.isNotEmpty()) dao.insertConversationGroups(changedGroups)
                        val now = System.currentTimeMillis()
                        dao.purgeTrash(now - trashRetentionMillis)
                        // Revive only rows explicitly returned to the active in-memory snapshot.
                        val active = dao.conversationIdentities().mapTo(hashSetOf()) { it.id }
                        (current.keys - active).chunked(500).forEach { dao.restoreFromTrash(it) }
                        val stored = dao.conversationIdentities().associateBy { it.id }
                        phase = "delete_conversations"
                        (stored.keys - current.keys).forEach { dao.moveToTrash(it, now) }
                        for ((id, state) in current) {
                            if (!state.isConversationLoaded) {
                                val row = stored[id] ?: continue
                                if (row.title != state.title || row.updatedAt != state.updatedAt) {
                                    dao.updateConversationTitle(id, state.title, state.updatedAt)
                                }
                                if (row.archivedAt != state.archivedAt) dao.updateArchivedAt(id, state.archivedAt)
                                if (row.pinnedAt != state.pinnedAt) dao.updatePinnedAt(id, state.pinnedAt)
                                if (row.groupId != state.groupId) dao.updateGroupId(id, state.groupId)
                                continue
                            }
                            val old = previous[id].takeIf { id in stored && it?.isConversationLoaded == true }
                            if (old == null || !state.sameMetadata(old)) {
                                phase = "encode_metadata"
                                val row = ConversationEntity(
                                    id = id, title = state.title,
                                    thinkingEnabled = state.reasoningEffort.enablesReasoning,
                                    reasoningEffort = state.reasoningEffort.wireValue,
                                    appliedRuntimeRunIdsJson = json.encodeToString(state.appliedRuntimeRunIds),
                                    roleplayJson = state.roleplay?.let { json.encodeToString(it) }.orEmpty(),
                                    revisionsJson = if (state.roleplay == null) "" else json.encodeToString(state.roleplayMessages),
                                    createdAt = stored[id]?.createdAt ?: state.updatedAt.takeIf { it != 0L } ?: System.currentTimeMillis(),
                                    updatedAt = state.updatedAt.takeIf { it != 0L } ?: System.currentTimeMillis(),
                                    modelId = state.modelId, archivedAt = state.archivedAt, pinnedAt = state.pinnedAt.takeIf { state.archivedAt == null }, groupId = state.groupId,
                                )
                                phase = "write_metadata"
                                dao.insertConversations(listOf(row))
                            }
                            if (old == null || state.history != old.history || state.journal != old.journal) {
                                val missing = dao.contextCheckpointRow(id) == null
                                phase = "encode_history"
                                val history = if (missing || old == null || state.history != old.history) {
                                    AgentConversationCodec.encodeConversationCheckpoint(state.history)
                                } else null
                                phase = "encode_journal"
                                val journal = if (missing || old == null || state.journal != old.journal) {
                                    AgentConversationCodec.encodeTranscriptForStorage(state.journal)
                                } else null
                                phase = "write_checkpoint"
                                dao.updateContextCheckpoint(id, history, journal)
                            }
                            val oldMessages = old?.messages.orEmpty()
                            var prefix = 0
                            val aligned = old != null && old.messageStartIndex == state.messageStartIndex &&
                                dao.nextMessageIndex(id) == old.messageStartIndex + oldMessages.size
                            while (aligned && prefix < minOf(oldMessages.size, state.messages.size)) {
                                val before = oldMessages[prefix]
                                val after = state.messages[prefix]
                                val sortIndex = state.messageStartIndex + prefix
                                if (before != after && before.toEntityOrNull(id, sortIndex) != after.toEntityOrNull(id, sortIndex)) break
                                prefix++
                            }
                            if (old == null || old.messages != state.messages || old.messageStartIndex != state.messageStartIndex) {
                                phase = "delete_message_suffix"
                                dao.deleteMessagesFrom(id, state.messageStartIndex + prefix)
                                for (index in prefix until state.messages.size) {
                                    phase = "encode_message"
                                    val row = state.messages[index].toEntityOrNull(id, state.messageStartIndex + index) ?: continue
                                    phase = "write_message"
                                    dao.insertMessages(listOf(row))
                                }
                            }
                            if (state.roleplay != null && state.roleplayMessages.revisions != old?.roleplayMessages?.revisions) {
                                val visibleIds = state.messages.mapTo(mutableSetOf()) { it.id }
                                for ((messageId, revision) in state.roleplayMessages.revisions) {
                                    if (messageId !in visibleIds && revision != old?.roleplayMessages?.revisions?.get(messageId)) {
                                        phase = "write_offscreen_revision"
                                        val updated = dao.updateMessageContent(id, messageId, revision.content)
                                        check(updated || old == null) { "Roleplay revision message missing" }
                                    }
                                }
                            }
                        }
                        phase = "write_selection"
                        // 上游 c2c3a306：选中为空 = 你停在还没落库的新建空对话上。清掉选中记录，
                        // 不再回写最近一次历史对话，下次打开仍是空对话。
                        val selected = selectedConversationId?.takeIf { it in current }
                        if (selected == null) dao.deleteState()
                        else dao.insertState(ConversationStateEntity(selectedConversationId = selected))
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    AndroidAgentLogger.error(
                        "Agent conversation persistence failed: phase=$phase type=${failure.safeLogType()}\n${failure.safeStackTrace()}",
                    )
                    throw failure
                }
            }
        }
    }

    private suspend fun loadSnapshot(
        context: Context,
        deleted: Boolean = false,
        initialSelection: InitialSelection = InitialSelection.Persisted,
    ): Snapshot {
        val dao = EtaDatabase.get(context).conversationDao()
        dao.purgeTrash(System.currentTimeMillis() - trashRetentionMillis)
        val conversations = dao.conversationIndex(deleted)
        val groups = dao.conversationGroups()
        if (conversations.isEmpty()) {
            return Snapshot(
                selectedConversationId = null,
                conversationsById = emptyMap(),
                titles = emptyMap(),
                updatedAt = emptyMap(),
                groups = groups,
            )
        }

        val states = linkedMapOf<String, AgentChatHomeUiState>()
        val titles = mutableMapOf<String, String>()
        val updatedAt = mutableMapOf<String, Long>()
        conversations.forEach { conversation ->
            val effort = ReasoningEffort.fromWireValue(conversation.reasoningEffort) ?: ReasoningEffort.DEFAULT
            val character = if (conversation.hasRoleplay) loadCharacterSummary(dao, conversation.id) else null
            states[conversation.id] = AgentChatHomeUiState(
                messages = listOfNotNull(conversation.messageId?.let { messageId ->
                    ConversationMessageEntity(
                        id = messageId, conversationId = conversation.id, sortIndex = 0,
                        type = conversation.messageType.orEmpty(), content = conversation.messagePreview.orEmpty(),
                        toolName = conversation.toolName,
                    ).toMessageOrNull()
                }),
                input = "", isStreaming = false, thinkingEnabled = effort.enablesReasoning,
                reasoningEffort = effort, modelId = conversation.modelId, archivedAt = conversation.archivedAt, pinnedAt = conversation.pinnedAt, groupId = conversation.groupId, isConversationLoaded = false,
                conversationCharacterName = character?.first, conversationCharacterAvatarPath = character?.second,
            )
            titles[conversation.id] = conversation.title.takeUnless { it == LEGACY_UNNAMED_TITLE }.orEmpty()
            updatedAt[conversation.id] = conversation.updatedAt
        }

        if (deleted) return Snapshot(null, states, titles, updatedAt, groups = groups)

        // 没有选中记录（上次停在新建的空对话上，或选中的对话已删）就打开空对话，不再自动跳到最近一个。
        val selected = when (initialSelection) {
            InitialSelection.Blank -> null
            InitialSelection.Persisted -> dao.state()?.selectedConversationId?.takeIf { it in states }
            is InitialSelection.Specific -> initialSelection.conversationId.takeIf { it in states }
        }
        val loaded = selected?.let { loadConversation(context, it) }
        val effectiveSelected = selected.takeIf { loaded != null }
        if (effectiveSelected != null && loaded != null) states[effectiveSelected] = loaded
        val unaligned = if (effectiveSelected != null && loaded != null &&
            dao.nextMessageIndex(effectiveSelected) != loaded.messageStartIndex + loaded.messages.size
        ) setOf(effectiveSelected) else emptySet()

        return Snapshot(
            selectedConversationId = effectiveSelected,
            conversationsById = states,
            titles = titles,
            updatedAt = updatedAt,
            unalignedConversationIds = unaligned,
            groups = groups,
        )
    }

    data class MessagePage(
        val messages: List<AgentChatMessageUi>,
        val startIndex: Int,
        val hasEarlierMessages: Boolean,
        val earlierStatsPrefix: SessionStatsPrefixState = SessionStatsPrefixState.Empty,
    )

    suspend fun loadConversation(context: Context, conversationId: String): AgentChatHomeUiState? = withContext(Dispatchers.IO) {
        val database = EtaDatabase.get(context.applicationContext)
        database.withTransaction {
            val dao = database.conversationDao()
            val conversation = dao.conversation(conversationId) ?: return@withTransaction null
            val page = loadMessagePage(dao, conversationId, Int.MAX_VALUE)
            val checkpoint = dao.contextCheckpointRow(conversationId)
            val journal = decodeCheckpoint(dao, conversationId, "journal", checkpoint?.journalJson)
            val history = if (checkpoint != null && checkpoint.historyJson == checkpoint.journalJson &&
                !checkpoint.historyJson.startsWith(ChunkedTextDao.REFERENCE_PREFIX)
            ) journal else decodeCheckpoint(dao, conversationId, "history", checkpoint?.historyJson)
            val state = AgentChatHomeUiState(
                roleplay = conversation.roleplayJson.takeIf(String::isNotBlank)?.let { json.decodeFromString<RoleplayBinding>(it) },
                roleplayMessages = conversation.revisionsJson.takeIf(String::isNotBlank)?.let {
                    json.decodeFromString<RoleplayMessageState>(it)
                } ?: RoleplayMessageState(),
                journal = journal,
                messages = page.messages,
                history = history.ifEmpty { loadLegacyHistory(dao, conversationId) },
                appliedRuntimeRunIds = conversation.appliedRuntimeRunIdsJson.toStringList(),
                input = "", isStreaming = false,
                thinkingEnabled = conversation.reasoningEffortValue.enablesReasoning,
                reasoningEffort = conversation.reasoningEffortValue,
                modelId = conversation.modelId, archivedAt = conversation.archivedAt, pinnedAt = conversation.pinnedAt, groupId = conversation.groupId,
                messageStartIndex = page.startIndex,
                hasEarlierMessages = page.hasEarlierMessages,
                earlierStatsPrefix = page.earlierStatsPrefix,
            )
            RoleplayConversationReducer.decorate(state.copy(roleplayOriginalContents =
                loadRoleplayMessageContents(dao, conversationId, RoleplayConversationReducer.requiredOriginalContentIds(state))))
        }
    }

    suspend fun loadEarlierMessages(context: Context, conversationId: String, before: Int): MessagePage =
        withContext(Dispatchers.IO) {
            val database = EtaDatabase.get(context.applicationContext)
            database.withTransaction { loadMessagePage(database.conversationDao(), conversationId, before) }
        }

    suspend fun loadRecentMessages(context: Context, conversationId: String): MessagePage =
        loadEarlierMessages(context, conversationId, Int.MAX_VALUE)

    fun shouldReleaseEarlierMessages(messageCount: Int): Boolean = messageCount > MESSAGE_LOAD_PAGE_SIZE * 3

    suspend fun loadRoleplayMessageContents(context: Context, conversationId: String, ids: Set<String>): Map<String, String> =
        withContext(Dispatchers.IO) {
            val database = EtaDatabase.get(context.applicationContext)
            database.withTransaction { loadRoleplayMessageContents(database.conversationDao(), conversationId, ids) }
        }

    private suspend fun loadRoleplayMessageContents(dao: ConversationDao, conversationId: String, ids: Set<String>): Map<String, String> =
        buildMap {
            for (page in ids.chunked(MESSAGE_LOAD_PAGE_SIZE)) {
                dao.messageContents(conversationId, page).forEach { row ->
                    put(row.id, dao.restoreText("conversation_messages", row.id, "content", row.content))
                }
            }
        }

    private suspend fun loadMessagePage(dao: ConversationDao, conversationId: String, before: Int): MessagePage {
        val rows = dao.messagesBefore(conversationId, before, MESSAGE_LOAD_PAGE_SIZE)
        val startIndex = rows.firstOrNull()?.sortIndex ?: 0
        val hasEarlier = dao.hasMessagesBefore(conversationId, startIndex)
        val earlierStatsPrefix = if (hasEarlier) {
            loadEarlierStatsPrefix(dao, conversationId, startIndex)
        } else {
            SessionStatsPrefixState.Empty
        }
        return MessagePage(
            messages = rows.mapNotNull { it.toMessageOrNull() },
            startIndex = startIndex,
            hasEarlierMessages = hasEarlier,
            earlierStatsPrefix = earlierStatsPrefix,
        )
    }

    private suspend fun loadEarlierStatsPrefix(
        dao: ConversationDao,
        conversationId: String,
        before: Int,
    ): SessionStatsPrefixState {
        if (before <= 0) return SessionStatsPrefixState.Empty
        val fold = SessionStatsFold()
        var after = Int.MIN_VALUE
        while (true) {
            val rows = dao.statsRowsPage(conversationId, after, before, STATS_LOAD_PAGE_SIZE)
            if (rows.isEmpty()) break
            for (row in rows) {
                when (row.type) {
                    TYPE_ASSISTANT -> {
                        val usage = TokenUsageUi(
                            contextTokens = row.contextTokens,
                            inputTokens = row.inputTokens,
                            outputTokens = row.outputTokens,
                            reasoningTokens = row.reasoningTokens,
                            cachedTokens = row.cachedTokens,
                            cacheWriteTokens = row.cacheWriteTokens,
                            stepCount = row.stepCount,
                            llmMs = row.llmMs,
                            toolMs = row.toolMs,
                            ttftMs = row.ttftMs,
                            ttftSteps = row.ttftSteps,
                            decodeMs = row.decodeMs,
                            decodeTokens = row.decodeTokens,
                        ).takeUnless { it.isEmpty }
                        usage?.let { fold.acceptMainUsage(it) }
                    }

                    TYPE_SYSTEM_NOTICE -> {
                        val code = SystemNoticeCode.fromWireValue(row.content) ?: continue
                        val noticeUsage = TokenUsageUi(
                            contextTokens = if (code == SystemNoticeCode.ContextCompaction) null else row.contextTokens,
                            inputTokens = row.inputTokens,
                            outputTokens = row.outputTokens,
                            reasoningTokens = row.reasoningTokens,
                            cachedTokens = row.cachedTokens,
                            cacheWriteTokens = row.cacheWriteTokens,
                            requestKind = if (code == SystemNoticeCode.ContextCompaction) {
                                AgentTokenUsage.REQUEST_KIND_COMPACTION
                            } else {
                                null
                            },
                            stepCount = row.stepCount,
                            llmMs = row.llmMs,
                            toolMs = row.toolMs,
                            ttftMs = row.ttftMs,
                            ttftSteps = row.ttftSteps,
                            decodeMs = row.decodeMs,
                            decodeTokens = row.decodeTokens,
                        ).takeUnless { it.isEmpty }
                        if (code == SystemNoticeCode.ContextCompaction) {
                            val storedBefore = if (noticeUsage != null) row.contextTokens else null
                            val legacyContextTokens = if (storedBefore != null) null else row.contextTokens
                            val payload = decodeCompactionPayload(row.compactionPayload)
                            fold.acceptCompaction(
                                archiveId = row.compactionArchiveId.orEmpty(),
                                detail = row.resultSummary,
                                tokensBefore = storedBefore,
                                usage = noticeUsage,
                                running = false,
                                outcome = payload.outcome,
                                summaryText = payload.summaryText,
                                coveredUserTurns = payload.coveredUserTurns,
                                contextTokens = legacyContextTokens,
                            )
                        } else {
                            noticeUsage?.let { fold.acceptMainUsage(it) }
                        }
                    }

                    TYPE_TOOL -> {
                        if (row.toolName == AgentSubagentToolCatalog.TOOL_NAME) {
                            if (row.inputTokens != null || row.outputTokens != null || row.cachedTokens != null) {
                                fold.acceptSubagent(
                                    inputTokens = row.inputTokens ?: 0,
                                    cachedTokens = row.cachedTokens ?: 0,
                                    outputTokens = row.outputTokens ?: 0,
                                )
                            } else if (row.content.isNotBlank()) {
                                val raw = if (row.content.startsWith(ChunkedTextDao.REFERENCE_PREFIX)) {
                                    dao.restoreText("conversation_messages", row.id, "content", row.content)
                                } else {
                                    row.content
                                }
                                SubagentActivitySnapshot.decode(raw)?.usage?.let { subUsage ->
                                    fold.acceptSubagent(
                                        inputTokens = subUsage.inputTokens,
                                        cachedTokens = subUsage.cachedTokens,
                                        outputTokens = subUsage.outputTokens,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (rows.size < STATS_LOAD_PAGE_SIZE) break
            after = rows.last().sortIndex
        }
        return fold.toPrefixState()
    }

    suspend fun loadAllMessages(context: Context, conversationId: String): List<AgentChatMessageUi> =
        withContext(Dispatchers.IO) {
            val database = EtaDatabase.get(context.applicationContext)
            database.withTransaction {
                val dao = database.conversationDao()
                buildList {
                    var offset = 0
                    while (true) {
                        val page = dao.messagesPage(conversationId, MESSAGE_LOAD_PAGE_SIZE, offset)
                        page.mapNotNullTo(this) { it.toMessageOrNull() }
                        if (page.size < MESSAGE_LOAD_PAGE_SIZE) break
                        offset += page.size
                    }
                }
            }
        }

    suspend fun searchConversationIds(
        context: Context,
        query: String,
        matchingNoticeCodes: List<SystemNoticeCode> = emptyList(),
    ): Set<String> = ConversationSearchRepository.search(context, query, matchingNoticeCodes.map { it.wireValue })

    fun unloadConversation(state: AgentChatHomeUiState): AgentChatHomeUiState = state.copy(
        messages = listOfNotNull(state.messages.lastOrNull {
            it !is SystemNoticeMessageUi || it.code != SystemNoticeCode.RunPerformance
        }?.let { message -> when (message) {
            is UserMessageUi -> message.copy(content = message.content.take(256), images = emptyList())
            is AgentMessageUi -> message.copy(content = message.content.take(256), sources = emptyList())
            is ThinkingMessageUi -> message.copy(content = message.content.take(256))
            is ToolActivityMessageUi -> message.copy(
                argumentsSummary = message.argumentsSummary.take(256),
                command = message.command?.let { raw ->
                    if (FileActivityPayload.isEncoded(raw)) {
                        FileActivityPayload.sanitizeForWire(raw, 512)
                    } else {
                        raw.take(256)
                    }
                },
                resultSummary = message.resultSummary?.take(256),
            )
            is SystemNoticeMessageUi -> message.copy(detail = message.detail?.take(256), summaryText = null)
            else -> message
        } }),
        history = emptyList(), journal = emptyList(), roleplay = null, roleplayMessages = RoleplayMessageState(),
        appliedRuntimeRunIds = emptyList(), isConversationLoaded = false, messageStartIndex = 0, hasEarlierMessages = false,
        earlierStatsPrefix = SessionStatsPrefixState.Empty, liveTurnUsage = null,
        conversationCharacterName = state.roleplay?.characterName ?: state.conversationCharacterName,
        conversationCharacterAvatarPath = state.roleplay?.avatarPath ?: state.conversationCharacterAvatarPath,
        roleplayOriginalContents = emptyMap(),
    )

    private suspend fun loadCharacterSummary(dao: ConversationDao, conversationId: String): Pair<String?, String?>? {
        val stored = dao.roleplayJsonRow(conversationId)?.takeIf { it.isNotBlank() } ?: return null
        return dao.openTextStream("conversations", conversationId, "roleplay", stored).use { stream ->
            JsonReader(stream.reader(Charsets.UTF_8)).use { reader ->
                var name: String? = null
                var avatarPath: String? = null
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "characterName" -> name = reader.nextString()
                        "avatarPath" -> if (reader.peek() == JsonToken.NULL) reader.nextNull() else avatarPath = reader.nextString()
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                check(reader.peek() == JsonToken.END_DOCUMENT) { "Invalid roleplay payload trailing data" }
                name to avatarPath
            }
        }
    }

    private fun decodeCheckpoint(dao: ConversationDao, conversationId: String, field: String, stored: String?): List<AgentModelClient.ConversationMessage> {
        if (stored.isNullOrBlank()) return emptyList()
        return dao.openTextStream("conversation_context_checkpoints", conversationId, field, stored).use { stream ->
            AgentConversationCodec.decodeTranscript(stream)
        }
    }

    private suspend fun loadLegacyHistory(dao: ConversationDao, conversationId: String): List<AgentModelClient.ConversationMessage> =
        buildList {
            var offset = 0
            while (true) {
                val page = dao.legacyMessageRowsPage(conversationId, MESSAGE_LOAD_PAGE_SIZE, offset)
                    .map { dao.restoreMessage(it) }
                // Legacy paging only selects user and assistant rows. Their paired UI markers
                // might lie outside this page. Never synthesize model input for an unsent turn.
                val candidates = page.filter { it.type == TYPE_USER }.map { OfflineTurn37.PREFIX + it.id }
                val unsent = if (candidates.isEmpty()) emptySet() else
                    dao.messageContents(conversationId, candidates).mapTo(hashSetOf()) { it.id.removePrefix(OfflineTurn37.PREFIX) }
                addAll(page.filterNot { it.id in unsent }.toLegacyHistory())
                if (page.size < MESSAGE_LOAD_PAGE_SIZE) break
                offset += page.size
            }
        }

    private val ConversationMetadata.reasoningEffortValue: ReasoningEffort
        get() = ReasoningEffort.fromWireValue(reasoningEffort) ?: ReasoningEffort.DEFAULT

    private fun AgentChatMessageUi.toEntityOrNull(
        conversationId: String,
        sortIndex: Int,
    ): ConversationMessageEntity? =
        when (this) {
            is UserMessageUi -> ConversationMessageEntity(
                id = id,
                conversationId = conversationId,
                sortIndex = sortIndex,
                type = TYPE_USER,
                content = content,
                imagesJson = images.toJsonArrayString(),
                argumentsSummary = ReferenceTokens.encode(references).takeIf { it.isNotEmpty() },
                isEdited = isEdited,
            )

            is AgentMessageUi -> {
                if (content.isBlank() && isStreaming) {
                    null
                } else {
                    ConversationMessageEntity(
                        id = id,
                        conversationId = conversationId,
                        sortIndex = sortIndex,
                        type = TYPE_ASSISTANT,
                        content = content,
                        renderMarkdown = renderMarkdown,
                        contextTokens = usage?.contextTokens,
                        inputTokens = usage?.inputTokens,
                        outputTokens = usage?.outputTokens,
                        reasoningTokens = usage?.reasoningTokens,
                        cachedTokens = usage?.cachedTokens,
                        cacheWriteTokens = usage?.cacheWriteTokens,
                        stepCount = usage?.stepCount,
                        llmMs = usage?.llmMs,
                        toolMs = usage?.toolMs,
                        ttftMs = usage?.ttftMs,
                        ttftSteps = usage?.ttftSteps,
                        decodeMs = usage?.decodeMs,
                        decodeTokens = usage?.decodeTokens,
                        sourcesJson = sources.toSourcesJsonString(),
                        savingsModelName = savingsModelName,
                        savingsDefaultModelId = savingsDefaultModelId,
                    )
                }
            }

            is SystemNoticeMessageUi -> ConversationMessageEntity(
                id = id,
                conversationId = conversationId,
                sortIndex = sortIndex,
                type = TYPE_SYSTEM_NOTICE,
                content = code.wireValue,
                // 系统通知复用空闲的 argumentsSummary 列持久化压缩摘要、覆盖轮数与显式终态，无需数据库迁移。
                argumentsSummary = when (code) {
                    SystemNoticeCode.ContextCompaction -> encodeCompactionPayload(summaryText, coveredUserTurns, compactionOutcome)
                    SystemNoticeCode.ModelRetry -> retryProgress?.let {
                        JSONObject().put("round", it.round).put("attempt", it.attempt).put("max", it.maxAttempts).toString()
                    }
                    else -> null
                },
                resultSummary = detail,
                contextTokens = contextTokens ?: tokensBefore ?: if (code == SystemNoticeCode.ContextCompaction) null else usage?.contextTokens,
                inputTokens = usage?.inputTokens,
                outputTokens = usage?.outputTokens,
                reasoningTokens = usage?.reasoningTokens,
                cachedTokens = usage?.cachedTokens,
                cacheWriteTokens = usage?.cacheWriteTokens,
                compactionArchiveId = archiveId.takeIf { it.isNotBlank() },
                stepCount = usage?.stepCount,
                llmMs = usage?.llmMs,
                toolMs = usage?.toolMs,
                ttftMs = usage?.ttftMs,
                ttftSteps = usage?.ttftSteps,
                decodeMs = usage?.decodeMs,
                decodeTokens = usage?.decodeTokens,
                renderMarkdown = false,
            )

            is ThinkingMessageUi -> ConversationMessageEntity(
                id = id,
                conversationId = conversationId,
                sortIndex = sortIndex,
                type = TYPE_THINKING,
                content = content,
                elapsedSeconds = elapsedSeconds,
            )

            is ToolActivityMessageUi -> {
                val subUsage = if (toolName == AgentSubagentToolCatalog.TOOL_NAME && !command.isNullOrBlank()) {
                    SubagentActivitySnapshot.decode(command)?.usage?.takeIf {
                        it.inputTokens > 0 || it.outputTokens > 0 || it.cachedTokens > 0
                    }
                } else {
                    null
                }
                ConversationMessageEntity(
                    id = id,
                    conversationId = conversationId,
                    sortIndex = sortIndex,
                    type = TYPE_TOOL,
                    content = command.orEmpty(),
                    inputTokens = subUsage?.inputTokens,
                    outputTokens = subUsage?.outputTokens,
                    reasoningTokens = subUsage?.reasoningTokens,
                    cachedTokens = subUsage?.cachedTokens,
                    cacheWriteTokens = subUsage?.cacheWriteTokens,
                    llmMs = subUsage?.llmMs,
                    toolName = toolName,
                    toolStatus = status.name,
                    argumentsSummary = argumentsSummary,
                    resultSummary = resultSummary,
                    imageCount = imageCount,
                )
            }

            is ToolSummaryMessageUi -> ConversationMessageEntity(
                id = id,
                conversationId = conversationId,
                sortIndex = sortIndex,
                type = TYPE_TOOL_SUMMARY,
                content = "",
                toolsJson = tools.toJsonArrayString(),
            )

            else -> null
        }

    private fun ConversationMessageEntity.toMessageOrNull(): AgentChatMessageUi? =
        when (type) {
            TYPE_USER -> UserMessageUi(
                id = id,
                content = content,
                images = imagesJson.toStringList(),
                references = ReferenceTokens.decode(argumentsSummary),
                isEdited = isEdited,
            )

            TYPE_ASSISTANT -> AgentMessageUi(
                savingsModelName = savingsModelName,
                savingsDefaultModelId = savingsDefaultModelId,
                id = id,
                content = content,
                isStreaming = false,
                renderMarkdown = renderMarkdown ?: true,
                usage = TokenUsageUi(
                    contextTokens = contextTokens,
                    inputTokens = inputTokens,
                    outputTokens = outputTokens,
                    reasoningTokens = reasoningTokens,
                    cachedTokens = cachedTokens,
                    cacheWriteTokens = cacheWriteTokens,
                    stepCount = stepCount,
                    llmMs = llmMs,
                    toolMs = toolMs,
                    ttftMs = ttftMs,
                    ttftSteps = ttftSteps,
                    decodeMs = decodeMs,
                    decodeTokens = decodeTokens,
                ).takeUnless { it.isEmpty },
                sources = sourcesJson.toSourceList(),
            )

            TYPE_SYSTEM_NOTICE -> SystemNoticeCode.fromWireValue(content)?.let { code ->
                val noticeUsage = TokenUsageUi(
                    contextTokens = if (code == SystemNoticeCode.ContextCompaction) null else contextTokens,
                    inputTokens = inputTokens,
                    outputTokens = outputTokens,
                    reasoningTokens = reasoningTokens,
                    cachedTokens = cachedTokens,
                    cacheWriteTokens = cacheWriteTokens,
                    requestKind = if (code == SystemNoticeCode.ContextCompaction) {
                        AgentTokenUsage.REQUEST_KIND_COMPACTION
                    } else null,
                    stepCount = stepCount,
                    llmMs = llmMs,
                    toolMs = toolMs,
                    ttftMs = ttftMs,
                    ttftSteps = ttftSteps,
                    decodeMs = decodeMs,
                    decodeTokens = decodeTokens,
                ).takeUnless { it.isEmpty }
                val storedBefore = if (code == SystemNoticeCode.ContextCompaction && noticeUsage != null) {
                    contextTokens
                } else null
                val payload = if (code == SystemNoticeCode.ContextCompaction) {
                    decodeCompactionPayload(argumentsSummary)
                } else {
                    CompactionPayload.Empty
                }
                SystemNoticeMessageUi(
                    id = id,
                    code = code,
                    detail = resultSummary,
                    contextTokens = if (storedBefore != null || (code != SystemNoticeCode.ContextCompaction && noticeUsage != null)) {
                        null
                    } else {
                        contextTokens
                    },
                    usage = noticeUsage,
                    archiveId = compactionArchiveId.orEmpty(),
                    tokensBefore = storedBefore,
                    summaryText = payload.summaryText,
                    coveredUserTurns = payload.coveredUserTurns,
                    compactionOutcome = payload.outcome,
                    retryProgress = if (code == SystemNoticeCode.ModelRetry && !argumentsSummary.isNullOrEmpty()) {
                        runCatching {
                            val json = JSONObject(argumentsSummary)
                            RetryProgress(json.getInt("round"), json.getInt("attempt"), json.getInt("max"))
                                .takeIf { it.round >= 0 && it.attempt in 1..it.maxAttempts }
                        }.getOrNull()
                    } else null,
                )
            }

            TYPE_THINKING -> ThinkingMessageUi(
                id = id,
                content = content,
                isStreaming = false,
                elapsedSeconds = elapsedSeconds,
                collapsed = true,
            )

            TYPE_TOOL -> ToolActivityMessageUi(
                id = id,
                toolName = toolName.orEmpty(),
                status = toolStatus.orEmpty().toToolStatus(),
                argumentsSummary = argumentsSummary.orEmpty(),
                command = content.takeIf(String::isNotBlank),
                resultSummary = resultSummary,
                imageCount = imageCount,
            )

            TYPE_TOOL_SUMMARY -> ToolSummaryMessageUi(
                id = id,
                tools = toolsJson.toStringList(),
            )

            else -> null
        }

    private fun String.toToolStatus(): ToolActivityStatusUi =
        runCatching { ToolActivityStatusUi.valueOf(this) }.getOrNull()
            ?.let { status ->
                if (status == ToolActivityStatusUi.Running) ToolActivityStatusUi.Unknown else status
            }
            ?: ToolActivityStatusUi.Unknown

    private fun List<String>.toJsonArrayString(): String =
        JSONArray().also { array ->
            forEach { array.put(it) }
        }.toString()

    private fun String.toStringList(): List<String> =
        runCatching {
            val array = JSONArray(this)
            buildList {
                for (index in 0 until array.length()) {
                    array.optString(index).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }.getOrDefault(emptyList())

    private fun List<MessageSourceUi>.toSourcesJsonString(): String =
        if (isEmpty()) {
            "[]"
        } else {
            JSONArray().also { array ->
                forEach { source ->
                    array.put(
                        JSONObject()
                            .put("url", source.url)
                            .put("title", source.title),
                    )
                }
            }.toString()
        }

    private fun String.toSourceList(): List<MessageSourceUi> =
        if (isBlank() || this == "[]") {
            emptyList()
        } else {
            runCatching {
                val array = JSONArray(this)
                buildList {
                    for (index in 0 until array.length()) {
                        val item = array.optJSONObject(index) ?: continue
                        val url = item.optString("url").trim()
                        if (url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)) {
                            add(MessageSourceUi(url = url, title = item.optString("title").trim()))
                        }
                    }
                }
            }.getOrDefault(emptyList())
        }

    private fun List<ConversationMessageEntity>.toLegacyHistory(): List<AgentModelClient.ConversationMessage> =
        mapNotNull { message ->
            when (message.type) {
                TYPE_USER -> AgentModelClient.ConversationMessage(
                    role = "user",
                    content = message.content,
                )
                TYPE_ASSISTANT -> message.content
                    .takeIf { it.isNotBlank() }
                    ?.let { content ->
                        AgentModelClient.ConversationMessage(
                            role = "assistant",
                            content = content,
                        )
                    }
                else -> null
            }
        }

    private const val TYPE_USER = "user"
    private const val TYPE_ASSISTANT = "assistant"
    private data class CompactionPayload(
        val summaryText: String? = null,
        val coveredUserTurns: Int? = null,
        val outcome: CompactionOutcome? = null,
    ) {
        companion object {
            val Empty = CompactionPayload()
        }
    }

    private fun encodeCompactionPayload(
        summaryText: String?,
        coveredUserTurns: Int?,
        outcome: CompactionOutcome?,
    ): String? {
        val cleaned = summaryText?.trim().orEmpty()
        val turns = coveredUserTurns?.takeIf { it > 0 }
        if (cleaned.isEmpty() && turns == null && outcome == null) return null
        return JSONObject().apply {
            put("schema", COMPACTION_PAYLOAD_SCHEMA_V1)
            if (cleaned.isNotEmpty()) put("summary", cleaned)
            if (turns != null) put("covered_turns", turns)
            if (outcome != null) put("outcome", outcome.wireValue)
        }.toString()
    }

    private fun decodeCompactionPayload(raw: String?): CompactionPayload {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return CompactionPayload.Empty
        if (text.startsWith("{") && text.contains("\"$COMPACTION_PAYLOAD_SCHEMA_V1\"")) {
            val parsed = runCatching { JSONObject(text) }.getOrNull()
            if (parsed != null && parsed.optString("schema") == COMPACTION_PAYLOAD_SCHEMA_V1) {
                val summary = parsed.optString("summary").takeIf(String::isNotBlank)
                val turns = parsed.optInt("covered_turns", 0).takeIf { it > 0 }
                val outcome = CompactionOutcome.fromWireValue(
                    parsed.optString("outcome").takeIf(String::isNotBlank),
                )
                return CompactionPayload(summaryText = summary, coveredUserTurns = turns, outcome = outcome)
            }
        }
        return CompactionPayload(summaryText = text)
    }

    private const val COMPACTION_PAYLOAD_SCHEMA_V1 = "eta_compaction_v1"
    private const val TYPE_SYSTEM_NOTICE = "system_notice"
    private const val TYPE_THINKING = "thinking"
    private const val TYPE_TOOL = "tool"
    private const val TYPE_TOOL_SUMMARY = "tool_summary"
    private const val MESSAGE_LOAD_PAGE_SIZE = 128
    private const val STATS_LOAD_PAGE_SIZE = 256
    private const val LEGACY_UNNAMED_TITLE = "新对话"
}
