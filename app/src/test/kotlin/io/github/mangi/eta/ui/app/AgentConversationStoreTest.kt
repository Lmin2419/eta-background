package io.github.mangi.eta.ui.app

import android.content.Context
import io.github.mangi.eta.agent.model.AgentConversationCodec
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.roleplay.CharacterCardCodec
import io.github.mangi.eta.agent.roleplay.RoleplayBinding
import io.github.mangi.eta.agent.roleplay.RoleplayMessageLink
import io.github.mangi.eta.agent.roleplay.RoleplayMessageState
import io.github.mangi.eta.data.db.ConversationEntity
import io.github.mangi.eta.data.db.ConversationMessageEntity
import io.github.mangi.eta.data.db.ConversationStateEntity
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.ui.model.AgentChatHomeUiState
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.CompactionOutcome
import io.github.mangi.eta.ui.model.SessionStatsFold
import io.github.mangi.eta.ui.model.SystemNoticeCode
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.TokenUsageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.ToolActivityStatusUi
import io.github.mangi.eta.ui.model.UserMessageUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 36], qualifiers = "en-rUS")
class AgentConversationStoreTest {
    @get:org.junit.Rule val database = io.github.mangi.eta.data.db.TestDatabaseRule()

    private lateinit var context: Context

    @Test fun referencesRoundTripUsingExistingUserMessageMetadata() = runBlocking {
        val text = "看下＠conv-1234"
        val refs = io.github.mangi.eta.ui.app.composer.ReferenceTokens.withTypedIds(text, emptyList(), emptyList(), null)
        val user = UserMessageUi("user-ref", text, references = refs)
        val state = AgentChatHomeUiState(messages = listOf(user), input = "", isStreaming = false, thinkingEnabled = false)
        AgentConversationStore.save(context, "ref", mapOf("ref" to state), mapOf("ref" to "引用"), mapOf("ref" to 1L))
        val restored = checkNotNull(AgentConversationStore.loadConversation(context, "ref"))
        val message = restored.messages.single() as UserMessageUi
        assertEquals(text, message.content)
        assertEquals(refs.map { it.payload }, message.references.map { it.payload })
        assertEquals(refs.map { it.start to it.end }, message.references.map { it.start to it.end })
    }

    @Test fun waitingTurnsStayOutOfModelHistoryAcrossReload() = runBlocking {
        val a = UserMessageUi("user-first", "待发一")
        val b = UserMessageUi("user-second", "待发二")
        val marker = OfflineTurn37.marker(b, "waiting")
        val state = AgentChatHomeUiState(
            messages = listOf(a, OfflineTurn37.marker(a, "waiting"), b, marker),
            input = "", isStreaming = false, thinkingEnabled = false,
        )
        AgentConversationStore.save(context, "offline", mapOf("offline" to state),
            mapOf("offline" to "待发"), mapOf("offline" to 1L))
        val restored = checkNotNull(AgentConversationStore.loadConversation(context, "offline"))
        assertTrue(restored.history.isEmpty())
        assertTrue(restored.journal.isEmpty())
        assertEquals(b, OfflineTurn37.pending(restored.messages, marker.id))
    }

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    @Test
    fun repeatedSavePreservesRoleBindingRevisionsPendingRewriteAndOriginalJournal() = runBlocking {
        val original = AgentModelClient.ConversationMessage(
            role = "assistant", content = "原始回答", messageId = "assistant-role-1",
        )
        val binding = RoleplayBinding(
            characterId = "character-1",
            cardSnapshotJson = CharacterCardCodec.encodeJson(CharacterCardCodec.create("旅人")),
            characterName = "旅人", userName = "朋友", userDescription = "同行的伙伴",
        )
        val state = AgentChatHomeUiState(
            messages = listOf(AgentMessageUi(id = original.messageId, content = original.content, isStreaming = false)),
            input = "", isStreaming = false, thinkingEnabled = false,
            journal = listOf(original), history = listOf(original), roleplay = binding,
            roleplayMessages = RoleplayMessageState(
                links = mapOf(original.messageId to RoleplayMessageLink(original.messageId)),
                pendingRewrites = mapOf("rewrite-in-flight" to original.messageId),
            ),
        )
        var role = RoleplayConversationReducer.edit(state, original.messageId, "用户修订的回答")!!
        repeat(2) {
            AgentConversationStore.save(
                context, "role", mapOf("role" to role, "ordinary" to AgentChatHomeUiState(
                    messages = listOf(UserMessageUi(id = "ordinary-user", content = "查看电量")),
                    input = "", isStreaming = false, thinkingEnabled = false,
                )), mapOf("role" to "旅人", "ordinary" to "查看电量"), mapOf("role" to 1L, "ordinary" to 2L),
            )
            val restored = AgentConversationStore.load(context)
            role = restored.conversationsById.getValue("role")
            assertEquals(binding, role.roleplay)
            assertEquals(listOf(original), role.journal)
            assertEquals("用户修订的回答", role.history.single().content)
            assertEquals("rewrite-in-flight", role.roleplayMessages.pendingRewrites.keys.single())
            assertEquals(listOf("原始回答", "用户修订的回答"), role.roleplayMessages.revisions.getValue(original.messageId).candidates)
            assertEquals(2, (role.messages.single() as AgentMessageUi).candidateCount)
            assertEquals(null, restored.conversationsById.getValue("ordinary").roleplay)
            assertTrue(restored.conversationsById.getValue("ordinary").roleplayMessages.revisions.isEmpty())
        }
        val switched = RoleplayConversationReducer.select(role, original.messageId, 0)!!
        assertEquals("原始回答", switched.history.single().content)
        assertEquals(listOf(original), switched.journal)
    }

