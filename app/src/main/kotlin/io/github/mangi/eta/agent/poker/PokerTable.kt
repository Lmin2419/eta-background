package io.github.mangi.eta.agent.poker

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** 某个点有多像墨迹，0 到 1。用自己的接口而不是函数类型：一帧要问几十万次，装箱会占掉二十多兆内存。 */
internal fun interface Ink { operator fun invoke(x: Int, y: Int): Float }

/** 一帧牌桌画面。[scale] = 屏幕密度 / 160，游戏里的尺寸都按它放大。 */
internal class TableFrame(val width: Int, val height: Int, val scale: Float, val pixels: IntArray, val desk: Desk = Desk()) {
    /** 找牌时打草稿用的两块地方。连着看很多帧时传同一份进来，不用每帧要一次。 */
    class Desk {
        var seen = BooleanArray(0)
            private set
        var queue = IntArray(0)
            private set

        fun clear(size: Int) {
            if (seen.size != size) { seen = BooleanArray(size); queue = IntArray(size) } else seen.fill(false)
        }
    }

    fun red(x: Int, y: Int) = pixels[y * width + x] shr 16 and 255
    fun green(x: Int, y: Int) = pixels[y * width + x] shr 8 and 255
    fun blue(x: Int, y: Int) = pixels[y * width + x] and 255
    fun low(x: Int, y: Int): Int { val p = pixels[y * width + x]; return min(p shr 16 and 255, min(p shr 8 and 255, p and 255)) }
}

internal data class TableBox(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    val centerX get() = (left + right) / 2
    val centerY get() = (top + bottom) / 2
}

/** 从画面里认出来的牌桌。认不准的数字是 null，由打法那边按保守的来。 */
internal data class PokerTable(
    val hole: List<Card>,
    val board: List<Card>,
    /** 三个动作按钮全亮，轮到自己。 */
    val myTurn: Boolean,
    val fold: TableBox?,
    val call: TableBox?,
    val raise: TableBox?,
    /** 一手打完，只剩一个「下一手」大按钮。 */
    val nextHand: TableBox?,
    /** 0 = 可以过牌。 */
    val toCall: Int?,
    val raiseTo: Int?,
    val pot: Int?,
    val stack: Int?,
    /** 桌上还没弃牌的对手；数不出来是 null。 */
    val opponents: Int?,
    /** 桌上有公共牌但没认全（正在翻，或挡住了）。 */
    val boardUnsure: Boolean = false,
) {
    /** 画面确实是牌桌（不是菜单、设置或弹窗）。 */
    val onTable get() = fold != null || nextHand != null || pot != null || hole.isNotEmpty()
}

/** 只认 PokerTH 2.1.x 竖屏牌桌。纯计算，不碰安卓接口，单测可以直接喂画面。 */
internal object PokerTableReader {
    private const val WHITE = 226
    /** 牌背那圈白边只有两三个像素宽，压缩后会发灰，放宽一些才不断开。 */
    private const val RIM = 190
    private const val CARD_LIMIT = 0.20
    private const val DIGIT_LIMIT = 0.24

    fun read(frame: TableFrame): PokerTable {
        val buttons = buttons(frame)
        val cards = cards(frame)
        val (holeBoxes, boardBoxes) = split(frame, cards)
        val hole = holeBoxes.mapNotNull { card(frame, it) }
        val board = boardBoxes.mapNotNull { card(frame, it) }
        val live = buttons.fold != null && buttons.fold.lit
        val callLabel = buttons.call?.takeIf { live && it.lit }?.let { label(frame, it.box) }
        val raiseLabel = buttons.raise?.takeIf { live && it.lit }?.let { label(frame, it.box) }
        val known = board.takeIf { it.size == boardBoxes.size && it.size in 3..5 }.orEmpty()
        return PokerTable(
            hole = hole.takeIf { it.size == 2 && holeBoxes.size == 2 }.orEmpty(),
            board = known,
            myTurn = live,
            fold = buttons.fold?.box,
            call = buttons.call?.takeIf { it.lit }?.box,
            raise = buttons.raise?.takeIf { it.lit }?.box,
            nextHand = buttons.next,
            toCall = callLabel?.let { if (it.lines == 1) 0 else it.amount },
            raiseTo = raiseLabel?.amount,
            pot = pot(frame),
            stack = holeBoxes.takeIf { it.size == 2 }?.let { stack(frame, it) },
            opponents = opponents(frame),
            boardUnsure = known.isEmpty() && cards.any { it !in holeBoxes },
        )
    }

