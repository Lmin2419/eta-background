package io.github.mangi.eta.ui.theme

import io.github.mangi.eta.data.model.AppearanceSettings
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import io.github.mangi.eta.data.model.AppearanceAccentColor

/** Source of truth: etax/design/30-pang-redesign.md §5（2026121802 起）。 */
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
    /** 30 号第 5 节：主按钮（发送、新对话、确认）是黑底白字；深色模式反过来。不跟主题色走。 */
    val primaryButton: Color = textPrimary,
    val onPrimaryButton: Color = canvas,
    /** 你发的消息气泡：和圆钮、选中行同一档暖灰（34 号第 3 节；原来的浅蓝灰在暖色页面里显得跳）。 */
    val userBubble: Color = surfaceSunken,
) {
    internal val mediaShade: Color get() = if (isDark && !increasedContrast) Color.Black.copy(alpha = .12f) else Color.Transparent
    internal val barButtonFill: Color get() = if (isDark) surfaceRaised else surfaceSunken
    val groupedPageBackground: Color get() = groupedCanvas
    /** 开关打开：和「完成」同一枚绿（34 号第 4 节），比系统默认的亮绿安静。 */
    val switchOn: Color get() = success
    val attentionText: Color get() = if (isDark) attention else Color(0xFF1F56B8)
    val successText: Color get() = if (isDark) success else Color(0xFF157A40)
    val dangerText: Color get() = if (isDark) Color(0xFFFFADA7) else danger
    val statusGlyph: Color get() = if (isDark) Color(0xFF15161A) else Color.White
    val running: Color get() = brand
    val runningSoft: Color get() = accentSoft
    val paused: Color get() = textSecondary
    val onStatus: Color get() = Color.White
    val toastBackground: Color get() = if (isDark) Color(0xFFF2F1EF) else Color(0xFF1F1F1F)
    val toastForeground: Color get() = if (isDark) Color(0xFF1A1A1A) else Color(0xFFF5F5F3)
    /** 提示条上的按钮字：跟着主色走（浅色主题里提示条是深底，用浅一档；深色主题反过来）。 */
    val toastAction: Color get() = brand.withHslLightness(if (isDark) 0.30f else 0.80f)
    val shadow: Color get() = Color(0xFF33251A)
    internal val shadowNear: Color get() = shadow.copy(alpha = .10f)
    internal val shadowFar: Color get() = shadow.copy(alpha = .09f)
    internal val surfaceEdge: Color get() = textPrimary.copy(alpha = if (isDark) .065f else .075f)
    /** 围着摄像头的灵动岛：和摄像头孔一样的纯黑，深浅色都不变，才能和孔连成一片。 */
    val island: Color get() = Color.Black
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
     * 搜索框和分段控件轨道的填充：主文字色 6%（深色 9%），半透明，叠在白底和外框暖灰底上都看得出形状。
     * surfaceSunken（#F0EFEC）和外框底（#F3F2EF）太近，放在外框底上会消失，所以这里不用它。
     */
    // A raised surface alone can be nearly identical to the translucent dark track.
    internal val segmentSelection: Color
        get() = if (isDark) textPrimary.copy(alpha = if (increasedContrast) .23f else .135f)
            .compositeOver(surfaceRaised) else surfaceRaised

    val controlFill: Color get() = if (isDark) Color(0x17F2F1EE) else Color(0x0F1A1A19)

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
    // 30 号第 5 节：内容底纯白，外框底（设置组外、分组页）暖灰 #F3F2EF，填充（胶囊、选中行、圆钮底）#F0EFEC。
    canvas = Color.White, groupedCanvas = Color(0xFFF3F2EF), surface = Color.White,
    surfaceRaised = Color.White, surfaceSunken = Color(0xFFF0EFEC),
    outline = Color(0xFFE9E8E4), outlineStrong = Color(0xFFD6D4CF),
    textPrimary = Color(0xFF1A1A19), textSecondary = Color(0xFF555450), textTertiary = Color(0xFF605F5C),
    // 弱文字在分组底叠加输入框填充或按压色后仍需可读。
    scrim = Color.Black.copy(alpha = 0.20f), pressed = Color.Black.copy(alpha = 0.06f),
    // 主色（主题色，可在「配色」里换）：文字可读的深珊瑚；「柔和主色」是中性填充，选中行不泛橘。
    accent = Color(0xFFAD4F2C), onAccent = Color.White,
    accentSoft = Color(0xFFF0EFEC), onAccentSoft = Color(0xFF1A1A19),
    // 「等你处理」是蓝色（30 号第 5 节的蓝点），不会和品牌橘混；文字用再深一档的 attentionText。
    attention = Color(0xFF2F6FDE), attentionSoft = Color(0xFFE6EEFB),
    success = Color(0xFF1E8E4E), successSoft = Color(0xFFE3F5EA),
    danger = Color(0xFFC62F2F), dangerSoft = Color(0xFFFDE8E8),
    textQuiet = Color(0xFFA3A29D), brand = Color(0xFFD97757), onBrand = Color.White,
    primaryButton = Color(0xFF1A1A19), onPrimaryButton = Color.White, userBubble = Color(0xFFF0EFEC),
)

fun darkEtaColors() = EtaColors(
    isDark = true,
    // 深色单独调过，不是浅色反过来：外框、内容、卡片、浮层逐级提亮，凹槽降到内容底以下。
    canvas = Color(0xFF1F1E1D), groupedCanvas = Color(0xFF161615), surface = Color(0xFF282725),
    surfaceRaised = Color(0xFF333230), surfaceSunken = Color(0xFF1B1A19),
    outline = Color(0xFF34332F), outlineStrong = Color(0xFF46443F),
    textPrimary = Color(0xFFF2F1EE), textSecondary = Color(0xFFCDCAC4), textTertiary = Color(0xFFBAB7B1),
    scrim = Color.Black.copy(alpha = 0.40f), pressed = Color.White.copy(alpha = 0.08f),
    accent = Color(0xFFE38D6F), onAccent = Color(0xFF2A1208),
    accentSoft = Color(0xFF2B2A28), onAccentSoft = Color(0xFFF2F1EE),
    attention = Color(0xFF8FB8FF), attentionSoft = Color(0xFF1D2A40),
    success = Color(0xFF5CD08A), successSoft = Color(0xFF13301F),
    danger = Color(0xFFFF7A7A), dangerSoft = Color(0xFF3A1717),
    textQuiet = Color(0xFF6F6D6A), brand = Color(0xFFE38D6F), onBrand = Color(0xFF2A1208),
    primaryButton = Color(0xFFF2F1EE), onPrimaryButton = Color(0xFF1A1A19), userBubble = Color(0xFF2F2E2B),
)

/** 主题色的种子：自定义时用自己挑的颜色。 */
internal fun AppearanceSettings.accentSeedColor(): Color =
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