    @Test
    fun saveAndLoadPreservesConversations() {
        val conversation = AgentChatHomeUiState(
            messages = listOf(
                UserMessageUi(
                    id = "user-1",
                    content = "看一下当前屏幕",
                    isEdited = true,
                ),
                ThinkingMessageUi(
                    id = "thinking-1",
                    content = "需要先观察屏幕",
                    isStreaming = false,
                    elapsedSeconds = 3,
                    collapsed = true,
                ),
                ToolActivityMessageUi(
                    id = "tool-1",
                    toolName = "run_command",
                    status = ToolActivityStatusUi.Success,
                    argumentsSummary = "执行命令 · Android · root",
                    command = "pm list packages | head",
                    resultSummary = "ok=true, chars=100",
                    imageCount = 1,
                ),
                AgentMessageUi(
                    id = "assistant-1",
                    content = "| 项目 | 内容 |\n| --- | --- |\n| 电量 | 88% |",
                    isStreaming = false,
                    renderMarkdown = true,
                    usage = TokenUsageUi(
                        contextTokens = 100,
                        inputTokens = 30,
                        outputTokens = 40,
                        reasoningTokens = 20,
                        cachedTokens = 10,
                        cacheWriteTokens = 5,
                    ),
                ),
                SystemNoticeMessageUi(
                    id = "compaction-1",
                    code = SystemNoticeCode.ContextCompaction,
                    detail = "上下文已压缩（fold-1）",
                    usage = TokenUsageUi(
                        inputTokens = 95,
                        outputTokens = 12,
                        cachedTokens = 90,
                        cacheWriteTokens = 2,
                        requestKind = io.github.mangi.eta.agent.runtime.AgentTokenUsage.REQUEST_KIND_COMPACTION,
                    ),
                    archiveId = "fold-1",
                    tokensBefore = 92,
                ),
            ),
            history = listOf(
                io.github.mangi.eta.agent.model.AgentModelClient.ConversationMessage(
                    role = "user",
                    content = "看一下当前屏幕",
                ),
                io.github.mangi.eta.agent.model.AgentModelClient.ConversationMessage(
                    role = "assistant",
                    content = "",
                    reasoningContent = "需要先观察屏幕",
                    toolCallsJson = """[{"id":"toolu_1","type":"function","function":{"name":"observe_screen","arguments":"{}"}}]""",
                ),
                io.github.mangi.eta.agent.model.AgentModelClient.ConversationMessage(
                    role = "tool",
                    content = "{\"ok\":true}",
                    toolCallId = "toolu_1",
                ),
                io.github.mangi.eta.agent.model.AgentModelClient.ConversationMessage(
                    role = "assistant",
                    content = "| 项目 | 内容 |\n| --- | --- |\n| 电量 | 88% |",
                ),
            ),
            input = "不应该保存草稿",
            isStreaming = true,
            thinkingEnabled = true,
            reasoningEffort = ReasoningEffort.HIGH,
        )

        runBlocking {
            AgentConversationStore.save(
                context = context,
                selectedConversationId = "conv-1",
                conversationsById = mapOf("conv-1" to conversation),
                titles = mapOf("conv-1" to "屏幕分析"),
                updatedAt = mapOf("conv-1" to 1234L),
            )
        }

        val snapshot = AgentConversationStore.load(context)

        assertEquals("conv-1", snapshot.selectedConversationId)
        assertEquals("屏幕分析", snapshot.titles.getValue("conv-1"))
        assertEquals(1234L, snapshot.updatedAt.getValue("conv-1"))
        val restored = snapshot.conversationsById.getValue("conv-1")
        assertEquals("", restored.input)
        assertFalse(restored.isStreaming)
        assertTrue(restored.thinkingEnabled)
        assertEquals(ReasoningEffort.HIGH, restored.reasoningEffort)
        assertEquals(conversation.messages, restored.messages)
        assertEquals(conversation.history, restored.history)
    }

