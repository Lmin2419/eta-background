package io.github.mangi.eta.agent.poker

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/** 打不下去的原因，页面按它说人话。 */
internal enum class PokerTrouble { NOT_INSTALLED, NO_BACKGROUND, NETWORK, BUSY, TAKEN_OVER, NO_PICTURE, LOST }

internal class PokerStopped(val trouble: PokerTrouble, val detail: String = "") : Exception("${trouble.name} $detail".trim())

/** 打牌用到的那块屏。App 里接后台屏，单测和云端实测各有一份。 */
internal interface PokerScreen {
    /**
     * 最新一帧；画面和上次一样时返回 null。读不到会抛 [PokerStopped]。
     * 给了弃牌按钮的位置 [fold] 时，它没亮（没轮到自己）也返回 null，省得每次都传整张图。
     */
    fun look(fold: TableBox? = null): TableFrame?
    fun tap(x: Int, y: Int)
    /** 这款游戏是不是还断着网。 */
    fun offline(): Boolean
    /** 牌桌好一会儿没变化：要是被系统的「没有响应」弹窗盖住了，点「等待」。 */
    fun unblock() = Unit
}

/** 一次决定。四个毫秒数分别是：看画面、认牌、算牌、点按钮。 */
internal data class PokerStep(
    val table: PokerTable, val decision: PokerDecision, val raiseLabel: TableBox?,
    val lookMs: Long, val readMs: Long, val thinkMs: Long, val tapMs: Long,
) { val totalMs get() = lookMs + readMs + thinkMs + tapMs }

internal data class PokerScore(
    val games: Int = 0,
    val hands: Int = 0,
    val decisions: Int = 0,
    /** 其中大模型定的有几次。 */
    val byModel: Int = 0,
    val startStack: Int? = null,
    val stack: Int? = null,
    val last: PokerStep? = null,
    val totalMs: Long = 0,
    val slowestMs: Long = 0,
) { val averageMs get() = if (decisions == 0) 0 else totalMs / decisions }

/**
 * 盯着牌桌打牌：看一眼、认牌、照 [plan] 定动作、点按钮，没点上就再点一次。
 * 用户打开「大模型出牌」时，[ask] 把牌桌的文字和 [plan] 的建议交给它定；返回 null（没网、超时）就照 [plan] 打。
 */
