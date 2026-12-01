package io.github.mangi.eta.agent.remote

import io.github.mangi.eta.ui.components.historyPagingEnabled
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 电脑会话往上翻：下一页从这一页最早的原始记录往前取；失败可重试；运行中也能翻。 */
class DesktopOlderHistoryTest {
    private fun items(text: String) = DesktopBridgeProtocol.parseItems(Json.parseToJsonElement(text))

    private val snapshot = Json.parseToJsonElement(
        """{"t":"snapshot","sessionId":"s","cursor":120,"hasMore":true,"resumed":false,"firstSeq":95,"queue":[],"live":null,
           "items":[{"k":"turn_start","seq":100,"time":1,"turn":9},{"k":"user","seq":102,"time":1,"id":"u","text":"hi","images":0,"files":[],"source":"user"}]}""",
    ).jsonObject

    @Test fun nextPageStartsBeforeHiddenEventsAtTheTopOfThePage() {
        val state = DesktopSessionState("s").reduce(snapshot)
        // 页首 95..99 是不推送给手机的上下文事件：下一页从 95 往前取，而不是从第一条可见的 100。
        assertEquals(95L, state.olderCursor)
        val older = state.copy(loadingOlder = true).prependOlder(
            items("""[{"k":"turn_start","seq":60,"time":1,"turn":8}]"""), hasMore = true, firstSeq = 52)
        assertEquals(listOf(60L, 100L, 102L), older.items.map { it.seq })
        assertEquals(52L, older.olderCursor)
        assertFalse(older.loadingOlder)
        // 一页全是隐藏事件：没有新条目，起点照样往前推进，不会原地反复取同一页。
        val hiddenOnly = older.prependOlder(emptyList(), hasMore = true, firstSeq = 30)
        assertEquals(30L, hiddenOnly.olderCursor)
    }

    @Test fun oldPluginsFallBackToTheFirstVisibleItem() {
        val legacy = DesktopSessionState("s").reduce(Json.parseToJsonElement(
            snapshot.toString().replace(",\"firstSeq\":95", "")).jsonObject)
        assertEquals(100L, legacy.olderCursor)
    }

    @Test fun aFreshSnapshotClearsAFailure() {
        val failed = DesktopSessionState("s").reduce(snapshot).copy(olderFailed = true)
        assertFalse(failed.reduce(snapshot).olderFailed)
        assertFalse(failed.prependOlder(emptyList(), hasMore = false).olderFailed)
    }

    @Test fun desktopSessionsPageHistoryWhileRunning() {
        assertFalse(historyPagingEnabled(isStreaming = true, whileStreaming = false, editing = false))
        assertTrue(historyPagingEnabled(isStreaming = true, whileStreaming = true, editing = false))
        assertTrue(historyPagingEnabled(isStreaming = false, whileStreaming = false, editing = false))
        assertFalse(historyPagingEnabled(isStreaming = false, whileStreaming = true, editing = true))
    }
}