    @Test
    fun saveAndLoadPreservesSemanticSystemNoticesWithoutTranslatedContent() {
        val notice = SystemNoticeMessageUi(
            id = "assistant-run-1-1",
            code = SystemNoticeCode.RuntimeFailed,
            detail = "upstream timeout",
        )
        runBlocking {
            AgentConversationStore.save(
                context = context,
                selectedConversationId = "conv-notice",
                conversationsById = mapOf(
                    "conv-notice" to AgentChatHomeUiState(
                        messages = listOf(notice),
                        input = "",
                        isStreaming = false,
                        thinkingEnabled = false,
                    ),
                ),
                titles = mapOf("conv-notice" to ""),
                updatedAt = mapOf("conv-notice" to 1L),
            )
        }

        val snapshot = AgentConversationStore.load(context)
        assertEquals("", snapshot.titles.getValue("conv-notice"))
        assertEquals(
            notice,
            snapshot.conversationsById.getValue("conv-notice").messages.single(),
        )
    }

    @Test
    fun conversationModelBindingRoundTripsAndChangeAloneIsPersisted() = runBlocking {
        val user = UserMessageUi(id = "user-1", content = "你好")
        val base = AgentChatHomeUiState(
            messages = listOf(user), input = "", isStreaming = false, thinkingEnabled = false,
            reasoningEffort = ReasoningEffort.OFF,
        )
        val persistence = AgentConversationPersistence()
        fun snapshot(state: AgentChatHomeUiState) = AgentConversationStore.Snapshot(
            selectedConversationId = "conv-a",
            conversationsById = mapOf("conv-a" to state, "conv-b" to base),
            titles = mapOf("conv-a" to "A", "conv-b" to "B"),
            updatedAt = mapOf("conv-a" to 1L, "conv-b" to 1L),
        )
        persistence.save(context, snapshot(base.copy(modelId = "model-x")))
        assertEquals("model-x", AgentConversationStore.load(context).conversationsById.getValue("conv-a").modelId)

        persistence.save(context, snapshot(base.copy(modelId = "model-y")))
        val restored = AgentConversationStore.load(context).conversationsById
        assertEquals("model-y", restored.getValue("conv-a").modelId)
        assertEquals(null, restored.getValue("conv-b").modelId)
    }

    @Test
    fun unknownStoredEffortFallsBackToDefault() {
        runBlocking {
            EtaDatabase.get(context).conversationDao().replaceAll(
                conversations = listOf(
                    ConversationEntity(
                        id = "conv-unknown",
                        title = "Unknown",
                        thinkingEnabled = false,
                        reasoningEffort = "future_effort",
                        createdAt = 1L,
                        updatedAt = 1L,
                    )
                ),
                messages = emptyList(),
                state = ConversationStateEntity(selectedConversationId = "conv-unknown"),
            )
        }

        val restored = AgentConversationStore.load(context)
            .conversationsById
            .getValue("conv-unknown")

        assertEquals(ReasoningEffort.DEFAULT, restored.reasoningEffort)
        assertTrue(restored.thinkingEnabled)
    }