internal class PokerPlayer(
    private val screen: PokerScreen,
    private val onScore: (PokerScore) -> Unit = {},
    private val random: Random = Random.Default,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    private val games: Int = 6_000,
    private val plan: (PokerSpot, Random, Int) -> PokerDecision = PokerPolicy::decide,
    /** 没打开「大模型出牌」时是 null，一次都不问。 */
    private val ask: (suspend (String) -> String?)? = null,
    private val pause: suspend (Long) -> Unit = { delay(it) },
) {
    /** 一帧画面和从里面认出来的东西；画面没变就一直用这一份，不再认一遍。 */
    private class View(val frame: TableFrame) {
        val table = PokerTableReader.read(frame)
        val again by lazy(LazyThreadSafetyMode.NONE) { PokerLobby.finished(frame) }
    }

    private data class Spot(val hole: List<Card>, val board: List<Card>, val toCall: Int?, val pot: Int?)

    private var score = PokerScore()
    private var lastHole: List<Card> = emptyList()
    private var acted: Spot? = null
    private var actedAt = 0L
    private var decided: PokerDecision? = null
    /** 这一手自己做过的动作，写进给大模型的话里。 */
    private val moves = mutableListOf<String>()
    private var waitingSince = 0L
    /** 最近几手看到的「最少要加多少」，最小的那个就是大盲注。 */
    private val steps = ArrayDeque<Int>()

    suspend fun play() {
        var checkedAt = clock()
        var seenTableAt = clock()
        var movedAt = clock()
        var nudgedAt = 0L
        var seen: List<Any?> = emptyList()
        var lobbyAt = 0L
        var view: View? = null
        var fold: TableBox? = null
        var viewedAt = 0L
        /** 筹码是 0、手里也没牌，从什么时候开始的。 */
        var brokeAt = 0L
        var doorAt = 0L
        /** 点过门、还没替它点确认框的固定位置。 */
        var asking = false
        while (true) {
            currentCoroutineContext().ensureActive()
            val began = clock()
            if (began - checkedAt > NETWORK_CHECK_MS) {
                checkedAt = began
                if (!screen.offline()) throw PokerStopped(PokerTrouble.NETWORK)
            }
            // 没轮到自己时只问弃牌按钮亮没亮；隔一会儿仍要整张看一次，好知道换了手、打完一局、牌桌有没有在动。
            val resting = brokeAt == 0L && view != null && view.table.onTable && !view.table.myTurn && view.table.nextHand == null
            val fresh = screen.look(fold.takeIf { resting && began - viewedAt < GLANCE_MS })
            val looked = clock()
            // 有人下注、弃牌、翻牌，牌桌内容就会变；按钮的闪光不算。一直没变，或者一直没进牌桌，都不能再写「正在打牌」。
            if (looked - movedAt > STILL_MS || looked - seenTableAt > LOST_MS) throw PokerStopped(PokerTrouble.LOST)
            if (looked - movedAt > BLOCKED_MS && looked - nudgedAt > BLOCKED_MS) { nudgedAt = looked; screen.unblock() }
            if (fresh != null) { view = View(fresh); viewedAt = looked }
            if (view == null) { pause(IDLE_MS); continue }
            val table = view.table
            val read = clock()
            if (table.myTurn) fold = table.fold
            if (table.onTable) seenTableAt = read
            val content = listOf(table.hole, table.board, table.pot, table.toCall, table.stack, table.opponents)
            if (content != seen) { seen = content; movedAt = read }
            val broke = table.onTable && table.hole.isEmpty() && score.stack == 0
            if (!broke) brokeAt = 0L else if (brokeAt == 0L) brokeAt = read
            when {
                table.nextHand != null -> { tap(table.nextHand); pause(LOBBY_MS) }
                table.myTurn && table.hole.size == 2 -> {
                    notice(table)
                    if (ready(table, read)) act(table, view.frame, looked - began, read - looked)
                }
                table.onTable && table.hole.size == 2 -> {
                    notice(table)
                    // 一局打完，牌桌还在弹窗底下。
                    if (read >= lobbyAt) view.again?.let { again ->
                        tap(again)
                        lobbyAt = read + LOADING_MS
                        newGame()
                    }
                }
                // 输光了，电脑还会自己接着打好几分钟：离桌，回菜单重开一局。
                // 确认框弹出来要一会儿，再点一次门等于点在框外面，会把它关掉：隔久一点才重点。
                broke && read - brokeAt > BROKE_MS -> {
                    val sure = view.again
                    if (sure != null) { asking = false; tap(sure); lobbyAt = read + LOBBY_MS; newGame() }
                    else if (read - doorAt > DOOR_MS) { doorAt = read; asking = true; tap(PokerControls.door(view.frame)) }
                    // 框早该出来了却没认出来：按它固定的位置点「离开」，不然会一直开了又关。没有框时那里是空桌面，点了没事。
                    else if (asking && read - doorAt > SURE_MS) { asking = false; tap(PokerControls.leave(view.frame)) }
                }
                read >= lobbyAt -> {
                    lobbyAt = read + LOBBY_MS
                    val next = PokerLobby.next(view.frame)
                    if (next != null) {
                        tap(next.box)
                        // 开一局要载入一会儿，别在载入时又点一次。
                        if (next.newGame) { lobbyAt = read + LOADING_MS; newGame() }
                    }
                }
            }
            pause(IDLE_MS)
        }
    }

    /** 上一局打过牌才算换了一局；设置页点第二下「开始」不算。 */
    private fun newGame() {
        if (score.games > 0 && score.stack == null) return
        lastHole = emptyList()
        steps.clear()
        score = score.copy(games = score.games + 1, startStack = null, stack = null)
        onScore(score)
    }

    /** 该不该现在就动手：刚点过的等它生效；公共牌还在翻、跟注按钮被游戏锁住时等一下，等久了就按看到的打。 */
    private fun ready(table: PokerTable, now: Long): Boolean {
        if (Spot(table.hole, table.board, table.toCall, table.pot) == acted && now - actedAt < TAP_WAIT_MS) return false
        if (!table.boardUnsure && table.call != null && table.toCall != null && table.pot != null) { waitingSince = 0; return true }
        if (waitingSince == 0L) waitingSince = now
        return now - waitingSince > UNSURE_MS
    }

    private suspend fun act(table: PokerTable, frame: TableFrame, lookMs: Long, readMs: Long) {
        waitingSince = 0
        val thinking = clock()
        val here = Spot(table.hole, table.board, table.toCall, table.pot)
        // 上一下没点上：照原来的决定再点，不重新问。
        val decision = decided?.takeIf { here == acted } ?: decide(table)
        decided = decision
        val thought = clock()
        val size = PokerControls.size(frame, table, decision.raiseBy).takeIf { decision.move == PokerMove.RAISE && table.raise != null }
        val target = when (decision.move) {
            PokerMove.FOLD -> table.fold
            PokerMove.CHECK, PokerMove.CALL -> table.call
            PokerMove.RAISE -> table.raise
            PokerMove.ALL_IN -> PokerControls.allIn(frame, table)
        } ?: table.call ?: table.fold ?: return
        if (size != null) { tap(size); pause(SIZE_MS) }
        tap(target)
        actedAt = clock()
        acted = here
        val step = PokerStep(table, decision, size, lookMs, readMs, thought - thinking, actedAt - thought)
        score = score.copy(decisions = score.decisions + 1, byModel = score.byModel + if (decision.byModel) 1 else 0, last = step, totalMs = score.totalMs + step.totalMs,
            slowestMs = maxOf(score.slowestMs, step.totalMs))
        onScore(score)
    }

    private suspend fun decide(table: PokerTable): PokerDecision {
        // 跟注金额认不出来时，当成一个底池那么大的下注，宁可少跟；底池认不出来时按跟注的两倍估。
        val toCall = table.toCall ?: maxOf(table.pot ?: 0, 40)
        val pot = table.pot ?: (toCall * 2)
        val stack = table.stack ?: score.stack ?: maxOf(toCall * 4, 1_000)
        val least = if (table.raiseTo != null && table.toCall != null && table.raiseTo < stack) table.raiseTo - table.toCall else 0
        if (least > 0) {
            // 翻牌前没人加注、翻牌后没人下注时，最少要加的正好是一个大盲：之前记的（盲注会翻倍）全作废。
            val exact = if (table.board.isEmpty()) toCall <= least && pot * 2 % least == 0 && pot >= least * 3 / 2 && pot * 2 / least % 2 == 1 else toCall == 0
            if (exact) steps.clear()
            steps.addLast(least)
            if (steps.size > 6) steps.removeFirst()
        }
        // 公共牌没认全就不主动加码。
        val spot = PokerSpot(table.hole, table.board, table.opponents ?: DEFAULT_OPPONENTS, pot, toCall, stack,
            canRaise = table.raise != null && !table.boardUnsure, bigBlind = steps.minOrNull() ?: 20)
        val planned = plan(spot, random, games)
        val decision = ask?.let { ask ->
            val question = PokerAdvisor.question(spot, moves, random, games, planned)
            ask(question.text)?.let { PokerAdvisor.decision(question, it) }
        } ?: planned
        moves += "${PokerAdvisor.street(spot)} ${decision.move.name.lowercase(Locale.ROOT).replace("_", " ")}"
        return decision
    }

    private fun notice(table: PokerTable) {
        val fresh = table.hole.size == 2 && table.hole != lastHole
        if (fresh) { lastHole = table.hole; moves.clear(); decided = null }
        val stack = table.stack ?: score.stack
        val next = score.copy(hands = score.hands + if (fresh) 1 else 0, stack = stack,
            startStack = score.startStack ?: stack, games = maxOf(1, score.games))
        if (next != score) { score = next; onScore(next) }
    }

    private fun tap(box: TableBox) = screen.tap(box.centerX, box.centerY)

    companion object {
        const val IDLE_MS = 50L
        const val GLANCE_MS = 700L
        const val SIZE_MS = 90L
        const val LOBBY_MS = 900L
        /** 一手打完停 5.5 秒才发下一手；过了这么久还没牌，才算真的出局。 */
        const val BROKE_MS = 8_000L
        const val DOOR_MS = 5_000L
        const val SURE_MS = 3_000L
        const val LOADING_MS = 3_000L
        const val TAP_WAIT_MS = 1_500L
        const val UNSURE_MS = 1_300L
        const val NETWORK_CHECK_MS = 5_000L
        const val LOST_MS = 60_000L
        const val STILL_MS = 90_000L
        const val BLOCKED_MS = 8_000L
        const val DEFAULT_OPPONENTS = 3
    }
}

