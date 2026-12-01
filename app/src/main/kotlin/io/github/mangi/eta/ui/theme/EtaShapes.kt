package io.github.mangi.eta.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.data.model.AppearanceThemePreset

object EtaShapes {
    val radiusXs = RoundedCornerShape(6.dp)
    val radiusSm = RoundedCornerShape(10.dp)
    val radiusMd = RoundedCornerShape(14.dp)
    val radiusLg = RoundedCornerShape(20.dp)
    val radiusXl = RoundedCornerShape(28.dp)
    val radiusFull = RoundedCornerShape(999.dp)
    /** 玻璃窗口、悬浮侧栏。 */
    val radiusWindow = RoundedCornerShape(36.dp)
    internal fun composerRadius(preset: AppearanceThemePreset) = when (preset) {
        AppearanceThemePreset.CLASSIC, AppearanceThemePreset.CELADON -> 28.dp
        AppearanceThemePreset.TIDE -> 14.dp
        AppearanceThemePreset.MULBERRY -> 10.dp
    }
    internal fun cardRadius(preset: AppearanceThemePreset) = when (preset) {
        AppearanceThemePreset.CLASSIC -> 24.dp
        AppearanceThemePreset.CELADON -> 20.dp
        AppearanceThemePreset.TIDE -> 14.dp
        AppearanceThemePreset.MULBERRY -> 8.dp
    }
    private val classicBubble = RoundedCornerShape(18.dp)
    private val tideBubble = RoundedCornerShape(10.dp)
    private val mulberryBubble = RoundedCornerShape(26.dp)
    internal fun messageBubble(preset: AppearanceThemePreset) = when (preset) {
        AppearanceThemePreset.CLASSIC -> classicBubble
        AppearanceThemePreset.CELADON -> userBubble
        AppearanceThemePreset.TIDE -> tideBubble
        AppearanceThemePreset.MULBERRY -> mulberryBubble
    }
    val userBubble = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 8.dp)
}
