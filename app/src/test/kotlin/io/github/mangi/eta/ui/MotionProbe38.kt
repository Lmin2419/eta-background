package io.github.mangi.eta.ui

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import kotlin.math.abs

/** Call once per sampled frame. Pass real draw-layer alpha and clips when they differ from semantics. */
internal object MotionProbe38 {
    data class Ink(val id: String, val bounds: Rect, val clip: Rect, val alpha: Float = 1f)
    data class Frame(val ms: Long, val text: List<Ink>, val drawCount: Long, val loops: Set<String> = emptySet())

    /** Use laid out line rectangles, not an entire paragraph that includes empty lines and trailing padding. */
    fun lines(node: SemanticsNode, alpha: Float = 1f, clip: Rect = node.boundsInRoot): List<Ink> {
        val layouts = mutableListOf<TextLayoutResult>()
        val read = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action ?: return emptyList()
        if (!read(layouts)) return emptyList()
        return layouts.flatMapIndexed { index, layout ->
            (0 until layout.lineCount).mapNotNull { line ->
                val bounds = Rect(layout.getLineLeft(line), layout.getLineTop(line),
                    layout.getLineRight(line), layout.getLineBottom(line)).translate(node.positionInRoot)
                if (bounds.isEmpty) null else Ink("${node.id}/$index/$line", bounds, clip, alpha)
            }
        }
    }

    fun check(frame: Frame) {
        require(frame.drawCount >= 0 && frame.ms >= 0)
        check(frame.loops.size <= 1) { "multiple loops at ${frame.ms}ms: ${frame.loops}" }
        val visible = frame.text.filter {
            require(it.alpha in 0f..1f && it.bounds.isFinite && it.clip.isFinite)
            if (it.alpha > 0f) check(it.bounds.intersect(it.clip) == it.bounds) {
                "clipped ${it.id} at ${frame.ms}ms: ${it.bounds} in ${it.clip}"
            }
            it.alpha >= .1f
        }
        for (i in visible.indices) for (j in 0 until i) {
            val a = visible[i]
            val b = visible[j]
            check(!a.bounds.overlaps(b.bounds)) { "overlap ${a.id} / ${b.id} at ${frame.ms}ms" }
        }
    }

    /** Capture the draw counter in drawWithContent, never from a screenshot request. */
    fun settled(samples: List<Frame>, working: Boolean = false) {
        require(samples.size >= 2 && samples.zipWithNext().all { (a,b) -> b.ms > a.ms && b.drawCount >= a.drawCount })
        val first = samples.first()
        val last = samples.last()
        require(last.ms - first.ms >= 500)
        samples.forEach(::check)
        if (!working) check(last.drawCount == first.drawCount && samples.none { it.loops.isNotEmpty() }) {
            "idle repaint ${first.drawCount} -> ${last.drawCount}"
        }
    }

    fun returned(origin: Rect, end: Rect) {
        val drift = maxOf(abs(origin.left - end.left), abs(origin.top - end.top),
            abs(origin.right - end.right), abs(origin.bottom - end.bottom))
        check(drift <= 1f) { "return drift ${drift}px" }
    }
}
