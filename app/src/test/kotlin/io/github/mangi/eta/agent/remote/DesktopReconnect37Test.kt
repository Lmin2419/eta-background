package io.github.mangi.eta.agent.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class DesktopReconnect37Test {
    private fun frame(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test fun latePacketsAfterWakeCannotRestartACompletedTurnOrRewindCursor() {
        val end = DesktopItem.TurnEnd(3, 3, 1, "completed", null, null)
        val start = DesktopItem.TurnStart(1, 1, 1)
        val state = DesktopSessionState("s", loaded = true)
            .applyItem(end).applyItem(start)
            .reduce(frame("""{"t":"snapshot","cursor":2,"running":true,"resumed":true,"items":[{"k":"turn_start","turn":1,"seq":1,"time":1}]}"""))
        assertEquals(3L, state.cursor)
        assertFalse(state.running)
        assertSame(state, state.applyItem(start))
        assertEquals(listOf(1L, 3L), state.items.map { it.seq })
        assertTrue(state.applyItem(DesktopItem.TurnStart(4, 4, 2)).applyItem(end).running)
    }
}
