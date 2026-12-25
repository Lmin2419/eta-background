package io.github.mangi.eta.ui.app

import android.app.Application
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.AppearanceThemeMode
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.ui.AppearanceSettingsScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-mdpi")
class AppearanceMode38Test {
    @Test fun menuChangesAllThreeModesWithoutLosingTheScrollPosition() {
        DeviceModeScreens.initEnvironment()
        val app = RuntimeEnvironment.getApplication()
        val before = runBlocking { AppearanceSettingsRepository.settings() }
        val initial = before.copy(themeMode = AppearanceThemeMode.LIGHT, blurEnabled = false)
        var observed = initial.themeMode
        try {
            runBlocking { AppearanceSettingsRepository.update(initial) }
            DeviceModeScreens.capture("appearance38-end", deviceMode = false, act = { panel ->
                val list = panel.nodes().first { it.config.contains(SemanticsActions.ScrollToIndex) }
                list.config[SemanticsActions.ScrollToIndex].action!!.invoke(9)
                panel.advance(45)
                fun text(id: Int) = panel.nodes().first { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == app.getString(id) }
                }
                val row = R.string.appearance_theme_mode
                val start = text(row).boundsInRoot.top
                assertTrue(text(R.string.appearance_theme_light).boundsInRoot.height > 0f)
                fun select(choice: Int, mode: AppearanceThemeMode) {
                    panel.click(text(row))
                    panel.advance(30)
                    panel.click(text(choice))
                    repeat(100) {
                        if (observed != mode) {
                            Thread.sleep(10)
                            panel.advance(2)
                        }
                    }
                    panel.advance(45)
                    assertEquals(mode, observed)
                    assertEquals(start, text(row).boundsInRoot.top, 1f)
                    assertTrue(text(choice).boundsInRoot.height > 0f)
                    panel.capture("appearance38-" + mode.persistedValue)
                }
                select(R.string.appearance_theme_dark, AppearanceThemeMode.DARK)
                select(R.string.appearance_theme_system, AppearanceThemeMode.SYSTEM)
                select(R.string.appearance_theme_light, AppearanceThemeMode.LIGHT)
            }) {
                val appearance by remember { AppearanceSettingsRepository.settingsFlow() }.collectAsState(initial)
                SideEffect { observed = appearance.themeMode }
                AgentAppTheme(appearance, applyInterfaceScale = false, couiOverlayHost = false) {
                    DeviceModeScreens.SettingsProviders(appearance) { AppearanceSettingsScreen(onBack = {}) }
                }
            }.bitmap.recycle()
        } finally {
            runBlocking { AppearanceSettingsRepository.update(before) }
        }
    }
}
