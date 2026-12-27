package io.github.mangi.eta.agent.runtime

import io.github.mangi.eta.data.db.EtaDatabase
import android.content.Context
import io.github.mangi.eta.agent.model.AgentModelClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AgentRunArchiveStoreTest {
    // 每条用例一个自己的数据库文件：真 App 启动时的后台任务、上一条用例还没停下的协程都会去开 eta.db，
    // 共用一个文件会撞上「database is locked」。
    private val databaseName = "archive-${java.util.UUID.randomUUID()}.db"
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        EtaDatabase.openForTests(context, databaseName)
    }

    @org.junit.After
    fun tearDown() {
        EtaDatabase.closeForTests(context)
        context.deleteDatabase(databaseName)
    }

    @Test
    fun onlyRunsWithAnExternalArchiveConsumerAllocateAnEventBuffer() {
        assertNull(AgentRunArchiveStore.createEventBuffer(null))
        assertNull(AgentRunArchiveStore.createEventBuffer(
            AgentRuntimeWire.EntryHandoff(
                id = "ui-run",
                source = AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE,
                payload = AgentUiHandoffPayload(conversationId = "conversation").toJson(),
            )
        ))
        assertNull(AgentRunArchiveStore.createEventBuffer(
            AgentRuntimeWire.EntryHandoff("invalid-run", "external_test", "invalid payload")
        ))
        assertNotNull(AgentRunArchiveStore.createEventBuffer(
            AgentRuntimeWire.EntryHandoff(
                id = "external-run",
                source = "external_test",
                payload = AgentExternalArchivePayload("请求", "session", "外部入口").toJson(),
            )
        ))
    }

    @Test
    fun saveAndLoadPreservesHandoffEventsAndResult() {
        val createdAt = System.currentTimeMillis()
        val archivedRun = AgentRunArchiveStore.ArchivedRun(
            handoff = AgentRuntimeWire.EntryHandoff(
                id = "run-1",
                source = "external_test",
                payload = AgentExternalArchivePayload(
                    userText = "查一下系统状态",
                    conversationKey = "session-1",
                    title = "外部入口",
                ).toJson(),
            ),
            events = listOf(
                AgentEvent.AssistantBlockDelta(
                    round = 1,
                    kind = AgentEvent.AssistantBlockKind.THINKING,
                    index = 0,
                    deltaChars = 2,
                    delta = "先",
                ),
                AgentEvent.AssistantBlockDelta(
                    round = 1,
                    kind = AgentEvent.AssistantBlockKind.THINKING,
                    index = 0,
                    deltaChars = 2,
                    delta = "看",
                ),
                AgentEvent.ToolStarted(
                    round = 1,
                    toolCallId = "call-1",
                    name = "run_command",
                    argsPreview = "执行命令 · Android · root",
                    command = "uptime",
                ),
                AgentEvent.ToolFinished(
                    round = 1,
                    toolCallId = "call-1",
                    name = "run_command",
                    resultSummary = "ok=true, chars=42",
                    imageCount = 0,
                    imageBytes = 0,
                ),
                AgentEvent.RunFinished(
                    round = 1,
                    contentChars = 12,
                ),
            ),
            result = AgentRuntimeWire.RunResult(
                runId = "run-1",
                ok = true,
                content = "系统状态正常",
                reasoningContent = "先看系统状态",
                transcript = listOf(
                    AgentModelClient.ConversationMessage(
                        role = "assistant",
                        content = "系统状态正常",
                    )
                ),
            ),
            createdAt = createdAt,
            userImagePreviews = listOf(
                "data:image/png;base64,cHJldmlldw==",
            ),
        )

        AgentRunArchiveStore.add(context, archivedRun)

        val restored = AgentRunArchiveStore.list(context).single()

        assertEquals(archivedRun.handoff, restored.handoff)
        assertEquals(archivedRun.result, restored.result)
        assertEquals(archivedRun.createdAt, restored.createdAt)
        assertEquals(archivedRun.userImagePreviews, restored.userImagePreviews)
        assertEquals(
            AgentEvent.AssistantBlockDelta(
                round = 1,
                kind = AgentEvent.AssistantBlockKind.THINKING,
                index = 0,
                deltaChars = 4,
                delta = "先看",
            ),
            restored.events.first()
        )
        assertEquals(4, restored.events.size)
        assertEquals(archivedRun.events[2], restored.events[1])
    }

    @Test
    fun removeDeletesByRunIdOrHandoffId() {
        val createdAt = System.currentTimeMillis()
        AgentRunArchiveStore.add(
            context,
            AgentRunArchiveStore.ArchivedRun(
                handoff = AgentRuntimeWire.EntryHandoff(
                    id = "handoff-1",
                    source = "external_test",
                    payload = AgentExternalArchivePayload(
                        userText = "查一下系统状态",
                        conversationKey = "session-1",
                        title = "外部入口",
                    ).toJson(),
                ),
                events = emptyList(),
                result = AgentRuntimeWire.RunResult(
                    runId = "run-1",
                    ok = true,
                    content = "done",
                ),
                createdAt = createdAt,
            )
        )

        kotlinx.coroutines.runBlocking { AgentRunArchiveStore.remove(context, "run-1") }

        assertEquals(emptyList<AgentRunArchiveStore.ArchivedRun>(), AgentRunArchiveStore.list(context))
    }

    /** 2026122301：头部里没有正文和事件；某一条坏了也不影响列出来，要读到那一条才知道。 */
    @Test
    fun headersDoNotTouchTheStoredText() = kotlinx.coroutines.runBlocking {
        val payload = AgentExternalArchivePayload("请求", "session", "外部入口").toJson()
        repeat(3) { index ->
            AgentRunArchiveStore.add(context, AgentRunArchiveStore.ArchivedRun(
                AgentRuntimeWire.EntryHandoff("run-$index", "external_test", payload),
                listOf(AgentEvent.RunFinished(round = 1, contentChars = 4)),
                AgentRuntimeWire.RunResult("run-$index", true, "长".repeat(40_000)), createdAt = index.toLong()))
        }
        EtaDatabase.get(context).openHelper.writableDatabase.execSQL("DELETE FROM agent_text_chunks WHERE owner_id = 'run-1'")

        val headers = AgentRunArchiveStore.headers(context)
        assertEquals(listOf("run-0", "run-1", "run-2"), headers.map { it.archiveRunId })
        assertEquals(payload, headers.first().handoffPayload)
        assertEquals(40_000, AgentRunArchiveStore.read(context, "run-2")?.result?.content?.length)
        assertEquals(1, AgentRunArchiveStore.read(context, "run-2")?.events?.size)
        assertNull(AgentRunArchiveStore.read(context, "gone"))
        assertEquals("History payload chunk missing", runCatching { AgentRunArchiveStore.read(context, "run-1") }.exceptionOrNull()?.message)
    }

    /** 任务页列完成的任务：用时照样写得出来，但不读回正文（这里正文已经坏了也不影响）。 */
    @Test
    fun taskListReadsTimingWithoutTheTranscript() = kotlinx.coroutines.runBlocking {
        val summary = AgentRunTiming(object : io.github.mangi.eta.core.AgentLogger {
            override fun debug(message: () -> String) = Unit
            override fun info(message: String) = Unit
            override fun warn(message: String) = Unit
            override fun error(message: String, throwable: Throwable?) = Unit
        }).finish()
        AgentRunArchiveStore.add(context, AgentRunArchiveStore.ArchivedRun(
            AgentRuntimeWire.EntryHandoff("timed", "external_test", AgentExternalArchivePayload("请求", "session", "每天的新闻").toJson()),
            listOf(AgentEvent.RunPerformance(summary), AgentEvent.RunFinished(round = 1, contentChars = 4)),
            AgentRuntimeWire.RunResult("timed", true, "长".repeat(40_000)), createdAt = 5L))
        EtaDatabase.get(context).openHelper.writableDatabase.execSQL("DELETE FROM agent_text_chunks")
        val row = io.github.mangi.eta.ui.screens.tasks.loadCompletedTasks(context).single()
        assertEquals("每天的新闻", row.title)
        assertEquals(summary.elapsedMs, row.durationMs)
        assertEquals("session", row.archiveConversationKey)
    }
}