    @Test
    fun initialLoadKeepsOnlyTheSelectedMessageWindowAndEarlierPagesRemainComplete() {
        val longContent = "x".repeat(20_000)
        val primaryMessages = buildList {
            add(UserMessageUi(id = "conv-0-user-long", content = longContent))
            repeat(130) { index ->
                add(
                    AgentMessageUi(
                        id = "conv-0-assistant-$index",
                        content = "assistant-$index",
                        isStreaming = false,
                    )
                )
            }
        }
        val conversations = buildMap {
            put(
                "conv-0",
                AgentChatHomeUiState(
                    messages = primaryMessages,
                    input = "",
                    isStreaming = false,
                    thinkingEnabled = false,
                )
            )
            repeat(59) { index ->
                val id = "conv-${index + 1}"
                put(
                    id,
                    AgentChatHomeUiState(
                        messages = listOf(UserMessageUi(id = "$id-user", content = "message-$id")),
                        input = "",
                        isStreaming = false,
                        thinkingEnabled = false,
                    )
                )
            }
        }
        val titles = conversations.keys.associateWith { id -> "title-$id" }
        val updatedAt = conversations.keys.associateWith { id -> id.removePrefix("conv-").toLong() }

        runBlocking {
            AgentConversationStore.save(
                context = context,
                selectedConversationId = "conv-0",
                conversationsById = conversations,
                titles = titles,
                updatedAt = updatedAt,
            )
        }

        val snapshot = AgentConversationStore.load(context)

        assertEquals(60, snapshot.conversationsById.size)
        val restored = snapshot.conversationsById.getValue("conv-0")
        assertEquals(128, restored.messages.size)
        assertEquals(3, restored.messageStartIndex)
        assertTrue(restored.hasEarlierMessages)
        assertEquals("assistant-129", (restored.messages.last() as AgentMessageUi).content)
        assertTrue(snapshot.conversationsById.filterKeys { it != "conv-0" }.values.none { it.isConversationLoaded })
        val earlier = runBlocking { AgentConversationStore.loadEarlierMessages(context, "conv-0", restored.messageStartIndex) }
        assertEquals(0, earlier.startIndex)
        assertFalse(earlier.hasEarlierMessages)
        assertEquals(primaryMessages, earlier.messages + restored.messages)
        assertEquals(longContent, (earlier.messages.first() as UserMessageUi).content)
        assertEquals(primaryMessages, runBlocking { AgentConversationStore.loadAllMessages(context, "conv-0") })
    }

    @Test
    fun savingsAnswerKeepsItsOwnModelAndOriginalDefaultAcrossReload() = runBlocking {
        val answer = AgentMessageUi("assistant-example-1", "hello", savingsModelName = "Example · Small", savingsDefaultModelId = "usual")
        val following = AgentMessageUi("assistant-following-1", "next")
        val state = AgentChatHomeUiState(messages = listOf(answer, following), input = "", isStreaming = false, thinkingEnabled = false)
        AgentConversationStore.save(context, "chat", mapOf("chat" to state), mapOf("chat" to "Chat"), mapOf("chat" to 1L))
        assertEquals(listOf(answer, following), AgentConversationStore.loadAllMessages(context, "chat"))
    }

    @Test
    fun performanceSummaryDoesNotReplaceUnloadedOrColdStartConversationPreview() = runBlocking {
        val active = AgentChatHomeUiState(messages = emptyList(), input = "", isStreaming = false, thinkingEnabled = false)
        val answer = AgentMessageUi("assistant-dormant-1", "actual answer")
        val completed = active.copy(messages = listOf(answer,
            SystemNoticeMessageUi("assistant-dormant-performance", SystemNoticeCode.RunPerformance, "{}")))
        AgentConversationStore.save(context, "active", mapOf("active" to active, "dormant" to completed),
            mapOf("active" to "Active", "dormant" to "Dormant"), mapOf("active" to 2L, "dormant" to 1L))
        val preview = AgentConversationStore.load(context).conversationsById.getValue("dormant")
        assertFalse(preview.isConversationLoaded)
        assertEquals("actual answer", (preview.messages.single() as AgentMessageUi).content)
        assertEquals(listOf(answer), AgentConversationStore.unloadConversation(completed).messages)
        assertEquals(2, AgentConversationStore.loadAllMessages(context, "dormant").size)
    }

    @Test
    fun unopenedConversationOnlyReadsItsBoundedPreview() = runBlocking {
        val dao = EtaDatabase.get(context).conversationDao()
        dao.insertConversations(listOf(
            ConversationEntity("active", "当前", false, createdAt = 1L, updatedAt = 2L),
            ConversationEntity("dormant", "未打开", false, revisionsJson = "invalid deferred revisions",
                createdAt = 1L, updatedAt = 1L),
        ))
        dao.insertMessages(listOf(ConversationMessageEntity("dormant-last", "dormant", 0, "assistant", "内容".repeat(20_000))))
        dao.insertState(ConversationStateEntity(selectedConversationId = "active"))

        val dormant = AgentConversationStore.load(context).conversationsById.getValue("dormant")

        assertFalse(dormant.isConversationLoaded)
        assertTrue(dormant.history.isEmpty())
        assertTrue(dormant.journal.isEmpty())
        assertEquals(256, (dormant.messages.single() as AgentMessageUi).content.length)
    }

