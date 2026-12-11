package io.github.mangi.eta.ui.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.isSpecified
import io.github.mangi.eta.ui.components.Stage3TestPanel
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * 按苹果设计规范（23 号方案第 19 节定稿值）量当前屏幕：
 * - 字号：每段文字排出来的字号 / 行高要在字号表里（[SCALE]）；
 * - 对比度：字色和字下面的底色（从截图取）够不够 WCAG AA（小字 4.5，大字 3）；
 * - 可点区：能点的控件实际触摸范围至少 44 × 44dp；
 * - 截断：文字被省略号截断（行尾「…」）；
 * - 贴边：文字离屏幕左右边不到 16dp。
 *
 * 和 [FieldAlignmentProbe] 一样，页面巡检每一屏、每次弹出东西都量一遍；同一段文字、同一个控件只记第一次。
 */
internal class HigProbe(private val panel: () -> Stage3TestPanel) {
    data class TextHit(val where: String, val text: String, val size: Float, val line: Float, val weight: Int,
        val contrast: Float?, val need: Float, val fg: Int, val bg: Int, val ellipsized: Boolean,
        val left: Float, val right: Float, val width: Float, val disabled: Boolean, val placeholder: Boolean, val note: String)
    data class Target(val where: String, val label: String, val w: Float, val h: Float)

    val texts = mutableListOf<TextHit>()
    val targets = mutableListOf<Target>()
    private val seenText = mutableSetOf<String>()
    private val seenTarget = mutableSetOf<String>()

