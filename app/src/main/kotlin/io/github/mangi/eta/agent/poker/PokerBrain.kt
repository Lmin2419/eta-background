package io.github.mangi.eta.agent.poker

import kotlin.random.Random

/** 本机顶替时用的打法（出牌平时由大模型定，见 [PokerAdvisor]）。数字都是「比平均水平好多少才做这件事」。 */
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
    /** 筹码见底时，胜率达到平均份额的多少倍就全下。 */
    val shoveAt: Double,
) {
    STEADY(0.07, 1.65, 0.20f, 0.0, 0.5, 0.80, 1.25),
    BALANCED(0.03, 1.40, 0.32f, 0.05, 0.66, 0.70, 1.10),
    AGGRESSIVE(-0.01, 1.18, 0.50f, 0.14, 1.0, 0.60, 0.95),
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

internal data class PokerDecision(
    val move: PokerMove, val winRate: Double, val needed: Double, val raiseBy: Int = 0,
    /** 大模型定的；假 = 没等到它，本机顶上的。 */
    val byModel: Boolean = false,
)

internal object PokerBrain {
    /** 剩几个大盲以内就别再小口小口地输：要么全下要么弃。 */
    private const val SHORT_BLINDS = 8
    /** 只剩这么点时，够本就上，等不起了。 */
    private const val LAST_BLINDS = 3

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
        // 押上大半身家时多留一点余地，越稳健留得越多；但底池够大时该跟还是要跟。
        val worthIt = win >= needed + style.callMargin + if (call > spot.stack * 0.4) (style.allInAt - 0.6) * 0.3 else 0.0
        fun bet(): PokerDecision {
            val size = (spot.pot * style.betSize).toInt().coerceAtLeast(spot.bigBlind * 2)
            // 剩下的筹码已经不够再下一次，干脆全下；胜率不够就只跟。
            return when {
                !spot.canRaise || call >= spot.stack -> result(if (win >= style.allInAt || worthIt) PokerMove.CALL else PokerMove.FOLD)
                size + call >= spot.stack * 0.6 -> when {
                    win >= style.allInAt -> result(PokerMove.ALL_IN)
                    call == 0 -> result(PokerMove.CHECK)
                    else -> result(if (worthIt) PokerMove.CALL else PokerMove.FOLD)
                }
                else -> result(PokerMove.RAISE, size)
            }
        }

        if (spot.board.isEmpty()) {
            if (spot.stack + call <= spot.bigBlind * SHORT_BLINDS) {
                val push = if (spot.canRaise && call < spot.stack) PokerMove.ALL_IN else PokerMove.CALL
                return when {
                    spot.stack <= spot.bigBlind * LAST_BLINDS && win >= needed && edge >= 0.65 -> result(push)
                    edge >= style.shoveAt * (if (call > spot.bigBlind) 1.1 else 1.0) -> result(push)
                    call == 0 -> result(PokerMove.CHECK)
                    else -> result(PokerMove.FOLD)
                }
            }
            val standing = PokerOdds.standing(spot.hole)
            val raised = call > spot.bigBlind
            // 人越少，平常牌越值得玩。
            val company = when (opponents) { 1 -> 2.2f; 2 -> 1.6f; 3 -> 1.25f; in 4..6 -> 1f; else -> 0.8f }
            val limit = style.openRange * company * if (raised) 0.55f else 1f
            return when {
                standing <= limit * 0.4f && edge >= style.raiseAt * 0.85 -> bet()
                call == 0 -> result(PokerMove.CHECK)
                standing <= limit && win >= needed && (call <= spot.stack * 0.25 || worthIt) -> result(PokerMove.CALL)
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
            worthIt -> result(PokerMove.CALL)
            else -> result(PokerMove.FOLD)
        }
    }
}
