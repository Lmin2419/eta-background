package io.github.mangi.eta.ui.theme

import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class NightLayers37Test {
    @Test fun sheetsLiftAndInsetsRecede() {
        val c = darkEtaColors()
        val layers = listOf(c.groupedCanvas, c.surfaceSunken, c.canvas, c.surface, c.surfaceRaised)
        assertTrue(layers.zipWithNext().all { (a, b) -> a.luminance() < b.luminance() })
        for (ink in listOf(c.textPrimary, c.textSecondary, c.textTertiary, c.accent, c.dangerText, c.successText, c.attentionText)) {
            for (background in layers) {
                assertTrue("$ink on $background", (ink.luminance() + .05f) / (background.luminance() + .05f) >= 4.5f)
            }
        }
    }
}
