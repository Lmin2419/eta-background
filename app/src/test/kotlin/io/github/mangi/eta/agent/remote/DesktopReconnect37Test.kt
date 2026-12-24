package io.github.mangi.eta.agent.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class DesktopReconnect37Test {
    @Test fun changeIndexMatchesTheSameFileAfterOneThousandEntries() {
        val files = (0..999).joinToString(",") { """{"path":"part-$it.kt","added":1}""" }
        val summary = checkNotNull(DesktopBridgeProtocol.parseChangesSummary(frame("""{"available":true,"files":[$files]}""")))
        assertEquals(1000, summary.files.size)
        assertEquals("part-999.kt", summary.files[999].path)
    }

    @Test fun fiveThousandEventsOverlappingAtThePageBoundaryRemainUnique() {
        val rows = (1..5000).map { DesktopItem.TurnStart(it.toLong(), 0L, it) }
        var items: List<DesktopItem> = emptyList()
        for (group in rows.chunked(200).asReversed()) items = DesktopSessionState.mergeItems(items, group)
        assertEquals(rows, DesktopSessionState.mergeItems(items, rows.takeLast(32)))
    }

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