/** 三个大按钮上面那一排小按钮：1/3、1/2、底池、全下。位置由游戏的排版算出来。 */
internal object PokerControls {
    private fun row(frame: TableFrame, table: PokerTable, left: Float, width: Float): TableBox? {
        val top = (table.fold ?: return null).top
        val s = frame.scale
        // 小按钮高 26，下面隔着 7 才是大按钮。
        return TableBox((left * s).toInt(), (top - 33 * s).toInt(), ((left + width) * s).toInt(), (top - 7 * s).toInt())
    }

    /** 左上角的门：离开牌桌，游戏会再问一次，样子和「一局结束」的弹窗一样，右边是离开。 */
    fun door(frame: TableFrame) = (38 * frame.scale).toInt().let { TableBox(0, 0, it, it) }

    /** 离桌确认框里「离开」按钮的中间：框在屏幕正中，字多字少只差十几。 */
    fun leave(frame: TableFrame): TableBox {
        val x = frame.width / 2 + (80 * frame.scale).toInt()
        val y = frame.height / 2 + (44 * frame.scale).toInt()
        return TableBox(x - 2, y - 2, x + 2, y + 2)
    }

    fun allIn(frame: TableFrame, table: PokerTable) = row(frame, table, 134f, 52f)

    fun size(frame: TableFrame, table: PokerTable, amount: Int): TableBox? {
        val pot = table.pot?.takeIf { it > 0 } ?: return row(frame, table, 50f, 38f)
        val (left, _) = listOf(8f to 1 / 3.0, 50f to 0.5, 92f to 1.0).minBy { abs(it.second - amount.toDouble() / pot) }
        return row(frame, table, left, 38f)
    }
}

