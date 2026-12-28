package io.github.mangi.eta.agent.poker

/** 照游戏的排版自己画一张牌桌（字形用认牌特征放大），不含游戏素材。单位是 dp，画的时候乘 [scale]。 */
internal class PokerPicture(val scale: Float = 2f, private val wide: Float = 412f, private val tall: Float = 916f) {
    private val width = (wide * scale).toInt()
    private val height = (tall * scale).toInt()
    private val pixels = IntArray(width * height) { rgb(20, 60, 40) }
    val fold = box(8f, 855f, 126.7f, 56f)
    val call = box(142.7f, 855f, 126.7f, 56f)
    val raise = box(277.3f, 855f, 126.7f, 56f)

    fun frame() = TableFrame(width, height, scale, pixels.copyOf())

    private fun rgb(r: Int, g: Int, b: Int) = 255 shl 24 or (r shl 16) or (g shl 8) or b
    private fun box(x: Float, y: Float, w: Float, h: Float) =
        TableBox((x * scale).toInt(), (y * scale).toInt(), ((x + w) * scale).toInt(), ((y + h) * scale).toInt())

    private fun fill(box: TableBox, color: (Int) -> Int) {
        for (y in box.top until minOf(box.bottom, height)) for (x in box.left until minOf(box.right, width)) pixels[y * width + x] = color(y - box.top)
    }

    private fun glyph(shape: PokerGlyphs.Shape, x: Float, y: Float, h: Float, color: Int): Float {
        val w = (h * shape.aspect).toFloat()
        val box = box(x, y, w, h)
        for (py in box.top until box.bottom) for (px in box.left until box.right) {
            val cell = shape.cells[(py - box.top) * PokerGlyphs.ROWS / box.height * PokerGlyphs.COLUMNS + (px - box.left) * PokerGlyphs.COLUMNS / box.width] / 9f
            val at = py * width + px
            fun mix(shift: Int) = ((pixels[at] shr shift and 255) * (1 - cell) + (color shr shift and 255) * cell).toInt()
            pixels[at] = rgb(mix(16), mix(8), mix(0))
        }
        return w
    }

    private fun card(card: Card, x: Float, y: Float, w: Float) = apply {
        val h = w * 1.4f
        fill(box(x, y, w, h)) { rgb(254, 254, 254) }
        val color = if (card.suit == 1 || card.suit == 2) rgb(212, 0, 0) else rgb(26, 26, 26)
        glyph(PokerGlyphs.ranks[card.rank], x + w * 0.3f, y + h * 0.16f, h * 0.38f, color)
        glyph(PokerGlyphs.suits[card.suit], x + w * 0.28f, y + h * 0.6f, h * 0.28f, color)
    }

    private fun money(amount: Int, x: Float, y: Float, h: Float, color: Int) {
        var at = x
        for (value in listOf(10) + amount.toString().map { it - '0' }) at += glyph(PokerGlyphs.digits.first { it.value == value }, at, y, h, color) + 1.5f
    }

    fun hole(cards: String) = apply { Card.parse(cards).forEachIndexed { i, card -> card(card, 190f + i * 33, 780f, 29f) } }
    /** 右下角的对手摊牌，自己已经弃牌。 */
    fun shown(cards: String) = apply { Card.parse(cards).forEachIndexed { i, card -> card(card, 343f + i * 27, 623f, 24f) } }
    fun board(cards: String) = apply { Card.parse(cards).forEachIndexed { i, card -> card(card, 206f - 132f + listOf(0f, 49f, 98f, 158f, 218f)[i], 400f, 46f) } }
    fun stack(amount: Int) = apply { money(amount, 192f, 826f, 11f, rgb(227, 200, 0)) }
    fun pot(total: Int, bets: Int) = apply { money(total, 60f, 8f, 10f, rgb(153, 213, 0)); money(bets, 60f, 24f, 8.5f, rgb(122, 168, 0)) }

    /** 对手的两张牌背：白边里是红条纹；[folded] 的会变暗。 */
    fun rival(x: Float, y: Float, folded: Boolean = false) = apply {
        for (i in 0..1) {
            val back = box(x + i * 29f, y, 24f, 34f)
            val rim = (2 * scale).toInt()
            val paper = if (folded) rgb(88, 115, 92) else rgb(236, 236, 240)
            val stripe = if (folded) rgb(110, 70, 20) else rgb(190, 45, 25)
            for (py in back.top until back.bottom) for (px in back.left until back.right) {
                val edge = minOf(px - back.left, back.right - 1 - px, py - back.top, back.bottom - 1 - py)
                pixels[py * width + px] = if (edge < rim) paper else if (edge < rim * 2 || (px + py) / rim % 3 == 0) stripe else paper
            }
        }
    }

    /** 一局打完，牌桌上盖着「回主菜单 / 再来一局」。 */
    fun finished() = apply {
        fill(box(30f, 385f, 350f, 145f)) { rgb(29, 34, 43) }
        button(50f, 463f, 148f); button(210f, 463f, 148f)
    }

    /** 三个动作按钮全亮；[toCall] 是 0 时中间那个只有一行字（过牌）。 */
    fun turn(toCall: Int) = apply {
        fun gradient(box: TableBox, top: Triple<Int, Int, Int>, bottom: Triple<Int, Int, Int>) = fill(box) { y ->
            val t = y.toFloat() / box.height
            rgb((top.first + (bottom.first - top.first) * t).toInt(), (top.second + (bottom.second - top.second) * t).toInt(), (top.third + (bottom.third - top.third) * t).toInt())
        }
        gradient(fold, Triple(217, 64, 64), Triple(139, 26, 26))
        gradient(call, Triple(64, 128, 216), Triple(26, 61, 139))
        gradient(raise, Triple(80, 184, 64), Triple(30, 102, 20))
        val white = rgb(255, 255, 255)
        for (x in listOf(55f, 190f, 325f)) fill(box(x, 868f, 32f, 11f)) { white }
        if (toCall > 0) money(toCall, 188f, 886f, 11f, white)
        money(40, 322f, 886f, 11f, white)
    }

    /** 跟注按钮被锁住时是暗的。 */
    fun lockCall() = apply { fill(call) { rgb(26, 40, 60) } }

    /** 描边的宽按钮，菜单和弹窗里用。 */
    fun button(x: Float, y: Float, w: Float, light: Boolean = false) = apply {
        fill(box(x, y, w, 48f)) { if (light) rgb(57, 65, 80) else rgb(205, 211, 224) }
        fill(box(x + 1, y + 1, w - 2, 46f)) { if (light) rgb(255, 255, 255) else rgb(29, 34, 43) }
        fill(box(x + w / 2 - 30, y + 18, 60f, 12f)) { if (light) rgb(57, 65, 80) else rgb(205, 211, 224) }
    }

    /** 左下角那块红，是菜单背景里的筹码：以前会被当成「弃牌」。 */
    fun menu() = apply { fill(box(0f, 0f, wide, tall)) { rgb(29, 34, 43) }; fill(box(8f, 828f, 60f, 77f)) { rgb(150, 24, 20) } }
}
