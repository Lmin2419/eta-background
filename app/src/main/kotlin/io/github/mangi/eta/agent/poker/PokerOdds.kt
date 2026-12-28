package io.github.mangi.eta.agent.poker

import kotlin.random.Random

/** 一张牌 = 点数 * 4 + 花色。点数 0..12 对应 2..A，花色 0..3 对应 ♠♥♦♣。 */
@JvmInline
internal value class Card(val code: Int) {
    val rank get() = code shr 2
    val suit get() = code and 3
    override fun toString() = "${RANKS[rank]}${SUITS[suit]}"

    companion object {
        const val RANKS = "23456789TJQKA"
        const val SUITS = "♠♥♦♣"
        fun of(rank: Int, suit: Int) = Card(rank * 4 + suit)

        /** 「As Td」这种写法，测试和日志用。 */
        fun parse(text: String): List<Card> = text.split(' ').filter { it.isNotBlank() }
            .map { of(RANKS.indexOf(it[0]), "shdc".indexOf(it[1])) }
    }
}

internal object PokerOdds {
    private fun straight(mask: Int): Int {
        for (high in 12 downTo 4) {
            val need = 31 shl (high - 4)
            if (mask and need == need) return high
        }
        return if (mask and 0x100F == 0x100F) 3 else -1
    }

    private fun top(mask: Int, count: Int): Int {
        var left = count
        var value = 0
        var rank = 12
        while (rank >= 0 && left > 0) {
            if (mask shr rank and 1 == 1) { value = value shl 4 or rank; left-- }
            rank--
        }
        repeat(left) { value = value shl 4 }
        return value
    }

    /** 7 张里最好的 5 张，数字越大牌越好；高 4 位是牌型（8 同花顺 … 0 高牌）。 */
    fun strength(first: Int, second: Int, board: IntArray): Int {
        var spades = 0; var hearts = 0; var diamonds = 0; var clubs = 0
        var ranks = 0L
        for (i in 0 until 7) {
            val card = when (i) { 0 -> first; 1 -> second; else -> board[i - 2] }
            val bit = 1 shl (card shr 2)
            ranks += 1L shl ((card shr 2) * 4)
            when (card and 3) {
                0 -> spades = spades or bit
                1 -> hearts = hearts or bit
                2 -> diamonds = diamonds or bit
                else -> clubs = clubs or bit
            }
        }
        val flush = when {
            Integer.bitCount(spades) > 4 -> spades
            Integer.bitCount(hearts) > 4 -> hearts
            Integer.bitCount(diamonds) > 4 -> diamonds
            Integer.bitCount(clubs) > 4 -> clubs
            else -> 0
        }
        if (flush != 0) straight(flush).let { if (it >= 0) return (8 shl 20) or it }
        var quads = 0; var trips = 0; var pairs = 0
        for (rank in 0..12) when ((ranks shr (rank * 4)).toInt() and 15) {
            4 -> quads = quads or (1 shl rank)
            3 -> trips = trips or (1 shl rank)
            2 -> pairs = pairs or (1 shl rank)
        }
        val all = spades or hearts or diamonds or clubs
        if (quads != 0) return (7 shl 20) or (top(quads, 1) shl 4) or top(all and quads.inv(), 1)
        if (trips != 0) {
            val best = Integer.highestOneBit(trips)
            val under = (trips and best.inv()) or pairs
            if (under != 0) return (6 shl 20) or (top(best, 1) shl 4) or top(under, 1)
        }
        if (flush != 0) return (5 shl 20) or top(flush, 5)
        straight(all).let { if (it >= 0) return (4 shl 20) or it }
        if (trips != 0) return (3 shl 20) or (top(trips, 1) shl 8) or top(all and trips.inv(), 2)
        if (Integer.bitCount(pairs) >= 2) {
            val high = Integer.highestOneBit(pairs)
            val both = high or Integer.highestOneBit(pairs and high.inv())
            return (2 shl 20) or (top(both, 2) shl 4) or top(all and both.inv(), 1)
        }
        if (pairs != 0) return (1 shl 20) or (top(pairs, 1) shl 12) or top(all and pairs.inv(), 3)
        return top(all, 5)
    }

    /** 每种起手牌排在前百分之几（0 最好，1 最差），用来猜「下注的人」大概拿着什么。 */
    private val standing: FloatArray by lazy {
        fun score(a: Int, b: Int): Double {
            val high = maxOf(a shr 2, b shr 2)
            val low = minOf(a shr 2, b shr 2)
            val base = when (high) { 12 -> 10.0; 11 -> 8.0; 10 -> 7.0; 9 -> 6.0; else -> (high + 2) / 2.0 }
            if (high == low) return maxOf(base * 2, 5.0) + high * 0.01
            val gap = high - low - 1
            var value = base + if (a and 3 == b and 3) 2.0 else 0.0
            value -= when (gap) { 0 -> 0.0; 1 -> 1.0; 2 -> 2.0; 3 -> 4.0; else -> 5.0 }
            if (gap <= 1 && high < 10) value += 1.0
            return value + low * 0.01
        }
        val hands = buildList { for (a in 0 until 52) for (b in 0 until a) add(a to b) }
            .sortedByDescending { score(it.first, it.second) }
        FloatArray(52 * 52).also { table ->
            hands.forEachIndexed { index, (a, b) ->
                table[a * 52 + b] = index.toFloat() / hands.size
                table[b * 52 + a] = table[a * 52 + b]
            }
        }
    }

    fun standing(hole: List<Card>): Float = standing[hole[0].code * 52 + hole[1].code]

    /**
     * 打到底能赢的比例，平局按人头分。[range] 是对手会拿来玩的起手牌范围：1 = 什么牌都有，0.3 = 只玩最好的三成。
     */
    fun winRate(hole: List<Card>, board: List<Card>, opponents: Int, range: Float = 1f,
        games: Int = 6_000, random: Random = Random.Default): Double {
        require(hole.size == 2 && board.size <= 5 && opponents in 1..9)
        val used = BooleanArray(52)
        (hole + board).forEach { require(!used[it.code]) { "同一张牌出现两次" }; used[it.code] = true }
        val deck = IntArray(52 - hole.size - board.size)
        var size = 0
        for (code in 0 until 52) if (!used[code]) deck[size++] = code
        val table = IntArray(5)
        board.forEachIndexed { index, card -> table[index] = card.code }
        val missing = 5 - board.size
        val wins = standing
        val first = hole[0].code
        val second = hole[1].code
        var total = 0.0
        repeat(games) {
            var next = 0
            fun draw(): Int {
                val pick = next + random.nextInt(size - next)
                val card = deck[pick]
                deck[pick] = deck[next]
                deck[next++] = card
                return card
            }
            val others = IntArray(opponents * 2)
            for (seat in 0 until opponents) {
                val start = next
                // 不在范围里就重发，最多试几次：范围只是猜测，不值得为它卡住。
                for (attempt in 0 until 6) {
                    next = start
                    others[seat * 2] = draw()
                    others[seat * 2 + 1] = draw()
                    if (range >= 1f || wins[others[seat * 2] * 52 + others[seat * 2 + 1]] <= range) break
                }
            }
            for (i in 0 until missing) table[board.size + i] = draw()
            val mine = strength(first, second, table)
            var ties = 1
            var beaten = false
            for (seat in 0 until opponents) {
                val theirs = strength(others[seat * 2], others[seat * 2 + 1], table)
                if (theirs > mine) { beaten = true; break }
                if (theirs == mine) ties++
            }
            if (!beaten) total += 1.0 / ties
        }
        return total / games
    }
}
