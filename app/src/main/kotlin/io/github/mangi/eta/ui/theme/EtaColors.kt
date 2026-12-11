package io.github.mangi.eta.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import io.github.mangi.eta.data.model.AppearanceAccentColor

/** Source of truth: etax/design/01-design-language.md §2. */
@Immutable
data class EtaColors(
    val isDark: Boolean,
    val canvas: Color,
    val groupedCanvas: Color,
    val increasedContrast: Boolean = false,
    val surface: Color,
    val surfaceRaised: Color,
    val surfaceSunken: Color,
    val outline: Color,
    val outlineStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val scrim: Color,
    val pressed: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val onAccentSoft: Color,
    val attention: Color,
    val attentionSoft: Color,
    val success: Color,
    val successSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    /** 仅用于禁用状态。 */
    val textQuiet: Color = textTertiary,
    /** 图形填充（发送键、运行圈、上下文圆环、爪印）；上面不放文字。 */
    val brand: Color = accent,
    val onBrand: Color = onAccent,
) {
    val groupedPageBackground: Color get() = groupedCanvas
    val switchOn: Color get() = if (isDark) Color(0xFF30D158) else Color(0xFF34C759)
    val attentionText: Color get() = if (isDark) attention else Color(0xFF5A35C8)
    val successText: Color get() = if (isDark) success else Color(0xFF157A40)
    val dangerText: Color get() = danger
    val statusGlyph: Color get() = if (isDark) Color(0xFF15161A) else Color.White
    val running: Color get() = brand
    val runningSoft: Color get() = accentSoft
    val paused: Color get() = textSecondary
    val pausedSoft: Color get() = surfaceSunken
    val onStatus: Color get() = Color.White
    val toastBackground: Color get() = if (isDark) Color(0xFFF2F1EF) else Color(0xFF1F1F1F)
    val toastForeground: Color get() = if (isDark) Color(0xFF1A1A1A) else Color(0xFFF5F5F3)
    /** 提示条上的按钮字：跟着主色走（浅色主题里提示条是深底，用浅一档；深色主题反过来）。 */
    val toastAction: Color get() = brand.withHslLightness(if (isDark) 0.30f else 0.80f)
    val shadow: Color get() = Color(0xFF1A1612)
    val tileBlue: Color get() = Color(0xFF3B82F6)
    val tileCaramel: Color get() = Color(0xFFD27A2C)
    val tileViolet: Color get() = Color(0xFF8B5CF6)
    val tilePink: Color get() = Color(0xFFE0569B)
    val tileOrange: Color get() = Color(0xFFF08C00)
    val tileGreen: Color get() = Color(0xFF16A34A)
    val tileTeal: Color get() = Color(0xFF0EA5A4)
    val tileSlate: Color get() = Color(0xFF64748B)
    val aurora: EtaAurora get() = EtaAurora

    /**
     * 图标底块统一为中性底（阶段 10）：不再按分类铺彩色底，页面整体更安静。
     */
    fun tileBackground(@Suppress("UNUSED_PARAMETER") color: Color): Color = surfaceSunken

    /**
     * 苹果三级填充色（tertiarySystemFill：#767680 12%，深色 24%）。搜索框和分段控件轨道用它：
     * 半透明，叠在白卡和分组浅灰底上都看得出形状。surfaceSunken 与分组底同为 #F2F2F7，放在分组底上会消失。
     */
    val controlFill: Color get() = if (isDark) Color(0x3D767680) else Color(0x1F767680)

    /**
     * 图标只保留三种颜色：焦糖（默认）、绿色（与「正常/完成」相关）、石板灰（系统/次要）。
     * 其余分类色一律收拢到焦糖。深色模式提亮一些。
     */
    fun tileForeground(@Suppress("UNUSED_PARAMETER") color: Color): Color = textPrimary

    fun highContrast(): EtaColors = copy(
        increasedContrast = true,
        outline = textTertiary, outlineStrong = textSecondary,
        textSecondary = textPrimary, textTertiary = textPrimary,
    )

    fun withAccent(primary: Color, soft: Color, onSoft: Color, onPrimary: Color = onAccent): EtaColors =
        copy(accent = primary, accentSoft = soft, onAccentSoft = onSoft, onAccent = onPrimary,
            brand = primary, onBrand = onPrimary)
}

/**
 * 流光四色，只用于「AI 在干活」。阶段 12 起是同一色相的深浅；2026111657 起跟着「流光配色」走
 * （默认跟随主题色，焦糖主题下就是原来的珊瑚），见 [EtaGlow]。名字沿用最早的蜂蜜→薰衣草。
 */
