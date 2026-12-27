package io.github.mangi.eta.ui.app

import android.content.Context
import androidx.lifecycle.viewModelScope
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.runtime.AgentTokenUsage
import io.github.mangi.eta.agent.runtime.AgentEvent
import io.github.mangi.eta.agent.runtime.AgentRuntimeWire
import io.github.mangi.eta.agent.subagent.SubagentActivitySnapshot
import io.github.mangi.eta.agent.subagent.SubagentUsageSnapshot
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.db.ConversationMessageEntity
import io.github.mangi.eta.ui.app.composer.ReferenceTokens
import io.github.mangi.eta.ui.model.AgentChatHomeUiState
import io.github.mangi.eta.ui.model.ConversationHistoryLoadState
import io.github.mangi.eta.ui.model.SystemNoticeCode
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.model.TokenUsageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.ToolActivityStatusUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.latestContextUsage
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-rUS")
class AgentAppStateConversationLoadingTest {
    @get:org.junit.Rule val database = io.github.mangi.eta.data.db.TestDatabaseRule()
    private lateinit var context: Context
    private val job = SupervisorJob()
    private val scope = CoroutineScope(job + Dispatchers.Main.immediate)

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        shadowOf(RuntimeEnvironment.getApplication()).declareActionUnbindable(AgentRuntimeWire.ACTION_BIND)
    }

    @After
    fun tearDown() {
        scope.cancel()
        awaitCondition { job.isCompleted }
    }

    @Test
    fun tenRapidDeletesWithUndoDuringPendingSavesKeepTheRightMessages() {
        val ids = (1..10).map { "delete-$it" }
        val items = listOf("keep") + ids
        seed(*items.map { it to conversation(it) }.toTypedArray())
        val state = AgentAppState(context, scope)
        awaitLoaded(state, "keep")
        val callbacks = mutableListOf<String>()
        ids.forEachIndexed { index, id ->
            state.deleteConversations(setOf(id)) { count ->
                assertEquals(1, count)
                callbacks += id
            }
            if (index == 4) state.restoreConversations(setOf(id))
        }
        val undo = ids[4]
        awaitCondition { callbacks.size == 10 && state.conversationPaneState.conversations.any { it.id == undo } }
        awaitPersistence(state)
        assertEquals(ids.toSet(), callbacks.toSet())
        val restored = runBlocking { AgentConversationStore.loadAsync(context) }
        assertEquals("keep", restored.selectedConversationId)
        assertEquals(setOf("keep", undo), restored.conversationsById.keys)
        assertEquals(ids.toSet() - undo, runBlocking { AgentConversationStore.trashed(context) }.conversationsById.keys)
        assertEquals(conversation(undo).messages,
            runBlocking { AgentConversationStore.loadConversation(context, undo) }?.messages)
    }

    @Test
    fun draggingAcrossSeveralGroupsKeepsTheOthersInOrderAfterRestart() {
        seed("shown" to conversation("shown"))
        val state = AgentAppState(context, scope)
        awaitLoaded(state, "shown")
        val names = listOf("First", "Second", "Third", "Fourth")
        names.forEach { assertNull(state.createConversationGroup(it)) }
        val first = state.conversationPaneState.groups.first()
        state.moveConversationGroup(first.id, 3)
        val expected = names.drop(1) + names.first()
        assertEquals(expected, state.conversationPaneState.groups.map { it.name })
        awaitCondition {
            runBlocking { EtaDatabase.get(context).conversationDao().conversationGroups().map { it.name } == expected }
        }
        assertEquals(expected, runBlocking { AgentConversationStore.loadAsync(context) }.groups.map { it.name })
        state.moveConversationGroup(first.id, Int.MIN_VALUE)
        assertEquals(names, state.conversationPaneState.groups.map { it.name })
    }

    @Test
    fun pinMoveCollapseRenameAndDeleteGroupsPreserveMessageDatesAcrossRestart() {
        seed("old" to conversation("old"), "other" to conversation("other"))
        val state = AgentAppState(context, scope); awaitLoaded(state, "old")
        state.setConversationsPinned(setOf("old", "other"), true)
        assertTrue(state.conversationPaneState.conversations.all { it.isPinned && it.pinnedAt != null })
        assertNull(state.createConversationGroup(" 工作 ", setOf("old")))
        val work = state.conversationPaneState.groups.single()
        assertEquals("工作", work.name)
        assertNull(state.createConversationGroup("学习", setOf("other")))
        val learn = state.conversationPaneState.groups.last()
        state.toggleConversationGroup(learn.id); state.moveConversationGroup(learn.id, -1)
        assertEquals(learn.id, state.conversationPaneState.groups.first().id)
        org.junit.Assert.assertNotNull(state.renameConversationGroup(learn.id, " 工作 "))
        org.junit.Assert.assertNotNull(state.createConversationGroup(" "))
        org.junit.Assert.assertNotNull(state.createConversationGroup("x".repeat(21)))
        assertNull(state.renameConversationGroup(work.id, "Work"))
        org.junit.Assert.assertNotNull(state.createConversationGroup("work"))
        state.renameConversation("old", "旧会话新标题")
        assertTrue(state.conversationPaneState.conversations.all { it.updatedAtMillis == 1L })
        awaitCondition { runBlocking { EtaDatabase.get(context).conversationDao().conversationGroups().firstOrNull()?.id == learn.id } }
        val reloaded = runBlocking { AgentConversationStore.loadAsync(context) }
        assertTrue(reloaded.groups.first().collapsed)
        assertEquals(work.id, reloaded.conversationsById.getValue("old").groupId)
        org.junit.Assert.assertNotNull(reloaded.conversationsById.getValue("old").pinnedAt)
        state.archiveConversations(setOf("old"))
        val archived = state.conversationPaneState.conversations.first { it.id == "old" }
        assertFalse(archived.isPinned); assertEquals(work.id, archived.groupId)
        state.unarchiveConversations(setOf("old")); state.deleteConversationGroup(work.id)
        assertNull(state.conversationPaneState.conversations.first { it.id == "old" }.groupId)
        awaitCondition { runBlocking { EtaDatabase.get(context).conversationDao().conversationGroups().none { it.id == work.id } } }
        assertEquals(2, runBlocking { EtaDatabase.get(context).conversationDao().conversationEntities().size })
        assertTrue(state.conversationPaneState.conversations.all { it.updatedAtMillis == 1L })
    }

    @Test
    fun renamingAnOldConversationKeepsItsMessageTimestampAndPersistsTheTitle() {
        seed("old" to conversation("old"))
        val state = AgentAppState(context, scope)
        awaitLoaded(state, "old")
        state.renameConversation("old", "Renamed old conversation")
        assertEquals(1L, state.conversationPaneState.conversations.single().updatedAtMillis)
        awaitCondition { runBlocking { EtaDatabase.get(context).conversationDao().conversationEntities().single().title == "Renamed old conversation" } }
        assertEquals(1L, runBlocking { EtaDatabase.get(context).conversationDao().conversationEntities().single().updatedAt })
    }

    @Test
    fun notificationReplyPromptIsVisibleFromCheckpointBeforeAResultExists() {
        seed("first" to conversation("first").copy(archivedAt = 42L))
        val payload = io.github.mangi.eta.agent.runtime.AgentUiHandoffPayload("first",
            promptSupplement = io.github.mangi.eta.agent.runtime.AgentUiHandoffPayload.Supplement(1, "收左边的菜", 1))
        val request = AgentRuntimeWire.RunRequest("inline-running", "收左边的菜",
            AgentModelClient.ModelConfig(baseUrl = "https://example.invalid", apiKey = "test", model = "test", systemPrompt = ""),
            emptyList(), emptyList(), handoff = AgentRuntimeWire.EntryHandoff("inline-running",
                AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE, payload.toJson()))
        assertTrue(io.github.mangi.eta.agent.runtime.AgentRunCheckpointStore.start(context, request))
        val state = AgentAppState(context, scope)
        awaitCondition { state.homeState.messages.filterIsInstance<UserMessageUi>().any { it.content == "收左边的菜" } }
        assertNull(state.homeState.archivedAt)
        state.refreshRuntimeResults()
        awaitCondition { !state.isLoadingEarlierMessages }
        assertEquals(1, state.homeState.messages.filterIsInstance<UserMessageUi>().count { it.content == "收左边的菜" })
    }

    @Test
    fun notificationContinuationImportsTheAssistantArchiveBeforeSelectingItsChat() {
        seed("first" to conversation("first"))
        val source = AgentRuntimeWire.ETA_VOICE_HANDOFF_SOURCE
        val handoff = AgentRuntimeWire.EntryHandoff("game-run", source,
            io.github.mangi.eta.agent.runtime.AgentExternalArchivePayload("收菜", "game", "游戏任务").toJson())
        io.github.mangi.eta.agent.runtime.AgentRunArchiveStore.add(context,
            io.github.mangi.eta.agent.runtime.AgentRunArchiveStore.ArchivedRun(
                handoff, emptyList(), AgentRuntimeWire.RunResult("game-run", true, "请决定下一步"), System.currentTimeMillis()))
        val state = AgentAppState(context, scope)
        val chat = io.github.mangi.eta.agent.runtime.AgentConversationIdentity.archiveConversationId(source, "game")
        var opened: Boolean? = null
        scope.launch { opened = state.openConversationById(chat) }
        awaitCondition { opened != null }
        assertTrue(opened == true)
        awaitLoaded(state, chat)
        assertTrue(state.homeState.messages.filterIsInstance<AgentMessageUi>().any { it.content == "请决定下一步" })
        opened = null
        scope.launch { opened = state.openConversationById("missing-chat") }
        awaitCondition { opened != null }
        assertFalse(opened == true)
        assertEquals(chat, state.conversationPaneState.selectedConversationId)
    }

    @Test
    fun archiveDeepLinkRecoversWhenLaunchedFromMain() {
        val source = AgentRuntimeWire.ETA_VOICE_HANDOFF_SOURCE
        val handoff = AgentRuntimeWire.EntryHandoff("archive-run", source,
            io.github.mangi.eta.agent.runtime.AgentExternalArchivePayload("User prompt", "archive", "Archived").toJson())
        io.github.mangi.eta.agent.runtime.AgentRunArchiveStore.add(context,
            io.github.mangi.eta.agent.runtime.AgentRunArchiveStore.ArchivedRun(
                handoff, emptyList(), AgentRuntimeWire.RunResult("archive-run", true, "Result"), 1L))
        val state = AgentAppState(context, scope)
        val chat = io.github.mangi.eta.agent.runtime.AgentConversationIdentity.archiveConversationId(source, "archive")
        val opened = CompletableDeferred<Boolean>()
        scope.launch { opened.complete(state.openArchivedConversation(source, "archive")) }
        awaitCondition { opened.isCompleted }
        assertTrue(runBlocking { opened.await() })
        awaitLoaded(state, chat)
        assertTrue(state.homeState.messages.filterIsInstance<AgentMessageUi>().any { it.content == "Result" })
    }

    /**
     * 2026122301：独立会话的定时任务一直留在归档里。以前每次打开都把它们整批读回来，攒多了就内存用完闪退。
     * 这里把那些归档的正文全弄坏：只要读到其中一条就会报错，后面那条正常的也就导不进来。
     */
    @Test
    fun openingTheAppLeavesIsolatedScheduledArchivesUnread() {
        val source = AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE
        fun payload(key: String, mode: io.github.mangi.eta.data.model.ScheduledTaskSessionMode) =
            io.github.mangi.eta.agent.runtime.AgentExternalArchivePayload("看新闻", key, "新闻",
                adapterPayload = io.github.mangi.eta.agent.scheduler.ScheduledTaskRunContext(
                    taskId = "news", taskName = "新闻", runId = key,
                    triggerSource = io.github.mangi.eta.data.model.ScheduledTaskTriggerSource.SCHEDULE,
                    deliveryMode = io.github.mangi.eta.data.model.ScheduledTaskDeliveryMode.SILENT, sessionMode = mode,
                    capabilities = io.github.mangi.eta.data.model.ScheduledTaskCapabilities(), memo = "",
                    scheduledForAt = null, startedAt = 1L).toAdapterPayload()).toJson()
        fun archive(key: String, mode: io.github.mangi.eta.data.model.ScheduledTaskSessionMode, text: String, at: Long) =
            io.github.mangi.eta.agent.runtime.AgentRunArchiveStore.add(context,
                io.github.mangi.eta.agent.runtime.AgentRunArchiveStore.ArchivedRun(
                    AgentRuntimeWire.EntryHandoff(key, source, payload(key, mode)), emptyList(),
                    AgentRuntimeWire.RunResult(key, true, text), at))
        val isolated = io.github.mangi.eta.data.model.ScheduledTaskSessionMode.entries.first {
            it != io.github.mangi.eta.data.model.ScheduledTaskSessionMode.DEDICATED }
        repeat(5) { archive("old-$it", isolated, "旧".repeat(40_000), it.toLong()) }
        EtaDatabase.get(context).openHelper.writableDatabase.execSQL("DELETE FROM agent_text_chunks")
        archive("kept", isolated, "昨天的新闻", 10L)
        archive("daily", io.github.mangi.eta.data.model.ScheduledTaskSessionMode.DEDICATED, "今天的新闻", 20L)

        val state = AgentAppState(context, scope)
        val daily = io.github.mangi.eta.agent.runtime.AgentConversationIdentity.archiveConversationId(source, "daily")
        val kept = io.github.mangi.eta.agent.runtime.AgentConversationIdentity.archiveConversationId(source, "kept")
        var opened: Boolean? = null
        scope.launch { opened = state.openConversationById(daily) }
        awaitCondition { opened != null }
        assertTrue(opened == true)
        assertTrue(state.homeState.messages.filterIsInstance<AgentMessageUi>().any { it.content == "今天的新闻" })
        fun left() = runBlocking { io.github.mangi.eta.agent.runtime.AgentRunArchiveStore.headers(context).map { it.archiveRunId } }
        assertEquals(List(5) { "old-$it" } + "kept", left())

        opened = null
        scope.launch { opened = state.openScheduledTaskRun("kept", "kept", "新闻", "看新闻", isRunning = false) }
        awaitCondition { opened != null }
        assertTrue(opened == true)
        awaitLoaded(state, kept)
        assertTrue(state.homeState.messages.filterIsInstance<AgentMessageUi>().any { it.content == "昨天的新闻" })
        assertEquals(List(5) { "old-$it" }, left())
    }

    @Test
    fun startupExposesNoWritableStateUntilTheSnapshotLoadsAndAllowsRetry() {
        seed("saved" to conversation("saved"))
        val snapshot = AgentConversationStore.load(context)
        val attempts = listOf(
            CompletableDeferred<AgentConversationStore.Snapshot>(),
            CompletableDeferred<AgentConversationStore.Snapshot>(),
        )
        var loadCount = 0
        val viewModel = AgentAppViewModel(RuntimeEnvironment.getApplication()) {
            attempts[loadCount++].await()
        }
        val viewModelJob = checkNotNull(viewModel.viewModelScope.coroutineContext[Job])
        try {
            assertNull(viewModel.state)
            viewModel.loadInitialConversations()
            assertEquals(1, loadCount)
            attempts[0].completeExceptionally(IllegalStateException("load failed"))
            awaitCondition { viewModel.conversationStartupFailed }
            assertNull(viewModel.state)

            viewModel.loadInitialConversations()
            assertFalse(viewModel.conversationStartupFailed)
            assertNull(viewModel.state)
            attempts[1].complete(snapshot)
            awaitCondition { viewModel.state != null }
            val restored = checkNotNull(viewModel.state)
            assertEquals("saved", restored.conversationPaneState.selectedConversationId)
            assertEquals(snapshot.conversationsById.getValue("saved").messages, restored.homeState.messages)
            viewModel.loadInitialConversations()
            assertSame(restored, viewModel.state)
            assertEquals(2, loadCount)
        } finally {
            viewModel.viewModelScope.cancel()
            awaitCondition { viewModelJob.isCompleted }
        }
    }

    @Test
    fun fastConversationSwitchesKeepTheLastSelectionAndRestoreEveryBody() {
        seed("first" to conversation("first"), "second" to conversation("second"), "third" to conversation("third"))
        val state = AgentAppState(context, scope)

        state.selectConversation("second")
        state.selectConversation("third")
        awaitLoaded(state, "third")
        assertEquals(listOf("third-0", "third-1", "third-2"), state.homeState.messages.map { it.id })

        state.selectConversation("second")
        awaitLoaded(state, "second")
        assertEquals(listOf("second-0", "second-1", "second-2"), state.homeState.messages.map { it.id })
        state.selectConversation("first")
        awaitLoaded(state, "first")
        assertEquals(listOf("first-0", "first-1", "first-2"), state.homeState.messages.map { it.id })
        assertEquals(9, runBlocking {
            val dao = EtaDatabase.get(context).conversationDao()
            listOf("first", "second", "third").sumOf { dao.messageCount(it) }
        })
    }

    @Test
    fun deletingTheSelectedConversationLoadsTheNextConversation() {
        seed("first" to conversation("first"), "second" to conversation("second"))
        val state = AgentAppState(context, scope)

        state.deleteConversation("first")

        awaitLoaded(state, "second")
        assertEquals(listOf("second-0", "second-1", "second-2"), state.homeState.messages.map { it.id })
        awaitCondition { runBlocking { EtaDatabase.get(context).conversationDao().conversationIndex(deleted = true).any { it.id == "first" } } }
        assertEquals(3, runBlocking { EtaDatabase.get(context).conversationDao().messageCount("first") })
        assertEquals(3, runBlocking { EtaDatabase.get(context).conversationDao().messageCount("second") })
    }

    @Test
    fun deletingAnUnloadedConversationKeepsOtherStoredConversationsIntact() {
        seed("first" to conversation("first"), "second" to conversation("second"), "third" to conversation("third"))
        val state = AgentAppState(context, scope)

        state.deleteConversation("second")
        awaitCondition { runBlocking { EtaDatabase.get(context).conversationDao().conversationIndex(deleted = true).any { it.id == "second" } } }
        assertEquals(3, runBlocking { EtaDatabase.get(context).conversationDao().messageCount("second") })
        state.selectConversation("third")

        awaitLoaded(state, "third")
        assertEquals("third", state.conversationPaneState.selectedConversationId)
        assertEquals(3, state.homeState.messages.size)
        assertEquals(3, runBlocking { EtaDatabase.get(context).conversationDao().messageCount("first") })
        assertEquals(setOf("first", "third"), state.conversationPaneState.conversations.map { it.id }.toSet())
    }

    @Test
    fun loadingAnEarlierPageThenDeletingATurnPreservesTheEarlierPrefix() {
        seed("first" to conversation("first", count = 150))
        val state = AgentAppState(context, scope)
        assertTrue(state.homeState.hasEarlierMessages)
        assertEquals(128, state.homeState.messages.size)

        state.loadEarlierMessages()
        awaitCondition { !state.isLoadingEarlierMessages && !state.homeState.hasEarlierMessages }
        assertEquals((0 until 150).map { "first-$it" }, state.homeState.messages.map { it.id })
        state.deleteMessageTurn("first-149")
        awaitCondition { runBlocking { EtaDatabase.get(context).conversationDao().messageCount("first") == 149 } }

        val messages = runBlocking { AgentConversationStore.loadAllMessages(context, "first") }
        assertEquals((0 until 149).map { "first-$it" }, messages.map { it.id })
    }

    @Test
    fun searchAndExportIncludeMessagesOutsideTheLoadedWindow() {
        seed("first" to conversation("first"), "second" to conversation("second", count = 150))
        val state = AgentAppState(context, scope)

        state.updateSearchQuery("second-message-0-end")
        awaitCondition { state.conversationPaneState.conversations.map { it.id } == listOf("second") }
        assertEquals("first", state.conversationPaneState.selectedConversationId)

        val markdown = runBlocking { state.exportConversationMarkdown("second") }
        assertTrue(requireNotNull(markdown).contains("second-message-0-end"))
        assertTrue(markdown.contains("second-message-149-end"))
        assertFalse(state.isLoadingConversation)
    }

    @Test
    fun repeatedPrefetchRequestsLoadOnlyOnePage() {
        seed("first" to conversation("first", count = 600))
        val state = AgentAppState(context, scope)

        // 机器忙时第一次请求可能当场就读完；这里只验证「还在读的时候」重复请求不会多读一页。
        state.loadEarlierMessages()
        repeat(9) { if (state.isLoadingEarlierMessages) state.loadEarlierMessages() }
        awaitCondition { !state.isLoadingEarlierMessages }

        assertEquals(256, state.homeState.messages.size)
        assertEquals(256, state.homeState.messages.map { it.id }.distinct().size)
        assertEquals("first-344", state.homeState.messages.first().id)
    }

    @Test
    fun switchingConversationCancelsAnOutstandingHistoryRead() {
        seed("first" to conversation("first", count = 600), "second" to conversation("second"))
        val state = AgentAppState(context, scope)

        state.loadEarlierMessages()
        state.selectConversation("second")
        awaitLoaded(state, "second")

        assertEquals(ConversationHistoryLoadState.Idle, state.historyLoadState)
        assertEquals(listOf("second-0", "second-1", "second-2"), state.homeState.messages.map { it.id })
        assertEquals(600, runBlocking { EtaDatabase.get(context).conversationDao().messageCount("first") })
    }

    @Test
    fun failedPageKeepsTheCurrentWindowAndCanBeRetried() {
        val original = conversation("first", count = 300)
        val longMessage = UserMessageUi("first-100", "历史正文".repeat(6_000))
        seed("first" to original.copy(messages = original.messages.map { if (it.id == longMessage.id) longMessage else it }))
        val state = AgentAppState(context, scope)
        EtaDatabase.get(context).openHelper.writableDatabase.execSQL(
            "DELETE FROM agent_text_chunks WHERE owner_table = 'conversation_messages' AND owner_id = 'first-100'",
        )

        state.loadEarlierMessages()
        awaitCondition { state.historyLoadState == ConversationHistoryLoadState.Failed }
        assertEquals(128, state.homeState.messages.size)
        assertEquals("first-172", state.homeState.messages.first().id)

        runBlocking {
            EtaDatabase.get(context).conversationDao().insertMessages(listOf(
                ConversationMessageEntity(longMessage.id, "first", 100, "user", longMessage.content),
            ))
        }
        state.loadEarlierMessages()
        awaitCondition { !state.isLoadingEarlierMessages }
        assertEquals(ConversationHistoryLoadState.Idle, state.historyLoadState)
        assertEquals(longMessage, state.homeState.messages.first { it.id == longMessage.id })
        assertEquals(300, runBlocking { EtaDatabase.get(context).conversationDao().messageCount("first") })
    }

    @Test
    fun returningToTheLatestMessagesReleasesOldPagesWithoutDeletingHistory() {
        seed("first" to conversation("first", count = 600))
        val state = AgentAppState(context, scope)
        repeat(3) {
            state.loadEarlierMessages()
            awaitCondition { !state.isLoadingEarlierMessages }
        }
        assertEquals(512, state.homeState.messages.size)

        state.updateHistoryViewport(atLatest = true)
        awaitCondition { !state.isLoadingEarlierMessages }
        assertEquals(128, state.homeState.messages.size)
        assertEquals("first-472", state.homeState.messages.first().id)
        assertEquals(600, runBlocking { EtaDatabase.get(context).conversationDao().messageCount("first") })

        state.loadEarlierMessages()
        awaitCondition { !state.isLoadingEarlierMessages }
        assertEquals(256, state.homeState.messages.size)
        assertEquals("first-344", state.homeState.messages.first().id)
    }

    @Test
    fun scrollingBackToHistoryCancelsPageReleaseWithoutCancellingTheNextRead() {
        seed("first" to conversation("first", count = 600))
        val state = AgentAppState(context, scope)
        repeat(3) {
            state.loadEarlierMessages()
            awaitCondition { !state.isLoadingEarlierMessages }
        }
        state.updateHistoryViewport(atLatest = true)
        state.updateHistoryViewport(atLatest = false)
        state.loadEarlierMessages()
        awaitCondition { !state.isLoadingEarlierMessages }

        assertEquals(600, state.homeState.messages.size)
        assertFalse(state.homeState.hasEarlierMessages)
        assertEquals(ConversationHistoryLoadState.Idle, state.historyLoadState)
    }

    @Test
    fun concurrentResultsAndStopRemainBoundToTheirConversations() {
        seed("first" to conversation("first"), "second" to conversation("second"))
        val state = AgentAppState(context, scope)
        val runs = state.runStoreForTest()
        state.registerRunForTest("run-a", "first")
        state.selectConversation("second")
        awaitLoaded(state, "second")
        state.registerRunForTest("run-b", "second")
        state.selectConversation("first")
        awaitLoaded(state, "first")

        state.stopCurrentRun()
        assertTrue(runs.isStopRequested("run-a"))
        assertFalse(runs.isStopRequested("run-b"))
        state.completeRunForTest("run-b", "乙任务结果")
        awaitCondition { runs.observedRunIds == setOf("run-a") }

        assertEquals("first", state.conversationPaneState.selectedConversationId)
        assertTrue(state.homeState.isStreaming)
        assertFalse(state.homeState.messages.filterIsInstance<AgentMessageUi>().any { it.content == "乙任务结果" })
        assertEquals(setOf("run-a"), runs.observedRunIds)

        state.completeRunForTest("run-a", "甲任务结果")
        awaitCondition { !state.homeState.isStreaming }
        state.selectConversation("second")
        awaitLoaded(state, "second")
        assertTrue(state.homeState.messages.filterIsInstance<AgentMessageUi>().any { it.content == "乙任务结果" })
        assertFalse(state.homeState.messages.filterIsInstance<AgentMessageUi>().any { it.content == "甲任务结果" })
    }

    @Test
    fun deletingAnActiveConversationWaitsForItsResultAndKeepsOtherRuns() {
        seed("first" to conversation("first"), "second" to conversation("second"))
        val state = AgentAppState(context, scope)
        val runs = state.runStoreForTest()
        state.registerRunForTest("run-a", "first")
        state.selectConversation("second")
        awaitLoaded(state, "second")
        state.registerRunForTest("run-b", "second")

        state.deleteConversation("first")
        assertTrue(state.conversationPaneState.conversations.any { it.id == "first" })
        assertTrue(runs.isStopRequested("run-a"))
        assertFalse(runs.isStopRequested("run-b"))

        state.completeRunForTest("run-a", "已保存的结果")
        awaitCondition { state.conversationPaneState.conversations.none { it.id == "first" } }
        assertEquals(setOf("run-b"), runs.observedRunIds)
        assertTrue(state.homeState.isStreaming)
        state.completeRunForTest("run-a", "迟到的结果")
        assertFalse(state.conversationPaneState.conversations.any { it.id == "first" })
        state.completeRunForTest("run-b", "另一个任务结果")
    }

    @Test
    fun backgroundQueueContinuesWithItsCompletedHistoryWhileAnotherConversationRuns() {
        seed("first" to conversation("first"), "second" to conversation("second"))
        val state = AgentAppState(context, scope)
        val runs = state.runStoreForTest()
        state.registerRunForTest("run-a", "first")
        state.selectConversation("second")
        awaitLoaded(state, "second")
        state.registerRunForTest("run-b", "second")
        state.sendCurrentMessage("后台后续消息")
        state.selectConversation("first")
        awaitLoaded(state, "first")

        state.completeRunForTest("run-b", "后台已完成的回复")
        awaitCondition {
            runBlocking { AgentConversationStore.loadConversation(context, "second") }
                ?.journal?.any { it.role == "user" && it.content == "后台后续消息" } == true
        }
        val saved = requireNotNull(runBlocking { AgentConversationStore.loadConversation(context, "second") })
        val answerIndex = saved.journal.indexOfFirst { it.content == "后台已完成的回复" }
        val followupIndex = saved.journal.indexOfFirst { it.content == "后台后续消息" }
        assertTrue(answerIndex >= 0 && answerIndex < followupIndex)
        assertEquals("first", state.conversationPaneState.selectedConversationId)
        assertTrue(state.homeState.isStreaming)
        assertEquals("run-a", runs.activeRunId("first"))
        awaitCondition { runs.observedRunIds == setOf("run-a") }
        state.completeRunForTest("run-a", "前台任务完成")
    }

    @Test
    fun bulkDeletePublishesOneListAndPersistsOnceIncludingSelectionChange() {
        seed("first" to conversation("first"), "second" to conversation("second"), "third" to conversation("third"))
        val state = AgentAppState(context, scope)
        awaitLoaded(state, "first")
        awaitPersistence(state)
        val db = EtaDatabase.get(context).openHelper.writableDatabase
        db.execSQL("CREATE TABLE selection_write_audit (value INTEGER)")
        db.execSQL("CREATE TRIGGER count_selection_insert AFTER INSERT ON conversation_state BEGIN INSERT INTO selection_write_audit VALUES(1); END")
        db.execSQL("CREATE TRIGGER count_selection_update AFTER UPDATE ON conversation_state BEGIN INSERT INTO selection_write_audit VALUES(1); END")
        var deleted: Int? = null
        state.deleteConversations(setOf("first", "second", "missing")) { deleted = it }
        assertEquals(listOf("third"), state.conversationPaneState.conversations.map { it.id })
        awaitCondition { deleted != null }
        awaitLoaded(state, "third")
        awaitPersistence(state)
        assertEquals(2, deleted)
        val writes = db.query("SELECT COUNT(*) FROM selection_write_audit").use { it.moveToFirst(); it.getInt(0) }
        assertEquals("A batch and its replacement selection share one persistence", 1, writes)
        assertEquals(listOf("third"), runBlocking { EtaDatabase.get(context).conversationDao().conversations().map { it.id } })
    }

    @Test
    fun bulkDeleteStopsBothRunsAndWaitsForAllSettlementsWithoutResurrection() {
        seed("first" to conversation("first"), "second" to conversation("second"), "third" to conversation("third"))
        val state = AgentAppState(context, scope)
        awaitLoaded(state, "first")
        state.registerRunForTest("bulk-a", "first")
        state.selectConversation("second"); awaitLoaded(state, "second")
        state.registerRunForTest("bulk-b", "second")
        var deleted: Int? = null
        state.deleteConversations(setOf("first", "second")) { deleted = it }
        val runs = state.runStoreForTest()
        assertTrue(runs.isStopRequested("bulk-a")); assertTrue(runs.isStopRequested("bulk-b"))
        state.completeRunForTest("bulk-a", "已停止甲")
        awaitCondition { runs.activeRunId("first") == null }
        assertEquals(3, state.conversationPaneState.conversations.size)
        assertNull(deleted)
        state.completeRunForTest("bulk-b", "已停止乙")
        awaitCondition { deleted != null }
        assertEquals(2, deleted)
        state.completeRunForTest("bulk-a", "迟到的甲")
        state.completeRunForTest("bulk-b", "迟到的乙")
        awaitPersistence(state)
        assertEquals(setOf("third"), AgentConversationStore.load(context).conversationsById.keys)
    }

    @Test
    fun archiveSkipsRunningPersistsUnloadedRowsAndUndoCannotOverwriteNewerArchive() {
        seed("first" to conversation("first"), "second" to conversation("second"), "third" to conversation("third"))
        val state = AgentAppState(context, scope)
        awaitLoaded(state, "first")
        state.registerRunForTest("archive-running", "first")
        val change = state.archiveConversations(setOf("first", "second", "third"))
        assertEquals(setOf("second", "third"), change.ids); assertEquals(1, change.skipped)
        assertEquals("first", state.conversationPaneState.selectedConversationId)
        awaitPersistence(state)
        assertEquals(change.archivedAt, runBlocking { EtaDatabase.get(context).conversationDao().conversation("second") }?.archivedAt)
        assertEquals(change.archivedAt, AgentConversationStore.load(context).conversationsById["third"]?.archivedAt)
        state.updateSearchQuery("second")
        assertEquals("second", state.conversationPaneState.conversations.single().id)
        assertEquals(change.archivedAt, state.conversationPaneState.conversations.single().archivedAt)
        assertEquals(1, state.unarchiveConversations(setOf("second"), change.archivedAt))
        val newer = state.archiveConversations(setOf("second"))
        assertTrue(newer.archivedAt > change.archivedAt)
        assertEquals(1, state.unarchiveConversations(change.ids, change.archivedAt))
        awaitPersistence(state)
        assertEquals(newer.archivedAt, runBlocking { EtaDatabase.get(context).conversationDao().conversation("second") }?.archivedAt)
        assertNull(runBlocking { EtaDatabase.get(context).conversationDao().conversation("third") }?.archivedAt)
        state.completeRunForTest("archive-running", "完成")
    }

    @Test
    fun archivingCurrentConversationSwitchesAndAllArchivedRestartHasEmptySelection() {
        seed("first" to conversation("first"), "second" to conversation("second"))
        val state = AgentAppState(context, scope)
        awaitLoaded(state, "first")
        state.archiveConversations(setOf("first"))
        awaitLoaded(state, "second")
        state.archiveConversations(setOf("second"))
        assertNull(state.conversationPaneState.selectedConversationId)
        awaitPersistence(state)
        val restored = AgentConversationStore.load(context)
        assertNull(restored.selectedConversationId)
        assertEquals(2, restored.conversationsById.size)
        assertTrue(restored.conversationsById.values.all { it.archivedAt != null })
    }

    @Test
    fun openingArchiveKeepsItArchivedButSendingMessageUnarchivesDurably() {
        seed("first" to conversation("first").copy(archivedAt = 42L))
        val state = AgentAppState(context, scope)
        awaitLoaded(state, "first")
        assertEquals(42L, state.homeState.archivedAt)
        state.sendCurrentMessage("新消息取消归档")
        assertNull(state.homeState.archivedAt)
        awaitPersistence(state)
        assertNull(runBlocking { EtaDatabase.get(context).conversationDao().conversation("first") }?.archivedAt)
    }

    @Test
    fun selectedDeletionKeepsOffscreenPrefixAndQueuedRenameWhenTheUserSwitchesChats() {
        val source = conversation("primary", 180)
        val other = conversation("other")
        seed("primary" to source, "other" to other)
        val state = AgentAppState(context, scope)
        awaitLoaded(state, "primary")
        val window = state.homeState
        assertTrue(window.hasEarlierMessages)
        val ids = setOf("primary-69", "primary-172")
        val saved = state.deleteSelectedMessages("primary", window, ids)
        val duplicate = state.deleteSelectedMessages("primary", window, ids)
        state.renameConversation("primary", "Renamed during save")
        state.selectConversation("other")
        awaitCondition { saved.isCompleted && duplicate.isCompleted }
        assertEquals(SelectedMessageDeletion.Result.Saved, runBlocking { saved.await() })
        assertEquals(SelectedMessageDeletion.Result.Changed, runBlocking { duplicate.await() })
        awaitLoaded(state, "other")
        awaitCondition { runBlocking { EtaDatabase.get(context).conversationDao().conversation("primary")?.title == "Renamed during save" } }
        val expected = source.messages.filterNot { it.id in ids }
        val history = source.history.filterNot { it.messageId in ids }
        runBlocking {
            assertEquals(expected, AgentConversationStore.loadAllMessages(context, "primary"))
            val reopened = checkNotNull(AgentConversationStore.loadConversation(context, "primary"))
            assertEquals(history, reopened.history)
            assertEquals(history, reopened.journal)
            assertEquals(other.messages, AgentConversationStore.loadAllMessages(context, "other"))
        }
    }

    @Test
    fun selectedDeletionReconcilesAConcurrentContentEditWithoutOverwritingItsHistory() {
        val source = conversation("primary", 6)
        seed("primary" to source)
        val app = AgentAppState(context, scope)
        awaitLoaded(app, "primary")
        awaitPersistence(app)
        val hold = CompletableDeferred<Unit>()
        val queue = AgentAppState::class.java.getDeclaredField("persistenceJob").apply { isAccessible = true }
        queue.set(app, hold)
        val result = app.deleteSelectedMessages("primary", app.homeState, setOf("primary-1"))
        app.deleteMessageTurn("primary-4")
        assertEquals(source.messages.take(4), app.homeState.messages)
        hold.complete(Unit)
        awaitCondition { result.isCompleted }
        assertEquals(SelectedMessageDeletion.Result.Changed, runBlocking { result.await() })
        awaitPersistence(app)
        val saved = runBlocking { checkNotNull(AgentConversationStore.loadConversation(context, "primary")) }
        assertEquals(app.homeState.messages, saved.messages)
        assertEquals(source.history.take(4), saved.history)
        assertEquals(saved.history, saved.journal)
    }

    private fun awaitPersistence(state: AgentAppState) {
        awaitCondition {
            val job = AgentAppState::class.java.getDeclaredField("persistenceJob").apply { isAccessible = true }.get(state) as? Job
            job == null || job.isCompleted
        }
    }

    @Test
    fun wholeSessionStatsStayConstantAcrossPagingLegacySubagentsAndPageRelease() {
        val subagentEarly = SubagentActivitySnapshot(
            subagentId = "sub-early",
            subagentType = "explore",
            description = "早期探索",
            usage = SubagentUsageSnapshot(inputTokens = 50_000, cachedTokens = 40_000, outputTokens = 1_500),
        ).encode()
        val subagentLate = SubagentActivitySnapshot(
            subagentId = "sub-late",
            subagentType = "code",
            description = "近期编码",
            usage = SubagentUsageSnapshot(inputTokens = 30_000, cachedTokens = 25_000, outputTokens = 800),
        ).encode()

        val allMessages = buildList {
            add(UserMessageUi("m-0", "第1轮"))
            add(AgentMessageUi(
                id = "m-1",
                content = "第1轮回复",
                usage = TokenUsageUi(
                    contextTokens = 100_000,
                    inputTokens = 100_000,
                    cachedTokens = 80_000,
                    outputTokens = 2_000,
                    reasoningTokens = 500,
                    stepCount = 4,
                    llmMs = 10_000L,
                    toolMs = 5_000L,
                    ttftMs = 4_000L,
                    ttftSteps = 4,
                    decodeMs = 4_000L,
                    decodeTokens = 2_000,
                ),
            ))
            add(ToolActivityMessageUi(
                id = "m-2",
                toolName = "subagent",
                status = ToolActivityStatusUi.Success,
                argumentsSummary = "explore",
                command = subagentEarly,
            ))
            add(SystemNoticeMessageUi(
                id = "m-3",
                code = SystemNoticeCode.ContextCompaction,
                detail = "上下文已压缩（fold-1）",
                archiveId = "fold-1",
                tokensBefore = 100_000,
                usage = TokenUsageUi(inputTokens = 101_000, cachedTokens = 95_000, outputTokens = 1_200, llmMs = 3_000L),
            ))
            add(SystemNoticeMessageUi(
                id = "m-4",
                code = SystemNoticeCode.Stopped,
                usage = TokenUsageUi(
                    contextTokens = 25_000,
                    inputTokens = 45_000,
                    cachedTokens = 20_000,
                    outputTokens = 600,
                    stepCount = 3,
                    llmMs = 6_000L,
                    toolMs = 9_000L,
                ),
            ))
            // 填充足够多中间消息，确保上述早期统计完全落在初始 128 条窗口之外。
            for (i in 5 until 510) {
                add(ToolActivityMessageUi("m-$i", "shell", ToolActivityStatusUi.Success, "cmd $i"))
            }
            add(SystemNoticeMessageUi(
                id = "m-510",
                code = SystemNoticeCode.ContextCompaction,
                detail = "上下文已压缩（fold-2）",
                archiveId = "fold-2",
                tokensBefore = 120_000,
                usage = TokenUsageUi(inputTokens = 121_000, cachedTokens = 110_000, outputTokens = 1_000, llmMs = 2_500L),
            ))
            add(ToolActivityMessageUi(
                id = "m-511",
                toolName = "subagent",
                status = ToolActivityStatusUi.Success,
                argumentsSummary = "code",
                command = subagentLate,
            ))
            add(AgentMessageUi(
                id = "m-512",
                content = "最近一轮回复",
                usage = TokenUsageUi(
                    contextTokens = 32_000,
                    inputTokens = 60_000,
                    cachedTokens = 40_000,
                    outputTokens = 1_000,
                    stepCount = 2,
                    llmMs = 5_000L,
                    toolMs = 2_000L,
                    ttftMs = 2_000L,
                    ttftSteps = 2,
                    decodeMs = 2_000L,
                    decodeTokens = 1_000,
                ),
            ))
        }
        val expectedFull = latestContextUsage(allMessages, selectedModel = null)
        seed("stats" to AgentChatHomeUiState(
            messages = allMessages,
            history = listOf(AgentModelClient.ConversationMessage("user", "第1轮")),
            journal = listOf(AgentModelClient.ConversationMessage("user", "第1轮")),
            input = "",
            isStreaming = false,
            thinkingEnabled = false,
        ))
        // 模拟老版本数据库记录：把早期 subagent 行的数值列清空，验证旧数据 JSON 回退同样精准。
        EtaDatabase.get(context).openHelper.writableDatabase.execSQL(
            "UPDATE conversation_messages SET input_tokens = NULL, cached_tokens = NULL, output_tokens = NULL WHERE id = 'm-2'",
        )

        val state = AgentAppState(context, scope)
        assertTrue(state.homeState.hasEarlierMessages)
        assertEquals(128, state.homeState.messages.size)
        val initialUsage = latestContextUsage(
            messages = state.homeState.messages,
            selectedModel = null,
            earlierStatsPrefix = state.homeState.earlierStatsPrefix,
            liveTurnUsage = state.homeState.liveTurnUsage,
        )
        assertEquals(expectedFull, initialUsage)
        assertEquals(2, initialUsage.sessionStats.compactionCount)
        assertEquals(2, initialUsage.sessionStats.subagentCount)
        assertEquals(3, initialUsage.sessionStats.turns)
        assertEquals(9, initialUsage.sessionStats.steps)

        // 逐页上翻直到全部加载，每一页统计均保持完全一致。
        while (state.homeState.hasEarlierMessages) {
            state.loadEarlierMessages()
            awaitCondition { !state.isLoadingEarlierMessages }
            val pageUsage = latestContextUsage(
                messages = state.homeState.messages,
                selectedModel = null,
                earlierStatsPrefix = state.homeState.earlierStatsPrefix,
                liveTurnUsage = state.homeState.liveTurnUsage,
            )
            assertEquals(expectedFull, pageUsage)
        }
        assertEquals(allMessages.size, state.homeState.messages.size)

        // 回到底部自动释放旧页，统计数字依然纹丝不动。
        state.updateHistoryViewport(atLatest = true)
        awaitCondition { !state.isLoadingEarlierMessages && state.homeState.messages.size == 128 }
        val afterRelease = latestContextUsage(
            messages = state.homeState.messages,
            selectedModel = null,
            earlierStatsPrefix = state.homeState.earlierStatsPrefix,
            liveTurnUsage = state.homeState.liveTurnUsage,
        )
        assertEquals(expectedFull, afterRelease)
    }

    @Test
    fun streamingRunAllowsLoadingEarlierHistoryAndUpdatesStatsPerStepAndOnStop() {
        seed("stream" to conversation("stream", count = 320))
        val state = AgentAppState(context, scope)
        assertEquals(128, state.homeState.messages.size)
        assertEquals(192, state.homeState.messageStartIndex)
        assertTrue(state.homeState.hasEarlierMessages)

        // 启动活跃运行并发送纯工具步与在途用量（无正文气泡）。
        state.registerRunForTest("run-live", "stream")
        state.applyRunEventForTest(
            "run-live",
            AgentEvent.ToolStarted(1, "call-1", "shell", "ls"),
        )
        state.applyRunEventForTest(
            "run-live",
            AgentEvent.UsageReceived(
                round = 1,
                usage = AgentTokenUsage(
                    contextTokens = 48_000,
                    inputTokens = 45_000,
                    cachedTokens = 30_000,
                    outputTokens = 1_200,
                    stepCount = 1,
                    llmMs = 2_000L,
                    toolMs = 500L,
                ),
            ),
        )
        val liveReading = latestContextUsage(
            messages = state.homeState.messages,
            selectedModel = null,
            earlierStatsPrefix = state.homeState.earlierStatsPrefix,
            liveTurnUsage = state.homeState.liveTurnUsage,
        )
        assertEquals(48_000, liveReading.contextTokens)
        assertEquals(46_200L, liveReading.sessionStats.totalTokens)
        assertEquals(1, liveReading.sessionStats.steps)
        assertEquals(500L, liveReading.sessionStats.toolMs)

        // 流式运行期间向上翻页加载更早历史：不中断运行、不丢失尾部工具和在途统计。
        state.loadEarlierMessages()
        awaitCondition { !state.isLoadingEarlierMessages }
        assertTrue(state.homeState.isStreaming)
        assertEquals(64, state.homeState.messageStartIndex)
        assertEquals(257, state.homeState.messages.size)
        assertEquals("stream-64", state.homeState.messages.first().id)
        assertTrue(state.homeState.messages.last() is ToolActivityMessageUi)
        assertEquals(48_000, state.homeState.liveTurnUsage?.usage?.contextTokens)

        // 流式期间回到底部不会误触发旧页释放。
        state.updateHistoryViewport(atLatest = true)
        assertFalse(state.isLoadingEarlierMessages)
        assertEquals(257, state.homeState.messages.size)

        // 纯工具步中途手动停止：在途统计落盘到 Stopped 系统提示，重启加载依然保留且数据库完整无空洞。
        state.completeRunWithErrorForTest("run-live", "已停止")
        awaitCondition { !state.homeState.isStreaming }
        assertEquals(null, state.homeState.liveTurnUsage)
        val stoppedNotice = state.homeState.messages.filterIsInstance<SystemNoticeMessageUi>().last()
        assertEquals(SystemNoticeCode.Stopped, stoppedNotice.code)
        assertEquals(45_000, stoppedNotice.usage?.inputTokens)
        assertEquals(48_000, stoppedNotice.usage?.contextTokens)
        assertEquals(322, runBlocking { EtaDatabase.get(context).conversationDao().messageCount("stream") })

        // 重新打开会话（再次分页回最近 128 条），验证统计与持久化完全无损。
        val reloaded = requireNotNull(runBlocking { AgentConversationStore.loadConversation(context, "stream") })
        val reloadedUsage = latestContextUsage(
            messages = reloaded.messages,
            selectedModel = null,
            earlierStatsPrefix = reloaded.earlierStatsPrefix,
            liveTurnUsage = reloaded.liveTurnUsage,
        )
        assertEquals(48_000, reloadedUsage.contextTokens)
        assertEquals(46_200L, reloadedUsage.sessionStats.totalTokens)
        assertEquals(1, reloadedUsage.sessionStats.turns)
        assertEquals(1, reloadedUsage.sessionStats.steps)
        assertEquals(500L, reloadedUsage.sessionStats.toolMs)
    }

    @Test fun deletionAfterQueueingLeavesTheMessageAvailableForEditingWithoutSending() {
        seed("first" to conversation("first"), "conv-prev" to conversation("conv-prev"))
        val app = AgentAppState(context, scope)
        awaitLoaded(app, "first")
        app.registerRunForTest("run-first", "first")
        val text = "参考@conv-prev"
        val tokens = ReferenceTokens.withTypedIds(text, emptyList(), emptyList(), "first")
        app.withReferences(tokens) { app.sendCurrentMessage(text) }
        val item = app.homeState.queuedMessages.single()
        assertEquals(tokens, item.references)
        app.deleteConversation("conv-prev")
        awaitPersistence(app)
        app.completeRunForTest("run-first", "完成上一轮")
        awaitMissingReference()
        assertEquals(item, app.homeState.queuedMessages.single())
        assertFalse(app.homeState.isStreaming)
        assertFalse(app.homeState.history.any { it.content == text })
        assertFalse(app.homeState.messages.filterIsInstance<UserMessageUi>().any { it.content == text })

        ShadowToast.reset()
        app.steerQueuedMessage(item.id)
        awaitMissingReference()
        assertEquals(item, app.homeState.queuedMessages.single())
        app.recallQueuedMessage(item.id, "当前草稿")
        assertEquals("当前草稿\n$text", app.homeState.input)
        assertEquals(tokens.single().payload, app.homeState.draftReferences.single().payload)
        assertTrue(app.homeState.queuedMessages.isEmpty())
    }

    @Test fun queuedReferenceUsesItsOwnConversationEvenWhenTheTargetIsNowOnScreen() {
        seed("first" to conversation("first"), "conv-prev" to conversation("conv-prev"))
        val app = AgentAppState(context, scope)
        awaitLoaded(app, "first")
        app.registerRunForTest("run-first", "first")
        val text = "参考@conv-prev"
        val tokens = ReferenceTokens.withTypedIds(text, emptyList(), emptyList(), "first")
        app.withReferences(tokens) { app.sendCurrentMessage(text) }
        assertEquals(tokens.single(), app.homeState.queuedMessages.single().references.single())
        app.selectConversation("conv-prev")
        awaitLoaded(app, "conv-prev")
        app.completeRunForTest("run-first", "完成上一轮")
        awaitCondition {
            runBlocking { AgentConversationStore.loadConversation(context, "first") }
                ?.journal?.any { it.role == "user" && it.content == text } == true
        }
        awaitCondition { app.runStoreForTest().activeRunId("first") == null }
        assertEquals("conv-prev", app.conversationPaneState.selectedConversationId)
        assertFalse(app.homeState.history.any { it.content == text })
        app.selectConversation("first")
        awaitLoaded(app, "first")
        val sent = app.homeState.messages.filterIsInstance<UserMessageUi>().single { it.content == text }
        assertEquals(tokens.single().payload, sent.references.single().payload)
        assertTrue(app.homeState.queuedMessages.isEmpty())
    }

    @Test fun deletedReferenceOnOfflineConfirmationKeepsAnEditableUnsentTurn() {
        val chat = conversation("first")
        val text = "参考@conv-prev"
        val tokens = ReferenceTokens.withTypedIds(text, emptyList(), emptyList(), "first")
        val user = UserMessageUi("offline-user", text, references = tokens)
        val marker = OfflineTurn37.marker(user, "等待网络")
        seed("first" to chat.copy(messages = chat.messages + user + marker), "conv-prev" to conversation("conv-prev"))
        val app = AgentAppState(context, scope)
        awaitLoaded(app, "first")
        val waiting = checkNotNull(OfflineTurn37.pending(app.homeState.messages, marker.id))
        assertEquals(tokens.single().payload, waiting.references.single().payload)
        val before = app.homeState.history
        assertFalse(OfflineTurn37.disconnected(context))
        // 从数据库移到回收站，模拟侧栏仍有旧索引。
        runBlocking { EtaDatabase.get(context).conversationDao().moveToTrash("conv-prev", System.currentTimeMillis()) }
        app.confirmWaitingMessage37(marker.id)
        awaitMissingReference()
        assertEquals(waiting, OfflineTurn37.pending(app.homeState.messages, marker.id))
        assertEquals(before, app.homeState.history)
        assertFalse(app.homeState.isStreaming)
        app.beginMessageEdit(user.id)
        assertEquals(text, app.homeState.input)
        assertEquals(waiting.references, app.homeState.draftReferences)
    }

    @Test fun retryWithDeletedReferenceDoesNotTrimTheAnswerOrStartAnotherRun() {
        val chat = conversation("first", 1)
        val text = "参考@conv-prev"
        val tokens = ReferenceTokens.withTypedIds(text, emptyList(), emptyList(), "first")
        val user = UserMessageUi("first-0", text, references = tokens)
        val answer = AgentMessageUi("answer", "原回答")
        val history = listOf(
            AgentModelClient.ConversationMessage("user", text, messageId = user.id),
            AgentModelClient.ConversationMessage("assistant", answer.content, messageId = answer.id),
        )
        seed("first" to chat.copy(messages = listOf(user, answer), history = history, journal = history),
            "conv-prev" to conversation("conv-prev"))
        val app = AgentAppState(context, scope)
        awaitLoaded(app, "first")
        app.deleteConversation("conv-prev")
        awaitPersistence(app)
        val before = app.homeState
        app.regenerateMessage(answer.id)
        awaitMissingReference()
        assertFalse(app.homeState.isStreaming)
        assertEquals(before.messages, app.homeState.messages)
        assertEquals(before.history, app.homeState.history)
        app.beginMessageEdit(user.id)
        assertEquals(tokens.single().payload, app.homeState.draftReferences.single().payload)
    }

    private fun awaitMissingReference() {
        val expected = context.getString(io.github.mangi.eta.R.string.composer_reference_missing)
        awaitCondition { ShadowToast.getTextOfLatestToast() == expected }
    }

    private fun AgentAppState.applyRunEventForTest(runId: String, event: AgentEvent) {
        AgentAppState::class.java.getDeclaredMethod(
            "applyRunEvent",
            String::class.java,
            AgentEvent::class.java,
            Boolean::class.javaPrimitiveType,
            Long::class.javaObjectType,
        ).apply { isAccessible = true }.invoke(this, runId, event, false, null)
    }

    private fun AgentAppState.completeRunWithErrorForTest(runId: String, error: String) {
        val result = AgentRuntimeWire.RunResult(runId, false, "", error)
        AgentAppState::class.java.getDeclaredMethod(
            "applyRunResult",
            String::class.java,
            AgentRuntimeWire.RunResult::class.java,
            Boolean::class.javaPrimitiveType,
        ).apply { isAccessible = true }.invoke(this, runId, result, false)
    }

    private fun AgentAppState.runStoreForTest(): AgentRunStore =
        AgentAppState::class.java.getDeclaredField("runStore").apply { isAccessible = true }.get(this) as AgentRunStore

    private fun AgentAppState.registerRunForTest(runId: String, conversationId: String) {
        check(runStoreForTest().register(runId, conversationId))
        AgentAppState::class.java.getDeclaredMethod("setConversationStreaming", String::class.java,
            Boolean::class.javaPrimitiveType).apply { isAccessible = true }.invoke(this, runId, true)
    }

    private fun AgentAppState.completeRunForTest(runId: String, content: String) {
        val result = AgentRuntimeWire.RunResult(
            runId, true, content,
            transcript = listOf(AgentModelClient.ConversationMessage(role = "assistant", content = content)),
        )
        AgentAppState::class.java.getDeclaredMethod("applyRunResult", String::class.java,
            AgentRuntimeWire.RunResult::class.java, Boolean::class.javaPrimitiveType)
            .apply { isAccessible = true }.invoke(this, runId, result, false)
    }

    @Test fun deletedConversationRestoresTheOriginalTranscriptAndAttachment() {
        val image = java.io.File(context.filesDir, "trash-attachment.png").apply { writeBytes(byteArrayOf(1, 3, 5)) }
        val original = conversation("trip")
        val first = (original.messages.first() as UserMessageUi).copy(images = listOf(image.toURI().toString()))
        seed("trip" to original.copy(messages = listOf(first) + original.messages.drop(1)), "keep" to conversation("keep"))
        val state = AgentAppState(context, scope)
        awaitLoaded(state, "trip")
        state.deleteConversation("trip")
        awaitCondition { state.conversationPaneState.conversations.none { it.id == "trip" } }
        awaitPersistence(state)
        assertNull(runBlocking { AgentConversationStore.loadConversation(context, "trip") })
        assertTrue(runBlocking { AgentConversationStore.trashed(context) }.conversationsById.containsKey("trip"))
        assertFalse("Trash must not appear in global message search",
            "trip" in runBlocking { AgentConversationStore.searchConversationIds(context, "trip-message-1-end") })
        state.restoreConversations(setOf("trip"))
        awaitCondition { state.conversationPaneState.conversations.any { it.id == "trip" } }
        awaitPersistence(state)
        val restored = requireNotNull(runBlocking { AgentConversationStore.loadConversation(context, "trip") })
        assertEquals(listOf(first) + original.messages.drop(1), restored.messages)
        assertTrue("Restored messages should be searchable again",
            "trip" in runBlocking { AgentConversationStore.searchConversationIds(context, "trip-message-1-end") })
        org.junit.Assert.assertArrayEquals(byteArrayOf(1, 3, 5), image.readBytes())
    }

    @Test fun trashExpiresAtThirtyDaysAndLeavesNewerChatsAlone() = runBlocking {
        seed("expired" to conversation("expired"), "recent" to conversation("recent"))
        val dao = EtaDatabase.get(context).conversationDao()
        val cutoff = System.currentTimeMillis() - AgentConversationStore.trashRetentionMillis
        dao.moveToTrash("expired", cutoff)
        dao.moveToTrash("recent", cutoff + 1)
        dao.purgeTrash(cutoff)
        assertEquals(listOf("recent"), dao.conversationIndex(deleted = true).map { it.id })
        assertEquals(0, dao.messageCount("expired"))
    }

    private fun conversation(id: String, count: Int = 3): AgentChatHomeUiState {
        val messages = (0 until count).map { index -> UserMessageUi("$id-$index", "$id-message-$index-end") }
        val history = messages.map { message ->
            AgentModelClient.ConversationMessage(role = "user", content = message.content, messageId = message.id)
        }
        return AgentChatHomeUiState(
            messages = messages, history = history, journal = history,
            input = "", isStreaming = false, thinkingEnabled = false,
        )
    }

    private fun seed(vararg conversations: Pair<String, AgentChatHomeUiState>) = runBlocking {
        val states = linkedMapOf(*conversations)
        AgentConversationStore.save(
            context, states.keys.first(), states,
            states.keys.associateWith { it },
            states.keys.associateWith { 1L },
        )
    }

    private fun awaitLoaded(state: AgentAppState, id: String) {
        awaitCondition {
            state.conversationPaneState.selectedConversationId == id &&
                state.homeState.isConversationLoaded && !state.isLoadingConversation
        }
        assertFalse(state.conversationLoadFailed)
    }

    private fun awaitCondition(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!condition() && System.nanoTime() < deadline) {
            ShadowLooper.idleMainLooper(10, TimeUnit.MILLISECONDS)
            Thread.sleep(1)
        }
        assertTrue("异步会话操作未在限定时间内完成", condition())
    }
}
