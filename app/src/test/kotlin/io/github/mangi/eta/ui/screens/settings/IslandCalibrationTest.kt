package io.github.mangi.eta.ui.screens.settings

import android.app.Application
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.agent.overlay.CameraHole
import io.github.mangi.eta.agent.overlay.CameraHoles
import io.github.mangi.eta.agent.overlay.ISLAND_CARD_TAG
import io.github.mangi.eta.agent.overlay.ISLAND_DROP_TAG
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.flushMainLooperAfterTest
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 校正摄像头位置（2026122206）：慢慢拖、一次一个像素、改大小、恢复自动、看效果。截图在 build/reports/eta-stage3/calibrate-*.png。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IslandCalibrationTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private lateinit var panel: Stage3TestPanel

    @After fun tearDown() {
        if (::panel.isInitialized) panel.close() else flushMainLooperAfterTest()
        CameraHoles.screen(context)?.let { CameraHoles.save(it, null) }
        Prefs.setCapsuleAroundCamera(true)
    }

    private fun open(dark: Boolean = false) {
        Prefs.initLocal(context)
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().get()
        // 和真机一样铺满整块屏幕，圆圈才画得到状态栏里。
        activity.window.decorView.setPadding(0, 0, 0, 0)
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(activity.window, false)
        activity.setTheme(android.R.style.Theme_DeviceDefault_NoActionBar)
        panel = Stage3TestPanel(activity, dark = dark) { IslandCalibrationScreen({}) }
        panel.advance(5)
    }

    private fun byDescription(text: String) = panel.nodes().first { text in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
    private fun byText(text: String) = panel.nodes().first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } }
    private fun hasText(text: String) = panel.nodes().any { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } }
    private fun byTag(tag: String): SemanticsNode = panel.nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
    private fun saved(): CameraHole? = CameraHoles.corrected(CameraHoles.screen(context)!!)

    @Test fun everyMoveIsSavedAndResetGoesBackToAutomatic() {
        open()
        assertNull("还没动过就不算校正", saved())
        assertTrue("说清楚这块屏没报摄像头", panel.nodes().any { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { "没报摄像头的位置" in it.text } })
        panel.capture("calibrate-aim")
        val start = CameraHole.guess(CameraHoles.screen(context)!!.size, 2f)
        panel.click(byDescription("往右挪一点"))
        panel.click(byDescription("往下挪一点"))
        assertEquals(start.copy(centerX = start.centerX + 1, centerY = start.centerY + 1), saved())
        panel.click(byDescription("往左挪一点"))
        panel.click(byDescription("往上挪一点"))
        assertEquals(start, saved())
        panel.click(byText("恢复自动识别"))
        assertNull(saved())
        assertNull("没有自动位置时胶囊放状态栏下面", CameraHoles.current(context))
    }

    @Test fun draggingMovesTheCircleSlowly() {
        open()
        val start = CameraHole.guess(CameraHoles.screen(context)!!.size, 2f)
        val pad = byTag(ISLAND_PAD_TAG).boundsInRoot
        val x = pad.left + pad.width * 0.3f
        val y = pad.top + pad.height * 0.3f
        val down = android.os.SystemClock.uptimeMillis()
        panel.touch(MotionEvent.ACTION_DOWN, x, y, down)
        for (step in 1..30) { panel.advance(); panel.touch(MotionEvent.ACTION_MOVE, x + step * 4f, y, down) }
        panel.touch(MotionEvent.ACTION_UP, x + 120f, y, down)
        panel.advance(2)
        val moved = saved()!!.centerX - start.centerX
        assertTrue("手指走 120 像素，圆圈只走四分之一左右：$moved", moved in 18..30)
        assertEquals("横着拖不会上下跑", start.centerY, saved()!!.centerY)
    }

    @Test fun theCircleStaysOnScreenAndResizesAroundItsCenter() {
        open()
        val before = CameraHole.guess(CameraHoles.screen(context)!!.size, 2f)
        panel.click(panel.nodes().first { n -> n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == "增加圆圈大小" } })
        val bigger = saved()!!
        assertEquals("两边各变一个像素", before.width + 2, bigger.width)
        assertEquals("圆心不动", before.centerX to before.centerY, bigger.centerX to bigger.centerY)
        repeat(80) { panel.click(byDescription("往上挪一点")) }
        assertTrue("不会推出屏幕", saved()!!.centerY >= saved()!!.height / 2)
    }

    @Test fun previewShowsTheRealIslandAndOpens() {
        open()
        panel.click(byText("看效果"))
        panel.advance(80)
        panel.capture("calibrate-preview")
        fun drop() = panel.nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == ISLAND_DROP_TAG && it.layoutInfo.isPlaced }
        assertTrue("和真的一样，平时只有小岛", drop() == null)
        panel.click(byDescription("帮我点一杯冰拿铁"))
        panel.advance(60)
        panel.capture("calibrate-preview-open")
        assertNull("点开也没有短话", drop())
        assertTrue("点开是一张卡片", byTag(ISLAND_CARD_TAG).boundsInRoot.height > 150)
        assertTrue(hasText("把常点的那杯加进购物车"))
    }

    @Test fun darkModeStillShowsTheCircle() {
        open(dark = true)
        panel.capture("calibrate-dark")
        assertNotNull(byTag(ISLAND_AIM_TAG))
    }

    @Test fun choosingTheCameraWithoutAKnownPositionOpensCalibration() {
        Prefs.initLocal(context)
        Prefs.setCapsuleAroundCamera(false)
        var opened = 0
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().get()
        panel = Stage3TestPanel(activity) { EtaPreferenceGroup { CapsulePlacePreferences { opened++ } } }
        panel.advance(5)
        assertTrue("放在状态栏下面时没有校正这一行", !hasText("校正摄像头位置"))
        panel.click(byText("胶囊放在")); panel.advance(20)
        assertTrue(byTag("capsule_around").layoutInfo.isPlaced)
        assertTrue(byTag("capsule_below").layoutInfo.isPlaced)
        panel.capture("capsule-placement-options", windows = true)
        panel.click(byText("围着摄像头")); panel.advance(20)
        assertTrue(Prefs.capsuleAroundCamera())
        assertEquals("没找到摄像头，直接带去校正", 1, opened)
        assertTrue(hasText("校正摄像头位置"))
        assertNotEquals(0, opened)
    }

    @Test fun mistakenAndroidChoiceCanRecoverAndCalibrationShowsIslandUnderTheRing() {
        Prefs.initLocal(context)
        val saved = Prefs.phoneSystem()
        val oldDetection = io.github.mangi.eta.agent.device.HarmonyContainer.detected
        io.github.mangi.eta.agent.device.HarmonyContainer.detected = io.github.mangi.eta.agent.device.HarmonyContainer.Detection.YES
        Prefs.setPhoneSystem("android")
        try {
            val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().get()
            panel = Stage3TestPanel(activity) { EtaPreferenceGroup { CapsulePlacePreferences {} } }
            panel.advance(12)
            assertTrue(hasText("状态栏下方 · 你选了安卓"))
            assertFalse(hasText("去开无障碍"))
            panel.capture("island42-repair")
            panel.click(byText("这是鸿蒙手机，放到摄像头位置"))
            panel.advance(15)
            assertEquals("harmony", Prefs.phoneSystem())
            assertTrue(hasText("围着摄像头 · 卓易通"))
            panel.close()
            open()
            panel.advance(50)
            assertTrue(byTag(ISLAND_PREVIEW_TAG).layoutInfo.isPlaced)
            assertTrue(byTag(ISLAND_AIM_TAG).layoutInfo.isPlaced)
            panel.click(byDescription("往右挪一点"))
            panel.advance(12)
            panel.capture("island42-adjust")
            panel.click(byText("看效果"))
            panel.advance(30)
            val at = byTag(ISLAND_DROP_TAG).boundsInRoot.center
            val down = android.os.SystemClock.uptimeMillis()
            panel.touch(MotionEvent.ACTION_DOWN, at.x, at.y, down)
            panel.advance(3)
            panel.touch(MotionEvent.ACTION_UP, at.x, at.y, down)
            panel.advance(60)
            assertTrue(byTag(ISLAND_CARD_TAG).layoutInfo.isPlaced)
        } finally {
            io.github.mangi.eta.agent.device.HarmonyContainer.detected = oldDetection
            Prefs.setPhoneSystem(saved)
        }
    }
}