    // ---- 牌 ----

    /** 翻开的牌：白底，字只占一小块。 */
    fun cards(frame: TableFrame): List<TableBox> = blocks(frame, WHITE) { _, filled -> filled >= 0.55 }

    /** 还没弃牌的对手：满桌数亮着的牌背（白边里是红条纹），两张算一个人。弃了会变暗，白边就没了。 */
    private fun opponents(frame: TableFrame): Int? {
        val backs = blocks(frame, RIM) { box, _ ->
            var red = 0
            var all = 0
            for (y in box.top until box.bottom step 2) for (x in box.left until box.right step 2) {
                all++
                if (frame.red(x, y) > 130 && frame.green(x, y) < 120 && frame.blue(x, y) < 120) red++
            }
            red > all * 0.2
        }
        return backs.size.takeIf { it > 0 }?.let { (it + 1) / 2 }
    }

    /** 找白色圆角竖长方块。起点隔行隔列找（最细的白边也有两个像素），找到以后逐点铺开。 */
    private fun blocks(frame: TableFrame, white: Int, wanted: (box: TableBox, filled: Double) -> Boolean): List<TableBox> {
        val step = max(1, (frame.scale / 2).toInt())
        val columns = frame.width / step
        val rows = frame.height / step
        frame.desk.clear(columns * rows)
        val seen = frame.desk.seen
        val queue = frame.desk.queue
        val found = mutableListOf<TableBox>()
        for (startY in 0 until rows step 2) for (startX in 0 until columns step 2) {
            val start = startY * columns + startX
            if (seen[start] || frame.low(startX * step, startY * step) < white) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            seen[start] = true
            var left = columns; var right = 0; var top = rows; var bottom = 0
            while (head < tail) {
                val at = queue[head++]
                val x = at % columns
                val y = at / columns
                left = min(left, x); right = max(right, x); top = min(top, y); bottom = max(bottom, y)
                for (side in 0 until 4) {
                    val nx = x + (if (side == 0) 1 else if (side == 1) -1 else 0)
                    val ny = y + (if (side == 2) 1 else if (side == 3) -1 else 0)
                    if (nx !in 0 until columns || ny !in 0 until rows) continue
                    val next = ny * columns + nx
                    if (seen[next] || frame.low(nx * step, ny * step) < white) continue
                    seen[next] = true
                    queue[tail++] = next
                }
            }
            val w = (right - left + 1) * step
            val h = (bottom - top + 1) * step
            val filled = tail.toDouble() * step * step / (w * h)
            if (w < 16 * frame.scale || w > frame.width / 4 || h.toDouble() / w !in 1.25..1.56) continue
            val box = TableBox(left * step, top * step, min(frame.width, (right + 1) * step), min(frame.height, (bottom + 1) * step))
            if (wanted(box, filled)) found += box
        }
        return found
    }

    /** 自己的两张在最下面那一排，公共牌在中间那一排（至少三张）。 */
    private fun split(frame: TableFrame, cards: List<TableBox>): Pair<List<TableBox>, List<TableBox>> {
        val rows = mutableListOf<MutableList<TableBox>>()
        for (card in cards.sortedBy { it.centerY })
            rows.lastOrNull()?.takeIf { abs(it.first().centerY - card.centerY) < card.height / 4 }?.add(card) ?: rows.add(mutableListOf(card))
        // 自己的座位在正中间。摊牌时左右两列的对手也会亮出两张牌，不能算成自己的。
        val mine = frame.width * 35 / 100..frame.width * 70 / 100
        val hole = rows.lastOrNull { it.size == 2 && it.first().centerY > frame.height / 2 && (it[0].centerX + it[1].centerX) / 2 in mine }
            .orEmpty().sortedBy { it.left }
        val board = rows.filter { it.size in 3..5 && it !== hole }.minByOrNull { abs(it.first().centerY - frame.height * 0.45) }.orEmpty().sortedBy { it.left }
        return hole to board.takeIf { complete(frame, it) }.orEmpty()
    }