    @Test
    fun unloadedCharacterKeepsItsIdentityWithoutRetainingTheCard() = runBlocking {
        val base = AgentChatHomeUiState(messages = emptyList(), input = "", isStreaming = false, thinkingEnabled = false)
        val role = base.copy(roleplay = RoleplayBinding(
            characterId = "character", cardSnapshotJson = "角色😀".repeat(20_000), characterName = "旅人",
            avatarPath = "/test/avatar.png", userDescription = "很长的用户设定".repeat(5_000),
        ))
        AgentConversationStore.save(context, "active", mapOf("active" to base, "role" to role),
            mapOf("active" to "当前", "role" to "旅人"), mapOf("active" to 2L, "role" to 1L))

        val placeholder = AgentConversationStore.load(context).conversationsById.getValue("role")

        assertFalse(placeholder.isConversationLoaded)
        assertEquals(null, placeholder.roleplay)
        assertEquals("旅人", placeholder.conversationCharacterName)
        assertEquals("/test/avatar.png", placeholder.conversationCharacterAvatarPath)
        val unloaded = AgentConversationStore.unloadConversation(role)
        assertEquals(null, unloaded.roleplay)
        assertEquals("旅人", unloaded.conversationCharacterName)
        assertEquals("/test/avatar.png", unloaded.conversationCharacterAvatarPath)
    }

    @Test
    fun searchFindsUnloadedChunkBoundariesAndTreatsSqlWildcardsLiterally() = runBlocking {
        val dao = EtaDatabase.get(context).conversationDao()
        dao.insertConversations(listOf(
            ConversationEntity("literal", "文字", false, createdAt = 1L, updatedAt = 1L),
            ConversationEntity("other", "另一条", false, createdAt = 1L, updatedAt = 2L),
        ))
        dao.insertMessages(listOf(
            ConversationMessageEntity("literal-message", "literal", 0, "assistant", "x".repeat(16_381) + "跨越边界 100%_done"),
            ConversationMessageEntity("other-message", "other", 0, "assistant", "100xxfinished"),
        ))

        assertEquals(setOf("literal"), AgentConversationStore.searchConversationIds(context, "跨越边界"))
        assertEquals(setOf("literal"), AgentConversationStore.searchConversationIds(context, "%_"))
        assertEquals(setOf("literal"), AgentConversationStore.searchConversationIds(context, "DONE"))
        assertEquals(emptySet<String>(), AgentConversationStore.searchConversationIds(context, "eta:chunks"))
        assertEquals(emptySet<String>(), AgentConversationStore.searchConversationIds(context, "[]"))
    }

    @Test
    fun searchRetainsUnicodeCaseFoldingAndQueriesSpanningManyChunks() = runBlocking {
        val dao = EtaDatabase.get(context).conversationDao()
        dao.insertConversations(listOf(
            ConversationEntity("unicode", "文字", false, createdAt = 1L, updatedAt = 1L),
            ConversationEntity("large", "长文字", false, createdAt = 1L, updatedAt = 2L),
            ConversationEntity("folded", "兼容字符", false, createdAt = 1L, updatedAt = 3L),
        ))
        val query = "开始" + "a".repeat(60_000) + "结束"
        dao.insertMessages(listOf(
            ConversationMessageEntity("unicode-message", "unicode", 0, "assistant", "äpfel"),
            ConversationMessageEntity("large-message", "large", 0, "assistant", "前缀$query 后缀"),
            ConversationMessageEntity("folded-message", "folded", 0, "assistant", "İKſ"),
        ))

        assertEquals(setOf("unicode"), AgentConversationStore.searchConversationIds(context, "ÄPFEL"))
        assertEquals(setOf("large"), AgentConversationStore.searchConversationIds(context, query))
        assertEquals(setOf("folded"), AgentConversationStore.searchConversationIds(context, "iks"))
    }

    @Test
    fun searchIncludesMatchingLocalizedNoticeCodesFromEarlierMessages() = runBlocking {
        val dao = EtaDatabase.get(context).conversationDao()
        dao.insertConversations(listOf(ConversationEntity("notice", "标题", false, createdAt = 1L, updatedAt = 1L)))
        dao.insertMessages(listOf(
            ConversationMessageEntity("old-notice", "notice", 0, "system_notice", SystemNoticeCode.Interrupted.wireValue),
            ConversationMessageEntity("new-message", "notice", 1, "assistant", "新的回答"),
        ))

        assertEquals(setOf("notice"), AgentConversationStore.searchConversationIds(context, "已中断", listOf(SystemNoticeCode.Interrupted)))
    }

