package io.github.mangi.eta.ui.app

import io.github.mangi.eta.ui.model.UserMessageUi
import org.junit.Assert.*
import org.junit.Test

class OfflineTurn37Test {
    @Test fun onlyAnExplicitMatchingPairIsSendable() {
        val first = UserMessageUi("first", "hello", listOf("fixture"))
        val second = UserMessageUi("second", "world")
        val notice = OfflineTurn37.marker(first, "offline")
        assertEquals(first, OfflineTurn37.pending(listOf(first, notice, second), notice.id))
        assertNull(OfflineTurn37.pending(listOf(first, second, notice), notice.id))
        assertNull(OfflineTurn37.pending(listOf(second), notice.id))
        assertNull(OfflineTurn37.pending(listOf(first, notice), "offline37-second"))
    }

    @Test fun localhostStillWorksInAirplaneMode() {
        assertFalse(OfflineTurn37.requiresNetwork("http://127.0.0.1:9876"))
        assertFalse(OfflineTurn37.requiresNetwork("http://[::1]/v1"))
        assertTrue(OfflineTurn37.requiresNetwork("https://example.invalid/v1"))
    }
}
