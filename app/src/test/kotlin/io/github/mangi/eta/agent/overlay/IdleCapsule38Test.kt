package io.github.mangi.eta.agent.overlay

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.agent.tool.PlanTool
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.theme.EtaTheme
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w384dp-h420dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IdleCapsule38Test {
    @Test fun day() = render(false)
    @Test fun night() = render(true)

    @Test
    @Config(qualifiers = "en-rUS-w250dp-h640dp-mdpi")
    fun narrow() {
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val tasks = List(200) { i -> OverlayTaskItem(i.toString(), "Review departures and connections for Saturday") }
        val panel = Stage3TestPanel(host.get(), true, fontScale = 2f, reduceMotion = true) {
            Box(Modifier.fillMaxSize().background(EtaTheme.colors.groupedCanvas), contentAlignment = Alignment.TopCenter) {
                AgentOverlayCapsule(AgentOverlayState(plan = PlanTool.Progress(9, 18,
                    "Checking how much time is left to get to the station")), true, false, {}, {}, {}, {}, {}, {}, {},
                    tasks = tasks, selectedTaskId = "0", fullscreen = false)
            }
        }
        try {
            panel.advance(40)
            panel.capture("idle38/narrow")
            val label = host.get().getString(io.github.mangi.eta.R.string.action_more)
            panel.click(panel.nodes().first { label in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() })
            panel.advance(30)
            panel.capture("idle38/narrow-more")
            val stop = host.get().getString(io.github.mangi.eta.R.string.action_stop)
            assertTrue(panel.nodes().any { it.boundsInRoot.height > 0f &&
                stop in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() })
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }

    private fun render(dark: Boolean) {
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var step by mutableStateOf(PlanTool.Progress(2, 5, "正在找明天的高铁票"))
        var expanded by mutableStateOf(false)
        val state = AgentOverlayState.Initial
        var rendered = 0
        val panel = Stage3TestPanel(host.get(), dark, reduceMotion = false) {
            Box(Modifier.fillMaxSize().background(EtaTheme.colors.groupedCanvas), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.width(360.dp).drawWithContent { rendered++; drawContent() }) {
                    AgentOverlayCapsule(state.copy(plan = step), expanded, false, {}, {}, {}, {}, {}, {}, {},
                        tasks = listOf(OverlayTaskItem("a", "从杭州到上海的高铁")), selectedTaskId = "a", fullscreen = false)
                }
            }
        }
        val tone = if (dark) "dark" else "light"
        try {
            panel.advance(60)
            panel.capture("idle38/$tone-running")
            val main = shadowOf(Looper.getMainLooper())
            main.idleFor(Duration.ofSeconds(31))
            repeat(16) { i ->
                panel.advance(2)
                panel.capture("idle38/$tone-dim-${i.toString().padStart(2, '0')}")
            }
            panel.advance(60)
            val first = panel.bitmap()
            val second = panel.bitmap()
            panel.draw(first)
            val clock = Stage3TestPanel::class.java.getDeclaredField("clock").apply { isAccessible = true }
                .get(panel) as androidx.compose.runtime.BroadcastFrameClock
            val baseline = rendered
            var draws = 0
            val observer = android.view.ViewTreeObserver.OnDrawListener { draws++ }
            val tree = host.get().window.decorView.viewTreeObserver
            tree.addOnDrawListener(observer)
            try {
                repeat(60) {
                    main.idleFor(Duration.ofMillis(984))
                    panel.advance()
                }
                println("capsule38 $tone one minute onDraw=$draws drawWithContent=${rendered - baseline} pending=${clock.hasAwaiters}")
                assertEquals(0, draws)
                assertEquals(baseline, rendered)
                assertFalse(clock.hasAwaiters)
            } finally {
                tree.removeOnDrawListener(observer)
            }
            panel.draw(second)
            assertTrue(first.sameAs(second))
            step = PlanTool.Progress(3, 5, "正在比较出发时间")
            panel.advance(64)
            panel.draw(second)
            assertFalse(first.sameAs(second))
            first.recycle()
            second.recycle()
            expanded = true
            panel.advance(64)
            panel.capture("idle38/$tone-card")
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