    @Test
    fun savePreservesCompleteContextAndDisplayedMessages() {
        val displayedContent = "展示消息-${"d".repeat(120_000)}"
        val history = buildList {
            repeat(20) { index ->
                add(
                    AgentModelClient.ConversationMessage(
                        role = "assistant",
                        content = "历史-$index-${"h".repeat(20_000)}",
                    )
                )
            }
            add(AgentModelClient.ConversationMessage(role = "user", content = "最新上下文"))
        }

        runBlocking {
            AgentConversationStore.save(
                context = context,
                selectedConversationId = "conv-large",
                conversationsById = mapOf(
                    "conv-large" to AgentChatHomeUiState(
                        messages = listOf(
                            UserMessageUi(id = "user-large", content = displayedContent)
                        ),
                        history = history,
                        input = "",
                        isStreaming = false,
                        thinkingEnabled = false,
                    )
                ),
                titles = mapOf("conv-large" to "长对话"),
                updatedAt = mapOf("conv-large" to 1L),
            )
        }

        val checkpoint = runBlocking {
            EtaDatabase.get(context)
                .conversationDao()
                .contextCheckpoint("conv-large")!!
        }
        val restored = AgentConversationStore.load(context)
            .conversationsById
            .getValue("conv-large")

        assertTrue(checkpoint.historyJson.length > 96_000)
        assertEquals(history, restored.history)
        assertEquals(history, restored.journal)
        assertEquals(displayedContent, (restored.messages.single() as UserMessageUi).content)
        assertEquals("最新上下文", restored.history.last().content)
    }

    @Test
    fun loadIgnoresLegacyHistoryColumnAndFallsBackToMessageRows() {
        runBlocking {
            val dao = EtaDatabase.get(context).conversationDao()
            dao.insertConversations(
                listOf(
                    ConversationEntity(
                        id = "conv-legacy-large",
                        title = "旧长对话",
                        thinkingEnabled = false,
                        historyJson = "x".repeat(2_500_000),
                        createdAt = 1L,
                        updatedAt = 1L,
                    )
                )
            )
            dao.insertMessages(
                listOf(
                    ConversationMessageEntity(
                        id = "legacy-user",
                        conversationId = "conv-legacy-large",
                        sortIndex = 0,
                        type = "user",
                        content = "从消息记录恢复",
                    )
                )
            )
            // 没有选中记录时打开空对话（上游 c2c3a306），这里显式选中这条旧对话。
            dao.insertState(ConversationStateEntity(selectedConversationId = "conv-legacy-large"))
        }

        val restored = AgentConversationStore.load(context)
            .conversationsById
            .getValue("conv-legacy-large")

        assertEquals("从消息记录恢复", restored.history.single().content)
        assertEquals("从消息记录恢复", (restored.messages.single() as UserMessageUi).content)
    }

    @Test
    fun loadKeepsDatabaseEmptyUntilFirstMessageIsSent() {
        val snapshot = AgentConversationStore.load(context)

        assertTrue(snapshot.conversationsById.isEmpty())
        assertEquals(null, snapshot.selectedConversationId)
    }

