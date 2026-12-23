package io.github.mangi.eta.ui.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import io.github.mangi.eta.ui.components.Stage3TestPanel
import org.robolectric.Robolectric
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 输入框里单行文字是否在框里上下居中（2026-12-10 用户反馈：对话输入框只有一行时字偏上；2026121001 起页面巡检每页都量）。
 *
 * 做法：同一个输入框画两遍，一遍填「国国国」，一遍填看不见的零宽字符，两张图逐像素相减，剩下的就是
 * 字本身的笔画（不受图标、清除钮、下面列表变化干扰）。从字的中线逐行往上下看，整行和框里底色不一样了，
 * 就是看得见的框边（见 [box]）。字笔画的重心和框的中心比，减去同样字号、同样行高的文字在几何居中时本来
 * 就有的偏差（字体自身的上下留白不对称，见 [calibrate]），剩下的就是布局造成的偏差。占位文字同样量一遍
 * （清空 vs 零宽）。每次改字后都等画面停下来再画（底部面板滑上来、浮动标签移动都要几帧）。
 *
 * 框高超过行高 2.6 倍的是多行文本区（提示词、正文），字本来就该从顶上开始，只记录不判断。
 */
internal class FieldAlignmentProbe(private val panel: () -> Stage3TestPanel) {
    data class Raw(val where: String, val label: String, val kind: String, val inkCenter: Float, val inkTop: Int, val inkBottom: Int,
        val boxTop: Int, val boxBottom: Int, val lineHeight: Float, val style: TextStyle, val density: Density, val sample: String,
        val focused: Boolean, val floating: Boolean = false, val detail: String = "")

    data class Result(val raw: Raw, val offsetDp: Float, val boxDp: Float, val textArea: Boolean) {
        /** 浮动标签（Miuix TextField 带 label、有字时标签缩到上面）：有字时正文本来就在标签下面，不按居中判。 */
        val bad get() = !textArea && !(raw.floating && raw.kind == "输入") && abs(offsetDp) > TOLERANCE_DP
        fun line(): String {
            val verdict = when { textArea -> "多行区"; raw.floating && raw.kind == "输入" -> "浮标签"; bad -> "偏移"; else -> "居中" }
            val dir = if (offsetDp > 0) "偏下" else "偏上"
            return "  FIELD ${verdict.padEnd(4)} ${raw.kind} · ${raw.label} → 框高 %.1fdp，%s %.1fdp%s（%s）%s".format(
                boxDp, dir, abs(offsetDp), if (raw.focused) "，有光标" else "", raw.where, if (bad) " [${raw.detail}]" else "")
        }
    }

    val raws = mutableListOf<Raw>()
    val notes = mutableListOf<String>()
    private val done = mutableSetOf<String>()

    /** 量当前屏幕（主窗口 + 弹出窗口）里所有还没量过的、能输入的框。 */
    fun measureVisible(where: String, labelOf: (SemanticsNode) -> String) {
        val roots = runCatching { panel().roots() }.getOrDefault(emptyList())
        for (root in roots) {
            runCatching { root.measureAndLayoutForTest() }
            val view = (root as? ViewRootForTest)?.view ?: continue
            val menus = menus(root)
            for (node in editables(root, view.width, view.height)) {
                val label = labelOf(node)
                // 打开的菜单盖着它：只露出半行字，量不准。先不记，等菜单收起、完整露出来再量。
                if (menus.any { it.overlaps(node.boundsInRoot) }) continue
                if (!done.add(label)) continue
                runCatching { measureOne(root, view, node.id, label, where) }
                    .onFailure { notes += "  FIELD 跳过 $label：${it.toString().take(120)}" }
            }
        }
    }

    private fun menus(root: RootForTest): List<Rect> {
        val out = mutableListOf<Rect>()
        fun visit(n: SemanticsNode) {
            if (n.config.getOrNull(SemanticsProperties.TestTag) == io.github.mangi.eta.ui.components.coui.ETA_MENU_TAG) out += n.boundsInRoot
            n.children.forEach(::visit)
        }
        visit(root.semanticsOwner.unmergedRootSemanticsNode)
        return out
    }

