package io.github.mangi.eta.ui.screens.permissions

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.VendorSettings
import io.github.mangi.eta.agent.device.VendorSettings.VivoSwitch
import io.github.mangi.eta.ui.components.Stage3TestPanel
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], application = Application::class, qualifiers = "zh-rCN-w411dp-h900dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VivoSettingsGroupTest {
    @Test fun otherPhonesHaveNoGroup() = exercise(false)
    @Test fun eachConfirmationBelongsToTheUser() = exercise(true)

    private fun exercise(vivo: Boolean) {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = host.get()
        VendorSettings.setVivoVersionForTest(if (vivo) "OriginOS" else null)
        try {
            val panel = Stage3TestPanel(activity) {
                Column(Modifier.verticalScroll(rememberScrollState())) { VivoSettingsGroup() }
            }
            try {
                panel.advance(6)
                fun labels() = panel.nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
                assertEquals(vivo, activity.getString(R.string.vivo_title) in labels())
                if (!vivo) {
                    assertTrue(labels().isEmpty())
                    return
                }
                panel.capture("vivo-group")
                assertEquals(4, labels().count { it == activity.getString(R.string.vivo_go) })
                assertTrue(activity.getString(R.string.vivo_unknown) in labels())
                for ((index, item) in VivoSwitch.entries.withIndex()) {
                    fun confirm() = panel.click(panel.nodes().single {
                        it.config.getOrNull(SemanticsProperties.TestTag) == "vivo_confirm_${item.name}"
                    })
                    assertTrue(activity.getString(item.reason) in labels())
                    confirm()
                    assertTrue(activity.getString(R.string.vivo_count, index + 1, 4) in labels())
                    assertTrue(item in VendorSettings.confirmed(activity))
                    assertFalse(labels().any { "已开启" in it })
                    confirm()
                    assertFalse(item in VendorSettings.confirmed(activity))
                    confirm()
                }
                panel.capture("vivo-confirmed")
            } finally { panel.close() }
        } finally {
            VendorSettings.setVivoVersionForTest(null)
            host.pause().stop().destroy()
        }
    }
}
