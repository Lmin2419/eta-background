package io.github.mangi.eta.ui

import android.app.Application
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.VendorSettings
import io.github.mangi.eta.assistant.AssistantSetting
import io.github.mangi.eta.assistant.NativeAssistantUiState
import io.github.mangi.eta.assistant.PowerComparison
import io.github.mangi.eta.ui.components.Stage3TestPanel
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], application = Application::class, qualifiers = "zh-rCN-w411dp-h900dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WakeMethods42Test {
    @Test fun missingSettingUsesFiveMethodsAndExplainsJovi() {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = host.get()
        VendorSettings.setVivoVersionForTest("OriginOS")
        try {
            assertFalse(powerPressAvailable(activity))
            var overlayOpened = false
            val panel = Stage3TestPanel(activity) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    NativeAssistantSheetContent(NativeAssistantUiState(), false,
                        NativeAssistantActions(onOpenOverlay = { overlayOpened = true }))
                }
            }
            try {
                panel.advance(6)
                fun row(id: Int) = panel.nodes().filter { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == activity.getString(id) }
                }
                listOf(R.string.vivo_assistant_guide, R.string.device_wake_assistant, R.string.device_tile_add_manually,
                    R.string.device_wake_icon, R.string.device_wake_overlay, R.string.device_wake_widget,
                    R.string.power_assistant_compare).forEach { assertEquals(activity.getString(it), 1, row(it).size) }
                assertTrue(row(R.string.native_assistant_title).isEmpty())
                assertTrue(row(R.string.power_wake_headline_off).isEmpty())
                panel.capture("vivo-wake")
                panel.click(row(R.string.power_assistant_settings).last())
                assertTrue(overlayOpened)
                panel.click(row(R.string.power_assistant_compare).single())
                assertEquals(1, row(R.string.vivo_compare_privacy).size)
                assertEquals(1, row(R.string.power_assistant_before).size)
            } finally { panel.close() }
        } finally {
            VendorSettings.setVivoVersionForTest(null)
            host.pause().stop().destroy()
        }
    }

    @Test fun readableAndroidElevenPowerSettingIsNotOverwrittenByProbe() {
        val context = RuntimeEnvironment.getApplication()
        val key = AssistantSetting.LONG_PRESS.key
        for (value in listOf("1", "5", "vendor", "99")) {
            Settings.Global.putString(context.contentResolver, key, value)
            assertEquals(value == "1" || value == "5", powerPressAvailable(context))
            assertEquals(value, Settings.Global.getString(context.contentResolver, key))
        }
    }

    @Test fun joviChangesMaskNamesOfAssistantsAndIgnoreAccounts() {
        val before = PowerComparison(mapOf("system.jovi_wake" to "0", "secure.jovi" to "example.private"))
        val after = PowerComparison(mapOf("system.jovi_wake" to "1", "secure.jovi" to "another.private",
            "system.jovi_account" to "example", "global.jovi_token" to "1"))
        assertEquals(listOf("secure.jovi", "system.jovi_wake   0 → 1"), before.changes(after))
    }
}
