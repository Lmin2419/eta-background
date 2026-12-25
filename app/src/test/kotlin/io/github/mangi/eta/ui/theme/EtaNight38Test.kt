package io.github.mangi.eta.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EtaNight38Test {
    @Test fun labelsSurviveTheLightestControlFillOnASheet() {
        val c = darkEtaColors()
        val field = c.controlFill.compositeOver(c.surfaceRaised)
        for (ink in listOf(c.textPrimary, c.textSecondary, c.textTertiary, c.dangerText)) {
            assertTrue(ink != Color.White)
            assertTrue((ink.luminance() + .05f) / (field.luminance() + .05f) >= 4.5f)
        }
        assertTrue(c.barButtonFill.luminance() > c.canvas.luminance())
    }

    @Test fun disabledLabelsRemainLegibleOnFilledLightControls() {
        val c = lightEtaColors()
        for (background in listOf(c.groupedCanvas, c.surfaceSunken, c.canvas)) {
            val field = c.controlFill.compositeOver(background)
            for (ink in listOf(c.textPrimary, c.textSecondary, c.textTertiary)) {
                assertTrue((field.luminance() + .05f) / (ink.luminance() + .05f) >= 4.5f)
            }
        }
    }

    @Test fun dimOnlyDarkThumbnailsAndKeepMonogramsReadable() {
        assertEquals(0f, lightEtaColors().mediaShade.alpha)
        val c = darkEtaColors()
        assertEquals(0f, c.highContrast().mediaShade.alpha)
        assertTrue(c.mediaShade.alpha in .08f.. .15f)
        for (fill in EtaArtworkColors.MonogramPalette) {
            val dimmed = c.mediaShade.compositeOver(fill)
            assertTrue((c.textPrimary.luminance() + .05f) / (dimmed.luminance() + .05f) >= 4.5f)
        }
    }
}
