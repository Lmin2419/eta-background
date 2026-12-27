package io.github.mangi.eta.agent.overlay

import android.app.Application
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.agent.device.HarmonyContainer.Detection
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.ui.SettingsCategory
import io.github.mangi.eta.ui.components.PhoneSystemPicker
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.rememberPhoneSystem
import io.github.mangi.eta.ui.screens.settings.CapsulePlacePreferences
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h925dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneSystemLaunchTest {
    private val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
    private val activity = host.get()
    private val previous = HarmonyContainer.detected
    private val prefs get() = checkNotNull(Prefs.localAgentPreferences())
    private lateinit var saved: Map<String, *>
    private var panel: Stage3TestPanel? = null
    private val keys = listOf(Prefs.Keys.PHONE_SYSTEM, "phone_system_asked", "phone_system_options_shown")

    @Before fun setUp() {
        Prefs.initLocal(activity)
        saved = prefs.all
        prefs.edit().apply { keys.forEach { remove(it) } }.apply()
    }

    @After fun tearDown() {
        panel?.close()
        HarmonyContainer.detected = previous
        prefs.edit().apply {
            for (key in keys) when (val value = saved[key]) {
                is Boolean -> putBoolean(key, value)
                is String -> putString(key, value)
                else -> remove(key)
            }
        }.apply()
        host.pause().stop().destroy()
    }

    private fun launch(): Stage3TestPanel {
        panel?.close()
        return Stage3TestPanel(activity) { PhoneSystemQuestion.AtLaunch() }.also { panel = it; it.advance(30) }
    }

    private fun Stage3TestPanel.choices() = nodes().filter { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton }

    @Test fun upgradeAsksOnceEvenIfAnOldOverlayWasDismissed() {
        prefs.edit().putBoolean("phone_system_asked", true).apply()
        HarmonyContainer.detected = Detection.YES
        val page = launch()
        val (android, harmony) = page.choices()
        assertEquals(android.size, harmony.size)
        assertTrue(android.size.height >= (44 * activity.resources.displayMetrics.density).toInt())
        assertFalse(android.config[SemanticsProperties.Selected])
        assertTrue(harmony.config[SemanticsProperties.Selected])
        assertNull(HarmonyContainer.chosen)
        page.capture("phone-system-upgrade", windows = true)
        page.click(android)
        assertEquals(false, HarmonyContainer.chosen)
        assertFalse(HarmonyContainer.shouldAsk(activity))
        assertTrue(launch().choices().isEmpty())
    }

    @Test fun unsureDefaultsToAndroidAndDismissalDoesNotSaveAGuess() {
        HarmonyContainer.detected = Detection.UNSURE
        val page = launch()
        assertTrue(page.choices().first().config[SemanticsProperties.Selected])
        page.click(page.nodes().first {
            activity.getString(R.string.action_close) in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        })
        assertNull(HarmonyContainer.chosen)
        assertFalse(HarmonyContainer.shouldAsk(activity))
        assertTrue(launch().choices().isEmpty())
    }

    @Test fun ordinaryAndroidAndExistingChoicesAreNeverPromptedAtLaunch() {
        HarmonyContainer.detected = Detection.NO
        assertTrue(launch().choices().isEmpty())
        for (choice in listOf(true, false)) {
            Prefs.setPhoneSystem(if (choice) "harmony" else "android")
            HarmonyContainer.detected = null
            val changed = activity.createConfigurationContext(Configuration(activity.resources.configuration).apply {
                setLocale(Locale.US)
                fontScale = 2f
            })
            Prefs.initLocal(changed)
            assertEquals(choice, HarmonyContainer.active(changed))
            for (detected in Detection.entries) {
                HarmonyContainer.detected = detected
                assertEquals(choice, HarmonyContainer.active(changed))
                assertFalse(HarmonyContainer.shouldAsk(changed, atLaunch = true))
            }
        }
    }

    @Test fun firstPhoneSettingsRowAndPlacementPickerStayInSync() {
        assertEquals(R.string.phone_system_title, SettingsCategory.PhoneTasks.sections.first().rows.first())
        HarmonyContainer.detected = Detection.NO
        val page = Stage3TestPanel(activity) {
            Column {
                PhoneSystemPicker(rememberPhoneSystem())
                CapsulePlacePreferences {}
            }
        }.also { panel = it; it.advance(10) }
        fun selected() = page.choices().map { it.config[SemanticsProperties.Selected] }
        assertEquals(listOf(true, false, true, false), selected())
        page.click(page.choices()[1])
        page.advance(6)
        assertEquals(listOf(false, true, false, true), selected())
        page.click(page.choices()[2])
        page.advance(6)
        assertEquals(listOf(true, false, true, false), selected())
        assertEquals(false, HarmonyContainer.chosen)
    }
}