    @Test
    fun characterGreetingIsLocalAndOrdinaryNewConversationReturnsToEta() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        try {
            val state = AgentAppState(context, scope)
            val binding = RoleplayBinding(
                "local-character", CharacterCardCodec.encodeJson(CharacterCardCodec.create("旅人")),
                "旅人", userName = "小林",
            )
            state.startCharacterConversation(binding, "你好，{{user}}，我是{{char}}。")
            assertFalse(state.homeState.isStreaming)
            assertEquals("你好，小林，我是旅人。", (state.homeState.messages.single() as AgentMessageUi).content)
            assertEquals(binding, state.homeState.roleplay)
            assertTrue(state.homeState.appliedRuntimeRunIds.isEmpty())
            assertTrue(state.homeState.roleplayMessages.pendingRewrites.isEmpty())

            state.createConversation()
            assertEquals(null, state.homeState.roleplay)
            assertTrue(state.homeState.history.isEmpty())
            assertTrue(state.homeState.messages.isEmpty())
            assertFalse(state.homeState.isStreaming)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun creatingConversationKeepsEmptyStateOutOfHistoryAndDatabase() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        try {
            val state = AgentAppState(context, scope)

            state.createConversation()
            state.createConversation()

            assertEquals(null, state.conversationPaneState.selectedConversationId)
            assertTrue(state.conversationPaneState.conversations.isEmpty())
            assertTrue(
                runBlocking {
                    EtaDatabase.get(context).conversationDao().conversations().isEmpty()
                }
            )
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun savingEmptySnapshotClearsPreviouslyPersistedConversations() {
        runBlocking {
            AgentConversationStore.save(
                context = context,
                selectedConversationId = "conv-1",
                conversationsById = mapOf(
                    "conv-1" to AgentChatHomeUiState(
                        messages = listOf(UserMessageUi(id = "user-1", content = "hello")),
                        input = "",
                        isStreaming = false,
                        thinkingEnabled = false,
                    )
                ),
                titles = mapOf("conv-1" to "hello"),
                updatedAt = mapOf("conv-1" to 1L),
            )
            AgentConversationStore.save(
                context = context,
                selectedConversationId = null,
                conversationsById = emptyMap(),
                titles = emptyMap(),
                updatedAt = emptyMap(),
            )
        }

        val snapshot = AgentConversationStore.load(context)
        assertTrue(snapshot.conversationsById.isEmpty())
        assertEquals(null, snapshot.selectedConversationId)
    }

    /** 上游 c2c3a306：停在新建空对话上保存时清掉选中记录，不回写最近一次历史对话；重开仍是空对话。 */
    @Test
    fun blankSelectionClearsConversationStateAndSurvivesReload() = runBlocking {
        val conv = AgentChatHomeUiState(
            messages = listOf(UserMessageUi(id = "user-1", content = "上次对话")),
            input = "",
            isStreaming = false,
            thinkingEnabled = false,
        )
        val persistence = AgentConversationPersistence()
        val withSelection = AgentConversationStore.Snapshot(
            selectedConversationId = "conv-1",
            conversationsById = mapOf("conv-1" to conv),
            titles = mapOf("conv-1" to "上次对话"),
            updatedAt = mapOf("conv-1" to 10L),
        )
        persistence.save(context, withSelection)
        assertEquals("conv-1", EtaDatabase.get(context).conversationDao().state()?.selectedConversationId)

        persistence.save(context, withSelection.copy(selectedConversationId = null))
        assertEquals(null, EtaDatabase.get(context).conversationDao().state())

        val reloaded = AgentConversationStore.load(context)
        assertEquals(null, reloaded.selectedConversationId)
        assertTrue("conv-1" in reloaded.conversationsById)
        assertFalse(reloaded.conversationsById.getValue("conv-1").isConversationLoaded)
    }

    /** 28.2（上游 8e59bee1）：压缩提示带着摘要正文和覆盖轮数落库（借 arguments_summary 列，不改数据库），重开还在。 */
    @Test
    fun compactionSummarySurvivesSaveAndReload() = runBlocking {
        val notice = SystemNoticeMessageUi(
            id = "assistant-run-compaction-op",
            code = SystemNoticeCode.ContextCompaction,
            detail = "上下文已压缩（fold-2），用量将在下一次模型响应后更新。",
            archiveId = "fold-2",
            summaryText = "## 目标\n- 整理周报",
            coveredUserTurns = 7,
        )
        val failed = SystemNoticeMessageUi(id = "assistant-run-compaction-failed", code = SystemNoticeCode.ContextCompaction,
            detail = "上下文压缩失败，原始上下文已保留。")
        val conv = AgentChatHomeUiState(
            messages = listOf(UserMessageUi(id = "user-1", content = "继续"), notice, failed),
            input = "", isStreaming = false, thinkingEnabled = false,
        )
        AgentConversationPersistence().save(context, AgentConversationStore.Snapshot(
            selectedConversationId = "conv-c",
            conversationsById = mapOf("conv-c" to conv),
            titles = mapOf("conv-c" to "压缩"),
            updatedAt = mapOf("conv-c" to 10L),
        ))
        val loaded = AgentConversationStore.load(context).conversationsById.getValue("conv-c").messages
            .filterIsInstance<SystemNoticeMessageUi>()
        assertEquals("## 目标\n- 整理周报", loaded.first().summaryText)
        assertEquals(7, loaded.first().coveredUserTurns)
        assertEquals("fold-2", loaded.first().archiveId)
        assertEquals(null, loaded.last().summaryText)
        assertEquals(null, loaded.last().coveredUserTurns)
    }

    @Test
    fun initialSelectionBlankAndSpecificControlStartupLoading() = runBlocking {
        // 28.3（跟上游 c2c3a306）：启动时进新对话不解码任何历史正文；后台被杀恢复时回到指定对话。
        val conv1 = AgentChatHomeUiState(
            messages = listOf(UserMessageUi(id = "u1", content = "第一条")),
            input = "", isStreaming = false, thinkingEnabled = false,
        )
        val conv2 = AgentChatHomeUiState(
            messages = listOf(UserMessageUi(id = "u2", content = "第二条")),
            input = "", isStreaming = false, thinkingEnabled = false,
        )
        AgentConversationStore.save(
            context = context,
            selectedConversationId = "conv-1",
            conversationsById = mapOf("conv-1" to conv1, "conv-2" to conv2),
            titles = mapOf("conv-1" to "会话一", "conv-2" to "会话二"),
            updatedAt = mapOf("conv-1" to 2L, "conv-2" to 1L),
        )

        val persisted = AgentConversationStore.load(context)
        assertEquals("conv-1", persisted.selectedConversationId)
        assertTrue(persisted.conversationsById.getValue("conv-1").isConversationLoaded)

        val blank = AgentConversationStore.load(context, AgentConversationStore.InitialSelection.Blank)
        assertEquals(null, blank.selectedConversationId)
        assertFalse(blank.conversationsById.getValue("conv-1").isConversationLoaded)
        assertFalse(blank.conversationsById.getValue("conv-2").isConversationLoaded)
        // 只是这次不打开，库里记的上次选中不动。
        assertEquals("conv-1", EtaDatabase.get(context).conversationDao().state()?.selectedConversationId)

        val specific = AgentConversationStore.load(context, AgentConversationStore.InitialSelection.Specific("conv-2"))
        assertEquals("conv-2", specific.selectedConversationId)
        assertTrue(specific.conversationsById.getValue("conv-2").isConversationLoaded)
        assertFalse(specific.conversationsById.getValue("conv-1").isConversationLoaded)

        val missing = AgentConversationStore.load(context, AgentConversationStore.InitialSelection.Specific("deleted"))
        assertEquals(null, missing.selectedConversationId)
    }

    @Test
    fun compactionOutcomeRoundTripsAndFailedCompactionInPrefixPreservesContextTokens() = runBlocking {
        // 构造超过单页（128 条）的消息，使早期的失败压缩落入 earlierStatsPrefix，验证分页前缀与内存全量折叠严格等价。
        val failedCompaction = SystemNoticeMessageUi(
            id = "compaction-failed-1",
            code = SystemNoticeCode.ContextCompaction,
            detail = "模型生成摘要时输出被截断，原始上下文已保留。",
            compactionOutcome = CompactionOutcome.Failed,
        )
        val succeededCompaction = SystemNoticeMessageUi(
            id = "compaction-ok-1",
            code = SystemNoticeCode.ContextCompaction,
            detail = "上下文已压缩（fold-1），用量将在下一次模型响应后更新。",
            archiveId = "fold-1",
            tokensBefore = 90_000,
            summaryText = "阶段摘要",
            coveredUserTurns = 4,
            compactionOutcome = CompactionOutcome.Succeeded,
        )
        val messages = buildList {
            add(
                AgentMessageUi(
                    id = "assistant-early",
                    content = "早期回答",
                    usage = TokenUsageUi(contextTokens = 266_794, inputTokens = 260_000, outputTokens = 6_794),
                ),
            )
            add(failedCompaction)
            repeat(130) { index ->
                add(UserMessageUi(id = "u-$index", content = "消息 $index"))
            }
            add(succeededCompaction)
            add(failedCompaction.copy(id = "compaction-failed-tail"))
        }

        AgentConversationStore.save(
            context = context,
            selectedConversationId = "conv-compact-prefix",
            conversationsById = mapOf(
                "conv-compact-prefix" to AgentChatHomeUiState(
                    messages = messages,
                    input = "",
                    isStreaming = false,
                    thinkingEnabled = false,
                ),
            ),
            titles = mapOf("conv-compact-prefix" to "压缩前缀测试"),
            updatedAt = mapOf("conv-compact-prefix" to 100L),
        )

        val loaded = AgentConversationStore.load(context).conversationsById.getValue("conv-compact-prefix")
        assertTrue(loaded.hasEarlierMessages)
        // 窗口外仅有 assistant-early（266,794）与失败的压缩标记，前缀水位必须保持 266,794 不被清零。
        assertEquals(266_794, loaded.earlierStatsPrefix.latestContextTokens)

        // 窗口内的成功与失败终态应原样往返落盘。
        val restoredNotices = loaded.messages.filterIsInstance<SystemNoticeMessageUi>()
        assertEquals(CompactionOutcome.Succeeded, restoredNotices.first { it.id == "compaction-ok-1" }.compactionOutcome)
        assertEquals(CompactionOutcome.Failed, restoredNotices.first { it.id == "compaction-failed-tail" }.compactionOutcome)

        // 分页前缀 + 窗口折叠 与 全量内存折叠严格等价。
        val fullFold = SessionStatsFold().acceptMessages(messages).toContextUsage(400_000)
        val pagedFold = SessionStatsFold(loaded.earlierStatsPrefix).acceptMessages(loaded.messages).toContextUsage(400_000)
        assertEquals(fullFold, pagedFold)
    }
}
