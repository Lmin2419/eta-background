package io.github.mangi.eta.ui.theme

import androidx.compose.ui.graphics.Color
import io.github.mangi.eta.data.model.AppearanceThemePreset

internal fun AppearanceThemePreset.colors(dark: Boolean): EtaColors = when (this) {
    AppearanceThemePreset.CLASSIC -> if (dark) classicDark else classicLight
    AppearanceThemePreset.CELADON -> if (dark) celadonDark else celadonLight
    AppearanceThemePreset.TIDE -> if (dark) tideDark else tideLight
    AppearanceThemePreset.MULBERRY -> if (dark) mulberryDark else mulberryLight
}

private val classicLight = lightEtaColors()
private val classicDark = darkEtaColors()

private val celadonLight = classicLight.copy(
    canvas = Color(0xFFEFF5EF),
    surface = Color(0xFFF7FBF6),
    surfaceRaised = Color(0xFFFFFFFB),
    surfaceSunken = Color(0xFFE0EBE0),
    outline = Color(0xFFCDDACF),
    outlineStrong = Color(0xFFB0C4B6),
    textPrimary = Color(0xFF182B23),
    textSecondary = Color(0xFF3F594B),
    textTertiary = Color(0xFF506557),
    textQuiet = Color(0xFF546E61),
    accent = Color(0xFF276452),
    onAccent = Color(0xFFFFFFFF),
    accentSoft = Color(0xFFD6E9DC),
    onAccentSoft = Color(0xFF153D2C),
    brand = Color(0xFF34775F),
    onBrand = Color(0xFFFFFFFF),
)

private val celadonDark = classicDark.copy(
    canvas = Color(0xFF111E19),
    surface = Color(0xFF192920),
    surfaceRaised = Color(0xFF203429),
    surfaceSunken = Color(0xFF283C31),
    outline = Color(0xFF334B3D),
    outlineStrong = Color(0xFF486354),
    textPrimary = Color(0xFFE2F0E4),
    textSecondary = Color(0xFFB8CCBD),
    textTertiary = Color(0xFF9BAFA1),
    textQuiet = Color(0xFF91A898),
    accent = Color(0xFFA3DEC0),
    onAccent = Color(0xFF113625),
    accentSoft = Color(0xFF294936),
    onAccentSoft = Color(0xFFCDEDD8),
    brand = Color(0xFF91D5B3),
    onBrand = Color(0xFF123929),
)

private val tideLight = classicLight.copy(
    canvas = Color(0xFFEAF1F9),
    surface = Color(0xFFF5F9FF),
    surfaceRaised = Color(0xFFFEFFFF),
    surfaceSunken = Color(0xFFDCE8F4),
    outline = Color(0xFFC8D7E7),
    outlineStrong = Color(0xFFA7BACE),
    textPrimary = Color(0xFF16283E),
    textSecondary = Color(0xFF3C536D),
    textTertiary = Color(0xFF50657B),
    textQuiet = Color(0xFF556E85),
    accent = Color(0xFF24598C),
    onAccent = Color(0xFFFFFFFF),
    accentSoft = Color(0xFFD6E7F8),
    onAccentSoft = Color(0xFF123657),
    brand = Color(0xFF336BA6),
    onBrand = Color(0xFFFFFFFF),
)

private val tideDark = classicDark.copy(
    canvas = Color(0xFF101A29),
    surface = Color(0xFF172436),
    surfaceRaised = Color(0xFF1E3047),
    surfaceSunken = Color(0xFF26384F),
    outline = Color(0xFF35475D),
    outlineStrong = Color(0xFF506782),
    textPrimary = Color(0xFFE1EBF9),
    textSecondary = Color(0xFFB5C8DD),
    textTertiary = Color(0xFF9BAEC6),
    textQuiet = Color(0xFF93A6BE),
    accent = Color(0xFFA4CEFF),
    onAccent = Color(0xFF112D4C),
    accentSoft = Color(0xFF213E60),
    onAccentSoft = Color(0xFFD4E8FF),
    brand = Color(0xFF86BBF4),
    onBrand = Color(0xFF102C49),
)

private val mulberryLight = classicLight.copy(
    canvas = Color(0xFFF6EDF2),
    surface = Color(0xFFFCF5F8),
    surfaceRaised = Color(0xFFFFFCFD),
    surfaceSunken = Color(0xFFEFE0E8),
    outline = Color(0xFFDFCBD7),
    outlineStrong = Color(0xFFC7A8BA),
    textPrimary = Color(0xFF32212D),
    textSecondary = Color(0xFF604354),
    textTertiary = Color(0xFF725669),
    textQuiet = Color(0xFF75596A),
    accent = Color(0xFF813F65),
    onAccent = Color(0xFFFFFFFF),
    accentSoft = Color(0xFFF3DAE8),
    onAccentSoft = Color(0xFF50203E),
    brand = Color(0xFF965174),
    onBrand = Color(0xFFFFFFFF),
)

private val mulberryDark = classicDark.copy(
    canvas = Color(0xFF241922),
    surface = Color(0xFF30212C),
    surfaceRaised = Color(0xFF3B2936),
    surfaceSunken = Color(0xFF46313E),
    outline = Color(0xFF563E4E),
    outlineStrong = Color(0xFF705266),
    textPrimary = Color(0xFFF5E4EF),
    textSecondary = Color(0xFFD5BBCA),
    textTertiary = Color(0xFFB89DAF),
    textQuiet = Color(0xFFB094A6),
    accent = Color(0xFFF0AED2),
    onAccent = Color(0xFF452138),
    accentSoft = Color(0xFF573348),
    onAccentSoft = Color(0xFFFAD9EB),
    brand = Color(0xFFE69CC3),
    onBrand = Color(0xFF432038),
)
