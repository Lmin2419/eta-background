package io.github.mangi.eta.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.lerp
import io.github.mangi.eta.data.model.AppearanceThemeMode

/** 每个窗口独立，只有外观页能在保存前登记一次手动选择。这里不持有页面或图像。 */
internal val LocalEtaThemeShift = staticCompositionLocalOf<EtaThemeShift?> { null }

internal class EtaThemeShift {
    class Selection(val mode: AppearanceThemeMode, val reveal: Boolean)

    var pending: Selection? = null
    private var last: EtaColors? = null

    /** 先生成当帧调色板，再同时交给 Eta 和 Miuix。初次显示和局部预览覆盖直接使用目标色。 */
    @Composable
    fun palette(target: EtaColors, mode: AppearanceThemeMode, motion: EtaMotion): EtaColors {
        val instant = motion.reduceMotion || target.increasedContrast
        val from = remember(target.isDark, instant) {
            val choice = pending?.takeIf { it.mode == mode }
            if (instant || choice?.reveal == true || (choice == null && mode != AppearanceThemeMode.SYSTEM)) null
            else last?.takeUnless { it == target }
        }
        val shown = if (from == null) target else {
            val progress = remember(target.isDark) { Animatable(0f) }
            LaunchedEffect(progress, motion) {
                progress.animateTo(1f, tween(motion.themeFade, easing = motion.standard))
            }
            from.toward(target, progress.value)
        }
        SideEffect { last = shown }
        return shown
    }
}

/** 中途反向时从最后实际画出的颜色返回，不从上次的目标色重新起跑。 */
internal fun EtaColors.toward(target: EtaColors, amount: Float): EtaColors {
    if (amount <= 0f) return this
    if (amount >= 1f) return target
    return target.copy(
        canvas = lerp(canvas, target.canvas, amount),
        groupedCanvas = lerp(groupedCanvas, target.groupedCanvas, amount),
        surface = lerp(surface, target.surface, amount),
        surfaceRaised = lerp(surfaceRaised, target.surfaceRaised, amount),
        surfaceSunken = lerp(surfaceSunken, target.surfaceSunken, amount),
        outline = lerp(outline, target.outline, amount),
        outlineStrong = lerp(outlineStrong, target.outlineStrong, amount),
        textPrimary = lerp(textPrimary, target.textPrimary, amount),
        textSecondary = lerp(textSecondary, target.textSecondary, amount),
        textTertiary = lerp(textTertiary, target.textTertiary, amount),
        textQuiet = lerp(textQuiet, target.textQuiet, amount),
        scrim = lerp(scrim, target.scrim, amount),
        pressed = lerp(pressed, target.pressed, amount),
        accent = lerp(accent, target.accent, amount),
        onAccent = lerp(onAccent, target.onAccent, amount),
        accentSoft = lerp(accentSoft, target.accentSoft, amount),
        onAccentSoft = lerp(onAccentSoft, target.onAccentSoft, amount),
        attention = lerp(attention, target.attention, amount),
        attentionSoft = lerp(attentionSoft, target.attentionSoft, amount),
        success = lerp(success, target.success, amount),
        successSoft = lerp(successSoft, target.successSoft, amount),
        danger = lerp(danger, target.danger, amount),
        dangerSoft = lerp(dangerSoft, target.dangerSoft, amount),
        brand = lerp(brand, target.brand, amount),
        onBrand = lerp(onBrand, target.onBrand, amount),
        primaryButton = lerp(primaryButton, target.primaryButton, amount),
        onPrimaryButton = lerp(onPrimaryButton, target.onPrimaryButton, amount),
        userBubble = lerp(userBubble, target.userBubble, amount),
    )
}
