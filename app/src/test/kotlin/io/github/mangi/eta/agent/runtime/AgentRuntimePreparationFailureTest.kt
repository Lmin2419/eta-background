package io.github.mangi.eta.agent.runtime

import android.app.Application
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.data.db.EtaDatabase
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AgentRuntimePreparationFailureTest {
    // 每条用例一个自己的数据库文件：真 App 启动时的后台任务、上一条用例还没停下的协程都会去开 eta.db，
    // 共用一个文件会撞上「database is locked」。
    private val databaseName = "preparation-${java.util.UUID.randomUUID()}.db"

    @org.junit.Before
    fun setUp() {
        io.github.mangi.eta.data.datastore.SettingsDataStore.init(RuntimeEnvironment.getApplication())
        EtaDatabase.openForTests(RuntimeEnvironment.getApplication(), databaseName)
    }

    @org.junit.After
    fun tearDown() {
        EtaDatabase.closeForTests(RuntimeEnvironment.getApplication())
        RuntimeEnvironment.getApplication().deleteDatabase(databaseName)
    }

    @Test
    fun cancellationWaitsForEntryPersistenceBeforePublishingTerminalResult() {
        val context = RuntimeEnvironment.getApplication()
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        val write = java.util.concurrent.CompletableFuture<Void>()
        try {
            val delivered = CountDownLatch(1)
            val request = AgentRuntimeWire.RunRequest(
                runId = "cancel-during-entry-write", prompt = "测试",
                config = AgentModelClient.ModelConfig(baseUrl = "https://example.invalid", apiKey = "test-key", model = "test-model", systemPrompt = ""),
                images = emptyList(),
            )
            val run = RuntimeRunRegistry.Run(request, AgentRuntimeSession(request.runId, resultSink = { delivered.countDown() }))
            run.entryPersistence = write
            AgentRuntimeService::class.java.getDeclaredMethod("failBeforeExecution", RuntimeRunRegistry.Run::class.java, String::class.java)
                .apply { isAccessible = true }.invoke(serviceController.get(), run, "已停止")
            assertFalse(delivered.await(150, TimeUnit.MILLISECONDS))
            write.complete(null)
            assertTrue(delivered.await(10, TimeUnit.SECONDS))
            AgentRuntimeResultStore.remove(context, request.runId)
        } finally {
            write.complete(null)
            serviceController.destroy()
        }
    }

    @Test
    fun failureWithoutCheckpointIsPersistedBeforeTerminalDelivery() {
        val context = RuntimeEnvironment.getApplication()
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val delivered = CountDownLatch(1)
            var storedBeforeDelivery = false
            val request = AgentRuntimeWire.RunRequest(
                runId = "preparation-failed",
                prompt = "测试请求",
                config = AgentModelClient.ModelConfig(baseUrl = "https://example.invalid", apiKey = "test-key", model = "test-model", systemPrompt = ""),
                images = emptyList(),
                handoff = AgentRuntimeWire.EntryHandoff("preparation-failed", AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE, "conversation"),
            )
            val run = RuntimeRunRegistry.Run(request, AgentRuntimeSession(request.runId, resultSink = {
                storedBeforeDelivery = AgentRuntimeResultStore.list(context).any { it.result.runId == request.runId }
                delivered.countDown()
            }))
            AgentRuntimeService::class.java.getDeclaredMethod("failBeforeExecution", RuntimeRunRegistry.Run::class.java, String::class.java).apply {
                isAccessible = true
            }.invoke(serviceController.get(), run, "无法准备请求")
            assertTrue(delivered.await(10, TimeUnit.SECONDS))
            assertTrue(storedBeforeDelivery)
            assertTrue(AgentRunCheckpointStore.list(context).isEmpty())
            assertEquals("无法准备请求", AgentRuntimeResultStore.list(context).single().result.error)
            AgentRuntimeResultStore.remove(context, request.runId)
            assertTrue(AgentRuntimeResultStore.list(context).isEmpty())
        } finally {
            serviceController.destroy()
        }
    }
}
