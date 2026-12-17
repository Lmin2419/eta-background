package io.github.mangi.eta.ui.theme

import androidx.compose.ui.graphics.Color

/** Brand artwork and hue swatches retain their identity in either appearance. */
internal object EtaArtworkColors {
    /** 角色字标底色：扁平纯色（2026121001 起去掉双色渐变），取原渐变的深端再压暗，白字对比度都在 4.6 以上（小字也够 AA）。 */
    val MonogramPalette = listOf(
        Color(0xFFAB4CBF),
        Color(0xFF6267DE),
        Color(0xFF347E93),
        Color(0xFFBD5634),
        Color(0xFF6C63C9),
        Color(0xFF3C8262),
    )

    /** PANG 爪印的珊瑚橘（扁平纯色，和桌面图标、ic_eta_mark 同色）。 */
    val Paw = Color(0xFFD97757)

    val CaramelSwatch = Color(0xFFD97757)
    val HueSweep = listOf(Color(0xFFFF4D4D), Color(0xFFFFC233), Color(0xFF5BD85B), Color(0xFF33C7FF),
        Color(0xFF6B6BFF), Color(0xFFE85BE8), Color(0xFFFF4D4D))
    val darkInk = Color(0xFF1A1A1A)
    val boardHeader = Color(0xFF14263A)
}
