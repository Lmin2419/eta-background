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
}
