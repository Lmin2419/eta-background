package io.github.mangi.eta.agent.overlay

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.agent.tool.PlanTool
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.theme.EtaTheme
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 39.2.1: consecutive logical 16 ms frames of the production capsule and island, not interpolated screenshots. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h570dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OverlayFrames39Test {
    @Test fun light() = render("light", false, 411, 1f)
    @Test fun dark() = render("dark", true, 411, 1f)
    @Test @Config(qualifiers = "zh-rCN-w250dp-h570dp-mdpi")
    fun cover() = render("cover", false, 250, 1f)
    @Test fun largeText() = render("font200", false, 411, 2f)

    private fun render(variant: String, dark: Boolean, width: Int, fontScale: Float) {
        DeviceModeScreens.initEnvironment()
        for (island in listOf(false, true)) {
            val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            var expanded by mutableStateOf(false)
            var selected by mutableStateOf("a")
            var fullscreen by mutableStateOf(false)
            val tasks = listOf(OverlayTaskItem("a", "整理本周笔记"), OverlayTaskItem("b", "复核明天行程"))
            fun running(i: Int, detail: String) = AgentOverlayState(plan = PlanTool.Progress(i, 5, detail))
            var state by mutableStateOf(running(1, "查找笔记"))
            val plan = if (island) checkNotNull(IslandPlan.of(CameraHole(width / 2, 24, 26, 26), width, 1f, 48)) else null
            val panel = Stage3TestPanel(host.get(), dark = dark, fontScale = fontScale, reduceMotion = false, blur = false) {
                Box(Modifier.fillMaxSize().background(EtaTheme.colors.surfaceSunken), contentAlignment = Alignment.TopCenter) {
                    Box(Modifier.width(minOf(width - 16, 360).dp).padding(top = (plan?.top ?: 12).dp),
                        propagateMinConstraints = true) {
                        AgentOverlayCapsule(state, expanded, false, { expanded = !expanded }, {}, {}, {}, {}, {}, {},
                            tasks = tasks, selectedTaskId = selected, onSelectTask = { selected = it },
                            island = plan, fullscreen = fullscreen)
                    }
                }
            }
            val kind = if (island) "island" else "pill"
            // Frame 0 is the preceding pose. Every later frame is sampled once in order.
            // No synthetic in-between frames; use the same test clock for the before/after run.
            fun take(phase: String, change: () -> Unit) {
                val path = "motion39/$kind/$variant/$phase"
                val observations = mutableListOf("frame\ttext\tleft\ttop\tright\tbottom")
                fun capture(index: Int) {
                    panel.capture("$path/" + index.toString().padStart(3, '0'))
                    panel.nodes().forEach { node ->
                        val bounds = node.boundsInRoot
                        for (text in node.config.getOrNull(SemanticsProperties.Text).orEmpty()) {
                            val label = text.text.replace('\t', ' ').replace('\n', ' ')
                            observations += "$index\t$label\t${bounds.left}\t${bounds.top}\t${bounds.right}\t${bounds.bottom}"
                        }
                    }
                }
                capture(0)
                change()
                repeat(36) { index ->
                    panel.advance()
                    capture(index + 1)
                }
                File("build/reports/eta-stage3/$path/labels.tsv").writeText(observations.joinToString("\n", postfix = "\n"))
            }
            fun assertIslandTailInside(label: String) {
                val nodes = panel.nodes()
                val islandNode = nodes.single { it.config.getOrNull(SemanticsProperties.TestTag) == TASK_CAPSULE_TAG }
                val actual = checkNotNull(islandNode.config.getOrNull(IslandShapeKey)).invoke().island
                val at = islandNode.boundsInRoot
                val geometry = checkNotNull(plan)
                val drawn = actual.translate(at.center.x - geometry.holeX, at.top)
                val tail = nodes.single { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
                }.boundsInRoot
                val cameraRight = at.center.x + geometry.gap / 2f
                assertTrue("complete rolling value must be inside black wing: $label $tail in $drawn",
                    tail.width > 0f && tail.left >= cameraRight - 1f && tail.right <= drawn.right - 1f &&
                        tail.top >= drawn.top - 1f && tail.bottom <= drawn.bottom + 1f)
                println("island39 font200 $label bounds=$tail wing=$drawn")
            }
            try {
                panel.advance(40)
                if (island && variant == "font200") {
                    panel.capture("island39/font200-collapsed-before-assert")
                    assertIslandTailInside("1/5")
                }
                take("01-open") { expanded = true }
                assertTrue("the production open state must include the task title", panel.nodes().any { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == tasks.first().title }
                })
                if (island && variant == "font200") assertIslandTailInside("1/5")
                panel.advance(12)
                take("02-close") { expanded = false }
                panel.advance(12)
                // Reverse while the shape is still opening, retaining that exact live composition.
                expanded = true
                panel.advance(8)
                take("03-reverse") { expanded = false }
                panel.advance(12)
                take("04-switch") {
                    selected = "b"
                    state = running(2, "复核明天行程")
                }
                if (island && variant == "font200") {
                    take("04b-long-tail") {
                        state = AgentOverlayState(plan = PlanTool.Progress(12, 20, "复核明天行程"))
                    }
                    panel.advance(12)
                    assertIslandTailInside("12/20")
                }
                panel.advance(12)
                take("05-finish") { state = AgentOverlayState(AgentOverlayPhase.FINISHED, status = AgentOverlayStatus.ResultReady) }
                if (island) {
                    state = running(2, "复核明天行程")
                    panel.advance(40)
                    take("06-fullscreen") { fullscreen = true }
                }
            } finally {
                panel.close()
                host.pause().stop().destroy()
            }
        }
    }
}
