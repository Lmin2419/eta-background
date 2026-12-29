package io.github.mangi.eta.agent.poker

import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PokerPlayerTest {
    private class Desk(var picture: PokerPicture) : PokerScreen {
        val taps = mutableListOf<Pair<Int, Int>>()
        var online = false
        var onTap: (Int, Int) -> Unit = { _, _ -> }
        private var shown: PokerPicture? = null
        var whole = 0
        var dark = 0
        override fun look(fold: TableBox?): TableFrame? {
            if (shown === picture) return null
            val frame = picture.frame()
            fold?.let(PokerTableReader::lamp)?.let { if (frame.red(it.x, it.y) < it.red) { dark++; return null } }
            shown = picture
            whole++
            return frame
        }
        override fun tap(x: Int, y: Int) { taps += x to y; onTap(x, y) }
        override fun offline() = !online
        var nudges = 0
        var onUnblock: () -> Unit = { }
        override fun unblock() { nudges++; onUnblock() }
    }

    private class TimeUp : Exception()

    /** 用假时钟打一段时间。画面在 [change] 里按时间换。 */
    private fun play(desk: Desk, forMs: Long, scores: MutableList<PokerScore> = mutableListOf(),
        ask: suspend (String) -> String? = { null }, change: (Long) -> Unit = {}) {
        var now = 0L
        val player = PokerPlayer(desk, { scores += it }, Random(7), { now }, games = 300,
            plan = { spot, random, games -> PokerBrain.decide(spot, PokerStyle.STEADY, random, games) }, ask = ask, pause = {
            now += it
            change(now)
            if (now >= forMs) throw TimeUp()
        })
        try { runBlocking { player.play() } } catch (_: TimeUp) { }
    }

    private infix fun Pair<Int, Int>.on(box: TableBox) = first in box.left..box.right && second in box.top..box.bottom

    @Test fun foldsRubbishAndTapsAgainWhenTheTapWasLost() {
        val picture = PokerPicture().hole("2s 7d").pot(300, 200).stack(4000).turn(400)
        val desk = Desk(picture)
        play(desk, 1_000)
        assertEquals(1, desk.taps.size)
        assertTrue(desk.taps[0] on picture.fold)
        val again = Desk(picture)
        val scores = mutableListOf<PokerScore>()
        val next = PokerPicture().hole("As Ad").pot(30, 0).stack(4000)
        play(again, 6_000, scores) { if (it > 2_500) again.picture = next } // 第一下没点上，过一会儿再点一次
        assertEquals(2, again.taps.size)
        assertEquals(2, scores.last().hands)
    }

    /** 没轮到自己时只看弃牌按钮亮没亮，隔一会儿才整张看一次；一亮马上要整张、马上出手。 */
    @Test fun asksForTheWholePictureOnlyNowAndThenBetweenTurns() {
        val turn = PokerPicture().hole("2s 7d").pot(300, 200).stack(4000).turn(400)
        val desk = Desk(turn)
        var glances = 0
        play(desk, 9_000) { now ->
            // 对手在动：每次看画面都不一样。
            if (now in 200..8_000) desk.picture = PokerPicture().hole("As Ad").pot(300 + now.toInt(), 0).stack(4000)
            if (now == 8_000L) glances = desk.whole
            if (now > 8_000 && desk.picture !== turn && desk.taps.size == 1) desk.picture = PokerPicture().hole("2s 7c").pot(300, 200).stack(4000).turn(400)
        }
        assertTrue("整张图看了 $glances 次", glances in 8..16)
        assertTrue(desk.dark > 100)
        assertEquals(2, desk.taps.size)
    }

    /** 大模型说了算；没点上就照原来的再点，不重新问；它不回话或说胡话，本机顶上。 */
    @Test fun theModelDecidesAndThePhoneStepsIn() {
        val picture = PokerPicture().hole("2s 7d").pot(300, 200).stack(4000).turn(400)
        val desk = Desk(picture)
        val asked = mutableListOf<String>()
        val scores = mutableListOf<PokerScore>()
        play(desk, 2_500, scores, ask = { asked += it; "{\"move\":\"call\"}" })
        assertEquals(1, asked.size)
        assertEquals(2, desk.taps.size)
        assertTrue(desk.taps.all { it on picture.call })
        assertEquals(scores.last().decisions, scores.last().byModel)
        listOf<String?>(null, "I think", "{\"move\":\"dance\"}").forEach { reply ->
            val alone = Desk(picture)
            scores.clear()
            play(alone, 1_000, scores, ask = { reply })
            assertTrue(alone.taps.single() on picture.fold)
            assertEquals(0, scores.last().byModel)
        }
    }

    @Test fun picksASizeBeforeRaising() {
        val picture = PokerPicture().hole("As Ad").pot(100, 40).stack(4000).turn(40)
        val desk = Desk(picture)
        play(desk, 500)
        assertEquals(2, desk.taps.size)
        assertTrue(desk.taps[0].second < picture.fold.top && desk.taps[0].second > picture.fold.top - 40 * picture.scale)
        assertTrue(desk.taps[1] on picture.raise)
    }

    /** 对手刚加注时游戏会把跟注按钮锁一秒：等它亮起来，不能因为点不了就弃牌。 */
    @Test fun waitsForALockedCallButton() {
        val locked = PokerPicture().hole("As Ad").pot(100, 40).stack(4000).turn(40).lockCall()
        val desk = Desk(locked)
        val ready = PokerPicture().hole("As Ad").pot(100, 40).stack(4000).turn(40)
        play(desk, 1_800) { now -> if (now > 1_000) { assertTrue(desk.picture === ready || desk.taps.isEmpty()); desk.picture = ready } }
        assertTrue(desk.taps.isNotEmpty() && desk.taps.none { it on locked.fold })
    }

    @Test fun walksFromTheMenuIntoALocalGame() {
        val menu = PokerPicture().menu()
        for (row in 0..5) menu.button(30f, 380f + row * 56, 350f)
        val desk = Desk(menu)
        val local = PokerPicture().menu().button(12f, 700f, 190f).button(210f, 700f, 190f)
        desk.onTap = { _, _ -> desk.picture = if (desk.picture === menu) local else PokerPicture().hole("9s 9d").pot(30, 0).stack(5000) }
        val scores = mutableListOf<PokerScore>()
        play(desk, 4_000, scores)
        assertEquals(2, desk.taps.size)
        assertEquals(listOf(1, 1, 5000), scores.last().let { listOf(it.games, it.hands, it.stack) })
    }

    /** 输光或赢光以后，弹窗盖在牌桌上面：手牌还看得见，也要认出来接着打下一局。 */
    @Test fun startsAnotherGameFromThePopupOverTheTable() {
        val desk = Desk(PokerPicture().hole("5c Kh").pot(800, 0).stack(0).finished())
        desk.onTap = { _, _ -> desk.picture = PokerPicture().hole("9s 9d").pot(30, 0).stack(1000) }
        val scores = mutableListOf<PokerScore>()
        play(desk, 6_000, scores)
        assertEquals(1, desk.taps.size)
        assertTrue(desk.taps[0].first > 412)
        assertEquals(listOf(2, 1000), scores.last().let { listOf(it.games, it.stack) })
    }

    /** 输光以后电脑还会接着打：不干等，离桌、确认、从菜单重开一局。刚全下、牌还没发完时不能走。 */
    @Test fun leavesTheTableOnceBrokeAndStartsOver() {
        val menu = PokerPicture().menu()
        for (row in 0..5) menu.button(30f, 380f + row * 56, 350f)
        val asking = PokerPicture().pot(60, 0).finished()
        val desk = Desk(PokerPicture().hole("9s 9d").pot(900, 0).stack(0))
        desk.onTap = { x, y ->
            desk.picture = when {
                desk.picture === asking -> { assertTrue(x > 412); menu }
                desk.picture === menu -> PokerPicture().hole("9s 9d").pot(30, 0).stack(5000)
                else -> { assertTrue(x < 76 && y < 76); asking }
            }
        }
        val scores = mutableListOf<PokerScore>()
        play(desk, 25_000, scores) { now ->
            if (now < 14_000) assertTrue(desk.taps.isEmpty())
            if (now in 6_000..13_000) desk.picture = PokerPicture().pot(30 + now.toInt(), 0)
        }
        assertEquals(3, desk.taps.size)
        assertEquals(listOf(2, 5000), scores.last().let { listOf(it.games, it.stack) })
    }

    /** 手机慢时确认框过两秒才出来：这中间不能再点门，点在框外面会把它关掉。 */
    @Test fun waitsForASlowConfirmation() {
        val asking = PokerPicture().pot(60, 0).finished()
        val desk = Desk(PokerPicture().hole("9s 9d").pot(900, 0).stack(0))
        var askedAt = 0L
        var clock = 0L
        desk.onTap = { x, y ->
            if (x < 76 && y < 76) { assertEquals("门只能点一次", 0L, askedAt); askedAt = clock }
            else desk.picture = PokerPicture().hole("9s 9d").pot(30, 0).stack(5000)
        }
        play(desk, 20_000) { now ->
            clock = now
            if (now in 1_000..1_100) desk.picture = PokerPicture().pot(31, 0)
            if (askedAt > 0 && now == askedAt + 2_000) desk.picture = asking
        }
        assertEquals(2, desk.taps.size)
    }

    /** 确认框没认出来：按固定位置点「离开」，不能一直把它开了又关。 */
    @Test fun leavesEvenWhenTheConfirmationIsNotRecognised() {
        val menu = PokerPicture().menu()
        for (row in 0..5) menu.button(30f, 380f + row * 56, 350f)
        val desk = Desk(PokerPicture().hole("9s 9d").pot(900, 0).stack(0))
        desk.onTap = { x, y ->
            if (desk.picture === menu) desk.picture = PokerPicture().hole("9s 9d").pot(30, 0).stack(5000)
            else if (x > 76) { assertTrue(x in 430..716 && y in 966..1050); desk.picture = menu }
        }
        play(desk, 20_000) { now -> if (now in 1_000..1_100) desk.picture = PokerPicture().pot(31, 0) }
        assertEquals(3, desk.taps.size)
    }

    /** 左右两个按钮认出来的高度会差一两个像素，不管在屏幕哪个高度都要配得上。 */
    @Test fun pairsButtonsThatAreAPixelApart() {
        for (step in 0..12) {
            val top = 482f + step / 2f
            val picture = PokerPicture().pot(60, 0).button(55f, top, 142f).button(215f, top + 0.5f, 142f)
            assertTrue("$top", PokerLobby.finished(picture.frame())!!.left > 412)
        }
    }

    /** 弃牌以后手牌也认不出来，但筹码不是 0：接着等，不能离桌。 */
    @Test fun staysAtTheTableAfterFolding() {
        val desk = Desk(PokerPicture().hole("9s 9d").pot(900, 0).stack(500))
        play(desk, 30_000) { now -> if (now > 2_000) desk.picture = PokerPicture().pot(30 + now.toInt(), 0) }
        assertTrue(desk.taps.isEmpty())
    }

    @Test fun stopsTheMomentTheGameIsOnline() = stopsWith(PokerTrouble.NETWORK, Desk(PokerPicture().pot(30, 0)).apply { online = true })

    @Test fun givesUpWhenNoTableCanBeFound() = stopsWith(PokerTrouble.LOST, Desk(PokerPicture().menu()))

    /** 牌桌卡死不动（没轮到自己），也不能一直写着「正在打牌」。 */
    @Test fun givesUpWhenThePictureNeverChanges() = stopsWith(PokerTrouble.LOST, Desk(PokerPicture().hole("9s 9d").pot(30, 0).stack(5000)))

    /** 系统弹窗把牌桌盖暗了：过一会儿点「等待」，牌桌露出来就接着打。 */
    @Test fun dismissesTheNotRespondingDialogAndPlaysOn() {
        val desk = Desk(PokerPicture())
        val picture = PokerPicture().hole("2s 7d").pot(300, 200).stack(4000).turn(400)
        desk.onUnblock = { desk.picture = picture }
        play(desk, 12_000)
        assertEquals(1, desk.nudges)
        assertTrue(desk.taps.isNotEmpty() && desk.taps.all { it on picture.fold })
    }

    private fun stopsWith(trouble: PokerTrouble, desk: Desk) {
        try { play(desk, 120_000); fail("应当停下") } catch (stopped: PokerStopped) { assertEquals(trouble, stopped.trouble) }
        assertTrue(desk.taps.isEmpty())
    }
}