    private fun editables(root: RootForTest, width: Int, height: Int): List<SemanticsNode> {
        val out = mutableListOf<SemanticsNode>()
        fun visit(n: SemanticsNode) {
            if (n.config.contains(SemanticsProperties.HideFromAccessibility) || !n.layoutInfo.isPlaced) return
            val b = n.boundsInRoot
            if (n.config.contains(SemanticsProperties.EditableText) && n.config.getOrNull(SemanticsActions.SetText) != null &&
                n.config.getOrNull(SemanticsProperties.Disabled) == null &&
                b.width > 40f && b.height > 8f && b.top >= 0f && b.bottom <= height - 1f && b.left >= 0f && b.right <= width.toFloat()) out += n
            n.children.forEach(::visit)
        }
        visit(root.semanticsOwner.unmergedRootSemanticsNode)
        return out
    }

    private fun find(root: RootForTest, id: Int): SemanticsNode? {
        fun visit(n: SemanticsNode): SemanticsNode? = if (n.id == id) n else n.children.firstNotNullOfOrNull(::visit)
        return visit(root.semanticsOwner.unmergedRootSemanticsNode)
    }

    private fun measureOne(root: RootForTest, view: android.view.View, id: Int, label: String, where: String) {
        val density = view.resources.displayMetrics.density
        fun node() = find(root, id)
        val original = node()?.config?.getOrNull(SemanticsProperties.EditableText)?.text ?: return
        // 等画面停下来：底部面板滑上来、浮动标签上下移动都要几帧，量到一半的位置会把字算偏。
        fun layoutKey(): List<Rect> {
            val out = mutableListOf<Rect>()
            fun visit(n: SemanticsNode) { out += n.boundsInRoot; n.children.forEach(::visit) }
            visit(root.semanticsOwner.unmergedRootSemanticsNode)
            return out
        }
        fun settle() {
            var last = layoutKey()
            var calm = 0
            repeat(60) {
                panel().advance(3)
                runCatching { root.measureAndLayoutForTest() }
                val now = layoutKey()
                calm = if (now == last) calm + 1 else 0
                last = now
                if (calm >= 2) return
            }
        }
        fun set(text: String) {
            node()?.config?.getOrNull(SemanticsActions.SetText)?.action?.invoke(AnnotatedString(text))
            panel().advance(10)
            runCatching { root.measureAndLayoutForTest() }
            settle()
        }
        settle()
        fun render(): Bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        // 按「字 + 位置」区分：别的输入框可能有一模一样的占位文字。
        fun texts(): Map<String, SemanticsNode> {
            val out = linkedMapOf<String, SemanticsNode>()
            fun visit(n: SemanticsNode) {
                if (n.config.contains(SemanticsProperties.HideFromAccessibility)) return
                if (!n.config.contains(SemanticsProperties.EditableText))
                    n.config.getOrNull(SemanticsProperties.Text)?.forEach { t ->
                        if (t.text.isNotBlank()) out.putIfAbsent("${t.text}@${n.boundsInRoot.top.roundToInt()},${n.boundsInRoot.left.roundToInt()}", n)
                    }
                n.children.forEach(::visit)
            }
            visit(root.semanticsOwner.unmergedRootSemanticsNode)
            return out
        }
        try {
            // 0. 先看是不是浮动标签：同一段标签文字，空框时在框中间，有字时换到上面（缩小）。
            //    EtaTextField 的标签缩上去时只留冒号、括号前面的名字，这种也算同一段。
            //    两份都得在这个框里（别的框可能有一模一样的占位文字），有字时那份在上面。
            //    位置要当场记下：SemanticsNode 的 boundsInRoot 读的是现在的布局，状态一变就跟着变。
            //    两次都和输入框自己的位置比：底部面板会随报错那行字变高变矮，整个框跟着上下挪，直接比绝对位置会认错。
            set(INVISIBLE)
            val filledTexts = texts().mapValues { it.value.boundsInRoot }
            val filledField = node()?.boundsInRoot ?: Rect.Zero
            set("")
            val emptyTexts = texts().mapValues { it.value.boundsInRoot }
            val emptyField = node()?.boundsInRoot ?: Rect.Zero
            val margin = 8 * density
            val floating = emptyTexts.any { (key, resting) ->
                resting.overlaps(emptyField.inflate(margin)) && filledTexts.any { (k, lifted) ->
                    sameLabel(resting = key.substringBefore('@'), lifted = k.substringBefore('@')) &&
                        lifted.overlaps(filledField.inflate(margin)) &&
                        lifted.center.y - filledField.center.y < resting.center.y - emptyField.center.y - 2 * density
                }
            }
            // 1. 输入的字
            for (sample in listOf("国国国", "888", "Ag")) {
                set(INVISIBLE)
                val blank = render()
                set(sample)
                val typed = render()
                try {
                    val n = node() ?: return
                    val region = n.boundsInRoot.inflate(2 * density)
                    // 零宽字符和汉字用的不是同一套字体度量，Miuix 输入框的高度会跟着差几 dp：只算有字那张图上
                    // 真有墨迹的像素（框底边挪动的那一条不算），框边也在有字那张图上找——用户看到的就是它。
                    val ink = ink(typed, blank, region, inkIn = typed, gapPx = (12 * density).roundToInt()) ?: continue
                    val layout = layoutOf(n) ?: continue
                    record(where, label, "输入", ink, typed, n.boundsInRoot, layout, density, n.config.getOrNull(SemanticsProperties.Focused) == true, floating)
                    break
                } finally { blank.recycle(); typed.recycle() }
            }
            // 2. 占位文字：清空时出现、填了零宽字符后消失的那段字
            set(INVISIBLE)
            val hidden = render()
            val withoutHint = texts()
            set("")
            val shown = render()
            try {
                val n = node() ?: return
                val region = n.boundsInRoot.inflate(8 * density)
                val hint = texts().filterKeys { it !in withoutHint }.values
                    .firstOrNull { it.boundsInRoot.overlaps(region) }
                // 只算「清空时才有墨迹」的像素：浮动标签填字后缩到上面的那一份不算进来。
                val ink = ink(shown, hidden, region, inkIn = shown, gapPx = (12 * density).roundToInt())
                val layout = hint?.let(::layoutOf)
                if (ink != null && layout != null)
                    record(where, label, "占位", ink, shown, n.boundsInRoot, layout, density, n.config.getOrNull(SemanticsProperties.Focused) == true, floating)
                else if (ink != null) notes += "  FIELD 无样式 占位 · $label（$where）：占位文字不是单行文字节点，没量"

            } finally { hidden.recycle(); shown.recycle() }
        } finally {
            set(original)
        }
    }

