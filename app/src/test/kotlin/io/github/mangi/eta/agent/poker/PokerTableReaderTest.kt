package io.github.mangi.eta.agent.poker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PokerTableReaderTest {
    private fun read(picture: PokerPicture) = PokerTableReader.read(picture.frame())

    @Test fun readsEveryCardAtSeveralSizes() {
        for (scale in listOf(2f, 2.625f, 3f)) for (code in 0 until 52 step 2) {
            val hole = listOf(Card(code), Card(code + 1))
            assertEquals(hole, read(PokerPicture(scale).hole(hole.joinToString(" ") { text(it) })).hole)
        }
    }

    @Test fun readsTheWholeTableOnMyTurn() {
        val table = read(PokerPicture().hole("As Td").board("2h 7c Kd 9s").pot(120, 40).stack(4980).turn(40))
        assertTrue(table.myTurn && table.onTable && !table.boardUnsure)
        assertEquals(Card.parse("As Td"), table.hole)
        assertEquals(Card.parse("2h 7c Kd 9s"), table.board)
        assertEquals(listOf(40, 160, 4980), listOf(table.toCall, table.pot, table.stack))
        assertEquals(0, read(PokerPicture().hole("As Td").pot(30, 0).turn(0)).toCall)
    }

    @Test fun waitingAndMenusAreNotMyTurn() {
        val waiting = read(PokerPicture().hole("As Td").pot(30, 0))
        assertTrue(waiting.onTable)
        assertFalse(waiting.myTurn)
        val menu = read(PokerPicture().menu().button(30f, 300f, 350f))
        assertFalse(menu.onTable || menu.myTurn)
        assertNull(menu.pot)
    }

    /** 对手坐满一圈，上下都要数；弃了牌的不算。 */
    @Test fun countsEveryRivalStillHoldingCards() {
        val picture = PokerPicture().hole("As Td").pot(30, 0).turn(20)
        assertNull(read(picture).opponents)
        picture.rival(200f, 110f).rival(50f, 190f).rival(340f, 190f, folded = true).rival(50f, 530f).rival(340f, 530f, folded = true).rival(340f, 625f)
        assertEquals(4, read(picture).opponents)
        assertEquals(2, read(picture).hole.size)
    }

    @Test fun onlyTheFinishedPopupOffersAnotherGame() {
        val table = PokerPicture().hole("As Td").pot(300, 0).stack(0)
        assertNull(PokerLobby.finished(table.frame()))
        assertNull(PokerLobby.finished(PokerPicture().hole("As Td").pot(300, 0).turn(20).frame()))
        assertTrue(PokerLobby.finished(table.finished().frame())!!.centerX > 412)
    }

    /** 少看一张公共牌会算错胜率：位置对不上就说「没认全」，不能当成翻牌圈。 */
    @Test fun aHalfDealtBoardIsReportedAsUnsure() {
        val table = read(PokerPicture().hole("As Td").board("2h 7c").turn(0))
        assertTrue(table.board.isEmpty() && table.boardUnsure)
    }

    @Test fun theLobbyOnlyEverEntersTheLocalGame() {
        val start = PokerPicture().menu()
        for (row in 0..5) start.button(30f, 380f + row * 56, 350f)
        val first = PokerLobby.next(start.frame())!!
        assertEquals((380 + 56 + 24) * 2, first.box.centerY)
        assertFalse(first.newGame)
        val local = PokerPicture().menu().button(12f, 700f, 190f).button(210f, 700f, 190f)
        val begin = PokerLobby.next(local.frame())!!
        assertTrue(begin.newGame && begin.box.centerX > 412)
        assertNull(PokerLobby.next(PokerPicture().hole("As Td").pot(30, 0).turn(20).frame()))
    }

    /** 手机多半是浅色主题：按钮是整块白的。少认一个就分不清哪个是本地牌局，宁可不点。 */
    @Test fun theLightMenuIsReadTooAndAMissingButtonMeansNoTap() {
        val menu = PokerPicture().menu()
        for (row in 0..5) menu.button(30f, 330f + row * 56, 350f, light = true)
        assertEquals((330 + 56 + 24) * 2, PokerLobby.next(menu.frame())!!.box.centerY)
        for (missing in 0..5) {
            val broken = PokerPicture().menu()
            for (row in 0..5) if (row != missing) broken.button(30f, 330f + row * 56, 350f, light = true)
            assertNull(PokerLobby.next(broken.frame()))
        }
    }

    /** 弃牌以后，别人摊开的两张牌不是我的新一手。 */
    @Test fun aRivalsShownCardsAreNotMine() {
        val table = PokerTableReader.read(PokerPicture().board("6s 3d Ad Ah 8d").shown("9d 9h").pot(230, 0).frame())
        assertTrue(table.hole.isEmpty())
        assertNull(table.stack)
        assertEquals(5, table.board.size)
        assertEquals(2, PokerTableReader.read(PokerPicture().hole("Qs Tc").shown("9d 9h").frame()).hole.size)
    }

    /** 连着看很多帧时草稿是同一份：上一帧留下的痕迹不能影响下一帧。 */
    @Test fun readingWithAReusedDeskMatchesAFreshOne() {
        val desk = TableFrame.Desk()
        val frames = listOf(PokerPicture().hole("As Kd").board("2h 9d Ts").pot(230, 0).frame(), PokerPicture().hole("Qs Tc").frame(),
            PokerPicture().board("6s 3d Ad Ah 8d").shown("9d 9h").pot(230, 0).frame())
        for (frame in frames + frames.reversed())
            assertEquals(PokerTableReader.read(frame), PokerTableReader.read(TableFrame(frame.width, frame.height, frame.scale, frame.pixels, desk)))
    }

    @Test fun redInTheMenuBackgroundIsNotAFoldButton() {
        val table = PokerTableReader.read(PokerPicture().menu().frame())
        assertNull(table.fold)
        assertFalse(table.onTable)
    }

    private fun text(card: Card) = "${"23456789TJQKA"[card.rank]}${"shdc"[card.suit]}"
}
