package io.github.mangi.eta.agent.poker

import kotlin.random.Random

/** 打法档位。数字都是「比平均水平好多少才做这件事」。 */
internal enum class PokerStyle(
    /** 跟注前，胜率要比「够本」高出多少。 */
    val callMargin: Double,
    /** 胜率达到平均份额的多少倍才下注或加注。 */
    val raiseAt: Double,
    /** 翻牌前只玩排在前百分之几的起手牌（被加注时更严）。 */
    val openRange: Float,
    /** 牌不好时偶尔吓唬对手的机会。 */
    val bluff: Double,
    /** 下注占底池的比例。 */
    val betSize: Double,
    /** 胜率到多少才敢全下。 */
    val allInAt: Double,
) {
    STEADY(0.07, 1.65, 0.20f, 0.0, 0.5, 0.80),
    BALANCED(0.03, 1.40, 0.32f, 0.05, 0.66, 0.70),
    AGGRESSIVE(-0.01, 1.18, 0.50f, 0.14, 1.0, 0.60),
}

/** 轮到自己时桌上的样子。金额都是筹码。 */
internal data class PokerSpot(
    val hole: List<Card>,
    val board: List<Card>,
    val opponents: Int,
    /** 底池，连同这一轮已经下的注。 */
    val pot: Int,
    /** 跟注要补多少，0 = 可以过牌。 */
    val toCall: Int,
    val stack: Int,
    val canRaise: Boolean = true,
    val bigBlind: Int = 20,
)

internal enum class PokerMove { FOLD, CHECK, CALL, RAISE, ALL_IN }

internal data class PokerDecision(val move: PokerMove, val winRate: Double, val needed: Double, val raiseBy: Int = 0)

internal object PokerBrain {
    fun decide(spot: PokerSpot, style: PokerStyle, random: Random = Random.Default, games: Int = 6_000): PokerDecision {
        val opponents = spot.opponents.coerceIn(1, 9)
        val call = spot.toCall.coerceIn(0, spot.stack)
        val before = (spot.pot - call).coerceAtLeast(spot.bigBlind)
        val pressure = call.toDouble() / before
        // 对手下得越重，手里越可能是好牌。
        val range = when {
            call == 0 -> 1f
            spot.board.isEmpty() && call <= spot.bigBlind -> 0.85f
            pressure < 0.35 -> 0.65f
            pressure < 0.8 -> 0.45f
            else -> 0.3f
        }
        val win = PokerOdds.winRate(spot.hole, spot.board, opponents, range, games, random)
        val fair = 1.0 / (opponents + 1)
        val edge = win / fair
        val needed = if (call == 0) 0.0 else call.toDouble() / (spot.pot + call)
        fun result(move: PokerMove, amount: Int = 0) = PokerDecision(move, win, needed, amount)
        fun bet(): PokerDecision {
            val size = (spot.pot * style.betSize).toInt().coerceAtLeast(spot.bigBlind * 2)
            // 剩下的筹码已经不够再下一次，干脆全下；胜率不够就只跟。
            return when {
                !spot.canRaise || call >= spot.stack ->
                    if (win >= style.allInAt || win >= needed + style.callMargin) result(PokerMove.CALL) else result(PokerMove.FOLD)
                size + call >= spot.stack * 0.6 ->
                    if (win >= style.allInAt) result(PokerMove.ALL_IN) else if (call == 0) result(PokerMove.CHECK) else result(PokerMove.CALL)
                else -> result(PokerMove.RAISE, size)
            }
        }

        if (spot.board.isEmpty()) {
            val standing = PokerOdds.standing(spot.hole)
            val raised = call > spot.bigBlind
            val limit = if (raised) style.openRange * 0.55f else style.openRange
            return when {
                standing <= limit * 0.4f && edge >= style.raiseAt * 0.85 -> bet()
                call == 0 -> result(PokerMove.CHECK)
                standing <= limit && win >= needed && (call <= spot.stack * 0.25 || win >= style.allInAt) -> result(PokerMove.CALL)
                win >= needed + style.callMargin + 0.12 && call <= spot.stack * 0.1 -> result(PokerMove.CALL)
                else -> result(PokerMove.FOLD)
            }
        }
        val strong = edge >= style.raiseAt && win >= 0.38
        return when {
            strong && !(call > 0 && pressure > 0.8 && win < style.allInAt) -> bet()
            call == 0 ->
                if (opponents <= 2 && style.bluff > 0 && spot.canRaise && random.nextDouble() < style.bluff) bet()
                else result(PokerMove.CHECK)
            // 要押上一大半身家时，光「够本」不行。
            call > spot.stack * 0.5 -> if (win >= maxOf(needed + style.callMargin, style.allInAt - 0.15)) result(PokerMove.CALL) else result(PokerMove.FOLD)
            win >= needed + style.callMargin -> result(PokerMove.CALL)
            else -> result(PokerMove.FOLD)
        }
    }
}