    private fun sameLabel(resting: String, lifted: String): Boolean = resting == lifted ||
        (lifted.isNotEmpty() && resting.startsWith(lifted) && resting.drop(lifted.length).trimStart().firstOrNull() in setOf('：', '（', ':', '('))

    private fun layoutOf(n: SemanticsNode): TextLayoutResult? {
        val results = mutableListOf<TextLayoutResult>()
        n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        return results.firstOrNull { it.layoutInput.text.isNotEmpty() && it.lineCount == 1 }
    }

    /** [image]：在这张图上从字旁边找框边。 */
    private fun record(where: String, label: String, kind: String, ink: Ink, image: Bitmap, bounds: Rect, layout: TextLayoutResult, density: Float,
        focused: Boolean, floating: Boolean = false): Pair<Int, Int>? {
        boxWhy = ""
        val box = box(image, ink, density, bounds) ?: run { notes += "  FIELD 无框   $kind · $label（$where）：字上下找不到框边（$boxWhy）"; return null }
        raws += Raw(where, label, kind, ink.center, ink.top, ink.bottom, box.first, box.second,
            layout.getLineBottom(0) - layout.getLineTop(0), layout.layoutInput.style, layout.layoutInput.density,
            layout.layoutInput.text.text, focused, floating, boxWhy)
        return box
    }

