package io.github.mangi.eta.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import io.github.mangi.eta.data.model.AppearanceAccentColor
import io.github.mangi.eta.data.model.AppearanceGlowPalette
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.ui.screens.settings.ColorSchemeChoices
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/** 2026111657：流光跟随主题色、流光预设、配色色块的存取。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class EtaGlowTest {
    private fun hue(color: Color) = FloatArray(3).also { ColorUtils.colorToHSL(color.toArgb(), it) }[0]
    private fun sat(color: Color) = FloatArray(3).also { ColorUtils.colorToHSL(color.toArgb(), it) }[1]
    private fun close(a: Color, b: Color, tolerance: Int = 4) {
        val x = a.toArgb(); val y = b.toArgb()
        listOf(16, 8, 0).forEach { shift ->
            assertTrue("$a vs $b", abs(((x shr shift) and 0xFF) - ((y shr shift) and 0xFF)) <= tolerance)
        }
    }

    @Test fun wallpaperChangeUpdatesOnlyPalettesThatFollowTheWallpaper() = kotlinx.coroutines.runBlocking {
        val before = EtaGlow.stops
        val appearance = MutableStateFlow(AppearanceSettings(monetEnabled = true))
        val seed = MutableStateFlow<Color?>(Color.Red)
        val observer = launch(start = CoroutineStart.UNDISPATCHED) { EtaGlow.observe(appearance, seed) }
        suspend fun awaitStops(expected: GlowStops) = withTimeout(5000) {
            while (EtaGlow.stops != expected) yield()
        }
        try {
            awaitStops(EtaGlowPalettes.fromSeed(Color.Red))
            seed.value = Color.Blue
            awaitStops(EtaGlowPalettes.fromSeed(Color.Blue))
            appearance.value = appearance.value.copy(glowPalette = AppearanceGlowPalette.FOREST)
            awaitStops(EtaGlowPalettes.FOREST)
            seed.value = Color.Green
            appearance.value = appearance.value.copy(glowPalette = AppearanceGlowPalette.FOLLOW_THEME)
            awaitStops(EtaGlowPalettes.fromSeed(Color.Green))
        } finally {
            observer.cancelAndJoin()
            EtaGlow.set(before)
        }
    }

    @Test fun caramelDefaultKeepsTheClassicCoralGlow() {
        assertEquals(EtaGlowPalettes.CORAL, EtaGlowPalettes.resolve(AppearanceSettings(), null))
        assertEquals(EtaGlowPalettes.CORAL, EtaGlowPalettes.resolve(AppearanceSettings(), Color(0xFF3355FF)))
    }

    @Test fun coralSeedReproducesTheCoralStops() {
        val derived = EtaGlowPalettes.fromSeed(Color(0xFFD97757))
        EtaGlowPalettes.CORAL.all.zip(derived.all).forEach { (expected, actual) -> close(expected, actual) }
    }

    @Test fun followThemeTakesTheHueOfPresetAndCustomAccents() {
        val blue = EtaGlowPalettes.resolve(AppearanceSettings(accentColor = AppearanceAccentColor.BLUE), null)
        blue.all.forEach { assertEquals(hue(Color(0xFF3482FF)), hue(it), 2f) }
        val custom = EtaGlowPalettes.resolve(AppearanceSettings(accentColor = AppearanceAccentColor.CUSTOM, customAccentArgb = 0xFF8E44AD), null)
        custom.all.forEach { assertEquals(hue(Color(0xFF8E44AD)), hue(it), 2f) }
        // 四档从浅到深。
        val lum = custom.all.map { FloatArray(3).also { a -> ColorUtils.colorToHSL(it.toArgb(), a) }[2] }
        assertEquals(lum.sortedDescending(), lum)
    }

    @Test fun wallpaperUsesTheSystemAccentAndFallsBackToCoral() {
        val wallpaper = AppearanceSettings(monetEnabled = true)
        assertEquals(EtaGlowPalettes.CORAL, EtaGlowPalettes.resolve(wallpaper, null))
        val green = EtaGlowPalettes.resolve(wallpaper, Color(0xFF2E7D32))
        assertEquals(hue(Color(0xFF2E7D32)), hue(green.main), 2f)
    }

    @Test fun glowPresetsOverrideTheTheme() {
        assertEquals(EtaGlowPalettes.OCEAN,
            EtaGlowPalettes.resolve(AppearanceSettings(accentColor = AppearanceAccentColor.GREEN, glowPalette = AppearanceGlowPalette.OCEAN), null))
        assertEquals(EtaGlowPalettes.CORAL,
            EtaGlowPalettes.resolve(AppearanceSettings(accentColor = AppearanceAccentColor.BLUE, glowPalette = AppearanceGlowPalette.CORAL), null))
        AppearanceGlowPalette.entries.forEach { assertEquals(it, AppearanceGlowPalette.fromPersistedValue(it.persistedValue)) }
        assertEquals(AppearanceGlowPalette.FOLLOW_THEME, AppearanceGlowPalette.fromPersistedValue("nope"))
    }

    @Test fun greyCustomColorKeepsAGreyGlow() {
        EtaGlowPalettes.fromSeed(Color(0xFF808080)).all.forEach { assertTrue(sat(it) < 0.2f) }
    }

    @Test fun auroraNamesFollowTheCurrentGlow() {
        try {
            EtaGlow.set(EtaGlowPalettes.OCEAN)
            assertEquals(EtaGlowPalettes.OCEAN.light, EtaAurora.honey)
            assertEquals(EtaGlowPalettes.OCEAN.deep, EtaAurora.lavender)
            assertEquals(5, io.github.mangi.eta.agent.overlay.EdgeLightColors.size)
            assertEquals(EtaGlowPalettes.OCEAN.light, io.github.mangi.eta.agent.overlay.EdgeLightColors.last())
        } finally {
            EtaGlow.set(EtaGlowPalettes.CORAL)
        }
    }

    @Test fun schemeSwatchesRoundTripThroughTheStoredFields() {
        ColorSchemeChoices.keys(wallpaperAvailable = true).forEach { key ->
            val applied = ColorSchemeChoices.apply(AppearanceSettings(monetEnabled = true, accentColor = AppearanceAccentColor.RED), key)
            assertEquals(key, ColorSchemeChoices.selectedKey(applied))
        }
        assertEquals(11, ColorSchemeChoices.keys(true).size)
        assertEquals(10, ColorSchemeChoices.keys(false).size)
        val caramel = ColorSchemeChoices.apply(AppearanceSettings(monetEnabled = true), ColorSchemeChoices.CARAMEL)
        assertTrue(!caramel.usesGeneratedAccent)
        val custom = ColorSchemeChoices.apply(AppearanceSettings(), ColorSchemeChoices.CUSTOM, 0xFF8E44AD)
        assertEquals(AppearanceAccentColor.CUSTOM, custom.accentColor)
        assertEquals(Color(0xFF8E44AD), custom.accentSeedColor())
        assertEquals(0xFF3482FFL, ColorSchemeChoices.parseHex("#3482ff"))
        assertEquals(0xFF3482FFL, ColorSchemeChoices.parseHex(" 3482FF "))
        assertNull(ColorSchemeChoices.parseHex("#3482F"))
        assertNull(ColorSchemeChoices.parseHex("#GG82FF"))
        assertEquals("#3482FF", ColorSchemeChoices.hex(0xFF3482FF))
    }

    @Test fun toastActionFollowsTheBrandHue() {
        val blue = lightEtaColors().withAccent(Color(0xFF3482FF), Color.LightGray, Color.Black)
        assertEquals(hue(Color(0xFF3482FF)), hue(blue.toastAction), 2f)
        close(Color(0xFFF2B8A2), lightEtaColors().toastAction, 12)
    }
}
