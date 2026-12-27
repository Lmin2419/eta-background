package io.github.mangi.eta.agent.overlay

import android.app.Application
import android.content.res.Configuration
import android.os.Looper
import android.view.Surface
import io.github.mangi.eta.agent.device.HarmonyContainer
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class OverlayVisibilityTest {
    private val portrait = DisplaySignals(1000, 2000, Surface.ROTATION_0, Configuration.ORIENTATION_PORTRAIT, 1000, 2000)

    @After fun reset() { HarmonyContainer.forTest = null }

    @Test fun anyWideSignalIsEnoughOnlyInContainer() {
        listOf(portrait.copy(rotation = Surface.ROTATION_90), portrait.copy(rotation = Surface.ROTATION_270),
            portrait.copy(orientation = Configuration.ORIENTATION_LANDSCAPE), portrait.copy(height = 700),
            portrait.copy(windowHeight = 800)).forEach { signals ->
            assertTrue(signals.hide(false, true))
            assertTrue(signals.hide(true, false))
            assertFalse(signals.hide(false, false))
        }
        assertFalse(portrait.copy(rotation = Surface.ROTATION_180).hide(true, true))
        assertFalse(portrait.copy(height = 0, windowHeight = 0).hide(false, true))
    }

    @Test fun restoringWaitsOutOrientationBouncesAndOnlySkipsBirthOnce() {
        HarmonyContainer.forTest = true
        var signal = portrait.copy(height = 800)
        var count = 0
        val controller = OverlayOrientation(RuntimeEnvironment.getApplication(), { signal }) { count++ }
        fun tick(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
        assertTrue(controller.check())
        signal = portrait
        assertTrue(controller.check())
        tick(200)
        signal = portrait.copy(rotation = Surface.ROTATION_270)
        assertTrue(controller.check())
        tick(600)
        assertEquals(0, count)
        signal = portrait
        assertTrue(controller.check())
        tick(200)
        assertTrue(controller.check())
        tick(151)
        assertEquals(1, count)
        assertFalse(controller.check())
        assertTrue(controller.takeRestored())
        assertFalse(controller.takeRestored())
        signal = portrait.copy(height = 900)
        controller.check()
        signal = portrait
        controller.check()
        controller.clear()
        tick(600)
        assertEquals(1, count)
    }

    /** 横屏打游戏时容器可能一声不吭：没有任何回调，也要在一两秒内收起，转回来再出现。 */
    @Test fun aSilentContainerIsStillNoticedAndIdleStopsLooking() {
        HarmonyContainer.forTest = true
        var signal = portrait
        var reads = 0
        var count = 0
        val controller = OverlayOrientation(RuntimeEnvironment.getApplication(), { reads++; signal }) { count++ }
        fun tick(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
        assertFalse(controller.check())
        signal = portrait.copy(rotation = Surface.ROTATION_90)
        tick(OverlayOrientation.POLL_MS)
        assertEquals(1, count)
        assertTrue(controller.check())
        tick(3 * OverlayOrientation.POLL_MS)
        assertEquals("一直横着时不重复通知", 1, count)
        signal = portrait
        tick(2 * OverlayOrientation.POLL_MS)
        assertEquals(2, count)
        assertFalse(controller.check())
        val steady = reads
        tick(10 * OverlayOrientation.POLL_MS)
        assertEquals("转来转去以后仍是每秒看一次", 10, reads - steady)
        controller.clear()
        val before = reads
        tick(5 * OverlayOrientation.POLL_MS)
        assertEquals("没有任务就不再看", before, reads)
    }

    @Test fun ordinaryAndroidNeverPolls() {
        HarmonyContainer.forTest = false
        var reads = 0
        val controller = OverlayOrientation(RuntimeEnvironment.getApplication(), { reads++; portrait }) { }
        assertFalse(controller.check())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
        assertEquals(0, reads)
    }

    /** 容器的锁没人去解，一直报「锁着」。普通安卓照旧：锁屏时不露任务。 */
    @Test fun theContainersOwnLockNeverHidesTheIsland() {
        val context = RuntimeEnvironment.getApplication()
        shadowOf(context.getSystemService(android.app.KeyguardManager::class.java)).setKeyguardLocked(true)
        HarmonyContainer.forTest = false
        assertFalse(context.canShowTaskOverlay())
        HarmonyContainer.forTest = true
        assertTrue(context.canShowTaskOverlay())
    }

    @Test fun hideDoesNotFollowANewRunAndReopeningClearsIt() {
        val choices = HiddenCapsules()
        choices.hide(listOf("a", "b"))
        choices.update(listOf("a","b","c"), false)
        assertTrue("a" in choices)
        assertFalse("c" in choices)
        choices.update(listOf("a"), false)
        choices.update(listOf("a","b"), false)
        assertFalse("b" in choices)
        choices.update(listOf("a"), true)
        assertFalse("a" in choices)
    }

    @Test fun signalChangesAreBoundedAndAnonymous() {
        val history = OverlaySignalHistory()
        repeat(55) { n -> repeat(3) { history.record(OverlaySignalHistory.Signal.WindowInsets, n) } }
        val data = history.snapshot()
        assertEquals(50, data.length())
        assertEquals(5, data.getJSONObject(0).getJSONArray("value").getInt(0))
        assertEquals(54, data.getJSONObject(49).getJSONArray("value").getInt(0))
        assertEquals(setOf("signal","value","time"), data.getJSONObject(49).keys().asSequence().toSet())
    }
}