    private var boxWhy = ""

    class Ink(val center: Float, val top: Int, val bottom: Int, val left: Int, val right: Int)

    /**
     * 两张图在 [region] 里不一样的像素：按差值加权的重心和范围。给了 [inkIn] 时只算这张图在该处有墨迹
     * （和区域里最常见的底色差得多）的像素。
     */
    private fun ink(a: Bitmap, b: Bitmap, region: Rect, inkIn: Bitmap? = null, gapPx: Int = Int.MAX_VALUE): Ink? {
        val l = region.left.toInt().coerceAtLeast(0); val r = region.right.toInt().coerceAtMost(a.width - 1)
        val t = region.top.toInt().coerceAtLeast(0); val btm = region.bottom.toInt().coerceAtMost(a.height - 1)
        if (r <= l || btm <= t) return null
        val w = r - l + 1
        val rowA = IntArray(w); val rowB = IntArray(w); val rowI = IntArray(w)
        val ground = inkIn?.let { bmp ->
            val counts = HashMap<Int, Int>()
            for (y in t..btm step 2) { bmp.getPixels(rowI, 0, w, l, y, w, 1); for (i in 0 until w step 2) counts[rowI[i]] = (counts[rowI[i]] ?: 0) + 1 }
            counts.maxByOrNull { it.value }?.key
        }
        // 每个像素的差值（不算的记 0），先按列攒起来，找出字所在的那一段列。
        val weight = Array(btm - t + 1) { IntArray(w) }
        val column = IntArray(w)
        for (y in t..btm) {
            a.getPixels(rowA, 0, w, l, y, w, 1); b.getPixels(rowB, 0, w, l, y, w, 1)
            if (inkIn != null) inkIn.getPixels(rowI, 0, w, l, y, w, 1)
            for (i in 0 until w) {
                val d = dist(rowA[i], rowB[i])
                // 和底色差 70 以上才算字：30 号的浅灰框（#F0EFEC、玻璃 #E9E9E9）和白底只差 50–66，
                // 框在两张图里挪了一点时，白边不能当成字（字和框底至少差 250）。
                if (d > 40 && (ground == null || dist(rowI[i], ground) > 70)) { weight[y - t][i] = d; column[i]++ }
            }
        }
        // 输入框高度变了时，上下居中的尾部按钮也会跟着挪一点，两张图在按钮边上也不一样：
        // 有墨迹的列按空隙（超过 gapPx）分段，只取最左边那段——字从左边排起，按钮、图标在右边。
        var from = -1; var to = -1; var lastInk = -1
        for (i in 0 until w) {
            if (column[i] == 0) continue
            if (from < 0) from = i
            else if (i - lastInk > gapPx) break
            lastInk = i; to = i
        }
        if (from < 0) return null
        var sum = 0.0; var ySum = 0.0; var count = 0
        var top = Int.MAX_VALUE; var bottom = -1
        for (y in t..btm) for (i in from..to) {
            val d = weight[y - t][i]
            if (d == 0) continue
            sum += d; ySum += y * d.toDouble(); count++
            if (y < top) top = y; if (y > bottom) bottom = y
        }
        if (count < 12) return null
        return Ink((ySum / sum).toFloat(), top, bottom, l + from, l + to)
    }

