package io.github.mangi.eta.agent.poker

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PokerPolicyTest {
    private fun spot(hole: String, board: String = "", opponents: Int = 1, pot: Int = 60, toCall: Int = 0, stack: Int = 2_000) =
        PokerSpot(Card.parse(hole), Card.parse(board), opponents, pot, toCall, stack, bigBlind = 20)

    @Test fun everySituationHasAPlaceInTheTable() {
        assertEquals(PokerPolicy.STATES, POKER_POLICY_TABLE.length)
        assertTrue(POKER_POLICY_TABLE.all { it == '.' || it - '0' in 0 until PokerPolicy.MOVES })
        val random = Random(5)
        repeat(20_000) {
            val deck = (0 until 52).shuffled(random).map(::Card)
            val spot = PokerSpot(deck.take(2), deck.subList(2, 2 + listOf(0, 3, 4, 5).random(random)), random.nextInt(1, 10),
                random.nextInt(0, 60_000), random.nextInt(0, 9_000), random.nextInt(1, 50_000), bigBlind = 20 shl random.nextInt(9))
            assertTrue(PokerPolicy.state(spot, random.nextDouble()) in 0 until PokerPolicy.STATES)
        }
    }

    @Test fun freeCardsAreTakenAndMonstersArePlayed() {
        val random = Random(3)
        repeat(300) {
            val deck = (0 until 52).shuffled(random).map(::Card)
            val move = PokerPolicy.decide(PokerSpot(deck.take(2), deck.subList(2, 5), 3, 100, 0, 900), random, 200).move
            assertTrue(move != PokerMove.FOLD && move != PokerMove.CALL)
        }
        assertTrue(PokerPolicy.decide(spot("As Ah", pot = 90, toCall = 60), random, 500).move != PokerMove.FOLD)
        assertTrue(PokerPolicy.decide(spot("As Ah", "Ad Ac 2s", pot = 400, toCall = 200), random, 500).move != PokerMove.FOLD)
    }

    @Test fun raisesAreCountedTheWayTheGameCountsThem() {
        val call = spot("As Kd", "Ah 7c 2s", pot = 300, toCall = 100)
        assertEquals(300, PokerPolicy.decision(call, 4, 0.8).raiseBy)
        assertEquals(PokerMove.ALL_IN, PokerPolicy.decision(call.copy(stack = 250), 4, 0.8).move)
        assertEquals(PokerMove.CALL, PokerPolicy.decision(call.copy(canRaise = false), 5, 0.8).move)
        assertEquals(PokerMove.CHECK, PokerPolicy.decision(spot("7s 2d"), 0, 0.1).move)
    }
}
