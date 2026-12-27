package io.github.mangi.eta.ui.screens.desktop

import android.app.Application
import android.graphics.Insets
import android.graphics.Rect
import android.view.DisplayCutout
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.overlay.AgentOverlayStatus
import io.github.mangi.eta.agent.runtime.AgentExecutionService
import io.github.mangi.eta.agent.runtime.TaskNotificationState
import io.github.mangi.eta.agent.runtime.dismissRetainedTaskCardsForTest
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.model.UserMessageUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "zh-rCN-w411dp-h620dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DesktopChatInsetsTest {
    @Test fun bothNoticesAndFirstMessageFollowTheTitle() {
        DeviceModeScreens.initEnvironment()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val question = "请帮我归纳本周的工作。"
        val running = TaskNotificationState("running", "one", "核对行程", AgentOverlayStatus.Reasoning)
        val done = TaskNotificationState("finished", "two", "整理清单", AgentOverlayStatus.ResultReady, completed = true)
        val panel = Stage3TestPanel(activity, blur = false) {
            DeviceModeScreens.DesktopChat(listOf(UserMessageUi("message", question)))
        }
        fun text(value: String) = panel.nodes().first {
            it.config.getOrNull(SemanticsProperties.Text)?.any { label -> label.text == value } == true
        }.boundsInRoot
        fun capsule(value: String) = panel.nodes().first {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(value) == true
        }
        try {
            panel.advance(12)
            AgentExecutionService.updateTasks(activity, listOf(running, done))
            panel.advance(15)
            val finishedLabel = activity.getString(R.string.eta_task_done_notice, done.title)
            // xhdpi。包括状态栏不报高度、挖孔深于状态栏、左侧和居中开孔，以及横屏侧边的缺口。
            val holes = listOf(Rect(383, 0, 439, 80), Rect(32, 0, 88, 64), Rect(0, 100, 80, 166), null)
            for (bar in listOf(40, 0, 24, 56)) for ((index, hole) in holes.withIndex()) {
                val cutout = when {
                    hole == null -> null
                    hole.left == 0 -> DisplayCutout(Insets.of(hole.right, 0, 0, 0), hole, null, null, null)
                    else -> DisplayCutout(Insets.of(0, hole.bottom, 0, 0), null, hole, null, null)
                }
                panel.root().view.dispatchApplyWindowInsets(WindowInsets.Builder()
                    .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, bar * 2, 0, 0))
                    .setVisible(WindowInsets.Type.statusBars(), bar > 0)
                    .setDisplayCutout(cutout).build())
                panel.advance(4)
                val name = "desktop-insets-$bar-$index"
                if (index == 0) panel.capture(name)
                val safeTop = maxOf(bar * 2, cutout?.safeInsetTop ?: 0)
                val first = capsule(finishedLabel).boundsInRoot
                val second = capsule(running.title).boundsInRoot
                assertTrue(name, text("整理本周工作进展").top >= safeTop)
                assertTrue(name, first.top >= text("电脑 · eta-background").bottom)
                assertEquals(name, safeTop + 60 * 2f, first.top, 1f)
                assertTrue(name, second.top >= first.bottom)
                assertTrue(name, text(question).top >= second.bottom)
                if (hole != null && hole.left == 0) {
                    assertTrue(name, capsule(activity.getString(R.string.action_back)).boundsInRoot.left >= hole.right)
                }
            }
            val previousTop = text(question).top
            panel.click(capsule(finishedLabel))
            panel.advance(12)
            assertTrue(text(question).top < previousTop)
            assertTrue(text(question).top >= capsule(running.title).boundsInRoot.bottom)
        } finally {
            panel.close()
            AgentExecutionService.updateTasks(activity, emptyList())
            dismissRetainedTaskCardsForTest(activity)
            controller.pause().stop().destroy()
        }
    }
}