    /**
     * 框边：从字的中线往上、往下逐行看，这一行（输入框横向范围内、避开字所在的几列）和框里底色一样的像素
     * 还占一半以上，就还在框里。按整行判断，不会被旁边的标签、清除钮、光标这类细东西挡住；浅灰框放在白底上
     * （颜色只差一点）也找得到。左右对称的圆角不影响中心。
     */
    private fun box(bmp: Bitmap, ink: Ink, density: Float, bounds: Rect): Pair<Int, Int>? {
        val y0 = ink.center.roundToInt().coerceIn(0, bmp.height - 1)
        val l = bounds.left.roundToInt().coerceAtLeast(1); val r = bounds.right.roundToInt().coerceAtMost(bmp.width - 2)
        val gap = (2 * density).roundToInt()
        val all = (l..r step 2).toList()
        val columns = all.filter { it < ink.left - gap || it > ink.right + gap }.takeIf { it.size >= 8 } ?: all
        if (columns.isEmpty()) { boxWhy = "输入框横向范围是空的"; return null }
        boxWhy = "横向 $l–$r 共 ${columns.size} 列"
        val ground = columns.groupingBy { bmp.getPixel(it, y0) }.eachCount().maxByOrNull { it.value }?.key ?: return null
        fun inside(y: Int) = columns.count { dist(bmp.getPixel(it, y), ground) <= 20 } * 2 >= columns.size
        if (!inside(y0)) { boxWhy = "字的中线上没有一种底色占一半以上"; return null }
        val reach = (90 * density).roundToInt()
        fun edge(dir: Int): Int? {
            for (i in 1..reach) {
                val y = y0 + dir * i
                if (y !in 0 until bmp.height) return null
                if (!inside(y)) return y - dir
            }
            return null
        }
        val top = edge(-1); val bottom = edge(1)
        val dp = { v: Int? -> v?.let { "%.1f".format((it - y0) / density) } ?: "—" }
        boxWhy = "$boxWhy，底色 #%06X，上沿 %sdp、下沿 %sdp（相对字中线），字 %.1f–%.1fdp".format(ground and 0xFFFFFF, dp(top), dp(bottom),
            (ink.top - y0) / density, (ink.bottom - y0) / density)
        if (top == null || bottom == null) return null
        return if (top < ink.top && bottom > ink.bottom) top to bottom else null
    }

    /** 算偏差：同样式的字在框里几何居中时，笔画重心本来就离框中心多远（每种样式画一次，缓存）。 */
    fun results(): List<Result> = raws.map { raw ->
        val bias = calibrate(raw.style, raw.density, raw.sample)
        val center = (raw.boxTop + raw.boxBottom) / 2f
        val px = raw.density.density
        val boxPx = (raw.boxBottom - raw.boxTop + 1).toFloat()
        Result(raw, (raw.inkCenter - center - bias) / px, boxPx / px, boxPx > raw.lineHeight * 2.6f)
    }

    companion object {
        const val TOLERANCE_DP = 1.5f
        private const val INVISIBLE = "​​​"
        private val cache = mutableMapOf<String, Float>()

        private fun dist(a: Int, b: Int) = abs((a shr 16 and 0xff) - (b shr 16 and 0xff)) +
            abs((a shr 8 and 0xff) - (b shr 8 and 0xff)) + abs((a and 0xff) - (b and 0xff))

        fun calibrate(style: TextStyle, density: Density, sample: String): Float = cache.getOrPut("$style|${density.density}|${density.fontScale}|$sample") {
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            var bounds = Rect.Zero
            val panel = Stage3TestPanel(controller.get()) {
                CompositionLocalProvider(LocalDensity provides density) {
                    Box(Modifier.fillMaxSize().background(Color.White)) {
                        androidx.compose.foundation.text.BasicText(sample, style = style.copy(color = Color.Black, background = Color.Unspecified),
                            modifier = Modifier.align(Alignment.Center).onGloballyPositioned { bounds = it.boundsInRoot() })
                    }
                }
            }
            try {
                panel.advance(5)
                val bmp = panel.bitmap()
                val white = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888).also { it.eraseColor(android.graphics.Color.WHITE) }
                try {
                    panel.draw(bmp)
                    val probe = FieldAlignmentProbe { panel }
                    val ink = probe.ink(bmp, white, bounds.inflate(4f)) ?: return@getOrPut 0f
                    ink.center - (bounds.top + bounds.bottom) / 2f + 0.5f
                } finally { bmp.recycle(); white.recycle() }
            } finally {
                panel.close(); controller.pause().stop().destroy()
            }
        }
    }
}
