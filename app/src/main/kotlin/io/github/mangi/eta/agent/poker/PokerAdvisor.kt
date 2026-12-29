package io.github.mangi.eta.agent.poker

import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * 用户打开「大模型出牌」时，这里把牌桌写成一小段字，再把它的回答变成动作。
 * 胜率和够本的数在本机算好当事实给它，它不用自己算，回得才快。只有字，没有画面。
 */
internal object PokerAdvisor {
    /** 对手怎么打，照 PokerTH 2.1.12 默认的电脑引擎写。这一版提示词还没和旧规则比出输赢。 */
    val PROMPT = """
        You are an expert at winning single-table no-limit Texas hold'em tournaments against the computer players of a poker game. The goal is to finish first: blinds double every 8 hands, so stacks get short fast and waiting for perfect hands loses.
        How these computer players behave:
        - Before the flop they are tight and play by position. They open about 12% of hands early, 18% in the middle, 28% late, 45% on the button, usually to 3bb. They fold almost everything else, so stealing the blinds works well.
        - Facing a raise they continue only with roughly pairs 55+, AT suited, AQ and better (the big blind defends wider), and re-raise only JJ+, AK, AQ suited.
        - With 12bb or less they only go all in or fold.
        - After the flop they bet when their hand is well ahead, call only when the price is right, and fold otherwise. They bluff now and then, about one time in six, when last to act against one or two opponents.
        The win chances and the price are exact; trust them and do not recompute. "Strong hands" means the best 35% of hands.
        "Trained line" is the best move found by playing millions of hands against these same opponents. Follow it unless you have a clear reason not to.
        With 10bb or less, think only of all in or fold, and go all in with any reasonable hand when nobody has raised.
        Reply with JSON only: {"move":"fold|check|call|raise|allin","to_pot":0.33|0.5|1}  (to_pot = all the chips you put in when raising, as a part of the pot)
    """.trimIndent()

    /** 一次要问的话，和从里面读得出的两个数。 */
    class Question(val spot: PokerSpot, val text: String, val winRate: Double, val needed: Double)

    /** [moves] 是这一手自己前面做过什么。 */
    fun question(spot: PokerSpot, moves: List<String>, random: Random = Random.Default, games: Int = 6_000, planned: PokerDecision? = null): Question {
        val opponents = spot.opponents.coerceIn(1, 9)
        val call = min(spot.toCall, spot.stack)
        val any = PokerOdds.winRate(spot.hole, spot.board, opponents, 1f, games / 2, random)
        val strong = PokerOdds.winRate(spot.hole, spot.board, opponents, STRONG, games / 2, random)
        val needed = if (call == 0) 0.0 else call.toDouble() / max(1, spot.pot + call)
        fun blinds(chips: Int) = String.format(Locale.ROOT, "%.1fbb", chips / spot.bigBlind.toDouble())
        fun percent(rate: Double) = "${(rate * 100).roundToInt()}%"
        val text = "${street(spot)}. Hand ${spot.hole.joinToString(" ")} (${made(spot.hole, spot.board)}). " +
            "Board ${spot.board.joinToString(" ").ifEmpty { "-" }}. Opponents in hand $opponents. " +
            "Pot ${blinds(spot.pot)}. To call ${blinds(call)}. Stack ${blinds(spot.stack)}. " +
            "Win chance vs any hands ${percent(any)}, vs strong hands ${percent(strong)}, fair share ${percent(1.0 / (opponents + 1))}. " +
            "Needed to call ${percent(needed)}. My actions so far: ${moves.joinToString(", ").ifEmpty { "none" }}." +
            (planned?.let { " Trained line: ${it.move.name.lowercase(Locale.ROOT).replace("_", " ")}${if (it.move == PokerMove.RAISE) " ${blinds(it.raiseBy)} in total" else ""}." } ?: "")
        return Question(spot, text, any, needed)
    }

    fun street(spot: PokerSpot) = when (spot.board.size) { 0 -> "preflop"; 3 -> "flop"; 4 -> "turn"; else -> "river" }

    /** 看不懂它回了什么就返回 null。点不了的动作换成点得了的，能白看牌时绝不弃牌。 */
    fun decision(question: Question, reply: String): PokerDecision? {
        val spot = question.spot
        val call = min(spot.toCall, spot.stack)
        val follow = if (call == 0) PokerMove.CHECK else PokerMove.CALL
        val canRaise = spot.canRaise && call < spot.stack
        val part = SIZE.find(reply)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.5
        val size = (spot.pot * part.coerceIn(0.33, 1.0)).toInt().coerceAtLeast(spot.bigBlind * 2)
        val move = when (MOVE.findAll(reply).lastOrNull()?.groupValues?.get(1)?.lowercase(Locale.ROOT)) {
            "fold" -> if (call == 0) PokerMove.CHECK else PokerMove.FOLD
            "check", "call" -> follow
            // 加完就剩不下多少了，干脆全下。
            "raise", "bet" -> if (!canRaise) follow else if (size + call >= spot.stack * 0.8) PokerMove.ALL_IN else PokerMove.RAISE
            "allin", "all_in", "all-in" -> if (canRaise) PokerMove.ALL_IN else follow
            else -> return null
        }
        return PokerDecision(move, question.winRate, question.needed, if (move == PokerMove.RAISE) size else 0, byModel = true)
    }

    private fun made(hole: List<Card>, board: List<Card>): String {
        val suited = hole[0].suit == hole[1].suit
        if (board.isEmpty()) return if (hole[0].rank == hole[1].rank) "pocket pair" else if (suited) "suited" else "offsuit"
        val all = hole + board
        val same = all.groupBy { it.rank }.values.map { it.size }.sortedDescending()
        val flush = all.groupBy { it.suit }.values.maxOf { it.size }
        val ranks = all.map { it.rank }.toSet().let { if (ACE in it) it + -1 else it }
        val run = (-1..ACE - 4).maxOf { low -> (low..low + 4).count { it in ranks } }
        val name = when {
            same[0] == 4 -> "quads"
            same[0] == 3 && same.getOrElse(1) { 0 } >= 2 -> "full house"
            flush >= 5 -> "flush"
            run == 5 -> "straight"
            same[0] == 3 -> "three of a kind"
            same[0] == 2 && same[1] == 2 -> "two pair"
            same[0] == 2 -> "one pair"
            else -> "high card"
        }
        val more = board.size < 5
        return name + (if (more && flush == 4) ", flush draw" else "") + if (more && run == 4) ", straight draw" else ""
    }

    private const val STRONG = 0.35f
    private const val ACE = 12
    private val MOVE = Regex("\"move\"\\s*:\\s*\"([\\w-]+)\"")
    private val SIZE = Regex("\"to_pot\"\\s*:\\s*\"?([0-9.]+)")
}