    /** 五个牌位左右居中、从左往右发，按位置核对：漏看一张时整排不要，不能拿少一张的牌面去算。 */
    private fun complete(frame: TableFrame, board: List<TableBox>): Boolean {
        val unit = (board.firstOrNull() ?: return false).width / 46f
        val slots = floatArrayOf(0f, 49f, 98f, 158f, 218f)
        return board.withIndex().all { (index, card) -> abs(card.left - (frame.width / 2f + (slots[index] - 132f) * unit)) < card.width / 3f }
    }

    fun card(frame: TableFrame, box: TableBox): Card? {
        val edge = max(2, box.width / 14)
        val middle = box.top + (box.height * 0.57f).toInt()
        val ink = Ink { x, y -> (255 - frame.low(x, y)) / 230f }
        val rank = glyph(TableBox(box.left + edge, box.top + edge, box.right - edge, middle), ink)
            ?.let { PokerGlyphs.closest(it.cells, it.aspect, PokerGlyphs.ranks) } ?: return null
        val suitGlyph = glyph(TableBox(box.left + edge, middle, box.right - edge, box.bottom - edge), ink) ?: return null
        // 颜色先定红黑，再看形状，两样都要对。
        var red = 0
        var dark = 0
        for (y in suitGlyph.box.top until suitGlyph.box.bottom) for (x in suitGlyph.box.left until suitGlyph.box.right)
            if (ink(x, y) > 0.6f) if (frame.red(x, y) > frame.green(x, y) + 80) red++ else dark++
        val suit = PokerGlyphs.closest(suitGlyph.cells, suitGlyph.aspect,
            PokerGlyphs.suits.filter { (it.value == 1 || it.value == 2) == (red > dark) })
        if (rank.distance > CARD_LIMIT || suit.distance > CARD_LIMIT) return null
        return Card.of(rank.value, suit.value)
    }

    // ---- 按钮 ----

    /** 弃牌按钮上看哪个点、红到多少才可能是亮着的。比 [buttons] 放得宽：亮着的有 202，灰的 84，宁可多看一张整图。 */
    class Lamp(val x: Int, val y: Int, val red: Int)
    fun lamp(fold: TableBox) = Lamp(fold.left + (fold.width * 0.07f).toInt(), fold.top + (fold.height * 0.2f).toInt(), 150)

    private class Button(val box: TableBox, val lit: Boolean)
    private class Buttons(val fold: Button?, val call: Button?, val raise: Button?, val next: TableBox?)

    private enum class Tint(val top: Int, val bottom: Int) { RED(217, 139), BLUE(216, 139), GREEN(184, 102) }

    private fun strength(frame: TableFrame, x: Int, y: Int, tint: Tint): Int {
        val r = frame.red(x, y); val g = frame.green(x, y); val b = frame.blue(x, y)
        return when (tint) {
            Tint.RED -> if (r > 1.9 * max(g, b)) r else 0
            Tint.BLUE -> if (b > 1.45 * g && b > 1.7 * r) b else 0
            Tint.GREEN -> if (g > 1.5 * r && g > 1.7 * b) g else 0
        }
    }

