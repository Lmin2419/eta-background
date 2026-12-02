package io.github.mangi.eta.ui.app

import android.app.Application
import android.view.PixelCopy
import androidx.compose.foundation.clickable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.AppearanceThemePreset
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.ui.SettingsGroup
import io.github.mangi.eta.ui.app.hub.SettingsSearchScreen
import io.github.mangi.eta.ui.components.EtaHaptics
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.matchingSettings
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.settingGroup
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.basic.Text

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsSearchTest {
    @Before fun setup() = DeviceModeScreens.initEnvironment()

    @Test fun searchesVisibleRowsAndOrdersTitleHitsBeforeGroupHits() {
        val labels = listOf("Tools", "General", "Keep screen on", "Screen tools", "Notices", "Tooltips")
        val groups = buildList<SettingsGroup> {
            settingGroup("tools", 0) { put(4) {} }
            settingGroup("general", 1) {
                put(2) {}
                put(3) {}
            }
            settingGroup("hidden", 5) {}
        }
        fun search(text: String) = groups.matchingSettings(text, labels::get)
        assertEquals(listOf(2), search("SCREEN ON").single().rows.keys.toList())
        assertEquals(listOf("general", "tools"), search("tool").map { it.key })
        assertEquals(listOf(2, 3), search(" general ").single().rows.keys.toList())
        assertTrue(search("  ").isEmpty())
        assertTrue(search("tooltips").isEmpty())
    }

    private fun Stage3TestPanel.texts() = nodes().flatMap { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    }

    private fun Stage3TestPanel.tap(text: String) {
        val node = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.Text)?.any { s -> s.text == text } == true }
        click(checkNotNull(node) { "Missing $text in " + texts() })
        advance(15)
    }

    private fun Stage3TestPanel.type(text: String) {
        val field = nodes().single { it.config.contains(SemanticsActions.SetText) }
        assertTrue(field.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(text)))
        advance(12)
    }

    @Test fun detailReturnsToResultsAndSwitchUsesTheOriginalPreference() {
        val app = RuntimeEnvironment.getApplication()
        EtaHaptics.init(app)
        val before = EtaHaptics.enabled.value
        val opened = mutableStateOf<AppRoute?>(null)
        try {
            DeviceModeScreens.capture("settings-search-return", deviceMode = false, act = { panel ->
                panel.type("触感")
                panel.tap("触感反馈")
                assertEquals(!before, EtaHaptics.enabled.value)
                assertNull(opened.value)
                panel.type("主题")
                panel.tap("外观与主题")
                assertEquals(AppRoute.AppearanceSettings, opened.value)
                panel.tap("返回搜索")
                val field = panel.nodes().single { it.config.contains(SemanticsActions.SetText) }
                assertEquals("主题", field.config[SemanticsProperties.EditableText].text)
                assertTrue("界面主题" in panel.texts())
                // This row is only available with a connected or previously connected framework.
                panel.type(app.getString(R.string.ui_long_press_the_power_button_1958d0))
                assertTrue(app.getString(R.string.hub_settings_search_empty) in panel.texts())
                panel.type("")
                assertFalse(app.getString(R.string.hub_settings_search_empty) in panel.texts())
                assertFalse("界面主题" in panel.texts())
            }) {
                DeviceModeScreens.SettingsProviders {
                    val holder = rememberSaveableStateHolder()
                    if (opened.value == null) holder.SaveableStateProvider("results") {
                        SettingsSearchScreen({ opened.value = it }, {})
                    } else Text("返回搜索", Modifier.clickable { opened.value = null })
                }
            }
        } finally {
            EtaHaptics.setEnabled(app, before)
        }
    }

    @Test
    @Config(qualifiers = "zh-rCN-w320dp-h480dp-xhdpi")
    fun smallScreenKeepsTheSelectedResultInViewWhenReturning() {
        val page = mutableStateOf<AppRoute?>(null)
        DeviceModeScreens.capture("settings-search-position", fontScale = 2f, deviceMode = false, act = { panel ->
            panel.type("通用")
            val scroll = panel.nodes().single { it.config.contains(SemanticsActions.ScrollToIndex) }
            // Header, appearance, layout, speech, language, haptics, backup.
            assertTrue(scroll.config[SemanticsActions.ScrollToIndex].action!!.invoke(6))
            panel.advance(24)
            fun backupTop() = panel.nodes().first { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "数据备份" } == true
            }.boundsInRoot.top
            fun listNode() = panel.nodes().single { it.config.contains(SemanticsActions.ScrollToIndex) }
            val before = backupTop()
            val listBefore = listNode().boundsInRoot
            val position = listNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            panel.tap("数据备份")
            assertEquals(AppRoute.DataBackup, page.value)
            panel.tap("返回搜索")
            assertEquals("Restored scroll position",
                position, listNode().config[SemanticsProperties.VerticalScrollAxisRange].value(), 0.0001f)
            assertEquals("Selected result within viewport",
                before - listBefore.top, backupTop() - listNode().boundsInRoot.top, 2f)
            panel.type("主题")
            assertTrue("界面主题" in panel.texts())
        }) {
            DeviceModeScreens.SettingsProviders {
                val holder = rememberSaveableStateHolder()
                if (page.value == null) holder.SaveableStateProvider("search") {
                    SettingsSearchScreen({ page.value = it }, {})
                } else Text("返回搜索", Modifier.clickable { page.value = null })
            }
        }
    }

    @Test fun searchOpensTheThemePickerAndAppliesTheChoice() {
        val before = runBlocking { AppearanceSettingsRepository.settings() }
        try {
            DeviceModeScreens.capture("settings-search-picker", deviceMode = false, act = { panel ->
                panel.type("留白")
                panel.tap("界面主题")
                panel.tap("看板")
            }) {
                DeviceModeScreens.SettingsProviders { SettingsSearchScreen({ error("Unexpected route: $it") }, {}) }
            }
            assertEquals(AppearanceThemePreset.TIDE, runBlocking { AppearanceSettingsRepository.settings() }.themePreset)
        } finally {
            runBlocking { AppearanceSettingsRepository.update(before) }
        }
    }

    @Test fun resultsAtNormalAndLargeTypeInBothColorModes() {
        for ((name, dark, scale) in listOf(Triple("light", false, 1f), Triple("dark", true, 1f),
            Triple("font200", false, 2f))) {
            val shot = DeviceModeScreens.capture("settings-search-controls-$name", dark, scale, deviceMode = false,
                act = { panel ->
                    panel.type("通用")
                    assertTrue("外观与主题" in panel.texts())
                    assertTrue("界面主题" in panel.texts())
                }) {
                DeviceModeScreens.SettingsProviders { SettingsSearchScreen({}, {}) }
            }
            assertEquals(PixelCopy.SUCCESS, shot.result)
            assertTrue("Blank $name", shot.ink > 300)
        }
    }
}
