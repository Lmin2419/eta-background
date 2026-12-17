package io.github.mangi.eta.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.*
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.components.*
import io.github.mangi.eta.ui.screens.settings.*
import kotlinx.coroutines.launch

@Composable
internal fun AppearanceSettingsScreen(onBack: () -> Unit) {
    val appearance = LocalAppearanceSettings.current
    val scope = rememberCoroutineScope()
    fun update(transform: (AppearanceSettings) -> AppearanceSettings) { scope.launch { AppearanceSettingsRepository.update(transform) } }
    MiuixScaffoldPage(title = stringResource(R.string.appearance_title), onBack = onBack) {
        item(key = "appearance_color_title") { EtaPreferenceGroupTitle(stringResource(R.string.appearance_group_color)) }
        item(key = "appearance_color_card") {
            EtaPreferenceGroup(Modifier.padding(horizontal = 16.dp)) {
                // 30 号第 1 节：四套主题收成一套（2026121802），只留「配色」换强调色。
                AccentSchemeRow(appearance, ::update)
                EtaPreferenceDivider(hasLeading = false)
                GlowPaletteRow(appearance, ::update)
            }
        }
        item(key = "appearance_interface_title") { EtaPreferenceGroupTitle(stringResource(R.string.appearance_group_interface)) }
        item(key = "appearance_interface_card") {
            EtaPreferenceGroup(Modifier.padding(horizontal = 16.dp)) {
                // 玻璃强度一行随玻璃退役拿掉（30 号第 5 节）。
                EtaSwitchPreference(title = stringResource(R.string.appearance_runtime_glow), checked = appearance.runtimeGlowEnabled,
                    summary = stringResource(R.string.appearance_runtime_glow_summary),
                    onCheckedChange = { enabled -> update { it.copy(runtimeGlowEnabled = enabled) } })
                EtaPreferenceDivider(hasLeading = false)
                // 2026121702：流光亮在屏幕四周，还是只在最上沿一道光条。
                EtaOverlayDropdownPreference(title = stringResource(R.string.appearance_runtime_glow_shape),
                    items = listOf(stringResource(R.string.appearance_runtime_glow_shape_edge), stringResource(R.string.appearance_runtime_glow_shape_top)),
                    selectedIndex = appearance.runtimeGlowShape.ordinal, enabled = appearance.runtimeGlowEnabled,
                    onSelectedIndexChange = { n -> update { it.copy(runtimeGlowShape = io.github.mangi.eta.data.model.AppearanceGlowShape.entries[n]) } })
                EtaPreferenceDivider(hasLeading = false)
                EtaSwitchPreference(title = stringResource(R.string.appearance_swipe_dismiss), checked = appearance.swipeDismissEnabled,
                    onCheckedChange = { enabled -> update { it.copy(swipeDismissEnabled = enabled) } })
                EtaPreferenceDivider(hasLeading = false)
                EtaOverlayDropdownPreference(title = stringResource(R.string.appearance_theme_mode),
                    items = listOf(stringResource(R.string.appearance_theme_system), stringResource(R.string.appearance_theme_light), stringResource(R.string.appearance_theme_dark)),
                    selectedIndex = appearance.themeMode.ordinal, onSelectedIndexChange = { n -> update { it.copy(themeMode = AppearanceThemeMode.entries[n]) } })
            }
        }
    }
}
