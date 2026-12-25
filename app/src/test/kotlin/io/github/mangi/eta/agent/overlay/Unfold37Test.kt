package io.github.mangi.eta.agent.overlay

import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import io.github.mangi.eta.ui.theme.EtaMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Unfold37Test {
    private val motion = EtaMotion()

    @Test fun rowsFollowEdgeAtAllDensitiesAndNeverLeave48Dp() {
        for (density in listOf(1f, 2.625f, 3f)) for (font in listOf(1f, 1.35f, 2f)) {
            val rows = listOf(4f, 20f * font, 48f, 48f, 52f, 44f * font).map { it * density }
            val body = rows.sum() + (14 + 12 * (rows.size - 1)) * density
            for (n in 0..1000) {
                val edge = body * CapsuleGrowth.height(n / 1000f)
                var top = 0f
                var ink = 0f
                for (row in rows) {
                    val fit = CapsuleGrowth.fit(edge, top, row)
                    if (CapsuleGrowth.opacity(fit) > 0f) {
                        assertTrue(ink <= top)
                        ink = top + row * fit
                        // 字在行正中，占行高四成：开始显的时候字的下沿最多差行高的 8%，那时还几乎全透明。
                        assertTrue(row * .7f * CapsuleGrowth.scale(fit) <= row * fit + row * .08f)
                    }
                    top += row + 12 * density
                }
                // 200% 字号的行更高，露出六成要的距离也更长。
                assertTrue(edge - ink <= (if (font > 1.35f) 68 else 48) * density)
            }
        }
    }

    @Test fun lastActionsFadeOnlyOnceBothRoundedBottomsFit() {
        for (density in listOf(1f, 2.625f, 3f)) for (height in listOf(48f, 80f)) {
            val bottom = (48f + height) * density
            val viewport = bottom + 16f * density
            for (n in 0..1000) {
                val edge = viewport * CapsuleGrowth.height(n / 1000f)
                val alpha = CapsuleGrowth.actionOpacity(edge, bottom, viewport)
                if (edge <= bottom) assertEquals(0f, alpha, 0f)
                else assertTrue(alpha in 0f..1f)
            }
            assertEquals(.5f, CapsuleGrowth.actionOpacity(bottom + 8f * density, bottom, viewport), .001f)
            assertEquals(1f, CapsuleGrowth.actionOpacity(viewport, bottom, viewport), 0f)
            // A short scrollable viewport must not leave offscreen actions transparent after opening.
            assertEquals(1f, CapsuleGrowth.actionOpacity(bottom / 2, bottom, bottom / 2), 0f)
        }
    }

    @Test fun titleAppearsOnlyOnceTheExistingLineClearsIt() {
        for (i in 0..1000) {
            val h = CapsuleGrowth.height(i / 1000f)
            if (motion.capsuleInk(h) > 0f) assertEquals(1f, motion.capsuleLineDown(h), 0f)
        }
    }

    @Test fun reversedSpringStartsWithinOnePixelNoBounce() {
        fun travel(from: Float, to: Float) = TargetBasedAnimation(
            motion.unfold<Float>(to > from), Float.VectorConverter, from, to)
        val opening = travel(0f, 1f)
        val turn = opening.getValueFromNanos(110_000_000L)
        val reverse = travel(turn, 0f)
        val first = reverse.getValueFromNanos(0)
        assertEquals(CapsuleGrowth.height(turn) * 2200, CapsuleGrowth.height(first) * 2200, 1f)
        assertEquals(CapsuleGrowth.width(turn) * 1080, CapsuleGrowth.width(first) * 1080, 1f)
        var previous = turn
        for (n in 0..120) {
            val now = reverse.getValueFromNanos(n * 8_000_000L)
            assertTrue(now in 0f..previous)
            previous = now
        }
        assertEquals(1f, CapsuleGrowth.width(.45f), 0f)
        assertEquals(0f, CapsuleGrowth.height(.15f), 0f)
    }

    @Test fun closingLeavesRoomForWindowLayoutWithoutClippingTheLastFrame() {
        // Reserve the rest of the 500ms outside-tap budget for dispatch and relayout.
        val close = TargetBasedAnimation(motion.capsuleFold(false), Float.VectorConverter, 1f, 0f)
        assertTrue("close took ${close.durationNanos}ns", close.durationNanos <= 300_000_000L)
        assertEquals(0f, close.getValueFromNanos(close.durationNanos), 0f)
        var previous = 1f
        for (i in 0..30) {
            val next = close.getValueFromNanos(i * 10_000_000L)
            assertTrue(next in 0f..previous)
            previous = next
        }
        val open = TargetBasedAnimation(motion.capsuleFold(true), Float.VectorConverter, 0f, 1f)
        assertTrue(open.getValueFromNanos(250_000_000L) in 0.87f..0.94f)
        val snap = TargetBasedAnimation(EtaMotion(true).capsuleFold(false), Float.VectorConverter, 1f, 0f)
        assertEquals(0L, snap.durationNanos)
    }

    @Test fun quickFlickWinsOverPosition() {
        val state = CapsuleDrag(false)
        state.move(10f, 200f)
        assertTrue(state.target(800f))
        state.move(170f, 200f)
        assertTrue(!state.target(-700f))
    }

    @Test fun slowDragAndHoldHaveNoInertia() {
        val state = CapsuleDrag(false)
        state.move(91f, 200f)
        repeat(60) { state.move(0f, 200f); assertEquals(.455f, state.value, .0001f) }
        assertTrue(!state.target(120f))
        state.move(30f, 200f)
        assertTrue(state.target(70f))
    }

    @Test fun reverseMidGestureDoesNotWaitForASpring() {
        val state = CapsuleDrag(true)
        state.move(-120f, 180f)
        assertTrue(!state.target(0f))
        state.move(50f, 180f)
        assertTrue(state.target(0f))
    }

    @Test fun aReversedSwipeChangesTheNeighbourWithoutChangingTheSelectedTask() {
        val pager = CapsulePager(listOf(OverlayTaskItem("a", "A"), OverlayTaskItem("b", "B"), OverlayTaskItem("c", "C")), 0)
        pager.move(-.48f)
        assertEquals("b", pager.adjacent.id)
        pager.move(.3f)
        assertEquals("c", pager.adjacent.id)
        pager.move(0f)
        assertEquals(0, pager.direction)
    }
}
