package io.github.mangi.eta.agent.poker

import kotlin.random.Random

/** 小牌桌：盲注、四轮下注、边池、摊牌。只用来比较打法，和真游戏无关。 */
internal class PokerTableSim(private val random: Random, private val players: List<(PokerSpot) -> PokerDecision>,
    private val stackSize: Int = 2_000, private val blind: Int = 20) {
    val net = LongArray(players.size)
    val entered = IntArray(players.size)
    val raises = IntArray(players.size)
    val calls = IntArray(players.size)
    var hands = 0

    fun play(count: Int) = repeat(count) { hand(hands++ % players.size) }

    private fun hand(button: Int) {
        val n = players.size
        val deck = (0 until 52).shuffled(random).map(::Card)
        val hole = List(n) { listOf(deck[it * 2], deck[it * 2 + 1]) }
        val stack = IntArray(n) { stackSize }
        val paid = IntArray(n)
        val out = BooleanArray(n)
        val joined = BooleanArray(n)
        val street = IntArray(n)
        fun put(seat: Int, amount: Int) { val a = minOf(amount, stack[seat]); stack[seat] -= a; paid[seat] += a; street[seat] += a }
        put((button + 1) % n, blind / 2); put((button + 2) % n, blind)
        for (round in 0..3) {
            if (round > 0) street.fill(0)
            val board = deck.subList(n * 2, n * 2 + (if (round == 0) 0 else round + 2))
            var high = street.max()
            var seat = if (round == 0) (button + 3) % n else (button + 1) % n
            var waiting = n
            var raisesLeft = 4
            while (waiting > 0 && out.count { !it } > 1) {
                if (!out[seat] && stack[seat] > 0) {
                    val alive = (0 until n).count { it != seat && !out[it] }
                    val call = high - street[seat]
                    val move = players[seat](PokerSpot(hole[seat], board, alive, paid.sum(), call, stack[seat], raisesLeft > 0, blind))
                    when (move.move) {
                        PokerMove.FOLD -> out[seat] = true
                        PokerMove.CHECK -> check(call == 0)
                        PokerMove.CALL -> { put(seat, call); calls[seat]++ }
                        PokerMove.RAISE, PokerMove.ALL_IN -> {
                            put(seat, if (move.move == PokerMove.ALL_IN) stack[seat] else call + move.raiseBy); raises[seat]++; raisesLeft--
                            if (street[seat] > high) { high = street[seat]; waiting = n }
                        }
                    }
                    if (round == 0 && move.move !in listOf(PokerMove.FOLD, PokerMove.CHECK)) joined[seat] = true
                }
                seat = (seat + 1) % n; waiting--
            }
        }
        joined.forEachIndexed { i, v -> if (v) entered[i]++ }
        val table = IntArray(5) { deck[n * 2 + it].code }
        val value = IntArray(n) { if (out[it]) -1 else PokerOdds.strength(hole[it][0].code, hole[it][1].code, table) }
        val won = IntArray(n)
        val left = paid.copyOf()
        while (left.any { it > 0 }) {
            val slice = left.filter { it > 0 }.min()
            val share = left.indices.filter { left[it] > 0 }
            val best = share.maxOf { value[it] }
            val winners = share.filter { value[it] == best }
            winners.forEach { won[it] += slice * share.size / winners.size }
            share.forEach { left[it] -= slice }
        }
        for (i in 0 until n) net[i] += won[i] - paid[i]
    }
}
