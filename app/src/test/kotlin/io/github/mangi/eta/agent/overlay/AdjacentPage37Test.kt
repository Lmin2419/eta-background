package io.github.mangi.eta.agent.overlay

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.TaskNotificationState
import io.github.mangi.eta.agent.tool.PlanTool
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.model.TaskVisualStatus
import io.github.mangi.eta.ui.theme.EtaTheme
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h570dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AdjacentPage37Test {
    private fun task(id: String, step: Int) = TaskNotificationState(id, null, "任务 $id",
        AgentOverlayStatus.Reasoning, runtimeAuthoritative = true, plan = PlanTool.Progress(step, 5, ""))

    @Test fun matchRunWithoutBorrowingStaleOrSilentProgress() {
        val a = task("a", 2)
        val b = task("b", 4)
        assertEquals(AdjacentProgress(TaskVisualStatus.Running, .8f, "4/5"), adjacentProgress("b", listOf(a, b)))
        assertNull(adjacentProgress("b", listOf(a)))
        assertNull(adjacentProgress("b", listOf(b.copy(completed = true))))
        assertNull(adjacentProgress("b", listOf(b.copy(runtimeAuthoritative = false))))
        assertNull(adjacentProgress("b", listOf(b, b)))
        assertNull(adjacentProgress("b", listOf(task("b", 6)))!!.count)
        assertEquals(AdjacentProgress(TaskVisualStatus.Paused, null, null), adjacentProgress("b", listOf(b.copy(paused = true))))
    }

    @Test fun swipeInLight() = render(false)
    @Test fun swipeInDark() = render(true)

    private fun render(dark: Boolean) {
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val pages = CapsulePager(listOf(OverlayTaskItem("a", "整理本周笔记"), OverlayTaskItem("b", "复核明天行程")), 0)
        val feed = MutableStateFlow(listOf(task("a", 2), task("b", 3)))
        val panel = Stage3TestPanel(host.get(), dark = dark, reduceMotion = false) {
            Box(Modifier.fillMaxSize().background(EtaTheme.colors.surfaceSunken), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.padding(top = 12.dp).width(344.dp).background(EtaTheme.colors.canvas)) {
                    PageHeader(pages, feed) {
                        CapsuleHeader(ring = {
                            CapsuleRing(TaskVisualStatus.Running, .4f, painterResource(R.drawable.ic_notification))
                        }, text = "整理本周笔记", title = null, trailing = "2/5", attention = false, progress = { 0f },
                            description = "", opened = CapsuleOpenedHeight(), onClick = {})
                    }
                }
            }
        }
        panel.advance(30)
        val frame = panel.bitmap()
        val sheet = Bitmap.createBitmap(frame.width * 4, 300, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(sheet)
            repeat(12) { i ->
                pages.move(-i / 11f)
                if (i == 6) feed.value = listOf(task("a", 2), task("b", 4))
                panel.advance(2)
                assertEquals(-i / 11f, pages.offset, 0f)
                panel.draw(frame)
                canvas.save()
                canvas.translate((i % 4 * frame.width).toFloat(), (i / 4 * 100).toFloat())
                canvas.clipRect(0, 0, frame.width, 100)
                canvas.drawBitmap(frame, 0f, 0f, null)
                canvas.restore()
            }
            val theme = if (dark) "dark" else "light"
            val file = File("build/reports/eta-stage3/motion/adjacent-progress-$theme.png")
            file.parentFile?.mkdirs()
            file.outputStream().use { check(sheet.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            frame.recycle()
            sheet.recycle()
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
