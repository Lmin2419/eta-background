package io.github.mangi.eta.ui

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertThrows
import org.junit.Test

class MotionProbe38Test {
    private val box = Rect(0f, 0f, 64f, 24f)
    private val a = MotionProbe38.Ink("a", box, box)
    private val start = MotionProbe38.Frame(0, listOf(a), 3)
    private fun bad(f: () -> Unit) { assertThrows(IllegalStateException::class.java, f) }

    @Test fun partialLine() = bad {
        MotionProbe38.check(start.copy(text = listOf(a.copy(clip = box.copy(bottom = 23f)))))
    }
    @Test fun actualIntersectionAtTenPercent() {
        fun checkAt(alpha: Float) = MotionProbe38.check(start.copy(text = listOf(a,a.copy(id = "b",alpha = alpha))))
        checkAt(.099f)
        bad { checkAt(.1f) }
    }
    @Test fun redrawWithoutPixelChange() {
        val idle = listOf(start, start.copy(ms = 500, drawCount = 4))
        bad { MotionProbe38.settled(idle) }
        MotionProbe38.settled(idle, working = true)
        MotionProbe38.settled(listOf(start,start.copy(ms = 500)))
    }
    @Test fun twoLoops() = bad { MotionProbe38.check(start.copy(loops = setOf("ring","paw"))) }
    @Test fun reversalChecksEveryEdge() {
        MotionProbe38.returned(box, box.copy(left = 1f))
        bad { MotionProbe38.returned(box, box.copy(right = 66f)) }
    }
}
