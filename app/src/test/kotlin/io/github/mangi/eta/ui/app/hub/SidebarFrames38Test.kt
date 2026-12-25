package io.github.mangi.eta.ui.app.hub

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.model.ConversationModeUi
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.theme.EtaTheme
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w360dp-h720dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SidebarFrames38Test {
    @Test fun light() = capture(false)
    @Test fun dark() = capture(true)

    private fun capture(dark: Boolean) {
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val mode = if (dark) "dark" else "light"
        val opened = mutableListOf<String>()
        val chat = ChatHubActions({}, {}, {}, {}, { opened += it }, {}, {}, {}, {}, {}, {}, {}, {}, {})
        val side = PangSidebarActions({}, {}, {}, {}, {}, emptyList())
        fun row(id: String, title: String, time: Long) =
            ConversationSummaryUi(id, title, "", "", time, ConversationModeUi.Chat)
        val fixed = row("agenda", "下周日程", 1).copy(isPinned = true)
        val budget = row("budget", "装修预算", 2)
        val book = row("book", "读书笔记", 3)
        val train = row("train", "查返程车票", 4)
        val meeting = row("meeting", "周会纪要", 5)
        val plan = row("plan", "周末露营计划", 6)
        val rows = mutableStateOf(listOf(fixed, meeting, train, book, budget))
        val panel = Stage3TestPanel(host.get(), dark, reduceMotion = false, blur = false) {
            PangDrawer(open = true, onOpenChange = {}, gestureEnabled = true, drawer = {
                PangSidebar(ConversationPaneUiState(rows.value, null, ""), chat, side)
            }) { Box(Modifier.fillMaxSize().background(EtaTheme.colors.canvas)) }
        }
        fun labels(row: ConversationSummaryUi) = panel.nodes().filter { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == row.title }
        }
        fun top(row: ConversationSummaryUi) = labels(row).single().boundsInRoot.top
        fun order(vararg expected: ConversationSummaryUi) {
            val bounds = expected.map { labels(it).single().boundsInRoot }
            assertTrue(bounds.all { it.height > 0f && it.width > 0f })
            assertTrue(bounds.zipWithNext().all { (a, b) -> a.bottom <= b.top })
        }
        fun frames(operation: String, change: (Int) -> Unit) {
            val path = "sidebar38/$mode/$operation"
            val start = panel.bitmap()
            val moving = panel.bitmap()
            val end = panel.bitmap()
            try {
                panel.capture("$path-source")
                panel.draw(start)
                repeat(16) { tick ->
                    change(tick)
                    panel.advance(if (tick == 15) 32 else 2)
                    panel.capture("$path-" + tick.toString().padStart(2, '0'))
                    if (tick == 3) panel.draw(moving)
                }
                panel.draw(end)
                assertFalse("$operation did not change", start.sameAs(end))
                assertFalse("$operation still at start", moving.sameAs(start))
                assertFalse("$operation skipped to end", moving.sameAs(end))
            } finally {
                start.recycle()
                moving.recycle()
                end.recycle()
            }
        }
        try {
            panel.advance(48)
            order(fixed, meeting, train, book, budget)
            val initial = top(book)
            frames("insert") { if (it == 0) rows.value = rows.value + plan }
            order(fixed, plan, meeting, train, book, budget)
            assertTrue(top(book) > initial)
            frames("delete") {
                if (it == 0) rows.value = rows.value - meeting
                if (it == 4) rows.value = rows.value - train
            }
            order(fixed, plan, book, budget)
            assertTrue(labels(meeting).isEmpty() && labels(train).isEmpty())
            assertTrue(top(book) < initial)
            val previous = top(budget)
            frames("pin") { tick ->
                if (tick == 0) rows.value = rows.value.map { if (it.id == budget.id) it.copy(isPinned = true) else it }
            }
            order(budget, fixed, plan, book)
            assertTrue(top(budget) < previous)
            panel.click(labels(budget).single())
            assertEquals(listOf(budget.id), opened)
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