    fun measureVisible(where: String, labelOf: (SemanticsNode) -> String) {
        val roots = runCatching { panel().roots() }.getOrDefault(emptyList())
        for (root in roots) {
            runCatching { root.measureAndLayoutForTest() }
            val view = root.view
            if (view.width <= 0 || view.height <= 0) continue
            val density = view.resources.displayMetrics.density
            val image by lazy { Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) } }
            val nodes = uncovered(root.semanticsOwner.unmergedRootSemanticsNode)
            for ((n, flags) in nodes) {
                val (off, inField) = flags
                // 用没被裁过的位置判断：半截在屏幕外、或被滚动容器裁掉一部分的不量（滚动到别的屏会再量）。
                val pos = n.positionInRoot
                val w = n.size.width.toFloat(); val h = n.size.height.toFloat()
                val b = n.boundsInRoot
                val whole = pos.x >= -0.5f && pos.y >= -0.5f && pos.x + w <= view.width + 0.5f && pos.y + h <= view.height + 0.5f &&
                    kotlin.math.abs(b.width - w) <= 1f && kotlin.math.abs(b.height - h) <= 1f && w > 1f && h > 1f
                if (!whole) continue
                if (!off && n.config.getOrNull(SemanticsActions.OnClick) != null) target(n, where, labelOf(n), density)
                if (!n.config.contains(SemanticsProperties.EditableText)) layoutOf(n)?.let {
                    runCatching { text(n, it, where, image, density, view.width, off, inField) }
                }
            }
        }
    }

    /**
     * 只留看得见的节点：推入新页面后，上一页还在树里（左移 30%、被新页盖住），
     * 和 [PageCrawler] 的 mainNodes 一样，后画的整页底色或控件盖住了它的中心就不算。
     * 返回节点和（是否禁用、是否在输入框里）。
     */
    private fun uncovered(root: SemanticsNode): List<Pair<SemanticsNode, Pair<Boolean, Boolean>>> {
        val order = mutableListOf<SemanticsNode>()
        val flags = mutableListOf<Pair<Boolean, Boolean>>()
        val end = mutableListOf<Int>()
        fun visit(n: SemanticsNode, off: Boolean, inField: Boolean) {
            if (!n.layoutInfo.isPlaced) return
            val at = order.size
            val o = off || n.config.contains(SemanticsProperties.Disabled)
            order += n; flags += (o to inField); end += 0
            val field = inField || n.config.contains(SemanticsProperties.EditableText)
            n.children.forEach { visit(it, o, field) }
            end[at] = order.size
        }
        visit(root, false, false)
        if (order.isEmpty()) return emptyList()
        fun important(n: SemanticsNode) = n.config.getOrNull(SemanticsActions.OnClick) != null ||
            n.config.getOrNull(SemanticsActions.ScrollBy) != null || n.config.getOrNull(SemanticsProperties.Text) != null
        val screen = order[0].boundsInRoot.width * order[0].boundsInRoot.height
        fun opaquePage(n: SemanticsNode) = n.config.any { it.key.name == "BackgroundColor" } &&
            n.boundsInRoot.width * n.boundsInRoot.height >= screen * 0.5f
        val covers = order.indices.filter { (important(order[it]) || opaquePage(order[it])) && order[it].boundsInRoot.width > 0f }
        return order.indices.filter { i ->
            val c = order[i].boundsInRoot.center
            i == 0 || covers.none { j -> j >= end[i] && order[j].boundsInRoot.contains(c) }
        }.map { order[it] to flags[it] }
    }

    private fun target(n: SemanticsNode, where: String, label: String, density: Float) {
        val t = n.touchBoundsInRoot
        val w = t.width / density
        val h = t.height / density
        if (w + 0.5f >= 44f && h + 0.5f >= 44f) return
        if (!seenTarget.add("$label|${"%.0f".format(w)}x${"%.0f".format(h)}")) return
        targets += Target(where, label, w, h)
    }

    private fun text(n: SemanticsNode, layout: TextLayoutResult, where: String, image: Bitmap, density: Float, width: Int,
        disabled: Boolean, placeholder: Boolean) {
        val style = layout.layoutInput.style
        val value = layout.layoutInput.text.text.trim()
        if (value.isEmpty()) return
        val fontScale = layout.layoutInput.density.fontScale
        val size = if (style.fontSize.isSpecified) style.fontSize.value else 14f
        val line = if (style.lineHeight.isSpecified) style.lineHeight.value else 0f
        val weight = style.fontWeight?.weight ?: 400
        val key = "${value.take(40)}|$size|$weight"
        if (!seenText.add(key)) return
        val b = n.boundsInRoot
        if (size * fontScale > 60f) return // 头像里的大字之类，装饰，不算正文
        // 只看字真正画出来的那一块（第一行）：节点外面可能套了内边距，右对齐的字排版宽度也和节点不一样，
        // 所以按第一行的上下范围、在节点里从截图找字迹的左右边。
        val content = n.layoutInfo.coordinates.positionInRoot()
        val band = Rect(b.left, (content.y + layout.getLineTop(0)).coerceIn(b.top, b.bottom),
            b.right, (content.y + layout.getLineBottom(0)).coerceIn(b.top, b.bottom))
        if (band.height < 2f) return
        val lineRect = inkSpan(image, band) ?: band
        val (bg, bgShare) = ground(image, lineRect)
        var fg = 0
        var contrast: Float? = null
        var note = ""
        if (bgShare < 0.35f) note = "底色不单一（图片或渐变上）"
        else {
            val color = style.color
            val drawn = strongest(image, lineRect, bg)
            if (color.isSpecified) {
                fg = blend(color.toArgb(), bg)
                contrast = ratio(fg, bg)
                // 画出来比字色淡很多（外层半透明之类）：按画出来的算。
                if (drawn != null && ratio(drawn, bg) < contrast * 0.75f && ratio(drawn, bg) < 4.5f) {
                    note = "画出来比字色淡（${"%.2f".format(contrast)} → ${"%.2f".format(ratio(drawn, bg))}）"
                    fg = drawn; contrast = ratio(drawn, bg)
                }
            } else if (drawn != null) { fg = drawn; contrast = ratio(drawn, bg) }
            if (drawn == null) note = "截图里没看到字"
        }
        val px = size * fontScale
        val large = px >= 24f || (px >= 18.66f && weight >= 700)
        val last = layout.lineCount - 1
        val ellipsized = last >= 0 && layout.isLineEllipsized(last)
        texts += TextHit(where, value.replace('\n', ' ').take(40), size, line, weight, contrast, if (large) 3f else 4.5f, fg, bg,
            ellipsized, lineRect.left / density, (width - lineRect.right) / density, width / density, disabled, placeholder, note)
    }

    private fun layoutOf(n: SemanticsNode): TextLayoutResult? {
        val results = mutableListOf<TextLayoutResult>()
        runCatching { n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results) }
        return results.firstOrNull()
    }

    /** 在 [band] 里找和底色差得多的列，返回字迹左右边框起来的那一行（找不到返回 null）。 */
    private fun inkSpan(image: Bitmap, band: Rect): Rect? {
        val (bg, _) = ground(image, band)
        val x0 = band.left.toInt().coerceIn(0, image.width - 1); val x1 = band.right.toInt().coerceIn(0, image.width)
        val y0 = band.top.toInt().coerceIn(0, image.height - 1); val y1 = band.bottom.toInt().coerceIn(0, image.height)
        var left = -1; var right = -1
        for (x in x0 until x1) {
            var ink = false
            for (y in y0 until y1) if (ratio(image.getPixel(x, y) or 0xFF000000.toInt(), bg) > 1.4f) { ink = true; break }
            if (ink) { if (left < 0) left = x; right = x }
        }
        return if (left < 0) null else Rect(left.toFloat(), band.top, right + 1f, band.bottom)
    }

    /** 字行里出现最多的颜色（当底色）和它占的比例。 */
    private fun ground(image: Bitmap, r: Rect): Pair<Int, Float> {
        val counts = HashMap<Int, Int>()
        var total = 0
        forPixels(image, r) { c -> counts[c or 0xFF000000.toInt()] = (counts[c or 0xFF000000.toInt()] ?: 0) + 1; total++ }
        val top = counts.maxByOrNull { it.value } ?: return 0 to 0f
        return top.key to top.value.toFloat() / max(total, 1)
    }

    /** 字行里和底色反差最大的那批像素（去掉最极端的 2%，防止个别杂点）。 */
    private fun strongest(image: Bitmap, r: Rect, bg: Int): Int? {
        val inks = mutableListOf<Pair<Float, Int>>()
        forPixels(image, r) { c -> val cc = c or 0xFF000000.toInt(); if (cc != bg) inks += ratio(cc, bg) to cc }
        if (inks.size < 4) return null
        inks.sortByDescending { it.first }
        return inks[inks.size / 50].second
    }

    private inline fun forPixels(image: Bitmap, r: Rect, f: (Int) -> Unit) {
        val x0 = r.left.toInt().coerceIn(0, image.width - 1); val x1 = r.right.toInt().coerceIn(0, image.width)
        val y0 = r.top.toInt().coerceIn(0, image.height - 1); val y1 = r.bottom.toInt().coerceIn(0, image.height)
        for (y in y0 until y1) for (x in x0 until x1) f(image.getPixel(x, y))
    }

    fun report(): List<String> = buildList {
        texts.filter { offScale(it) }.forEach { add("  HIG 字号   ${it.size.fmt()}/${it.line.fmt()} w${it.weight}「${it.text}」（${it.where}）") }
        texts.filter { low(it) }.forEach {
            add("  HIG 对比   ${"%.2f".format(it.contrast)} < ${it.need.fmt()}  ${hex(it.fg)} 在 ${hex(it.bg)} 上「${it.text}」" +
                "（${it.where}${if (it.placeholder) "，占位字" else ""}）")
        }
        texts.filter { it.ellipsized && !it.disabled }.forEach { add("  HIG 截断   「${it.text}」 ${it.size.fmt()}sp（${it.where}）") }
        texts.filter { tight(it) }.forEach { add("  HIG 贴边   左 ${it.left.fmt()} 右 ${it.right.fmt()}dp「${it.text}」（${it.where}）") }
        targets.forEach { add("  HIG 可点区 ${it.w.fmt()} × ${it.h.fmt()}dp「${it.label}」（${it.where}）") }
        texts.filter { it.note.isNotEmpty() && it.note != "截图里没看到字" }.forEach { add("  HIG 备注   ${it.note}「${it.text}」（${it.where}）") }
    }

    companion object {
        /** 23 号第 19.1 节字号表：字号 → 允许的行高（0 = 没写行高也算对）。 */
        val SCALE: Map<Float, Set<Float>> = mapOf(
            44f to setOf(50f), 34f to setOf(41f), 28f to setOf(34f), 22f to setOf(28f), 20f to setOf(25f),
            // 17/20 + 12/13：顶栏两行标题（标题 + 副标题）压在 44dp 胶囊里，行高收紧，字号仍是 headline / caption。
            17f to setOf(22f, 26f, 20f), 16f to setOf(21f), 15f to setOf(20f), 13f to setOf(18f, 20f), 12f to setOf(16f, 13f), 11f to setOf(13f))

        fun offScale(t: TextHit): Boolean {
            val lines = SCALE[t.size] ?: return true
            return t.line != 0f && t.line !in lines
        }
        fun low(t: TextHit) = !t.disabled && t.contrast != null && t.contrast + 0.005f < t.need
        /** 屏幕宽的根（主窗口）里，文字离边不到 16dp。 */
        fun tight(t: TextHit) = (t.left < 15.5f || t.right < 15.5f) && t.left + t.right < t.width

        fun ratio(a: Int, b: Int): Float {
            val la = lum(a); val lb = lum(b)
            return ((max(la, lb) + 0.05) / (min(la, lb) + 0.05)).toFloat()
        }
        private fun lum(c: Int): Double {
            fun ch(v: Int): Double { val s = v / 255.0; return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4) }
            return 0.2126 * ch(c shr 16 and 0xff) + 0.7152 * ch(c shr 8 and 0xff) + 0.0722 * ch(c and 0xff)
        }
        fun blend(fg: Int, bg: Int): Int {
            val a = (fg ushr 24) / 255f
            fun mix(s: Int) = ((fg shr s and 0xff) * a + (bg shr s and 0xff) * (1 - a)).toInt().coerceIn(0, 255)
            return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
        }
        fun hex(c: Int) = "#%06X".format(c and 0xFFFFFF)
        private fun Float.fmt() = if (this % 1f == 0f) "%.0f".format(this) else "%.1f".format(this)
    }
}
