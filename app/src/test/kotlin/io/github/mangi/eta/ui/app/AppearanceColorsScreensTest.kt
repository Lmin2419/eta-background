package io.github.mangi.eta.ui.app

import io.github.mangi.eta.testing.awaitFor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.data.model.AppearanceAccentColor
import io.github.mangi.eta.data.model.AppearanceGlowPalette
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.AppearanceThemeMode
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.ui.AppearanceSettingsScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import io.github.mangi.eta.ui.theme.EtaGlow
import kotlinx.coroutines.flow.flowOf
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 2026111657：外观 › 配色、流光配色、自定义颜色（截图在 build/reports/device-mode/colors-*.png）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h896dp-xhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class AppearanceColorsScreensTest {
    @org.junit.Before fun setUp() = DeviceModeScreens.initEnvironment()

    private fun withAppearance(appearance: AppearanceSettings, block: () -> Unit) {
        val before = runBlocking { AppearanceSettingsRepository.settings() }
        runBlocking { AppearanceSettingsRepository.update(appearance) }
        try { block() } finally { runBlocking { AppearanceSettingsRepository.update(before) } }
    }

    private fun shot(name: String, appearance: AppearanceSettings, act: (io.github.mangi.eta.ui.components.Stage3TestPanel) -> Unit = {}) =
        withAppearance(appearance) {
            val result = DeviceModeScreens.capture(name, dark = appearance.themeMode == AppearanceThemeMode.DARK,
                deviceMode = false, act = act) {
                // 页面外再包一层按这组外观生成的主题，截图里按钮、开关就是选中的配色。
                AgentAppTheme(appearance, applyInterfaceScale = false, couiOverlayHost = false) {
                    DeviceModeScreens.SettingsProviders { AppearanceSettingsScreen(onBack = {}) }
                }
            }
            assertTrue("$name blank", result.ink > 300)
        }

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun themePresetsOnTheConversationScreen() {
        for (preset in io.github.mangi.eta.data.model.AppearanceThemePreset.entries) {
            for (dark in listOf(false, true)) {
                val appearance = AppearanceSettings(themePreset = preset, blurEnabled = false,
                    themeMode = if (dark) AppearanceThemeMode.DARK else AppearanceThemeMode.LIGHT)
                val name = "theme-" + preset.key + if (dark) "-dark" else "-light"
                val shot = DeviceModeScreens.capture(name, dark = dark, deviceMode = false, act = { panel ->
                    // 19 号方案：四套主题都连续显示整段对话（手记不再按问题分页）。
                    fun turnVisible(id: String) = panel.nodes().any { node ->
                        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == id }
                    }
                    val first = (DeviceModeScreens.sampleMessages.first() as io.github.mangi.eta.ui.model.UserMessageUi).content
                    val last = (DeviceModeScreens.sampleMessages[2] as io.github.mangi.eta.ui.model.UserMessageUi).content
                    assertTrue(turnVisible(first) && turnVisible(last))
                    fun bounds(tag: String) = panel.nodes().single { node ->
                        node.config.getOrNull(SemanticsProperties.TestTag) == tag
                    }.boundsInRoot
                    // The editor and the action buttons now share a single row.
                    val row = bounds("composer-tool-row")
                    val draft = bounds("composer-draft-field")
                    assertTrue(draft.center.y in row.top..row.bottom && draft.left > row.left && draft.right < row.right)
                }) {
                    AgentAppTheme(appearance, applyInterfaceScale = false, couiOverlayHost = false) {
                        DeviceModeScreens.Home(DeviceModeScreens.sampleMessages.toMutableList().apply {
                            add(1, io.github.mangi.eta.ui.model.ToolActivityMessageUi("weekly-notes", "read_file",
                                io.github.mangi.eta.ui.model.ToolActivityStatusUi.Success, "本周笔记.md"))
                        }, title = "本周工作进展")
                    }
                }
                assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
                assertTrue(name, shot.ink > 300)
                if (!dark) shot.assertPageGutter(name)
            }
        }
    }

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun eachConversationPresetKeepsAnEditableComposerAtDoubleTypeSize() {
        for (preset in io.github.mangi.eta.data.model.AppearanceThemePreset.entries) {
            for (dark in listOf(false, true)) {
                val name = "theme-" + preset.key + (if (dark) "-dark" else "-light") + "-font200"
                val appearance = AppearanceSettings(themePreset = preset, blurEnabled = false,
                    themeMode = if (dark) AppearanceThemeMode.DARK else AppearanceThemeMode.LIGHT)
                val shot = DeviceModeScreens.capture(name, dark = dark, fontScale = 2f, deviceMode = false,
                    act = { panel ->
                        val editor = panel.nodes().single { it.config.getOrNull(SemanticsProperties.TestTag) == "composer-draft-field" }
                        assertTrue(name, editor.boundsInRoot.width > 0 && editor.boundsInRoot.height > 0)
                    }) {
                    AgentAppTheme(appearance, applyInterfaceScale = false, couiOverlayHost = false) {
                        DeviceModeScreens.Home(DeviceModeScreens.sampleMessages, title = "本周工作进展")
                    }
                }
                assertEquals(name, android.view.PixelCopy.SUCCESS, shot.result)
                assertTrue(name, shot.ink > 300)
                shot.bitmap.recycle()
            }
        }
    }

    /** 30 号：外观页没有「界面主题」和玻璃强度了，强调色还在（浅色、200% 字号各截一张）。 */
    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun appearanceKeepsAccentButDropsThemesAndGlass() = withAppearance(AppearanceSettings()) {
        for ((name, scale) in listOf("appearance-30" to 1f, "appearance-30-font200" to 2f)) {
            val shot = DeviceModeScreens.capture(name, fontScale = scale, deviceMode = false, act = { panel ->
                panel.advance(30)
                val texts = panel.nodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text } }
                assertTrue("界面主题还在：$texts", texts.none { it == "界面主题" })
                assertTrue("玻璃强度还在：$texts", texts.none { "玻璃" in it })
                assertTrue("强调色色块不见了", panel.nodes().any { node ->
                    node.config.getOrNull(SemanticsProperties.Role) == androidx.compose.ui.semantics.Role.RadioButton
                })
            }) { DeviceModeScreens.SettingsProviders { AppearanceSettingsScreen(onBack = {}) } }
            assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
        }
    }

    @Test fun caramelDefault() = shot("colors-caramel-light", AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT))

    @Test fun oceanBlueWithAuroraGlow() = shot("colors-blue-light",
        AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT, accentColor = AppearanceAccentColor.BLUE, glowPalette = AppearanceGlowPalette.AURORA))

    @Test fun customPurpleDark() = shot("colors-custom-dark",
        AppearanceSettings(themeMode = AppearanceThemeMode.DARK, accentColor = AppearanceAccentColor.CUSTOM, customAccentArgb = 0xFF8E44AD))

    /** 点色块会存下来（界面上变成「已选」），点「自定义」打开取色小框。主线程上不等 DataStore（写入要回主线程跑）。 */
    @Test fun tappingASwatchSavesItAndCustomOpensThePicker() = withAppearance(AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
        DeviceModeScreens.capture("colors-custom-dialog", deviceMode = false, act = { panel ->
            fun find(label: String) = panel.nodes().firstOrNull { n ->
                n.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == label } == true
            }
            fun waitFor(label: String) {
                check(awaitFor(1_200, { find(label) != null }) { panel.advance(1) }) { "never saw $label" }
            }
            panel.click(find("Pine")!!)
            waitFor("Pine, selected")
            panel.click(find("Ocean")!!)
            waitFor("Ocean, selected")
            panel.click(find("Custom")!!)
            waitFor("Hue")
        }) { DeviceModeScreens.SettingsProviders { AppearanceSettingsScreen(onBack = {}) } }
        val saved = runBlocking { AppearanceSettingsRepository.settings() }
        assertEquals(AppearanceAccentColor.GREEN, saved.accentColor)
        assertEquals(AppearanceGlowPalette.OCEAN, saved.glowPalette)
    }

    /** 中文界面（用户看到的样子）。 */
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    @Test fun chineseCustomDark() = shot("colors-zh-dark",
        AppearanceSettings(themeMode = AppearanceThemeMode.DARK, accentColor = AppearanceAccentColor.CUSTOM, customAccentArgb = 0xFF8E44AD))

    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    @Test fun chineseBlueLight() = shot("colors-zh-light",
        AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT, accentColor = AppearanceAccentColor.BLUE))

    /** 每个截图先向主进程的流光观察器提供选色，再挂载局部主题和光效。 */
    @Test fun glowFollowsTheScheme() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val before = EtaGlow.stops
        val cases = listOf(
            "caramel" to AppearanceSettings(),
            "blue" to AppearanceSettings(accentColor = AppearanceAccentColor.BLUE),
            "custom" to AppearanceSettings(accentColor = AppearanceAccentColor.CUSTOM, customAccentArgb = 0xFF8E44AD),
            "aurora" to AppearanceSettings(accentColor = AppearanceAccentColor.BLUE, glowPalette = AppearanceGlowPalette.AURORA),
            "forest" to AppearanceSettings(glowPalette = AppearanceGlowPalette.FOREST),
        )
        try {
            cases.forEach { (name, base) ->
                val appearance = base.copy(themeMode = AppearanceThemeMode.DARK)
                runBlocking { EtaGlow.observe(flowOf(appearance), flowOf(EtaGlow.systemAccent(context))) }
                val result = DeviceModeScreens.capture("colors-glow-$name", dark = true, deviceMode = false) {
                    AgentAppTheme(appearance, applyInterfaceScale = false, couiOverlayHost = false) {
                        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()
                            .background(io.github.mangi.eta.ui.theme.EtaTheme.colors.canvas)) {
                            io.github.mangi.eta.agent.overlay.AgentOverlayGlow(io.github.mangi.eta.agent.overlay.AgentOverlayState.Initial,
                                io.github.mangi.eta.agent.overlay.ScreenCornerRadii(48f, 48f, 48f, 48f),
                                io.github.mangi.eta.data.model.AppearanceGlowIntensity.STANDARD)
                            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.Center),
                                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                                io.github.mangi.eta.ui.components.StatusRing(io.github.mangi.eta.ui.model.TaskVisualStatus.Running,
                                    size = 96.dp)
                                top.yukonga.miuix.kmp.basic.Text(name, color = io.github.mangi.eta.ui.theme.EtaTheme.colors.textSecondary,
                                    modifier = androidx.compose.ui.Modifier.padding(top = 16.dp))
                            }
                        }
                    }
                }
                assertTrue("$name blank", result.ink > 300)
                assertEquals(name, io.github.mangi.eta.ui.theme.EtaGlowPalettes.resolve(appearance,
                    io.github.mangi.eta.ui.theme.EtaGlow.systemAccent(context)), io.github.mangi.eta.ui.theme.EtaGlow.stops)
            }
        } finally {
            EtaGlow.set(before)
        }
    }
}
