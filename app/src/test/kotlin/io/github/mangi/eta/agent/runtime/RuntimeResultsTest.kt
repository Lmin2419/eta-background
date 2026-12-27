package io.github.mangi.eta.agent.runtime

import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import io.github.mangi.eta.agent.model.AgentModelClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RuntimeResultsTest {
    private val runs = RuntimeRunRegistry()
    private val results = RuntimeResults(RuntimeEnvironment.getApplication(), runs, GuiControlCoordinator())
    private val received = mutableListOf<Pair<Int, Bundle>>()
    private val client = Messenger(Handler(Looper.getMainLooper()) { msg ->
        received.add(msg.what to Bundle(msg.data))
    })

    @After fun close() = results.close()

    private fun query(type: Int, id: String) {
        results.handleQuery(Message.obtain(null, type).apply {
            replyTo = client
            data = AgentRuntimeWire.ackBundle(id)
        })
    }

    @Test fun attachmentReplaysHistoryThenAcknowledgesBeforeLiveEvents() {
        val request = AgentRuntimeWire.RunRequest(
            runId = "run",
            prompt = "请求",
            config = AgentModelClient.ModelConfig(
                baseUrl = "https://example.invalid", apiKey = "", model = "test", systemPrompt = "",
            ),
            images = emptyList(),
        )
        val session = AgentRuntimeSession(request.runId)
        assertTrue(runs.admit(request) { RuntimeRunRegistry.Run(request, session) } is RuntimeRunRegistry.Admission.Accepted)
        val history = AgentEvent.GuiControlChanged(GuiControlStatus.Waiting)
        val live = AgentEvent.GuiControlChanged(GuiControlStatus.Acquired)
        session.emit(history)
        query(AgentRuntimeWire.MSG_ATTACH_RUN, request.runId)
        session.emit(live)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(
            listOf(AgentRuntimeWire.MSG_EVENT, AgentRuntimeWire.MSG_ATTACH_RUN_RESPONSE, AgentRuntimeWire.MSG_EVENT),
            received.map { it.first },
        )
        assertEquals(history, AgentRuntimeWire.eventFromBundle(received[0].second))
        assertEquals(request.runId, AgentRuntimeWire.runIdFromBundle(received[1].second))
        assertTrue(AgentRuntimeWire.attachRunSucceeded(received[1].second))
        assertEquals(live, AgentRuntimeWire.eventFromBundle(received[2].second))
    }

    @Test fun missingRunCannotBeAttachedAndDoesNotCreateAnActiveRun() {
        query(AgentRuntimeWire.MSG_ATTACH_RUN, "gone")
        query(AgentRuntimeWire.MSG_QUERY_ACTIVE_RUNS, "")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(
            listOf(AgentRuntimeWire.MSG_ATTACH_RUN_RESPONSE, AgentRuntimeWire.MSG_QUERY_ACTIVE_RUNS_RESPONSE),
            received.map { it.first },
        )
        assertEquals("gone", AgentRuntimeWire.runIdFromBundle(received[0].second))
        assertFalse(AgentRuntimeWire.attachRunSucceeded(received[0].second))
        assertTrue(AgentRuntimeWire.activeRunsFromBundle(received[1].second).isEmpty())
    }
}
