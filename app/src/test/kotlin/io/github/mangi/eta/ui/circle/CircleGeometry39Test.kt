package io.github.mangi.eta.ui.circle

import org.junit.Assert.*
import org.junit.Test

class CircleGeometry39Test {
    @Test fun fitSelectionStaysWithinTwoPixelsAcrossWindowShapes() {
        val source = CircleBox(100, 160, 301, 399)
        for ((w, h) in listOf(360f to 800f, 800f to 360f, 250f to 600f, 720f to 880f, 360f to 400f)) {
            val fit = CircleImageFit(480, 640, w, h)
            val stroke = listOf(
                CirclePoint(source.left.toFloat(), source.top.toFloat()),
                CirclePoint(source.right.toFloat(), source.top.toFloat()),
                CirclePoint(source.right.toFloat(), source.bottom.toFloat()),
                CirclePoint(source.left.toFloat(), source.bottom.toFloat()),
            ).map(fit::view)
            assertEquals(source, fit.selection(stroke, 8f, emptyList()))
            val resized = fit.resize(source, CircleCorner.BottomRight, fit.view(CirclePoint(330f, 450f)))
            assertEquals(source.copy(right = 330, bottom = 450), resized)
        }
    }

    @Test fun tapRequiresKnownRegionAndChoosesSmallestEnclosingOne() {
        val fit = CircleImageFit(480, 640, 360f, 800f)
        val tap = fit.view(CirclePoint(120f, 200f))
        val parent = CircleBox(10, 20, 400, 500)
        val child = CircleBox(100, 160, 301, 399)
        assertEquals(child, fit.selection(listOf(tap), 8f, listOf(parent, child)))
        assertNull(fit.selection(listOf(tap), 8f, emptyList()))
        assertNull(fit.selection(listOf(CirclePoint(10f, 10f)), 8f, listOf(parent)))
    }

    @Test fun noWholeImageOrOutOfRangeOrDegenerateSelection() {
        val fit = CircleImageFit(480, 640, 360f, 800f)
        assertFalse(fit.valid(CircleBox(0, 0, 480, 640)))
        assertFalse(fit.valid(CircleBox(-1, 0, 480, 300)))
        assertFalse(fit.valid(CircleBox(20, 20, 20, 30)))
        assertNull(fit.selection(listOf(CirclePoint(Float.NaN, 1f)), 8f, emptyList()))
        assertNull(fit.selection(listOf(fit.view(CirclePoint(0f, 0f)), fit.view(CirclePoint(480f, 640f))), 8f, emptyList()))
    }
}
