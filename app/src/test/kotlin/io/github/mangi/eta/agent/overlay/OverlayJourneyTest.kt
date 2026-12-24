package io.github.mangi.eta.agent.overlay

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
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

/** 真正的悬浮窗内容，所有镜头共用同一个组件实例，连续切换时不会重置动画。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h570dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OverlayJourneyTest {
    @Test fun lightIsland() = render(true, false)
    @Test fun darkIsland() = render(true, true)
    @Test fun lightPill() = render(false, false)
    @Test fun darkPill() = render(false, true)

    private fun render(island: Boolean, dark: Boolean) {
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var expanded by mutableStateOf(false)
        var selected by mutableStateOf("a")
        val tasks = listOf(OverlayTaskItem("a", "整理本周笔记"), OverlayTaskItem("b", "复核明天行程"))
        fun running(i: Int, s: String) = AgentOverlayState(plan = PlanTool.Progress(i, 5, s))
        var state by mutableStateOf(running(1, "查找笔记"))
        val plan = if (island) checkNotNull(IslandPlan.of(CameraHole(205, 24, 26, 26), 411, 1f, 48)) else null
        val panel = Stage3TestPanel(host.get(), dark = dark, reduceMotion = false) {
            Box(Modifier.fillMaxSize().background(EtaTheme.colors.surfaceSunken), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.width(360.dp).padding(top = (plan?.top ?: 12).dp), propagateMinConstraints = true) {
                    AgentOverlayCapsule(state, expanded, false, { expanded = !expanded }, {}, {}, {}, {}, {}, {},
                        tasks = tasks, selectedTaskId = selected, onSelectTask = { selected = it },
                        island = plan, fullscreen = false)
                }
            }
        }
        fun sheet(phase: String) = panel.journeySheet(
            (if (island) "island-" else "pill-") + phase + if (dark) "-dark" else "-light",
            if (phase in listOf("open", "switch", "progress", "close")) 420 else 144,
        )
        try {
            sheet("birth")
            expanded = true
            sheet("open")
            assertTrue(panel.nodes().any { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == tasks.first().title }
            })
            selected = "b"
            state = AgentOverlayState(AgentOverlayPhase.PAUSED, status = AgentOverlayStatus.Paused)
            sheet("switch")
            state = running(4, "核对到达时间")
            sheet("progress")
            expanded = false
            sheet("close")
            state = AgentOverlayState(status = AgentOverlayStatus.ContinuationUnavailable)
            sheet("attention")
            state = running(4, "核对到达时间")
            panel.advance(40)
            state = AgentOverlayState(AgentOverlayPhase.FAILED, status = AgentOverlayStatus.RunFailed)
            sheet("failed")
            state = running(5, "整理出行清单")
            panel.advance(40)
            state = AgentOverlayState(AgentOverlayPhase.FINISHED, status = AgentOverlayStatus.ResultReady)
            sheet("done")
            if (island) sheet("retire")
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}

internal fun Stage3TestPanel.journeySheet(name: String, crop: Int, bottom: Boolean = false) {
    advance()
    val frame = bitmap()
    val height = minOf(crop, frame.height)
    val sheet = Bitmap.createBitmap(frame.width * 4, height * 3, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(sheet)
    try {
        repeat(12) { i ->
            advance(if (name.contains("retire")) 6 else if (i == 11) 26 else 2)
            draw(frame)
            canvas.save()
            canvas.translate((i % 4 * frame.width).toFloat(), (i / 4 * height).toFloat())
            canvas.clipRect(0, 0, frame.width, height)
            canvas.drawBitmap(frame, 0f, if (bottom) (height - frame.height).toFloat() else 0f, null)
            canvas.restore()
        }
        val file = File("build/reports/eta-stage3/motion/$name.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { check(sheet.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    } finally {
        frame.recycle()
        sheet.recycle()
    }
}
