package io.github.mangi.eta.ui.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.isSpecified
import kotlin.math.roundToInt

internal enum class ScreenFault {
    TextOverlap, ControlOverlap, CoveredText, SystemArea, Clipped, Orphan, WrappedButton,
    SmallTarget, LowContrast, LightSurface, BlackText, UnnamedControl, DuplicateName,
}

internal data class ScreenIssue(val fault: ScreenFault, val label: String, val details: String)
internal data class ScreenAudit(val issues: List<ScreenIssue>, val readingOrder: List<String>)

private data class Region(
    val id: Int, val parents: Set<Int>, val control: Boolean, val label: String, val bounds: Rect, val emptyEditor: Boolean, val placeholder: Boolean,
)

// Compose keeps both heading sizes composed for a collapsing app bar. Skip layers with
// zero opacity, just as its accessibility delegate does. Fail loudly if the pinned UI library
// drops this internal accessor so an update cannot silently hide collisions.
private val transparent = SemanticsNode::class.java.methods.single {
    it.name.startsWith("isTransparent") && it.parameterCount == 0
}

private fun SemanticsNode.hidden() = !layoutInfo.isPlaced || config.contains(SemanticsProperties.HideFromAccessibility) ||
    transparent.invoke(this) == true

/** All coordinates are window pixels. Pass the actual cutout rectangles, including landscape side holes. */
internal fun auditScreen(
    root: ViewRootForTest,
    dark: Boolean,
    systemAreas: List<Rect>,
    width: Int = root.view.width,
    height: Int = root.view.height,
    density: Float = root.view.resources.displayMetrics.density,
): ScreenAudit {
    root.measureAndLayoutForTest()
    val window = Rect(0f, 0f, width.toFloat(), height.toFloat())
    val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val issues = linkedSetOf<ScreenIssue>()
    val reading = mutableListOf<String>()
    val regions = mutableListOf<Region>()

    fun Rect.contains(other: Rect) = left <= other.left && top <= other.top && right >= other.right && bottom >= other.bottom

    fun region(n: SemanticsNode, parents: Set<Int>, control: Boolean, label: String, bounds: Rect) {
        if (bounds.isEmpty) return
        if (systemAreas.any { it.overlaps(bounds) }) issues += ScreenIssue(ScreenFault.SystemArea, label, bounds.toString())
        val placeholder = n.config.getOrNull(SemanticsProperties.TestTag) == "shared-editor-placeholder"
        val emptyEditor = n.config.getOrNull(SemanticsProperties.EditableText)?.text == ""
        for (other in regions) {
            if (n.id == other.id || other.id in parents || n.id in other.parents) continue
            val intersection = bounds.intersect(other.bounds)
            // A shared edge can round out by one pixel on a non-integral display density.
            if (intersection.width <= 1f || intersection.height <= 1f) continue
            // A transparent, empty editor can sit directly over its hint while a shared editor moves
            // between pages. A filled field, two labels or even a partially covered hint still fails.
            if (emptyEditor && other.placeholder && bounds.contains(other.bounds) ||
                other.emptyEditor && placeholder && other.bounds.contains(bounds)) continue
            val fault = when {
                other.control && control -> ScreenFault.ControlOverlap
                !other.control && !control -> ScreenFault.TextOverlap
                else -> ScreenFault.CoveredText
            }
            issues += ScreenIssue(fault, label, "${other.label} $intersection")
        }
        regions += Region(n.id, parents, control, label, bounds, emptyEditor, placeholder)
    }

    fun paint(layout: TextLayoutResult, band: Rect, label: String) {
        val style = layout.layoutInput.style
        if (!style.color.isSpecified || band.width < 2 || band.height < 2) return
        // Sample across the line, not just one corner (a glyph or a rounded edge).
        val pixels = mutableMapOf<Int, Int>()
        for (y in 0..8) for (x in 0..16) {
            val argb = image.getPixel((band.left + x * (band.width - 1) / 16).toInt(),
                (band.top + y * (band.height - 1) / 8).toInt())
            pixels[argb] = (pixels[argb] ?: 0) + 1
        }
        val (bg, hits) = pixels.maxBy { it.value }
        if (hits < 54 || bg ushr 24 < 250) return // No single opaque surface under the text.
        val fg = HigProbe.blend(style.color.toArgb(), bg)
        val ratio = HigProbe.ratio(fg, bg)
        val size = if (style.fontSize.isSpecified) style.fontSize.value * layout.layoutInput.density.fontScale else 14f
        val large = size >= 24 || (size >= 18.66f && (style.fontWeight?.weight ?: 400) >= 700)
        val colors = "${HigProbe.hex(fg)} / ${HigProbe.hex(bg)}"
        if (ratio + 0.005f < (if (large) 3f else 4.5f)) {
            issues += ScreenIssue(ScreenFault.LowContrast, label, "$colors ${(ratio * 100).roundToInt() / 100f}")
        }
        if (dark && bg == -1) issues += ScreenIssue(ScreenFault.LightSurface, label, colors)
        if (dark && fg == android.graphics.Color.BLACK) issues += ScreenIssue(ScreenFault.BlackText, label, colors)
    }

    fun inspect(n: SemanticsNode, parents: Set<Int>, inButton: Boolean, disabled: Boolean, scroll: Rect?) {
        if (n.hidden()) return
        val bounds = n.boundsInRoot.intersect(window)
        val off = disabled || n.config.contains(SemanticsProperties.Disabled)
        val button = n.config.getOrNull(SemanticsProperties.Role) == Role.Button
        if (!bounds.isEmpty && !off && n.config.contains(SemanticsActions.OnClick)) {
            val name = n.spokenLabels().firstOrNull().orEmpty().take(60)
            region(n, parents, true, name, bounds)
            val target = n.touchBoundsInRoot
            val w = target.width / density
            val h = target.height / density
            if (w + 0.5f < 44 || h + 0.5f < 44) {
                issues += ScreenIssue(ScreenFault.SmallTarget, name, "${w.roundToInt()}×${h.roundToInt()}")
            }
        }
        if (!bounds.isEmpty) {
            val layouts = mutableListOf<TextLayoutResult>()
            n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            for (layout in layouts) {
                val value = layout.layoutInput.text.text
                if (value.isBlank() || layout.lineCount == 0) continue
                val label = value.replace('\n', ' ').trim().take(60)
                val start = n.layoutInfo.coordinates.positionInRoot()
                if (layout.lineCount > 1 && (button || inButton)) {
                    issues += ScreenIssue(ScreenFault.WrappedButton, label, "${layout.lineCount} lines")
                }
                if (layout.multiParagraph.didExceedMaxLines && !layout.isLineEllipsized(layout.lineCount - 1)) {
                    issues += ScreenIssue(ScreenFault.Clipped, label, "overflow")
                }
                var sampled = false
                for (line in 0 until layout.lineCount) {
                    val text = value.substring(layout.getLineStart(line), layout.getLineEnd(line, visibleEnd = true)).trim()
                    // Center/end alignment can retain the paragraph's wider max constraint after
                    // BasicText shrinks to its intrinsic width. The reported line width is unchanged.
                    val width = layout.getLineRight(line) - layout.getLineLeft(line)
                    val left = layout.getLineLeft(line).coerceIn(0f, (layout.size.width - width).coerceAtLeast(0f))
                    val box = Rect(start.x + left, start.y + layout.getLineTop(line),
                        start.x + left + width, start.y + layout.getLineBottom(line))
                    val visible = box.intersect(bounds)
                    if (visible.isEmpty || text.isEmpty()) continue
                    // A partially scrolled line is reachable. A fixed-height child clipping inside that viewport is not.
                    val expected = scroll?.let { box.intersect(it) } ?: box
                    if (expected.height - visible.height > 1f || expected.width - visible.width > 1f) {
                        issues += ScreenIssue(ScreenFault.Clipped, label, "$box → $visible")
                    }
                    if (layout.lineCount > 1 && text.codePointCount(0, text.length) == 1 &&
                        !layout.isLineEllipsized(line)) issues += ScreenIssue(ScreenFault.Orphan, label, text)
                    region(n, parents, false, label, visible)
                    if (!off && !sampled && visible.height >= box.height * 0.9f) {
                        paint(layout, visible, label)
                        sampled = true
                    }
                }
            }
        }
        val viewport = if (n.config.contains(SemanticsActions.ScrollBy)) bounds else scroll
        val path = parents + n.id
        n.children.forEach { inspect(it, path, button || inButton, off, viewport) }
    }

    // The merged tree reflects clearAndSetSemantics and merges a label with its icon button.
    fun speak(n: SemanticsNode) {
        if (n.hidden()) return
        if (!n.boundsInRoot.intersect(window).isEmpty) {
            val labels = n.spokenLabels()
            if (labels.isEmpty() && n.config.contains(SemanticsActions.OnClick) &&
                !n.config.contains(SemanticsProperties.EditableText)) {
                issues += ScreenIssue(ScreenFault.UnnamedControl, "", n.boundsInRoot.toString())
            }
            if (labels.distinct().size != labels.size) {
                issues += ScreenIssue(ScreenFault.DuplicateName, labels.first(), labels.joinToString())
            }
            if (labels.isNotEmpty()) reading += labels.joinToString(" ").take(100)
        }
        n.children.sortedBy { it.config.getOrNull(SemanticsProperties.TraversalIndex) ?: 0f }.forEach(::speak)
    }
    try {
        root.view.draw(Canvas(image))
        inspect(root.semanticsOwner.unmergedRootSemanticsNode, emptySet(), false, false, null)
        speak(root.semanticsOwner.rootSemanticsNode)
        return ScreenAudit(issues.toList(), reading)
    } finally {
        image.recycle()
    }
}

private fun SemanticsNode.spokenLabels(): List<String> = (
    config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
        config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
        listOfNotNull(config.getOrNull(SemanticsProperties.EditableText)?.text)
    ).map(String::trim).filter(String::isNotEmpty)
