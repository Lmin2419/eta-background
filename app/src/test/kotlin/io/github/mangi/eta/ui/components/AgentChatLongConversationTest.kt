package io.github.mangi.eta.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.model.*
import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AgentChatLongConversationTest {
    @Test fun fiveHundredMessagesKeepABoundedViewportWhileScrolling() = measureConversation(500)

    @Test fun twelveHundredMessagesKeepABoundedViewportWhileScrolling() = measureConversation(1200)

    private fun measureConversation(messageCount: Int) {
        val messages = List<AgentChatMessageUi>(messageCount) { index ->
            if (index % 2 == 0) UserMessageUi("user-$index", "Compare the options for task $index and explain the result.")
            else AgentMessageUi("answer-$index", buildString {
                append("The result for task $index is ready. This paragraph stays identical across both versions.\n\n")
                append("- First option: reliable execution\n- Second option: a shorter response\n\n")
                if (index % 5 == 1) append("```kotlin\nval result = listOf(1, 2, 3).map { it * 2 }\nprintln(result)\n```\n\n")
                if (index % 7 == 1) append("| Option | Result |\n| --- | --- |\n| First | Available |\n| Second | Available |\n")
            })
        }
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        lateinit var list: LazyListState
        val mountStart = System.nanoTime()
        val panel = Stage3TestPanel(controller.get()) {
            list = rememberLazyListState()
            AgentConversationMessages(messages, list, false, 160.dp, false, {}, messageActionsEnabled = true)
        }
        try {
            panel.advance(1)
            val bitmap = panel.bitmap()
            try {
                panel.draw(bitmap)
                val firstContentMs = (System.nanoTime() - mountStart) / 1e6
                assertTrue("First content frame includes conversation items", list.layoutInfo.visibleItemsInfo.isNotEmpty())
                panel.advance(29)
                val samples = mutableListOf<Double>()
                var maxVisible = 0
                var moved = 0
                for (start in listOf(20, messageCount * 2 / 5, messageCount * 72 / 100)) {
                    list.requestScrollToItem(start)
                    panel.advance(20)
                    repeat(12) { list.dispatchRawDelta(80f); panel.advance(); panel.draw(bitmap) }
                    repeat(30) {
                        val before = System.nanoTime()
                        if (list.dispatchRawDelta(160f) > 0f) moved++
                        panel.advance()
                        panel.draw(bitmap)
                        samples += (System.nanoTime() - before) / 1_000_000.0
                        maxVisible = maxOf(maxVisible, list.layoutInfo.visibleItemsInfo.size)
                    }
                }
                assertEquals(messageCount + 1, list.layoutInfo.totalItemsCount)
                assertEquals("Every measured frame must actually scroll", 90, moved)
                assertTrue("Lazy viewport must not render the entire conversation", maxVisible in 1..30)
                val sorted = samples.sorted()
                val label = if (System.getenv("ETA_STAGE3_BASELINE") == "1") "baseline" else "after"
                val suffix = if (messageCount == 500) label else "$messageCount-$label"
                val file = File("build/reports/eta-stage3/performance-$suffix.json")
                file.parentFile.mkdirs()
                val report = JSONObject()
                    .put("messages", messageCount)
                    .put("samples", samples.size)
                    .put("first_content_ms", firstContentMs)
                    .put("sources", JSONObject(EtaRenderDiagnostics.sources))
                    .put("median_ms", (sorted[44] + sorted[45]) / 2)
                    .put("p95_ms", sorted[85])
                    .put("max_visible_items", maxVisible)
                    .put("scrolled_frames", moved)
                    .put("fold", measurePlainTurnFolding(messages))
                    .put("kind", "Robolectric native CPU render proxy; not device FPS")
                file.writeText(report.toString(2))
                panel.capture("long-conversation-$suffix")
            } finally { bitmap.recycle() }
        } finally { panel.close(); controller.pause().stop().destroy() }
    }

    private fun measurePlainTurnFolding(messages: List<AgentChatMessageUi>): JSONObject {
        val entries = messages.toTimelineEntries()
        fun fold() = foldFinishedTurns(entries, latestTurnRunning = false, expandedKeys = emptySet())
        repeat(40) { fold() }
        val nanos = LongArray(101)
        var reused = 0
        for (index in nanos.indices) {
            val start = System.nanoTime()
            val folded = fold()
            nanos[index] = System.nanoTime() - start
            assertEquals(entries.size, folded.size)
            if (folded === entries) reused++
        }
        nanos.sort()
        return JSONObject()
            .put("samples", nanos.size)
            .put("reused_input", reused)
            .put("median_us", nanos[50] / 1000.0)
    }

}
