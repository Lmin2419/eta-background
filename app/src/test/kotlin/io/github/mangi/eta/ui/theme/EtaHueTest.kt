package io.github.mangi.eta.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/** 入口图标底块：图形在自己的底色上够清楚，底块在卡片底色上看得出来。 */
class EtaHueTest {
    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    @Test fun glyphsReadOnTheirTiles() {
        for (dark in listOf(false, true)) for (hue in EtaHue.entries) {
            val ratio = contrast(hue.ink(dark), hue.soft(dark))
            assertTrue("$hue dark=$dark $ratio", ratio >= 4.5f)
            val card = if (dark) darkEtaColors().surface else lightEtaColors().surface
            assertTrue("$hue dark=$dark tile vs card", contrast(hue.soft(dark), card) >= 1.08f)
        }
    }
}
