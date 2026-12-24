package io.github.mangi.eta.ui.components

import org.junit.Assert.*
import org.junit.Test

class GroupDragTest {
    private fun drag(origin: Float, vararg deltas: Float): List<Int> {
        val moves = mutableListOf<Int>()
        val drag = GroupDrag()
        drag.begin()
        deltas.forEach { drag.advance(it) }
        drag.finish(origin, listOf(20f, 88f, 456f, 540f), moves::add)
        assertFalse(drag.active)
        assertEquals(0f, drag.translation, 0f)
        return moves
    }

    @Test fun jumpsThreeActualGroupHeadersInBothDirections() {
        assertEquals(listOf(1, 1, 1), drag(20f, 520f))
        assertEquals(listOf(-1, -1, -1), drag(540f, -1000f))
    }

    @Test fun expandedContentAndDirectionReversalsDoNotCreatePhantomGroups() {
        assertEquals(listOf(1), drag(20f, 434f))
        assertEquals(listOf(-1), drag(456f, 250f, -620f))
        assertTrue(drag(88f, 500f, -500f).isEmpty())
    }

    @Test fun cancellationIgnoresLateScrolledPixels() {
        val drag = GroupDrag()
        drag.begin()
        drag.advance(1000f)
        drag.cancel()
        drag.advance(100f)
        drag.finish(0f, listOf(10f, 20f)) { fail("late drag") }
    }
}
