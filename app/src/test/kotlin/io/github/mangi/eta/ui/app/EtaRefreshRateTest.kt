package io.github.mangi.eta.ui.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import io.github.mangi.eta.agent.device.HarmonyContainer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class EtaRefreshRateTest {
    private val activity by lazy { Robolectric.buildActivity(ComponentActivity::class.java).setup().get() }

    private fun askedRate(): Float {
        activity.setContent { EtaRefreshRate.Apply() }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        return activity.window.attributes.preferredRefreshRate
    }
    private val m = EtaRefreshRate::Mode

    @After fun tearDown() { HarmonyContainer.forTest = null }

    @Test fun picksTheFastestModeAtTheCurrentResolution() {
        val modes = listOf(m(1, 1440, 3200, 60f), m(2, 1440, 3200, 120f), m(3, 1080, 2400, 144f), m(4, 1440, 3200, 90f))
        assertEquals(2, EtaRefreshRate.preferredModeId(m(1, 1440, 3200, 60f), modes))
        // 已经在最高档也照样指定它，免得系统再降下来。
        assertEquals(2, EtaRefreshRate.preferredModeId(m(2, 1440, 3200, 120f), modes))
    }

    @Test fun aSingleRefreshRateNeedsNoRequest() {
        assertNull(EtaRefreshRate.preferredModeId(m(1, 1080, 2400, 60f), listOf(m(1, 1080, 2400, 60f), m(5, 720, 1600, 90f))))
    }

    @Test fun otherPhonesAreLeftToTheSystem() {
        HarmonyContainer.forTest = false
        assertFalse(EtaRefreshRate.enabled(activity))
        assertEquals(0f, askedRate(), 0f)
    }

    /** 2026-12-26 用户反馈：卓易通里 PANG 只有 60 帧。 */
    @Test fun theHarmonyContainerIsAskedForTheFullRateEvenWhenItReportsOnly60() {
        HarmonyContainer.forTest = true
        assertTrue(EtaRefreshRate.enabled(activity))
        assertEquals(120f, askedRate(), 0f)
        assertEquals(144f, EtaRefreshRate.containerRate(listOf(m(1, 1, 1, 60f), m(2, 1, 1, 144f))), 0f)
        assertTrue(EtaRefreshRate.snapshot(activity).getBoolean("requested"))
    }

    @Test fun drawnFramesAreSortedByHowFarApartTheyAre() {
        assertEquals(0, EtaRefreshRate.pace(8_333_333))
        assertEquals(1, EtaRefreshRate.pace(11_111_111))
        assertEquals(2, EtaRefreshRate.pace(16_666_667))
        assertEquals(3, EtaRefreshRate.pace(33_333_333))
        assertNull("停了一会儿再画的不算", EtaRefreshRate.pace(400_000_000))
        assertNull(EtaRefreshRate.pace(0))
    }

    /** 这段代码在第 6 期整理设置时断了线，没有任何地方调用，小米和卓易通都没再要过高刷新率。 */
    @Test fun theAppReallyAsksForIt() {
        val main = java.io.File("src/main/kotlin/io/github/mangi/eta/ui/MainActivity.kt").readText()
        assertTrue(main.contains("EtaRefreshRate.Apply()"))
    }

    @Test fun slowFramesSayWhereTheTimeWent() {
        val slow = EtaRefreshRate.SlowFrames(listOf("layout", "gpu"))
        assertEquals(0, slow.json().getInt("count"))
        slow.add(longArrayOf(1_000_000, 2_000_000), 5_000_000) // 赶得上的不记
        slow.add(longArrayOf(12_000_000, 1_000_000), 15_000_000)
        slow.add(longArrayOf(6_000_000, 3_000_000), 12_000_000)
        assertEquals(2, slow.json().getInt("count"))
        assertEquals(9.0, slow.json().getDouble("layout"), .01)
        assertEquals(2.0, slow.json().getDouble("gpu"), .01)
    }
}
