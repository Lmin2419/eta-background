package io.github.mangi.eta.agent.overlay

import android.app.Application
import android.view.WindowManager
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.config.Prefs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 纯血鸿蒙的卓易通里没有无障碍，悬浮窗也做成围着摄像头的黑色小岛（2026-12-26 用户要求）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w540dp-h1180dp-xhdpi")
class HarmonyIslandTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Before fun setUp() { Prefs.initLocal(context) }
    @After fun tearDown() { HarmonyContainer.forTest = null }

    private fun place(type: Int) = CapsulePlacement.resolve(context, context.getSystemService(WindowManager::class.java), type)

    @Test fun theOverlayWindowSitsAtTheCameraInsideTheContainer() {
        HarmonyContainer.forTest = true
        val island = place(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY).island
        assertNotNull("没有无障碍也围着摄像头", island)
        assertTrue("知道自己被状态栏盖住了", island!!.covered)
        val small = island.windowSize(context, CapsuleLevel.Small, 900)
        assertTrue("收起时的窗口装得下挂着的那句话", small.height > island.dropTop)
        assertEquals("收起的两档一样大，换字不改窗口", small, island.windowSize(context, CapsuleLevel.Line, 900))
    }

    @Test fun otherPhonesWithoutAccessibilityKeepThePill() {
        HarmonyContainer.forTest = false
        assertNull(place(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY).island)
    }

    @Test fun manualChoiceOverridesBothDetectionAndCachedResults() {
        val original = Prefs.phoneSystem()
        try {
            HarmonyContainer.choose(true)
            assertTrue(HarmonyContainer.active(context))
            assertTrue(HarmonyContainer.known)
            assertNotNull(place(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY).island)
            HarmonyContainer.choose(false)
            assertTrue(!HarmonyContainer.active(context))
            assertTrue(!HarmonyContainer.known)
            assertNull(place(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY).island)
        } finally {
            Prefs.setPhoneSystem(original)
        }
    }

    @Test fun choosingBelowTheStatusBarStillWins() {
        HarmonyContainer.forTest = true
        assertTrue(Prefs.setCapsuleAroundCamera(false))
        try { assertNull(place(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY).island) } finally { Prefs.setCapsuleAroundCamera(true) }
    }
}
