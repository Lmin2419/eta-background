package io.github.mangi.eta.ui.theme

import io.github.mangi.eta.data.model.AppearanceThemePreset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class EtaContrastTest {
    private fun contrast(a: Color, b: Color): Float {
        val high = maxOf(a.luminance(), b.luminance())
        val low = minOf(a.luminance(), b.luminance())
        return (high + .05f) / (low + .05f)
    }

    @Test fun allNeutralTextAndStatusTextRemainReadableOnTheirSurfaces() {
        for (preset in AppearanceThemePreset.entries) for (dark in listOf(false, true)) {
            val p = preset.colors(dark)
            for (bg in listOf(p.canvas, p.groupedCanvas, p.surface, p.surfaceRaised, p.surfaceSunken)) {
                for (border in listOf(p.highContrast().outline, p.highContrast().outlineStrong)) {
                    assertTrue("High contrast border on $bg for $preset", contrast(border, bg) >= 3f)
                }
                for (fg in listOf(p.textPrimary, p.textSecondary, p.textTertiary, p.accent, p.dangerText)) {
                    assertTrue("Text contrast dark=${p.isDark}: ${contrast(fg, bg)}", contrast(fg, bg) >= 4.5f)
                }
            }
            for ((fg, bg) in listOf(p.attentionText to p.attentionSoft, p.successText to p.successSoft,
                p.dangerText to p.dangerSoft, p.onAccent to p.accent, p.onAccentSoft to p.accentSoft,
                p.toastForeground to p.toastBackground, p.toastAction to p.toastBackground)) {
                assertTrue("$preset dark=$dark semantic text $fg on $bg: ${contrast(fg, bg)}", contrast(fg, bg) >= 4.5f)
            }
        }
    }

    @Test fun primaryButtonAndUserBubbleStayReadable() {
        for (dark in listOf(false, true)) {
            val p = AppearanceThemePreset.CLASSIC.colors(dark)
            assertTrue("onPrimaryButton dark=$dark", contrast(p.onPrimaryButton, p.primaryButton) >= 4.5f)
            assertTrue("bubble text dark=$dark", contrast(p.textPrimary, p.userBubble) >= 4.5f)
            // 主按钮要在内容底和外框底上都看得出形状。
            for (bg in listOf(p.canvas, p.groupedCanvas)) assertTrue("button on $bg", contrast(p.primaryButton, bg) >= 3f)
        }
    }

    @Test fun brandFillKeepsItsGlyphVisible() {
        for (preset in AppearanceThemePreset.entries) for (dark in listOf(false, true)) {
            val p = preset.colors(dark)
            assertTrue("onBrand on brand: ${contrast(p.onBrand, p.brand)}", contrast(p.onBrand, p.brand) >= 3f)
        }
    }

    @Test fun statusSymbolsDoNotDisappearOnBrightDarkThemeFills() {
        for (preset in AppearanceThemePreset.entries) for (dark in listOf(false, true)) {
            val p = preset.colors(dark)
            for (fill in listOf(p.attention, p.success, p.danger)) {
                assertTrue(contrast(p.statusGlyph, fill) >= 3f)
            }
        }
    }
}
