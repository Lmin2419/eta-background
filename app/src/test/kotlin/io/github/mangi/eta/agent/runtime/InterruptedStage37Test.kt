package io.github.mangi.eta.agent.runtime

import io.github.mangi.eta.ui.app.AgentRunRecoveryCoordinator
import org.junit.Assert.*
import org.junit.Test

/** Restart at each durable boundary, never dispatch tools from a checkpoint. */
class InterruptedStage37Test {
    private fun checkStage(expected: InterruptedStage37, vararg events: AgentEvent, paused: Boolean = false) {
        val record = AgentRunCheckpointStore.Checkpoint(
            "run", "previous-instance",
            AgentRuntimeWire.EntryHandoff("run", AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE, "conversation"),
            events.mapNotNull { it.recoveryProjection() }, 1L, 2L,
        )
        val plan = AgentRunRecoveryCoordinator.plan(listOf(record), emptyList(), true, true, emptySet(), emptySet())
        assertTrue(plan.reattach.isEmpty())
        assertTrue(plan.completed.isEmpty())
        assertEquals(expected, InterruptedStage37.at(plan.interrupted.single().events, paused))
        val uncertain = AgentRunRecoveryCoordinator.plan(listOf(record), emptyList(), true, false, emptySet(), emptySet())
        assertTrue(uncertain.interrupted.isEmpty())
    }

    @Test fun beforeRequest() = checkStage(InterruptedStage37.Before)
    @Test fun midReply() = checkStage(InterruptedStage37.Streaming,
        AgentEvent.AssistantBlockDelta(1, AgentEvent.AssistantBlockKind.TEXT, 0, 2, "片段"))
    @Test fun toolAccepted() = checkStage(InterruptedStage37.Tool, AgentEvent.ToolStarted(1, "call", "lookup", ""))
    @Test fun toolReturned() = checkStage(InterruptedStage37.Recorded, AgentEvent.ToolStarted(1, "call", "lookup", ""),
        AgentEvent.ToolFinished(1, "call", "lookup", "ok", 0, 0))
    @Test fun archiveUnconfirmed() = checkStage(InterruptedStage37.Saving, AgentEvent.RunFinished(1, 2))
    @Test fun suspended() = checkStage(InterruptedStage37.Paused, paused = true)
    @Test fun waitingForApproval() = checkStage(InterruptedStage37.Confirm, AgentEvent.ToolStarted(1, "ask", "ask_user", ""))
    @Test fun concurrentInputOutstanding() = checkStage(InterruptedStage37.Phone,
        AgentEvent.ToolStarted(1, "tap", "tap", ""), AgentEvent.ToolFinished(1, "lookup", "lookup", "ok", 0, 0))
}