    private fun buttons(frame: TableFrame): Buttons {
        val margin = 8 * frame.scale
        val each = (frame.width - margin * 4) / 3
        fun at(index: Int, tint: Tint): Button? {
            val left = margin + index * (each + margin)
            val x = (left + each * 0.07f).toInt()
            var bottom = -1
            var run = 0
            for (y in frame.height - 1 downTo frame.height * 2 / 3) {
                if (strength(frame, x, y, tint) > 30) { if (run++ == 0) bottom = y + 1; continue }
                if (run >= 34 * frame.scale) break
                run = 0
            }
            if (run < 34 * frame.scale) return null
            val top = bottom - run
            // 渐变从上到下变暗，取靠上一点的位置和「全亮」时该有的数比。
            val part = 0.2f
            val y = top + (run * part).toInt()
            val full = tint.top + (tint.bottom - tint.top) * part
            return Button(TableBox(left.toInt(), top, (left + each).toInt(), bottom), strength(frame, x, y, tint) / full > 0.87f)
        }
        val first = at(0, Tint.RED)
        if (first == null) {
            val wide = at(0, Tint.BLUE)
            val end = at(2, Tint.BLUE)
            if (wide != null && end != null) return Buttons(null, null, null, TableBox(wide.box.left, wide.box.top, end.box.right, wide.box.bottom))
        }
        val call = at(1, Tint.BLUE)
        val raise = at(2, Tint.GREEN)
        // 菜单的背景里也有大块红色。真按钮旁边一定有一样高的邻居。
        val beside = first != null && listOfNotNull(call, raise).any { abs(it.box.top - first.box.top) < 4 * frame.scale }
        return if (beside) Buttons(first, call, raise, null) else Buttons(null, null, null, null)
    }

    // ---- 数字 ----

    private class Label(val lines: Int, val amount: Int?)

    /** 按钮上的字：一行是「过牌」，两行时第二行是金额。 */
    private fun label(frame: TableFrame, button: TableBox): Label {
        val area = TableBox(button.left + button.width / 12, button.top + button.height / 12, button.right - button.width / 12, button.bottom - button.height / 12)
        val ink = Ink { x, y -> (frame.low(x, y) - 70) / 170f }
        val lines = lines(area, ink)
        return Label(lines.size, lines.lastOrNull()?.takeIf { lines.size == 2 }?.let { amount(frame, it, ink) })
    }

    /** 左上角两行绿字：前几轮的底池 + 这一轮已经下的注。 */
    private fun pot(frame: TableFrame): Int? {
        // 画面传过来时压过一遍，颜色会糊到旁边的点上，亮度不会：颜色只用来排除灰字，深浅按亮度算。
        val ink = Ink { x, y ->
            val green = frame.green(x, y)
            if (green > frame.red(x, y) * 1.08f && green > frame.blue(x, y) * 1.4f) (green - 14) / 190f else 0f
        }
        val lines = lines(TableBox(0, 0, frame.width * 2 / 5, frame.height / 6), ink).filter { it.height >= 6 * frame.scale }
        if (lines.size < 2) return null
        val total = amount(frame, lines[0], ink) ?: return null
        return amount(frame, lines[1], ink)?.let { total + it }
    }

    /** 自己牌下面那行金色的字。 */
    private fun stack(frame: TableFrame, hole: List<TableBox>): Int? {
        val ink = Ink { x, y -> (min(frame.red(x, y), frame.green(x, y)) - frame.blue(x, y)) / 200f }
        val bottom = hole.maxOf { it.bottom }
        val area = TableBox(hole[0].left, bottom + 1, min(frame.width, hole[1].right + hole[1].width / 20),
            min(frame.height, bottom + (hole[0].height * 0.62f).toInt()))
        return lines(area, ink).filter { it.height >= 6 * frame.scale }.firstNotNullOfOrNull { amount(frame, it, ink) }
    }

    private fun lines(area: TableBox, ink: Ink): List<TableBox> {
        val lines = mutableListOf<TableBox>()
        var start = -1
        for (y in area.top..area.bottom) {
            val any = y < area.bottom && (area.left until area.right).any { ink(it, y) > 0.5f }
            if (any && start < 0) start = y
            if (!any && start >= 0) {
                if (y - start >= 4) lines += TableBox(area.left, start, area.right, y)
                start = -1
            }
        }
        return lines
    }

