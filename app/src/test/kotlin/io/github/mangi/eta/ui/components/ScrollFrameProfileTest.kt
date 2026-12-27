package io.github.mangi.eta.ui.components

import android.app.Application
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.data.library.LibraryEntry
import io.github.mangi.eta.data.library.LibraryKind
import io.github.mangi.eta.data.library.LibraryReference
import io.github.mangi.eta.data.library.LibraryState
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.library.LibraryContent
import io.github.mangi.eta.data.library.LibraryPreview
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.ConversationModeUi
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.model.UserMessageUi
import java.io.File
import java.lang.management.ManagementFactory
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Host CPU samples only. Exclusive composition time excludes nested calls. No text or image data is logged. */
@OptIn(InternalComposeTracingApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScrollFrameProfileTest {
    private val timer = ManagementFactory.getThreadMXBean()
    private fun cpu() = timer.currentThreadCpuTime

    private class Span(val name: String, val start: Long, var nested: Long = 0)

    private inner class Costs : CompositionTracer {
        private val stack = ArrayDeque<Span>()
        val samples = mutableMapOf<String, Long>()
        override fun isTraceInProgress() = true
        override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
            stack.addLast(Span(info.substringBefore(" ("), cpu()))
        }
        override fun traceEventEnd() {
            val call = stack.removeLastOrNull() ?: return
            val time = cpu() - call.start
            stack.lastOrNull()?.let { it.nested += time }
            samples.merge(call.name, time - call.nested, Long::plus)
        }
    }

    private fun inspect(name: String, towardsStart: Boolean = false, content: @Composable () -> Unit) {
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(host.get(), reduceMotion = false, content = content)
        try {
            panel.advance(60)
            val bitmap = panel.bitmap()
            panel.draw(bitmap)
            fun positions() = panel.nodes().mapNotNull { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.let { node.boundsInRoot.top }
            }
            val before = positions()
            val report = StringBuilder("frame\ttouchAndUpdateCpuNs\tdrawCpuNs\ttopExclusiveCompositionCpuNs\n")
            val down = SystemClock.uptimeMillis()
            val x = bitmap.width * .45f
            var y = bitmap.height * if (towardsStart) .32f else .72f
            val step = bitmap.height * (if (towardsStart) .018f else -.018f)
            panel.touch(MotionEvent.ACTION_DOWN, x, y, down)
            val costs = Costs()
            Composer.setTracer(costs)
            repeat(24) { frame ->
                costs.samples.clear()
                y += step
                val begin = cpu()
                panel.touch(MotionEvent.ACTION_MOVE, x, y, down)
                panel.advance()
                val painted = cpu()
                panel.draw(bitmap)
                val end = cpu()
                val top = costs.samples.entries.sortedByDescending { it.value }.take(3)
                    .joinToString(" ") { "${it.key}=${it.value}" }
                report.appendLine("$frame\t${painted - begin}\t${end - painted}\t$top")
            }
            Composer.setTracer(null)
            panel.touch(MotionEvent.ACTION_UP, x, y, down)
            val file = File("build/reports/scroll-frames/$name.tsv")
            file.parentFile?.mkdirs()
            file.writeText(report.toString())
            bitmap.recycle()
            assertNotEquals("The list did not move in $name", before, positions())
        } finally {
            Composer.setTracer(null)
            panel.close()
            host.pause().stop().destroy()
            flushMainLooperAfterTest()
        }
    }

    @Test fun richHistory() {
        val png = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="
        val messages = (0 until 250).flatMap { i ->
            listOf(UserMessageUi("u$i", "Measure $i", listOf(png)), AgentMessageUi("a$i",
                "| Step | Value |\n|---|---|\n| $i | 12 |\n\n```kt\nval count = $i\n```\n\n$$ x^2 + y^2 $$"))
        }
        inspect("rich-history", towardsStart = true) { DeviceModeScreens.Home(messages, "Fixture") }
    }

    @Test fun conversations() {
        val rows = (0 until 500).map { i -> ConversationSummaryUi("c$i", "Entry $i", "", "", 1766450000000L - i, ConversationModeUi.Chat) }
        val state = ConversationPaneUiState(rows, null, "")
        inspect("conversations") {
            ConversationPanePanel(state, 411.dp, rememberLazyListState(),
                onSearchChange = {}, onConversationSelected = {}, onConversationRename = {}, onConversationExport = {},
                onConversationDelete = {}, onOpenSettings = {}, onOpenModelProviders = {}, onOpenTools = {},
                onOpenSkills = {}, onOpenCharacters = {}, onOpenPermissions = {}, hubHeader = {})
        }
    }

    @Test fun library() {
        val rows = List(500) { LibraryEntry("fixture", LibraryKind.TABLE, "Table $it", 1766450000000L,
            listOf(LibraryReference("fixture-$it", it, 0))) }
        val state = LibraryState(rows, false)
        inspect("library") {
            LibraryContent(state, {}, { _, _ -> }, load = { LibraryPreview.Rows(listOf(listOf("A", "B"), listOf("1", "2"))) })
        }
    }

    @Test fun settings() = inspect("settings") { DeviceModeScreens.Appearance() }
}
