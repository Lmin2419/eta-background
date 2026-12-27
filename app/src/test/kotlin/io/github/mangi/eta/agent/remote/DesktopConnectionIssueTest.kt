package io.github.mangi.eta.agent.remote

import io.github.mangi.eta.R
import org.junit.Assert.*
import org.junit.Test

class DesktopConnectionIssueTest {
    @Test fun readableBannerWhileWaitingWithOnlySafeDetailsBehindIt() {
        val reason = DesktopConnectionIssue.from(DesktopBridgeClient.State.Connecting(1, "HTTP 502 access_token=example-value"))!!
        assertEquals(R.string.failure_computer_lost, reason.label)
        assertTrue(reason.diagnostic!!.contains("HTTP 502"))
        assertFalse(reason.diagnostic!!.contains("example-value"))
        assertNull(DesktopConnectionIssue.from(DesktopBridgeClient.State.Connecting(0, null)))
        assertNull(DesktopConnectionIssue.from(DesktopBridgeClient.State.Connected("test", "1", 1)))
        assertNull(DesktopConnectionIssue.from(DesktopBridgeClient.State.Idle))
        for (missing in listOf(" ", "null", "NULL")) {
            val refused = DesktopConnectionIssue.from(DesktopBridgeClient.State.Unauthorized(missing))!!
            assertNull(refused.diagnostic)
            assertEquals(R.string.failure_computer_refused, refused.label)
        }
    }
}
