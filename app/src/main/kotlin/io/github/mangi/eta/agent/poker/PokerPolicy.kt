package io.github.mangi.eta.agent.poker

import kotlin.math.max
import kotlin.random.Random

/**
 * 练出来的打法：在模拟牌桌上和照 PokerTH 电脑引擎写的对手打了几千万手，每种局面记下最赚的动作。
 * 这里只有「现在算哪种局面」和「查表」；表在 [POKER_POLICY_TABLE]，怎么练的见 44 号文档。
 */
internal object PokerPolicy {
    /** 动作编号：0 过牌或弃牌，1 过牌或跟注，2–4 加注（放进底池的 1/3、1/2、整个），5 全下。 */
    const val MOVES = 6
    val PARTS = doubleArrayOf(0.0, 0.0, 1 / 3.0, 0.5, 1.0)

    private val DEPTH = doubleArrayOf(3.0, 5.0, 7.0, 9.5, 12.5, 16.0, 22.0, 35.0, 80.0)
    private val HAND = doubleArrayOf(0.012, 0.025, 0.04, 0.06, 0.085, 0.115, 0.15, 0.19, 0.24, 0.3, 0.37, 0.45, 0.55, 0.67, 0.82)
    private val PRICE = doubleArrayOf(1.01, 2.5, 5.0, 9.0, 16.0)
    private val WIN = doubleArrayOf(0.08, 0.15, 0.22, 0.29, 0.36, 0.43, 0.5, 0.57, 0.64, 0.71, 0.78, 0.86, 0.94)
    private val ODDS = doubleArrayOf(0.001, 0.2, 0.27, 0.34)
    private val ROOM = doubleArrayOf(0.7, 1.6, 4.0)
    private const val SITUATIONS = 18 + 24
    private const val PREFLOP = 10 * SITUATIONS * 16
    const val STATES = PREFLOP + 3 * 3 * 5 * 4 * 14

    private fun slot(value: Double, edges: DoubleArray): Int = edges.count { value > it }

    /** 照练出来的表打；没练够的局面用后备规则。 */
    fun decide(spot: PokerSpot, random: Random = Random.Default, games: Int = 6_000): PokerDecision {
        val win = win(spot, games, random)
        val move = POKER_POLICY_TABLE[state(spot, win)]
        return if (move == '.') PokerBrain.decide(spot, PokerStyle.BALANCED, random, games) else decision(spot, move - '0', win)
    }

    /** 翻牌后要先知道 [win]：没人下注时对手算中等以上的牌，有人下注时算更好的牌。 */
    fun state(spot: PokerSpot, win: Double): Int {
        val opponents = spot.opponents.coerceIn(1, 9)
        val call = spot.toCall.coerceIn(0, spot.stack)
        val blind = spot.bigBlind.toDouble()
        if (spot.board.isEmpty()) {
            val situation = if (raised(spot)) {
                18 + slot(call / blind, PRICE) * 4 + when (opponents) { 1 -> 0; 2 -> 1; 3, 4 -> 2; else -> 3 }
            } else {
                // 没人加注：底池里除了盲注，多出来的每个大盲就是一个跟进来的人，其余的都还没说话。
                val limpers = ((spot.pot / blind - 1.5) + 0.1).toInt().coerceIn(0, opponents)
                limpers.coerceAtMost(2) * 6 + (opponents - limpers).coerceIn(1, 6) - 1
            }
            return (slot(spot.stack / blind, DEPTH) * SITUATIONS + situation) * 16 + slot(PokerOdds.standing(spot.hole).toDouble(), HAND)
        }
        val price = if (call == 0) 0.0 else call.toDouble() / (spot.pot + call)
        val room = slot(spot.stack / max(1.0, spot.pot.toDouble()), ROOM)
        return PREFLOP + ((((spot.board.size - 3) * 3 + minOf(opponents, 3) - 1) * 5 + slot(price, ODDS)) * 4 + room) * 14 + slot(win, WIN)
    }

    private fun raised(spot: PokerSpot) = spot.toCall > spot.bigBlind || spot.pot > spot.bigBlind * (spot.opponents + 2)

    fun win(spot: PokerSpot, games: Int, random: Random): Double {
        val range = if (spot.board.isEmpty()) { if (raised(spot)) 0.22f else 1f } else if (spot.toCall > 0) 0.4f else 0.75f
        return PokerOdds.winRate(spot.hole, spot.board, spot.opponents.coerceIn(1, 9), range, games, random)
    }

    /** 点不了的动作换成点得了的。 */
    fun decision(spot: PokerSpot, move: Int, win: Double): PokerDecision {
        val call = spot.toCall.coerceIn(0, spot.stack)
        val needed = if (call == 0) 0.0 else call.toDouble() / (spot.pot + call)
        fun result(move: PokerMove, amount: Int = 0) = PokerDecision(move, win, needed, amount)
        val follow = if (call == 0) PokerMove.CHECK else PokerMove.CALL
        if (move == 0) return result(if (call == 0) PokerMove.CHECK else PokerMove.FOLD)
        if (move == 1 || !spot.canRaise || call >= spot.stack) return result(follow)
        // 按钮填的是一共放进去多少，不是跟注以外再加多少。
        val put = (spot.pot * PARTS.getOrElse(move) { 1.0 }).toInt()
        return if (move == 5 || put >= spot.stack) result(PokerMove.ALL_IN) else result(PokerMove.RAISE, put)
    }
}
