package io.github.mangi.eta.agent.overlay

import io.github.mangi.eta.data.model.AppearanceGlowMark
import io.github.mangi.eta.data.model.AppearanceGlowShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026121702：顶部光条加回来；几何与旧设置的沿用。 */
class TopBarGlowTest {
    private val density = 3f
    private val width = 1080f

    @Test
    fun roundedScreenBarFadesInsideTheCornersAndIsFullInTheMiddle() {
        val radius = 120f
        assertEquals(0f, TopBarGeometry.envelope(0f, width, radius, density), 0f)
        assertEquals(0f, TopBarGeometry.envelope(width, width, radius, density), 0f)
        assertEquals(1f, TopBarGeometry.envelope(width / 2f, width, radius, density), 0f)
        // 过了圆角再走 28dp 才全亮。
        val full = radius + TopBarGeometry.FADE_PAST_CORNER_DP * density
        assertEquals(1f, TopBarGeometry.envelope(full, width, radius, density), 0f)
        assertTrue(TopBarGeometry.envelope(radius, width, radius, density) in 0.01f..0.99f)
    }

    @Test
    fun envelopeIsSymmetricAndRisesTowardTheMiddle() {
        val radius = 90f
        var last = -1f
        for (step in 0..54) {
            val x = step * 10f
            val left = TopBarGeometry.envelope(x, width, radius, density)
            val right = TopBarGeometry.envelope(width - x, width, radius, density)
            assertEquals(left, right, 1e-4f)
            assertTrue("x=$x", left >= last)
            last = left
        }
    }

    @Test
    fun barFollowsHalfOfEachCornerArc() {
        assertEquals(width / 2f - 60f, TopBarGeometry.halfSpan(width, 120f), 1e-3f)
        // 没有圆角：贴满整条顶边，两端各淡出一小段。
        assertEquals(width / 2f, TopBarGeometry.halfSpan(width, 0f), 0f)
        assertEquals(0f, TopBarGeometry.envelope(0f, width, 0f, density), 0f)
        assertTrue(TopBarGeometry.envelope(10f * density, width, 0f, density) in 0.01f..0.99f)
    }

    @Test
    fun earlierTopBarChoiceCarriesOverWhenTheShapeWasNeverSaved() {
        assertEquals(AppearanceGlowShape.EDGE, AppearanceGlowShape.fromPersistedValue(null))
        assertEquals(AppearanceGlowShape.EDGE, AppearanceGlowShape.fromPersistedValue(null, AppearanceGlowMark.CAMERA.persistedValue))
        assertEquals(AppearanceGlowShape.TOP_BAR, AppearanceGlowShape.fromPersistedValue(null, AppearanceGlowMark.TOP_BAR.persistedValue))
        // 存过新设置就以新设置为准。
        assertEquals(AppearanceGlowShape.EDGE, AppearanceGlowShape.fromPersistedValue("edge", AppearanceGlowMark.TOP_BAR.persistedValue))
        assertEquals(AppearanceGlowShape.TOP_BAR, AppearanceGlowShape.fromPersistedValue("top_bar"))
    }
}
