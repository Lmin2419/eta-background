package io.github.mangi.eta.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import io.github.mangi.eta.data.model.AppearanceAccentColor
import io.github.mangi.eta.data.model.AppearanceSettings
import top.yukonga.miuix.kmp.theme.Colors

internal val AppearanceSettings.usesGeneratedAccent: Boolean
    get() = monetEnabled || accentColor != AppearanceAccentColor.SYSTEM

internal fun resolveEtaColors(appearance: AppearanceSettings, isDark: Boolean, generated: Colors): EtaColors {
    var colors = appearance.themePreset.colors(isDark)
    if (appearance.usesGeneratedAccent) {
        colors = colors.withAccent(generated.primary, generated.primaryContainer,
            generated.onPrimaryContainer, generated.onPrimary)
    }
    // 纯黑背景（OLED）：2026111657 起不再只限「跟随壁纸」，任何配色在深色下都能开。
    return colors
}

/** Bridge legacy components onto the neutral Eta surfaces without changing their layout. */
internal fun EtaColors.toMiuixColors(base: Colors): Colors = base.copy(
    // 34 号第 4 节：Miuix 组件里的「主色」一律是墨色（深色里反白），珊瑚色只由页面自己用在链接、选中的勾和运行中。
    primary = primaryButton, onPrimary = onPrimaryButton,
    primaryVariant = primaryButton, onPrimaryVariant = onPrimaryButton,
    primaryContainer = surfaceSunken, onPrimaryContainer = textPrimary,
    disabledPrimary = surfaceSunken, disabledOnPrimary = textQuiet,
    disabledPrimaryButton = surfaceSunken, disabledOnPrimaryButton = textQuiet,
    disabledPrimarySlider = outlineStrong,
    secondary = outlineStrong, onSecondary = onStatus,
    secondaryVariant = surfaceSunken, onSecondaryVariant = textPrimary,
    disabledSecondary = surfaceSunken, disabledOnSecondary = textTertiary.copy(alpha = 0.38f),
    disabledSecondaryVariant = surfaceSunken, disabledOnSecondaryVariant = textPrimary.copy(alpha = 0.38f),
    secondaryContainer = surfaceSunken, onSecondaryContainer = textSecondary,
    secondaryContainerVariant = surfaceSunken, onSecondaryContainerVariant = textTertiary,
    tertiaryContainer = surfaceSunken, onTertiaryContainer = textPrimary,
    tertiaryContainerVariant = surfaceSunken,
    background = canvas, onBackground = textPrimary, onBackgroundVariant = textSecondary,
    surface = surface, onSurface = textPrimary, surfaceVariant = surfaceRaised,
    onSurfaceSecondary = textSecondary, onSurfaceVariantSummary = textSecondary,
    onSurfaceVariantActions = textTertiary, disabledOnSurface = textPrimary.copy(alpha = 0.38f),
    surfaceContainer = surface, onSurfaceContainer = textPrimary, onSurfaceContainerVariant = textTertiary,
    surfaceContainerHigh = surfaceRaised, onSurfaceContainerHigh = textSecondary,
    surfaceContainerHighest = surfaceSunken, onSurfaceContainerHighest = textPrimary,
    outline = outlineStrong, dividerLine = outline, windowDimming = scrim,
    error = danger, onError = statusGlyph, errorContainer = dangerSoft, onErrorContainer = dangerText,
    sliderKeyPoint = outlineStrong, sliderKeyPointForeground = primaryButton, sliderBackground = surfaceSunken,
)
