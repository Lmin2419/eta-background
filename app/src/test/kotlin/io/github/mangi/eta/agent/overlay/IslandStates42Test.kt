package io.github.mangi.eta.agent.overlay

import android.app.Application
import android.os.SystemClock
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.agent.remote.DesktopApproval
import io.github.mangi.eta.agent.remote.DesktopLinkPrefs
import io.github.mangi.eta.agent.remote.DesktopQuestion
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.ui.components.Stage3TestPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 由窗口类型、校正和系统选择决定走岛还是药丸。每种状态都从收起开始，派发真实触摸。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h500dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IslandStates42Test {
    @Test fun accessibilityIsland() = verify(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, false)
    @Test fun applicationPill() = verify(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, false)
    @Test fun harmonyIsland() = verify(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, true)

    @Test fun desktopPendingRequestIsAnnouncedOnceAndOpensTheCorrectConversation() {
        val tasks = (1..5).map { DesktopCapsuleTask("$it", "整理文档$it") }
        val asks = listOf(DesktopQuestion("question", "5", null, false, 1L, emptyList()))
        val approvals = listOf(DesktopApproval("review", "1", "edit", null, null, 1L))
        val prefs = DesktopLinkPrefs(watched = setOf("1", "5"))
        assertNull(desktopIslandPrompt(tasks, approvals, asks, prefs.copy(muted = prefs.watched)))
        assertNull(desktopIslandPrompt(tasks, approvals, asks, prefs.copy(remindQuestion = false, remindApproval = false)))
        assertEquals(R.string.island_review_action, desktopIslandPrompt(tasks, approvals, asks, prefs)?.action)
        var prompt by mutableStateOf<DesktopIslandPrompt?>(null)
        var open by mutableStateOf(false)
        val opened = mutableListOf<String>()
        var buzz = 0
        val haptic = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                if (hapticFeedbackType == HapticFeedbackType.LongPress) buzz++
            }
        }
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val stage = Stage3TestPanel(host.get(), reduceMotion = false) {
            CompositionLocalProvider(LocalHapticFeedback provides haptic) {
                DesktopTaskCapsule(tasks, open, { open = !open }, { opened += it }, {}, fullscreen = false,
                    island = IslandPlan.of(CameraHole(411, 48, 52, 52), 822, 2f, 96), pending = prompt)
            }
        }
        fun island() = stage.nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == DESKTOP_CAPSULE_TAG }
        try {
            stage.advance(80)
            val before = island().boundsInRoot.width
            prompt = desktopIslandPrompt(tasks, approvals, asks, prefs.copy(muted = setOf("1")))
            stage.advance(60)
            assertTrue(island().boundsInRoot.width > before)
            assertTrue(island().config[SemanticsProperties.ContentDescription].any { "请打开会话回答问题" in it })
            stage.click(island())
            stage.advance(50)
            assertTrue(open)
            assertTrue(stage.nodes().none { it.config.getOrNull(SemanticsProperties.TestTag) == ISLAND_DROP_TAG })
            stage.click(stage.nodes().first { n ->
                n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == tasks.last().title }
            })
            assertEquals(listOf("5"), opened)
            assertEquals(1, buzz)
        } finally {
            stage.close()
            host.pause().stop().destroy()
        }
    }

    private fun verify(type: Int, harmony: Boolean) {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = host.get()
        Prefs.initLocal(activity)
        val screen = checkNotNull(CameraHoles.screen(activity))
        val saved = CameraHoles.corrected(screen)
        val around = Prefs.capsuleAroundCamera()
        var panel: Stage3TestPanel? = null
        try {
            HarmonyContainer.forTest = harmony
            Prefs.setCapsuleAroundCamera(true)
            CameraHoles.save(screen, CameraHole(screen.size.width / 2, 48, 52, 52))
            val island = CapsulePlacement.resolve(activity, activity.windowManager, type).island
            assertEquals(harmony || type == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, island != null)
            var state by mutableStateOf(AgentOverlayState.Initial)
            var expanded by mutableStateOf(false)
            var line by mutableStateOf(false)
            val stage = Stage3TestPanel(activity, reduceMotion = false) {
                Box(Modifier.width(360.dp)) {
                    AgentOverlayCapsule(state, expanded, false, { expanded = !expanded }, {}, {}, {}, {}, {}, {},
                        island = island, onIslandLine = { line = it }, fullscreen = false)
                }
            }
            panel = stage
            fun find(tag: String) = stage.nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
            fun checkLine() {
                val label = "${state.status}, expanded=$expanded"
                assertEquals(label, harmony, line)
                if (harmony) {
                    val button = checkNotNull(find(ISLAND_DROP_TAG))
                    assertTrue(label, button.layoutInfo.isPlaced && button.boundsInRoot.height >= 88f)
                } else assertNull(label, find(ISLAND_DROP_TAG))
            }
            for (next in listOf(
                AgentOverlayState.Initial,
                AgentOverlayState(status = AgentOverlayStatus.ContinuationUnavailable),
                AgentOverlayState(AgentOverlayPhase.FINISHED, status = AgentOverlayStatus.ResultReady),
                AgentOverlayState(AgentOverlayPhase.FAILED, status = AgentOverlayStatus.RunFailed),
            )) {
                state = next
                stage.advance(42)
                assertTrue(!expanded)
                checkLine()
                val at = checkNotNull(find(if (harmony) ISLAND_DROP_TAG else TASK_CAPSULE_TAG)).boundsInRoot.center
                val down = SystemClock.uptimeMillis()
                stage.touch(MotionEvent.ACTION_DOWN, at.x, at.y, down)
                stage.advance(3)
                stage.touch(MotionEvent.ACTION_UP, at.x, at.y, down)
                stage.advance(44)
                assertTrue("${state.status} 触摸后能展开", expanded)
                if (island != null) assertNotNull(find(ISLAND_CARD_TAG))
                checkLine()
                expanded = false
                stage.advance(42)
            }
        } finally {
            panel?.close()
            CameraHoles.save(screen, saved)
            Prefs.setCapsuleAroundCamera(around)
            HarmonyContainer.forTest = null
            host.pause().stop().destroy()
        }
    }
}
