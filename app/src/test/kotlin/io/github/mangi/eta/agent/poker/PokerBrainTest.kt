package io.github.mangi.eta.agent.poker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PokerBrainTest {
    private fun spot(hole: String, board: String = "", opponents: Int = 2, pot: Int = 60, toCall: Int = 0, stack: Int = 2_000, bigBlind: Int = 20) =
        PokerSpot(Card.parse(hole), Card.parse(board), opponents, pot, toCall, stack, bigBlind = bigBlind)

    @Test fun winRatesMatchPublishedNumbers() {
        fun rate(hole: String, opponents: Int) = PokerOdds.winRate(Card.parse(hole), emptyList(), opponents, games = 60_000, random = Random(7))
        assertEquals(0.852, rate("As Ah", 1), 0.01)
        assertEquals(0.492, rate("As Ah", 5), 0.01)
        assertEquals(0.670, rate("As Ks", 1), 0.01)
        assertEquals(0.346, rate("7s 2h", 1), 0.01)
    }

    @Test fun handsRankInTheRightOrder() {
        val board = Card.parse("Ts 9s 8s 2h 2d").map { it.code }.toIntArray()
        fun value(text: String) = Card.parse(text).let { PokerOdds.strength(it[0].code, it[1].code, board) }
        val order = listOf("Js Qs", "2s 2c", "Th Td", "As 3s", "Jh Qh", "2c Ac", "Tc 9h", "Ah Kh").map(::value)
        assertEquals(order.sortedDescending(), order)
        assertEquals(order.size, order.toSet().size)
        val wheel = Card.parse("2h 3d 4c 9s Kd").map { it.code }.toIntArray()
        val low = Card.parse("As 5h").let { PokerOdds.strength(it[0].code, it[1].code, wheel) }
        assertEquals(4, low shr 20)
    }

    @Test fun nobodyFoldsWhenCheckingIsFree() {
        val random = Random(3)
        repeat(300) {
            val deck = (0 until 52).shuffled(random).map(::Card)
            val board = deck.subList(2, 2 + listOf(0, 3, 4, 5).random(random))
            PokerStyle.entries.forEach { style ->
                val move = PokerBrain.decide(PokerSpot(deck.take(2), board, 3, 100, 0, 900), style, random, 200).move
                assertTrue("$style folded for free", move != PokerMove.FOLD && move != PokerMove.CALL)
            }
        }
    }

    @Test fun greatHandsBetAndHopelessHandsLeave() {
        PokerStyle.entries.forEach { style ->
            assertTrue(PokerBrain.decide(spot("As Ah", "Ad 7c 2s"), style, Random(1)).move in listOf(PokerMove.RAISE, PokerMove.ALL_IN))
            assertEquals(PokerMove.FOLD, PokerBrain.decide(spot("7s 2h", "Ad Kc Qs", pot = 300, toCall = 200), style, Random(1)).move)
            assertEquals(PokerMove.FOLD, PokerBrain.decide(spot("7s 2h", toCall = 100, pot = 130), style, Random(1)).move)
        }
    }

    /** 筹码见底还一口一口地弃，只会被盲注磨光；底池够大时，剩一点也该跟。 */
    @Test fun aShortStackGoesAllInInsteadOfBleedingAway() {
        PokerStyle.entries.forEach { style ->
            assertEquals("$style", PokerMove.ALL_IN, PokerBrain.decide(spot("Js Th", opponents = 1, pot = 300, toCall = 100, stack = 200, bigBlind = 200), style, Random(1)).move)
            assertEquals("$style", PokerMove.ALL_IN, PokerBrain.decide(spot("As Kd", opponents = 3, pot = 300, toCall = 200, stack = 1_200, bigBlind = 200), style, Random(1)).move)
            assertEquals("$style", PokerMove.FOLD, PokerBrain.decide(spot("7s 2h", opponents = 3, pot = 300, toCall = 200, stack = 1_200, bigBlind = 200), style, Random(1)).move)
            assertEquals("$style", PokerMove.CALL, PokerBrain.decide(spot("Qh Tc", "As 9c 9h 7d", opponents = 1, pot = 1_860, toCall = 400, stack = 400, bigBlind = 100), style, Random(1)).move)
        }
    }

    @Test fun boldStylesPlayMoreHandsAndRaiseMore() {
        val sims = PokerStyle.entries.map { style ->
            val random = Random(11)
            PokerTableSim(random, List(6) { seat ->
                { spot: PokerSpot -> PokerBrain.decide(spot, if (seat == 0) style else PokerStyle.BALANCED, random, 150) }
            }).also { it.play(400) }
        }
        sims.zip(PokerStyle.entries).forEach { (sim, style) ->
            println("POKER $style 入局 ${sim.entered[0] * 100 / sim.hands}% 加注 ${sim.raises[0]} 跟注 ${sim.calls[0]} 净 ${sim.net[0]}")
        }
        assertTrue(sims[0].entered[0] < sims[1].entered[0] && sims[1].entered[0] < sims[2].entered[0])
        assertTrue(sims[0].raises[0] < sims[1].raises[0] && sims[1].raises[0] < sims[2].raises[0])
    }
}
