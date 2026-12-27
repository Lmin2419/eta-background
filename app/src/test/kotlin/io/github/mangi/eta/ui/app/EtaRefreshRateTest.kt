package io.github.mangi.eta.ui.app

import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.R
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.flushMainLooperAfterTest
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
    private val host = lazy { Robolectric.buildActivity(ComponentActivity::class.java).setup().visible() }
    private val activity get() = host.value.get()

    private fun askedRate(): Float {
        activity.setContent { EtaRefreshRate.Apply() }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        return activity.window.attributes.preferredRefreshRate
    }
    private val m = EtaRefreshRate::Mode

    @After fun tearDown() {
        HarmonyContainer.forTest = null
        if (host.isInitialized()) {
            host.value.pause().stop().destroy()
            flushMainLooperAfterTest()
        }
    }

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

    @Test fun oneFrameHasOnlyOneDominantCostAndMissingTimingsRemainUnknown() {
        val phases = listOf("wait", "input", "animation", "layout", "draw", "sync", "commands", "swap", "gpu")
        val frames = EtaRefreshRate.SlowFrames(phases)
        val values = LongArray(phases.size) { -1L }
        frames.add(values, -1)
        frames.add(values, 16_666_667)
        frames.add(values, 16_666_668)
        for (i in phases.indices) {
            values[i] = 21_000_000
            frames.add(values, 25_000_000)
            values[i] = -1
        }
        // 缓冲交换与 GPU 并行时不相加，否则会把这帧错分到显卡。
        frames.add(longArrayOf(0, 0, 0, 15, 0, 0, 0, 10, 10), 30_000_000)
        val report = frames.budget()
        assertEquals(12, report.getInt("samples"))
        assertEquals(11, report.getInt("overBudget"))
        assertEquals(2, report.getInt("layout"))
        assertEquals(2, report.getInt("draw"))
        assertEquals(3, report.getInt("graphicsWait"))
        assertEquals(3, report.getInt("mainThread"))
        assertEquals(1, report.getInt("unattributed"))
    }

    @Test fun choiceImmediatelyStartsAndStopsTheWindowRequest() {
        Prefs.initLocal(activity)
        val prefs = checkNotNull(Prefs.localAgentPreferences())
        val original = prefs.all
        try {
            HarmonyContainer.choose(false)
            // Robolectric resets the main looper between tests. A pending Compose frame
            // from another test can be lost. Drive this one composition with its own clock.
            val panel = Stage3TestPanel(activity, reduceMotion = false, blur = false) { EtaRefreshRate.Apply() }
            try {
                panel.advance(2)
                assertEquals(0f, activity.window.attributes.preferredRefreshRate, 0f)
                HarmonyContainer.choose(true)
                assertTrue(HarmonyContainer.active(activity))
                panel.advance(2)
                assertEquals(120f, activity.window.attributes.preferredRefreshRate, 0f)
                HarmonyContainer.choose(false)
                assertFalse(HarmonyContainer.active(activity))
                panel.advance(2)
                assertEquals(0f, activity.window.attributes.preferredRefreshRate, 0f)
            } finally {
                panel.close()
            }
        } finally {
            prefs.edit().apply {
                for (key in listOf(Prefs.Keys.PHONE_SYSTEM, "phone_system_asked", "phone_system_options_shown")) {
                    when (val value = original[key]) {
                        is String -> putString(key, value)
                        is Boolean -> putBoolean(key, value)
                        else -> remove(key)
                    }
                }
            }.apply()
        }
    }

    @Test fun anEmptyReportDoesNotClaimSmoothFrames() {
        val budget = EtaRefreshRate.snapshot(activity).getJSONObject("frameBudget60Hz")
        assertEquals(0, budget.getInt("samples"))
        assertEquals(activity.getString(R.string.frame_budget_empty), budget.getString("summary"))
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
