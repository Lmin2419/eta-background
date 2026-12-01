package io.github.mangi.eta.ui.app

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.agent.safety.ActionSafetySettings
import io.github.mangi.eta.agent.safety.ProtectedApp
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.screens.safety.ActionSafetyScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 17.2「放心交给 AI」页面截图：三个开关、预填名单里装了的应用、没装的只提一句。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ActionSafetyScreenTest {
    @Before fun setUp() {
        DeviceModeScreens.initEnvironment()
        ActionSafetySettings.init(RuntimeEnvironment.getApplication())
    }

    private fun Stage3TestPanel.texts(): List<String> = nodes().flatMap { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    }

    @Test fun screenshots() {
        val installed = listOf(ProtectedApp("com.eg.android.AlipayGphone", "支付宝"), ProtectedApp("cmb.pb", "招商银行"),
            ProtectedApp("com.tencent.mm", "微信"))
        listOf(Triple("light", false, 1f), Triple("dark", true, 1f), Triple("font200", false, 2f)).forEach { (suffix, dark, scale) ->
            var seen = emptyList<String>()
            val shot = DeviceModeScreens.capture("safety-$suffix", dark = dark, fontScale = scale, deviceMode = false,
                act = { it.advance(30); seen = it.texts() }) {
                DeviceModeScreens.SettingsProviders { ActionSafetyScreen(onBack = {}, installedApps = { installed }) }
            }
            assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
            assertTrue("safety-$suffix must not be blank", shot.ink > 300)
            listOf("Hand off safely", "Paying", "Sending", "Deleting", "支付宝", "招商银行", "Add an app").forEach { e ->
                assertTrue("safety-$suffix 缺少「$e」：$seen", seen.any { e in it })
            }
            assertTrue("safety-$suffix 不该列出没受保护的微信：$seen", seen.none { it == "微信" })
        }
    }

    @Test fun timelineScreenshots() {
        val now = System.currentTimeMillis()
        val entries = listOf(
            io.github.mangi.eta.agent.safety.TimelineEntry(now - 60_000, "c", "tap_element", "com.tencent.mm", "发送",
                io.github.mangi.eta.agent.safety.TimelineEntry.Outcome.CONFIRM, true),
            io.github.mangi.eta.agent.safety.TimelineEntry(now - 120_000, "c", "type_text", "com.tencent.mm", "12",
                io.github.mangi.eta.agent.safety.TimelineEntry.Outcome.DONE, true),
            io.github.mangi.eta.agent.safety.TimelineEntry(now - 180_000, "c", "launch_app", "com.tencent.mm", "微信",
                io.github.mangi.eta.agent.safety.TimelineEntry.Outcome.DONE, true),
            io.github.mangi.eta.agent.safety.TimelineEntry(now - 240_000, "c", "launch_app", "cmb.pb", "招商银行",
                io.github.mangi.eta.agent.safety.TimelineEntry.Outcome.PROTECTED, false),
        )
        listOf(Triple("light", false, 1f), Triple("dark", true, 1f)).forEach { (suffix, dark, scale) ->
            var seen = emptyList<String>()
            val shot = DeviceModeScreens.capture("timeline-$suffix", dark = dark, fontScale = scale, deviceMode = false,
                act = { it.advance(30); seen = it.texts() }) {
                DeviceModeScreens.SettingsProviders {
                    io.github.mangi.eta.ui.screens.safety.ActionTimelineScreen(onBack = {}, entries = { entries })
                }
            }
            assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
            listOf("AI activity log", "Today", "Tapped “发送”", "Typed 12 characters", "Asked you", "Blocked", "Clear all entries").forEach { e ->
                assertTrue("timeline-$suffix 缺少「$e」：$seen", seen.any { e in it })
            }
        }
    }

    @Test fun usageScreenshots() {
        val today = java.time.LocalDate.now()
        val totals = io.github.mangi.eta.agent.runtime.UsageTotals(182_000, 9_400, 120_000, 0, 6)
        val summary = io.github.mangi.eta.agent.runtime.UsageSummary(
            today = totals,
            days = (6 downTo 0).map { today.minusDays(it.toLong()) }.mapIndexed { i, d ->
                d to io.github.mangi.eta.agent.runtime.UsageTotals(40_000L * (i % 4 + 1), 3_000L, 10_000L, 0, 2) },
            byModelToday = listOf("示例模型" to totals),
            byModelWeek = listOf("示例模型" to totals, "备用模型" to io.github.mangi.eta.agent.runtime.UsageTotals(30_000, 2_000, 0, 0, 1)),
        )
        listOf(Triple("light", false, 1f), Triple("dark", true, 1f), Triple("font200", false, 2f)).forEach { (suffix, dark, scale) ->
            var seen = emptyList<String>()
            val shot = DeviceModeScreens.capture("usage-$suffix", dark = dark, fontScale = scale, deviceMode = false,
                act = { it.advance(30); seen = it.texts() }) {
                DeviceModeScreens.SettingsProviders { io.github.mangi.eta.ui.screens.usage.UsageScreen(onBack = {}, summaryOverride = summary) }
            }
            assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
            listOf("Usage", "Today", "Input", "Cache hits", "Last 7 days").forEach { e ->
                assertTrue("usage-$suffix 缺少「$e」：$seen", seen.any { e in it })
            }
        }
    }
}
