package io.github.mangi.eta.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * 入口图标的底块配色（32 号方案第 3 节）：一个底色 + 一个同色相的深色图形，纯色、不加渐变和投影（25 号方案）。
 * 只用在「一屏只有几个入口」的地方：设置首页的分类、空状态。设置二级页里的行仍是灰色线条图标，保持安静。
 * 图形和底色的对比度都在 4.5 以上（[EtaHueTest]）。
 */
enum class EtaHue(private val lightSoft: Long, private val lightInk: Long, private val darkSoft: Long, private val darkInk: Long) {
    Coral(0xFFF9E8E1, 0xFFA94A29, 0xFF3A2720, 0xFFF0A587),
    Amber(0xFFF7EDD8, 0xFF85560A, 0xFF362B17, 0xFFE3B566),
    Green(0xFFE2F0E6, 0xFF2B6C40, 0xFF1F3325, 0xFF86CB9A),
    Teal(0xFFDEEFEE, 0xFF1D6967, 0xFF1B3332, 0xFF7CC7C4),
    Blue(0xFFE3ECF8, 0xFF2D5B9F, 0xFF202E42, 0xFF93B7EC),
    Violet(0xFFECE7F7, 0xFF6046A5, 0xFF2C2540, 0xFFBBA6F0),
    Rose(0xFFF8E5EC, 0xFF9F3861, 0xFF3B222C, 0xFFED9DBA),
    Slate(0xFFEAE9E5, 0xFF52514C, 0xFF32312E, 0xFFBDBBB5),
    ;

    fun soft(dark: Boolean): Color = Color(if (dark) darkSoft else lightSoft)
    fun ink(dark: Boolean): Color = Color(if (dark) darkInk else lightInk)

    val soft: Color @Composable get() = soft(EtaTheme.colors.isDark)
    val ink: Color @Composable get() = ink(EtaTheme.colors.isDark)
}
