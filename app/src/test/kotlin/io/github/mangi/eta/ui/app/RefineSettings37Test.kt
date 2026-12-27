package io.github.mangi.eta.ui.app

import android.app.Application
import android.view.PixelCopy
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.data.db.TestDatabaseRule
import io.github.mangi.eta.ui.SettingsCategory
import io.github.mangi.eta.ui.SettingsCategoryCard
import io.github.mangi.eta.ui.app.hub.SettingsHomeActions
import io.github.mangi.eta.ui.app.hub.SettingsHomeState
import io.github.mangi.eta.ui.app.hub.settingsHomeHeader
import io.github.mangi.eta.ui.model.PermissionHealthUiState
import io.github.mangi.eta.ui.theme.EtaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-mdpi")
class RefineSettings37Test {
    @get:Rule val database = TestDatabaseRule()

    @Test fun emptyTimelineOffersAWorkingExit() {
        PageCrawler.initEnvironment()
        var exits = 0
        val back = org.robolectric.RuntimeEnvironment.getApplication().getString(io.github.mangi.eta.R.string.action_back)
        val shot = DeviceModeScreens.capture("refine37-empty", deviceMode = false, act = { panel ->
            panel.click(panel.nodes().first { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == back }
            })
            panel.advance(8)
        }) {
            DeviceModeScreens.SettingsProviders {
                io.github.mangi.eta.ui.screens.safety.ActionTimelineScreen({ exits++ }, { emptyList() })
            }
        }
        shot.bitmap.recycle()
        assertEquals(1, exits)
    }

    @Test fun summaryIsBrief() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        assertTrue(app.getString(io.github.mangi.eta.R.string.conversation_recovery_preset_guide).length <= 20)
        assertTrue(app.getString(io.github.mangi.eta.R.string.conversation_recovery_usage_summary).length <= 16)
    }

    @Test fun light() = render("light")
    @Test fun dark() = render("dark", dark = true)
    @Test fun doubled() = render("font200", scale = 2f)
    @Test @Config(qualifiers = "zh-rCN-w300dp-h770dp-mdpi") fun cover() = render("cover")
    @Test @Config(qualifiers = "zh-rCN-w780dp-h900dp-mdpi") fun unfolded() = render("unfolded")

    private fun render(mode: String, dark: Boolean = false, scale: Float = 1f) {
        PageCrawler.initEnvironment()
        val state = SettingsHomeState("示例模型", 127, 2, 35, PermissionHealthUiState(emptyList()))
        val actions = SettingsHomeActions({}, {}, {}, {}, {}, {}, {})
        val shot = DeviceModeScreens.capture("refine37-settings-$mode", dark, scale, deviceMode = false, act = { panel ->
            val cells = listOf("127", "2", "35").map { target ->
                panel.nodes().first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == target } }.boundsInRoot
            }
            assertTrue(cells.all { it.height > 0 && it.width > 0 })
            assertTrue(cells.zipWithNext().all { (a, b) -> a.right <= b.left || a.bottom <= b.top })
        }) {
            DeviceModeScreens.SettingsProviders {
                Column(Modifier.fillMaxSize().background(EtaTheme.colors.groupedCanvas)) {
                    settingsHomeHeader(state, actions).values.forEach { it() }
                    SettingsCategoryCard(SettingsCategory.entries.take(5), state.permissions) {}
                }
            }
        }
        assertEquals(PixelCopy.SUCCESS, shot.result)
        shot.bitmap.recycle()
    }
}
