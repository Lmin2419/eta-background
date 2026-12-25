package io.github.mangi.eta.ui.navigation

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class PageGrowth38Test {
    private val list = Rect(15f, 104f, 242f, 186f)
    private val page = Rect(0f, 0f, 250f, 600f)

    @Test fun positionsAreReversibleAtEveryFrame() {
        for (i in 0..1000) {
            val p = i / 1000f
            val bounds = PageGrowth.bounds(list, page, p)
            assertEquals(bounds, bounds.intersect(page))
            assertTrue(PageGrowth.same(bounds, PageGrowth.bounds(list, page, 1f - (1f - p))))
            assertEquals(0f, PageGrowth.title(p) * PageGrowth.content(p))
            assertTrue("missing title at $p", PageGrowth.title(p) + PageGrowth.content(p) >= .8f)
        }
        assertEquals(list, PageGrowth.bounds(list, page, -.1f))
        assertEquals(page, PageGrowth.bounds(list, page, 1.2f))
        assertEquals(0f, PageGrowth.bounds(list, page, .7f).left)
        assertEquals(list.top, PageGrowth.bounds(list, page, .1f).top)
    }

    @Test fun invalidOrRecycledOriginsAreRejected() {
        assertFalse(PageGrowth.usable(list.copy(left = -5f), page))
        assertFalse(PageGrowth.usable(Rect.Zero, page))
        assertFalse(PageGrowth.usable(list.copy(top = Float.NaN), page))
        assertFalse(PageGrowth.same(list, list.copy(top = 20f)))
    }

    @Test fun mediaDoesNotWarpItsCentre() {
        val middle = PageGrowth.bounds(list, page, .5f, media = true)
        assertEquals((list.center + page.center) / 2f, middle.center)
        assertEquals(0f, PageGrowth.corner(24f, 1f))
    }
}