/** 不在牌桌上时（刚打开、一局打完）下一步点哪里：只会进「本地牌局」，不碰联网的入口。 */
internal object PokerLobby {
    private const val MENU_ITEMS = 6

    class Next(val box: TableBox, val newGame: Boolean)

    fun next(frame: TableFrame): Next? {
        val buttons = buttons(frame)
        // 首页：一列六个等宽、等距的按钮，第二个是「开始本地牌局」。上下都是联网的入口，所以少认一个都不点。
        val column = buttons.sortedBy { it.top }.groupBy { first -> buttons.first { abs(it.left - first.left) < 4 * frame.scale && abs(it.width - first.width) < 6 * frame.scale } }
            .values.maxByOrNull { it.size }.orEmpty()
        val gaps = column.zipWithNext { a, b -> b.top - a.top }
        if (column.size == MENU_ITEMS && gaps.max() - gaps.min() < 4 * frame.scale) return Next(column[1], false)
        // 本地牌局设置页、一局结束的弹窗：并排两个，右边那个是「开始」「再来一局」。
        return pair(frame, buttons.filter { it.bottom < frame.height * 0.92f })?.let { Next(it, true) }
    }

    /** 牌桌上盖着「一局结束」的弹窗时，返回「再来一局」。弹窗在屏幕正中，下面的加注按钮不算。 */
    fun finished(frame: TableFrame): TableBox? =
        pair(frame, buttons(frame, frame.height * 33 / 100, frame.height * 72 / 100)
            .filter { it.top > frame.height * 0.35f && it.bottom < frame.height * 0.7f })

    /**
     * 并排、一样大的两个按钮，返回右边那个；有好几排时取最下面一排。
     * 两两比高低，不按高度分格子：同一排的两个差一个像素也可能分到两格里，就配不上对了。
     */
    private fun pair(frame: TableFrame, buttons: List<TableBox>): TableBox? =
        buttons.filter { right ->
            buttons.count { abs(it.centerY - right.centerY) < 6 * frame.scale } == 2 && buttons.any { left ->
                abs(left.centerY - right.centerY) < 6 * frame.scale && abs(left.width - right.width) < 6 * frame.scale && right.left - left.left >= left.width
            }
        }.maxByOrNull { it.centerY }

    /**
     * 宽按钮：上下两条等长的边，中间隔着一个按钮的高度。
     * 深色主题里是描边的（边是细线，两侧都分明），浅色主题里是整块白的（边只有外侧分明）。
     */
    fun buttons(frame: TableFrame, from: Int = 0, until: Int = frame.height): List<TableBox> {
        val s = frame.scale
        val gap = (3 * s).toInt()
        val shortest = (90 * s).toInt()
        val edges = mutableListOf<TableBox>()
        fun light(x: Int, y: Int) = frame.red(x, y) + frame.green(x, y) + frame.blue(x, y)
        for (y in max(gap, from) until min(until, frame.height - gap)) {
            fun edge(x: Int): Boolean {
                val here = light(x, y)
                val above = abs(here - light(x, y - gap))
                val below = abs(here - light(x, y + gap))
                return above > 120 && (below > 120 || below < 24) || below > 120 && above < 24
            }
            var x = 0
            while (x < frame.width) {
                val left = x
                val shade = light(x, y)
                while (x < frame.width && abs(light(x, y) - shade) < 60 && edge(x)) x += 2
                if (x - left >= shortest) {
                    val above = edges.lastOrNull { it.bottom >= y - 1 && abs(it.left - left) < 3 * s && abs(it.right - x) < 3 * s }
                    if (above != null) { edges.remove(above); edges += above.copy(bottom = y + 1) } else edges += TableBox(left, y, x, y + 1)
                }
                if (x == left) x += 2
            }
        }
        val found = mutableListOf<TableBox>()
        var used = emptySet<TableBox>()
        for (top in edges.sortedBy { it.top }) {
            if (top in used || top.height > 4 * s) continue
            val bottom = edges.filter { it.top > top.bottom && abs(it.left - top.left) < 3 * s && abs(it.right - top.right) < 3 * s }
                .minByOrNull { it.top }?.takeIf { it.bottom - top.top in (30 * s).toInt()..(58 * s).toInt() } ?: continue
            used = used + bottom
            val box = TableBox(top.left, top.top, top.right, bottom.bottom)
            // 描边和里面的底各有一条边，同一个按钮只算一次。
            if (found.none { box.centerX in it.left..it.right && box.centerY in it.top..it.bottom }) found += box
        }
        return found
    }
}
