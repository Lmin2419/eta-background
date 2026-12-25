package io.github.mangi.eta.agent.runtime

import org.junit.Assert.*
import org.junit.Test

class Recovery38Test {
    @Test fun pendingOperationDominatesStreamingAndRecordedSiblings() {
        for (name in listOf("operate_screen", "long_press_element", "swipe", "type_text", "tap_element")) {
            val log = listOf(AgentEvent.ToolStarted(1, "a", name, ""), AgentEvent.ToolFinished(1, "b", "lookup", "ok", 0, 0))
            assertEquals(InterruptedStage37.Phone, InterruptedStage37.at(log, false))
            assertEquals(InterruptedStage37.Paused, InterruptedStage37.at(log, true))
            assertEquals(InterruptedStage37.Recorded, InterruptedStage37.at(log + AgentEvent.ToolFinished(1, "a", name, "ok", 0, 0), false))
        }
    }

    @Test fun pendingCoordinateAndScrollActionsArePhoneWork() {
        for (name in listOf("tap_area", "scroll_element", "open_uri", "open_system_panel")) {
            val event = AgentEvent.ToolStarted(1, "pending", name, "")
            assertEquals(InterruptedStage37.Phone, InterruptedStage37.at(listOf(event), false))
        }
    }

    @Test fun confirmationReturnedWithoutExecutionIsNotACompletedAction() {
        val guard = AgentEvent.ToolFinished(1, "c", "tap_element", "", 0, 0,
            success = false, failureCode = "USER_CONFIRMATION_REQUIRED")
        val log = listOf(AgentEvent.ToolStarted(1, "c", "tap_element", ""), guard)
            .mapNotNull { it.recoveryProjection() }
        assertEquals(InterruptedStage37.Confirm, InterruptedStage37.at(log, false))
        assertEquals(InterruptedStage37.Paused, InterruptedStage37.at(log, true))
        assertEquals(InterruptedStage37.Phone, InterruptedStage37.at(
            log + AgentEvent.ToolStarted(2, "next", "tap_area", ""), false))
        assertEquals(InterruptedStage37.Streaming, InterruptedStage37.at(
            log + AgentEvent.AssistantBlockDelta(2, AgentEvent.AssistantBlockKind.TEXT, 0, 1, "a"), false))
        assertEquals(InterruptedStage37.Saving, InterruptedStage37.at(log + AgentEvent.RunFinished(2, 3), false))
        assertEquals(InterruptedStage37.Recorded, InterruptedStage37.at(
            listOf(guard.copy(failureCode = null, resultSummary = "USER_CONFIRMATION_REQUIRED")), false))
    }
}
