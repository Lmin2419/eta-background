package io.github.mangi.eta.ui.screens.settings

import io.github.mangi.eta.ui.theme.EtaArtworkColors
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.AppearanceThemePreset
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaWindowDialog
import io.github.mangi.eta.ui.theme.EtaColors
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.resolveEtaColors
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val AppearanceThemePreset.label: Int
    get() = when (this) {
        AppearanceThemePreset.CLASSIC -> R.string.appearance_preset_classic
        AppearanceThemePreset.CELADON -> R.string.appearance_preset_celadon
        AppearanceThemePreset.TIDE -> R.string.appearance_preset_tide
        AppearanceThemePreset.MULBERRY -> R.string.appearance_preset_mulberry
    }

@Composable
internal fun ThemePresetPreference(
    appearance: AppearanceSettings,
    update: ((AppearanceSettings) -> AppearanceSettings) -> Unit,
    startAction: (@Composable () -> Unit)? = null,
) {
    var show by rememberSaveable { mutableStateOf(false) }
    val title = stringResource(R.string.appearance_preset_title)
    EtaArrowPreference(
        title = title, summary = stringResource(appearance.themePreset.label), startAction = startAction,
        endActions = { ThemeMiniature(EtaTheme.colors, appearance.themePreset, Modifier.size(60.dp, 38.dp)) },
        onClick = { show = true },
    )
    EtaWindowDialog(show = show, title = title, onDismissRequest = { show = false }) {
        ThemePresetGallery(appearance) { preset ->
            update { it.copy(themePreset = preset) }
            show = false
        }
    }
}

@Composable
internal fun ThemePresetGallery(appearance: AppearanceSettings, onSelect: (AppearanceThemePreset) -> Unit) {
    val dark = EtaTheme.colors.isDark
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.45f).dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= 250.dp && LocalDensity.current.fontScale < 1.6f) 2 else 1
        Column(Modifier.heightIn(max = maxHeight).verticalScroll(rememberScrollState()).selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (row in AppearanceThemePreset.entries.chunked(columns)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (preset in row) {
                        val selected = appearance.themePreset == preset
                        val colors = resolveEtaColors(appearance.copy(themePreset = preset), dark, MiuixTheme.colorScheme)
                        val shape = RoundedCornerShape(14.dp)
                        Column(Modifier.weight(1f).clip(shape).background(colors.surfaceRaised)
                            .border(if (selected) 2.dp else 1.dp, if (selected) EtaTheme.colors.accent else colors.outlineStrong, shape)
                            .selectable(selected, role = Role.RadioButton) { onSelect(preset) }
                            .padding(9.dp)) {
                            ThemeMiniature(colors, preset, Modifier.fillMaxWidth().height(54.dp))
                            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(preset.label), modifier = Modifier.weight(1f),
                                    style = EtaTheme.type.rowTitle, color = colors.textPrimary)
                                if (selected) Icon(Icons.Filled.Check, null, Modifier.size(18.dp), tint = colors.accent)
                            }
                            val description = when (preset) {
                                AppearanceThemePreset.CLASSIC -> R.string.theme_classic_layout
                                AppearanceThemePreset.CELADON -> R.string.theme_focus_layout
                                AppearanceThemePreset.TIDE -> R.string.theme_workspace_layout
                                AppearanceThemePreset.MULBERRY -> R.string.theme_journal_layout
                            }
                            Text(stringResource(description), color = colors.textSecondary, style = EtaTheme.type.footnote)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeMiniature(colors: EtaColors, preset: AppearanceThemePreset, modifier: Modifier) {
    val shape = RoundedCornerShape(8.dp)
    Canvas(modifier.clip(shape).background(colors.canvas).border(1.dp, colors.outline, shape)) {
        fun bar(x: Float, y: Float, w: Float, h: Float, fill: Color) {
            drawRoundRect(fill, Offset(size.width * x, size.height * y), Size(size.width * w, size.height * h),
                CornerRadius(size.height * h * 0.45f))
        }
        when (preset) {
            AppearanceThemePreset.CLASSIC -> {
                bar(.33f, .08f, .34f, .12f, colors.surfaceSunken)
                bar(.55f, .29f, .36f, .18f, colors.accentSoft)
                bar(.10f, .55f, .46f, .06f, colors.textSecondary)
                bar(.19f, .81f, .62f, .11f, colors.brand)
            }
            AppearanceThemePreset.CELADON -> {
                bar(.40f, .14f, .20f, .035f, colors.textSecondary)
                bar(.29f, .44f, .42f, .08f, colors.textPrimary)
                bar(.13f, .59f, .74f, .16f, colors.surfaceSunken)
                drawCircle(colors.textPrimary, size.height * .048f, Offset(size.width * .79f, size.height * .67f))
            }
            AppearanceThemePreset.TIDE -> {
                drawRect(EtaArtworkColors.boardHeader, Offset.Zero, Size(size.width, size.height * .41f))
                bar(.08f, .16f, .28f, .09f, Color.White)
                repeat(2) { i ->
                    val left = .06f + .46f * i
                    drawRect(colors.surfaceSunken, Offset(size.width * left, size.height * .48f),
                        Size(size.width * .42f, size.height * .43f))
                    bar(left + .035f, .55f, .27f, .05f, colors.textPrimary)
                    bar(left + .035f, .70f, .33f, .055f, colors.textSecondary)
                }
            }
            AppearanceThemePreset.MULBERRY -> {
                bar(.08f, .12f, .15f, .26f, colors.textPrimary)
                repeat(7) { day -> repeat(4) { week ->
                    drawCircle(colors.textSecondary, size.height * .018f,
                        Offset(size.width * (.38f + .077f * day), size.height * (.12f + .10f * week)))
                } }
                bar(.08f, .54f, .83f, .015f, colors.textSecondary)
                bar(.08f, .66f, .56f, .095f, colors.textPrimary)
                bar(.08f, .83f, .75f, .035f, colors.textSecondary)
            }
        }
    }
}