    /** 从「$」后面开始的数字；有一个字认不准就整个不要，免得把 1000 看成 100。 */
    private fun amount(frame: TableFrame, found: TableBox, raw: Ink): Int? {
        // 细体「$」上下的小尖很淡，分行时会被裁掉，样子就对不上了：先放宽一点，每个字自己会收紧。
        val slack = max(2, found.height / 6)
        val line = found.copy(top = max(0, found.top - slack), bottom = min(frame.height, found.bottom + slack))
        val ink = level(found, raw)
        val parts = mutableListOf<TableBox>()
        var start = -1
        for (x in line.left..line.right) {
            val any = x < line.right && (line.top until line.bottom).any { ink(x, it) > 0.5f }
            if (any && start < 0) start = x
            if (!any && start >= 0) { parts += TableBox(start, line.top, x, line.bottom); start = -1 }
        }
        val values = parts.map { part ->
            glyph(part, ink)?.let { PokerGlyphs.closest(it.cells, it.aspect, PokerGlyphs.digits) }?.takeIf { it.distance <= DIGIT_LIMIT }?.value
        }
        val sign = values.indexOf(10)
        if (sign < 0) return null
        val digits = values.drop(sign + 1)
        if (digits.isEmpty() || digits.size > 8 || digits.any { it == null || it == 10 }) return null
        return digits.fold(0) { sum, digit -> sum * 10 + digit!! }
    }

    /** 细的小字边缘发虚，最亮的地方也到不了满格：先按这一行最亮的一批点拉满，再比样子。 */
    private fun level(line: TableBox, ink: Ink): Ink {
        val counts = IntArray(101)
        for (y in line.top until line.bottom) for (x in line.left until line.right) counts[(ink(x, y).coerceIn(0f, 1f) * 100).toInt()]++
        var left = max(4, line.height / 2)
        var peak = 100
        while (peak > 60 && left > counts[peak]) left -= counts[peak--]
        val scale = 100f / peak
        return Ink { x, y -> ink(x, y) * scale }
    }

    class Glyph(val box: TableBox, val aspect: Double, val cells: IntArray)

    /** 收紧到墨迹的边，再缩成小格子。 */
    fun glyph(area: TableBox, ink: Ink): Glyph? {
        var left = area.right; var right = -1; var top = area.bottom; var bottom = -1
        for (y in area.top until area.bottom) for (x in area.left until area.right) if (ink(x, y) > 0.5f) {
            left = min(left, x); right = max(right, x); top = min(top, y); bottom = max(bottom, y)
        }
        if (right < 0) return null
        val box = TableBox(left, top, right + 1, bottom + 1)
        val cells = IntArray(PokerGlyphs.COLUMNS * PokerGlyphs.ROWS)
        for (row in 0 until PokerGlyphs.ROWS) for (column in 0 until PokerGlyphs.COLUMNS) {
            val y0 = row * box.height / PokerGlyphs.ROWS.toFloat()
            val y1 = (row + 1) * box.height / PokerGlyphs.ROWS.toFloat()
            val x0 = column * box.width / PokerGlyphs.COLUMNS.toFloat()
            val x1 = (column + 1) * box.width / PokerGlyphs.COLUMNS.toFloat()
            var sum = 0f
            var total = 0f
            for (y in y0.toInt() until min(box.height, ceil(y1).toInt())) {
                val tall = min(y + 1f, y1) - max(y.toFloat(), y0)
                for (x in x0.toInt() until min(box.width, ceil(x1).toInt())) {
                    val area1 = tall * (min(x + 1f, x1) - max(x.toFloat(), x0))
                    sum += area1 * ink(box.left + x, box.top + y).coerceIn(0f, 1f)
                    total += area1
                }
            }
            cells[row * PokerGlyphs.COLUMNS + column] = (9 * sum / total + 0.5f).toInt().coerceIn(0, 9)
        }
        return Glyph(box, box.width.toDouble() / box.height, cells)
    }
}
