package io.github.mangi.eta.agent.poker

import java.io.IOException
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PokerAdvisorTest {
    private fun question(toCall: Int = 0, stack: Int = 2_000, canRaise: Boolean = true, moves: List<String> = emptyList()) =
        PokerAdvisor.question(PokerSpot(Card.parse("As Kd"), Card.parse("Ah 7c 2s"), 2, 100, toCall, stack, canRaise), moves, Random(1), 400)

    private fun move(reply: String, question: PokerAdvisor.Question = question()) = PokerAdvisor.decision(question, reply)

    @Test fun theQuestionCarriesTheFacts() {
        val text = question(50, moves = listOf("preflop raise")).text
        listOf("flop.", "one pair", "Opponents in hand 2", "Pot 5.0bb", "To call 2.5bb", "Needed to call 33%", "preflop raise").forEach { assertTrue("$it: $text", it in text) }
    }

    @Test fun repliesBecomeMovesThatCanBeTapped() {
        val raise = move("```json\n{\"move\": \"raise\", \"to_pot\": 0.5}\n```")!!
        assertEquals(PokerMove.RAISE, raise.move)
        assertEquals(50, raise.raiseBy)
        assertTrue(raise.byModel)
        assertEquals(PokerMove.CHECK, move("{\"move\":\"fold\"}")!!.move) // 能白看牌就不弃
        assertEquals(PokerMove.CALL, move("{\"move\":\"raise\"}", question(50, canRaise = false))!!.move)
        assertEquals(PokerMove.ALL_IN, move("{\"move\":\"raise\",\"to_pot\":1}", question(50, stack = 150))!!.move)
        assertEquals(PokerMove.CALL, move("{\"move\":\"allin\"}", question(50, stack = 50))!!.move)
        assertNull(move("no idea"))
    }

    @Test fun aSilentModelGetsARest() = runBlocking {
        var now = 1_000L
        var asked = 0
        val model = PokerModel({ false }, { now }) { _, _, _ -> asked++; throw IOException("down") }
        repeat(5) { assertNull(model.reply("q")) }
        assertEquals(PokerModel.MISSES, asked)
        now += PokerModel.REST_MS + 1
        model.reply("q")
        assertEquals(PokerModel.MISSES + 1, asked)
        assertNull(PokerModel({ true }, { now }) { _, _, _ -> error("no network, must not ask") }.reply("q"))
    }
}