object EtaAurora {
    val honey: Color get() = EtaGlow.stops.light
    val peach: Color get() = EtaGlow.stops.mid
    val rose: Color get() = EtaGlow.stops.main
    val lavender: Color get() = EtaGlow.stops.deep
    val stops get() = arrayOf(0f to honey, 0.35f to peach, 0.70f to rose, 1f to lavender)
    const val angleDegrees = 100f
}

fun lightEtaColors() = EtaColors(
    isDark = false,
    canvas = Color.White, groupedCanvas = Color(0xFFF2F2F7), surface = Color.White,
    surfaceRaised = Color.White, surfaceSunken = Color(0xFFF2F2F7),
    outline = Color(0xFFE5E5E5), outlineStrong = Color(0xFFD2D2D2),
    textPrimary = Color(0xFF1A1A1A), textSecondary = Color(0xFF55534F), textTertiary = Color(0xFF63615E),
    // 三级字 #63615E：在分组底上的搜索框（#767680 12% 叠 #F2F2F7 ≈ #E2E2E9）里占位字对比 4.8（原 #6B6966 只有 4.2）。
    scrim = Color.Black.copy(alpha = 0.40f), pressed = Color.Black.copy(alpha = 0.06f),
    // 主色是 Claude 式珊瑚色（文字可读的深一档）；「柔和主色」改为中性灰，选中行、Tonal 按钮不再泛橘。
    accent = Color(0xFFAD4F2C), onAccent = Color.White,
    accentSoft = Color(0xFFEEEEEE), onAccentSoft = Color(0xFF1A1A1A),
    // "Needs you" is violet so it never reads as the caramel accent.
    attention = Color(0xFF6D46DB), attentionSoft = Color(0xFFEFEAFF),
    success = Color(0xFF1E8E4E), successSoft = Color(0xFFE3F5EA),
    danger = Color(0xFFC62F2F), dangerSoft = Color(0xFFFDE8E8),
    textQuiet = Color(0xFF9E9B96), brand = Color(0xFFD97757), onBrand = Color.White,
)

fun darkEtaColors() = EtaColors(
    isDark = true,
    canvas = Color.Black, groupedCanvas = Color.Black, surface = Color(0xFF1C1C1E),
    surfaceRaised = Color(0xFF2C2C2E), surfaceSunken = Color(0xFF2C2C2E),
    outline = Color(0xFF38383A), outlineStrong = Color(0xFF48484A),
    textPrimary = Color(0xFFF0EFED), textSecondary = Color(0xFFBDBBB7), textTertiary = Color(0xFFACAAA6),
    scrim = Color.Black.copy(alpha = 0.56f), pressed = Color.White.copy(alpha = 0.08f),
    accent = Color(0xFFE38D6F), onAccent = Color(0xFF2A1208),
    accentSoft = Color(0xFF303030), onAccentSoft = Color(0xFFF0EFED),
    attention = Color(0xFFB8A2FF), attentionSoft = Color(0xFF2A2342),
    success = Color(0xFF5CD08A), successSoft = Color(0xFF13301F),
    danger = Color(0xFFFF7A7A), dangerSoft = Color(0xFF3A1717),
    textQuiet = Color(0xFF6F6D6A), brand = Color(0xFFE38D6F), onBrand = Color(0xFF2A1208),
)

/** 主题色的种子：自定义时用自己挑的颜色。 */
internal fun io.github.mangi.eta.data.model.AppearanceSettings.accentSeedColor(): Color =
    if (accentColor == AppearanceAccentColor.CUSTOM) Color(customAccentArgb.toInt()) else accentColor.seedColor()

/** 同色相换亮度（HSL）。 */
internal fun Color.withHslLightness(lightness: Float): Color {
    val hsl = EtaHsl.of(this)
    return EtaHsl.color(hsl[0], hsl[1], lightness)
}

/** Keep the existing user-selectable seed palette; the default brand is defined above. */
internal fun AppearanceAccentColor.seedColor(): Color = when (this) {
    AppearanceAccentColor.SYSTEM, AppearanceAccentColor.BLUE -> Color(0xFF3482FF)
    AppearanceAccentColor.PURPLE -> Color(0xFF6750A4)
    AppearanceAccentColor.PINK -> Color(0xFFB0006D)
    AppearanceAccentColor.RED -> Color(0xFFBA1A1A)
    AppearanceAccentColor.ORANGE -> Color(0xFFB65D00)
    AppearanceAccentColor.YELLOW -> Color(0xFF7D5700)
    AppearanceAccentColor.GREEN -> Color(0xFF006D3B)
    AppearanceAccentColor.TEAL -> Color(0xFF006A6A)
    AppearanceAccentColor.CUSTOM -> Color(0xFF3482FF)
}
