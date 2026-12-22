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
internal fun AppearanceSettingsScreen(onBack: () -> Unit, onCalibrateIsland: () -> Unit = {}) {
    val appearance = LocalAppearanceSettings.current
    val scope = rememberCoroutineScope()
    fun update(transform: (AppearanceSettings) -> AppearanceSettings) { scope.launch { AppearanceSettingsRepository.update(transform) } }
    MiuixScaffoldPage(title = stringResource(R.string.appearance_title), onBack = onBack) {
        item(key = "appearance_color_title") { EtaPreferenceGroupTitle(stringResource(R.string.appearance_group_color)) }
        item(key = "appearance_color_card") {
            EtaPreferenceGroup(Modifier.padding(horizontal = 16.dp).padding(bottom = io.github.mangi.eta.ui.components.EtaPreferenceDefaults.GroupSpacing)) {
                // 30 号第 1 节：四套主题收成一套（2026121802），只留「配色」换强调色。
                AccentSchemeRow(appearance, ::update)
                EtaPreferenceDivider(hasLeading = false)
                GlowPaletteRow(appearance, ::update)
            }
        }
        // 运行提示（2026122105，用户要求）：手机任务、电脑任务在跑时的流光和进度显示放在一起选。
        item(key = "appearance_run_phone_title") { EtaPreferenceGroupTitle(stringResource(R.string.run_indicators_phone_group)) }
        item(key = "appearance_run_phone_card") {
            EtaPreferenceGroup(Modifier.padding(horizontal = 16.dp).padding(bottom = io.github.mangi.eta.ui.components.EtaPreferenceDefaults.GroupSpacing)) { PhoneRunIndicators(appearance, ::update) }
        }
        item(key = "appearance_run_desktop_title") { EtaPreferenceGroupTitle(stringResource(R.string.run_indicators_desktop_group)) }
        item(key = "appearance_run_desktop_card") {
            EtaPreferenceGroup(Modifier.padding(horizontal = 16.dp).padding(bottom = io.github.mangi.eta.ui.components.EtaPreferenceDefaults.GroupSpacing)) { DesktopRunIndicators(appearance) }
        }
        // 胶囊摆在哪（2026122206）：两种任务共用一个位置，所以单独一组。
        item(key = "appearance_capsule_title") { EtaPreferenceGroupTitle(stringResource(R.string.island_group)) }
        item(key = "appearance_capsule_card") {
            EtaPreferenceGroup(Modifier.padding(horizontal = 16.dp).padding(bottom = io.github.mangi.eta.ui.components.EtaPreferenceDefaults.GroupSpacing)) { CapsulePlacePreferences(onCalibrateIsland) }
        }
        item(key = "appearance_interface_title") { EtaPreferenceGroupTitle(stringResource(R.string.appearance_group_interface)) }
        item(key = "appearance_interface_card") {
            EtaPreferenceGroup(Modifier.padding(horizontal = 16.dp).padding(bottom = io.github.mangi.eta.ui.components.EtaPreferenceDefaults.GroupSpacing)) {
                // 玻璃强度一行随玻璃退役拿掉（30 号第 5 节）；流光开关和样式 2026122105 搬进上面的「运行提示」。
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
