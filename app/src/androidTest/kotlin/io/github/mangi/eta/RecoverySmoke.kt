package io.github.mangi.eta

import android.app.Application
import android.os.Process
import android.os.SystemClock
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.runtime.*
import io.github.mangi.eta.ui.app.AgentConversationStore
import io.github.mangi.eta.ui.model.*
import java.io.File
import kotlinx.coroutines.runBlocking

/** AVD only. Use the assistant entry projection to create a separate chat without touching upgraded rows. */
internal fun recoverySmoke(app: Application, suite: String) {
    val source = AgentRuntimeWire.ETA_VOICE_HANDOFF_SOURCE
    val partial = "我已经整理了第一项"
    if (suite == "lossTool" || suite == "lossText") {
        SystemClock.sleep(3000) // Let the previous startup recovery scan finish before creating a new entry.
        val prompt = "离线恢复测试 $suite"
        val request = AgentRuntimeWire.RunRequest(
            runId = suite, prompt = prompt,
            config = AgentModelClient.ModelConfig(
                baseUrl = "https://example.invalid", apiKey = "", model = "offline", systemPrompt = "",
            ),
            images = emptyList(),
            handoff = AgentRuntimeWire.EntryHandoff(suite, source,
                AgentExternalArchivePayload(prompt, suite, prompt).toJson()),
        )
        check(AgentRunCheckpointStore.start(app, request))
        val event = if (suite == "lossTool") {
            AgentEvent.ToolStarted(1, "offline", "get_current_context", "离线任务")
        } else {
            AgentEvent.AssistantBlockDelta(1, AgentEvent.AssistantBlockKind.TEXT, 0, partial.length, partial)
        }
        AgentRunCheckpointStore.append(app, suite, 0, event)
        check(AgentRunCheckpointStore.list(app).single { it.runId == suite }.events.size == 1)
        File(app.filesDir, "$suite.ready").writeText(Process.myPid().toString())
        // The shell checks this process still owns the checkpoint before sending the loss signal.
        repeat(120) {
            SystemClock.sleep(250)
            check(AgentRunCheckpointStore.list(app).any { it.runId == suite })
        }
        error("No loss signal")
    }
    check(suite == "lossVerify")
    val deadline = SystemClock.elapsedRealtime() + 25_000
    while (AgentRunCheckpointStore.list(app).any { it.runId == "lossText" || it.runId == "lossTool" }) {
        check(SystemClock.elapsedRealtime() < deadline)
        SystemClock.sleep(100)
    }
    runBlocking {
        for (id in listOf("lossTool", "lossText")) {
            val chat = AgentConversationIdentity.archiveConversationId(source, id)
            val messages = AgentConversationStore.loadAllMessages(app, chat)
            check(messages.filterIsInstance<UserMessageUi>().single().content == "离线恢复测试 $id")
            val notice = messages.filterIsInstance<SystemNoticeMessageUi>().single { it.code == SystemNoticeCode.Interrupted }
            check(notice.id == "interrupted-$id")
            if (id == "lossText") {
                val reply = messages.filterIsInstance<AgentMessageUi>().single()
                check(!reply.isStreaming && reply.content == partial)
            }
        }
    }
}
