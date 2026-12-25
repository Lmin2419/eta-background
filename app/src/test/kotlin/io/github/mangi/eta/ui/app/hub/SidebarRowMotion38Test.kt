package io.github.mangi.eta.ui.app.hub

import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.ui.unit.IntOffset
import io.github.mangi.eta.ui.theme.EtaMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SidebarRowMotion38Test {
    @Test fun onlyRecentRowsCrossingIntoPinnedLiftOnce() {
        val rows = SidebarRowMotion(EtaMotion())
        assertTrue(rows.newlyPinned(setOf("a", "b", "c"), setOf("old")).isEmpty())
        assertEquals(setOf("b"), rows.newlyPinned(setOf("c"), setOf("old", "b", "incoming")))
        assertTrue(rows.newlyPinned(setOf("c"), setOf("old", "b", "incoming")).isEmpty())
        assertTrue(rows.newlyPinned(setOf("b", "c"), setOf("old")).isEmpty())
        assertEquals(setOf("b", "c"), rows.newlyPinned(emptySet(), setOf("old", "b", "c")))
    }

    @Test fun insertionWaitsWhileDeletionAndPlacementStartTogether() {
        val motion = EtaMotion()
        val rows = SidebarRowMotion(motion)
        val enter = TargetBasedAnimation(checkNotNull(rows.enter), Float.VectorConverter, 0f, 1f)
        val exit = TargetBasedAnimation(checkNotNull(rows.exit), Float.VectorConverter, 1f, 0f)
        val wait = motion.micro * 1_000_000L
        val placement = TargetBasedAnimation(checkNotNull(rows.placement), IntOffset.VectorConverter, IntOffset(0, 88), IntOffset.Zero)
        assertTrue(placement.getValueFromNanos(wait / 2).y in 1..87)
        assertEquals(0f, enter.getValueFromNanos(wait / 2), 0f)
        assertTrue(exit.getValueFromNanos(wait / 2) < 1f)
        assertTrue(enter.getValueFromNanos(wait * 2) > 0f)
        assertEquals(1f, enter.getValueFromNanos(wait * 4), 0f)
    }

    @Test fun reducedMotionDoesNotKeepTransitionsOrPinHighlights() {
        val rows = SidebarRowMotion(EtaMotion(reduceMotion = true))
        assertNull(rows.enter)
        assertNull(rows.exit)
        assertNull(rows.placement)
        rows.newlyPinned(setOf("a"), emptySet())
        assertTrue(rows.newlyPinned(emptySet(), setOf("a")).isEmpty())
    }
}
