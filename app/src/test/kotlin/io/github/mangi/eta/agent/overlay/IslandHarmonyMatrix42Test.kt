package io.github.mangi.eta.agent.overlay

import android.app.Application
import android.os.SystemClock
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.agent.device.HarmonyContainer.Detection
import io.github.mangi.eta.agent.overlay.CapsulePlacement.Reason
import io.github.mangi.eta.agent.tool.PlanTool
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.theme.EtaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 42.11.6 无障碍未开，两类任务各走全新和 2026122607 的本地设置。每格真的点开，不能只把 expanded 改成 true。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h500dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IslandHarmonyMatrix42Test {
    private data class Case(val name: String, val desktop: Boolean, val place: CapsulePlacement)
    private val phoneState = AgentOverlayState(plan = PlanTool.Progress(2, 5, "整理本周日程"))
    private val computerTasks = listOf(DesktopCapsuleTask("work", "归档项目资料"))

    @Test fun freshPhone() = matrix(desktop = false, upgrade = false)
    @Test fun upgradedPhone() = matrix(desktop = false, upgrade = true)
    @Test fun freshComputer() = matrix(desktop = true, upgrade = false)
    @Test fun upgradedComputer() = matrix(desktop = true, upgrade = true)

    private fun matrix(desktop: Boolean, upgrade: Boolean) {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = host.get()
        Prefs.initLocal(activity)
        val prefs = checkNotNull(Prefs.localAgentPreferences())
        val screen = checkNotNull(CameraHoles.screen(activity))
        val saved = Prefs.phoneSystem()
        val previous = HarmonyContainer.detected
        val savedHole = CameraHoles.corrected(screen)
        val savedMode = Prefs.capsuleAroundCamera()
        val manager = activity.windowManager
        val bar = CapsulePlacement.statusBarHeight(manager, 2f)
        val prefix = (if (upgrade) "upgrade" else "fresh") + (if (desktop) "-desktop" else "-phone")
        var current by mutableStateOf<Case?>(null)
        var expanded by mutableStateOf(false)
        val stage = Stage3TestPanel(activity, reduceMotion = false) {
            Box(Modifier.fillMaxSize().background(EtaTheme.colors.groupedCanvas)) {
                current?.let { item ->
                    key(item.name) { Windows(activity, item, expanded) { expanded = !expanded } }
                }
            }
        }
        fun tagged(tag: String) = stage.nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.TestTag) == tag && it.layoutInfo.isPlaced
        }
        try {
            assertEquals(822, screen.size.width)
            Prefs.setCapsuleAroundCamera(true)
            for (choice in listOf("harmony", "android", "")) for (detection in Detection.entries) {
                val name = prefix + "-" + choice.ifEmpty { "auto" } + "-" + detection.name.lowercase()
                val expected = when {
                    choice == "android" -> Reason.ANDROID_CHOSEN
                    choice == "harmony" || detection == Detection.YES -> Reason.HARMONY
                    else -> Reason.UNRECOGNIZED
                }
                val wanted = expected == Reason.HARMONY
                // 模拟旧版本留在磁盘上的原始键，调用实际的清理入口。未选择必须是没有键。
                val stored = if (upgrade) CameraHole(411, 72, 60, 60) else null
                val retired = "harmony_link_endpoint"
                prefs.edit().remove("legacy_debug_cleanup_v1").putString("phone_system", choice.ifEmpty { null })
                    .putString("camera_hole_" + screen.key, stored?.encode())
                    .putString(retired, if (upgrade) "127.0.0.1:12345" else null).apply()
                if (upgrade) Prefs.retireLegacyDebugData(activity)
                assertFalse(name, prefs.contains(retired))
                assertEquals(name, choice, Prefs.phoneSystem())
                assertEquals(name, stored, CameraHoles.corrected(screen))
                HarmonyContainer.detected = detection
                val placement = CapsulePlacement.resolve(activity, manager, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
                assertEquals(name, expected, placement.reason)
                assertEquals(name, wanted, placement.island?.covered == true)
                if (wanted) {
                    if (upgrade) assertLegacyPixels(activity, placement, bar)
                } else {
                    assertNull(name, placement.island)
                    assertEquals(name, bar, placement.y)
                }

                expanded = false
                current = Case(name, desktop, placement)
                stage.advance(48)
                val drop = tagged(ISLAND_DROP_TAG)
                assertEquals(name, wanted, drop != null)
                if (wanted) assertTrue(name, checkNotNull(drop).boundsInRoot.height >= 88f)
                val button = drop ?: checkNotNull(tagged(if (desktop) DESKTOP_CAPSULE_TAG else TASK_CAPSULE_TAG)) { name }
                assertFalse(name, expanded)
                stage.capture("island-harmony/$name-closed")
                val point = button.boundsInRoot.center
                val down = SystemClock.uptimeMillis()
                stage.touch(MotionEvent.ACTION_DOWN, point.x, point.y, down)
                stage.advance(2)
                stage.touch(MotionEvent.ACTION_UP, point.x, point.y, down)
                stage.advance(54)
                assertTrue(name, expanded)
                if (wanted) assertNotNull(name, tagged(ISLAND_CARD_TAG)) else assertNull(name, tagged(ISLAND_DROP_TAG))
                stage.capture("island-harmony/$name-open")
            }
        } finally {
            stage.close()
            HarmonyContainer.detected = previous
            Prefs.setPhoneSystem(saved)
            CameraHoles.save(screen, savedHole)
            Prefs.setCapsuleAroundCamera(savedMode)
            host.pause().stop().destroy()
        }
    }

    /** 5d727425 的独立数值基准。822px 宽、2 倍密度，已校正 (411,72)，直径 60。 */
    private fun assertLegacyPixels(activity: ComponentActivity, placement: CapsulePlacement, bar: Int) {
        val island = checkNotNull(placement.island)
        val drop = maxOf(80, bar + 4 - 32)
        assertEquals(0 to 32, placement.x to placement.y)
        assertEquals(411 to 72, island.windowCenterX + island.holeX to placement.y + island.holeY)
        assertEquals(80 to 80, island.gap to island.band)
        assertEquals(drop, island.dropTop)
        assertEquals(IntSize(384, drop + 88), island.windowSize(activity, CapsuleLevel.Small, 640))
        assertEquals(IntSize(712, 652), island.windowSize(activity, CapsuleLevel.Card, 640))
    }

    @Composable
    private fun Windows(activity: ComponentActivity, item: Case, open: Boolean, toggle: () -> Unit) {
        val island = item.place.island
        val small = if (island != null) island.windowSize(activity, CapsuleLevel.Small, 640) else {
            val copy = if (item.desktop) CapsuleCopy(computerTasks.single().title) else phoneState.capsuleCopy(activity.resources, 1)
            IntSize(CapsuleMetrics.collapsedWidthPx(activity, copy.text, copy.trailing, 790),
                2 * CapsuleMetrics.collapsedHeightDp(1f))
        }
        val card = island?.windowSize(activity, CapsuleLevel.Card, 640 + island.dropTop) ?: IntSize(720, 640)
        if (island == null) {
            Window(item, if (open) card else small, CapsulePart.Whole, open, toggle)
        } else {
            Window(item, small, if (open) CapsulePart.Covered else CapsulePart.Rest, false, toggle)
            if (open) Window(item, card, CapsulePart.Card, true, toggle)
        }
    }

    @Composable
    private fun Window(item: Case, size: IntSize, part: CapsulePart, open: Boolean, toggle: () -> Unit) {
        Box(Modifier.layout { measurable, constraints ->
            val placed = measurable.measure(Constraints.fixed(size.width, size.height))
            layout(constraints.maxWidth, constraints.maxHeight) {
                placed.place((constraints.maxWidth - size.width) / 2 + item.place.x, item.place.y)
            }
        }.clipToBounds(), propagateMinConstraints = true) {
            CompositionLocalProvider(LocalCapsulePart provides part) {
                if (item.desktop) {
                    DesktopTaskCapsule(computerTasks, open, toggle, {}, {}, fullscreen = false, island = item.place.island)
                } else {
                    AgentOverlayCapsule(phoneState, open, false, toggle, {}, {}, {}, {}, {}, {},
                        tasks = listOf(OverlayTaskItem("s", "检查本周安排")), selectedTaskId = "s",
                        island = item.place.island, fullscreen = false)
                }
            }
        }
    }
}
