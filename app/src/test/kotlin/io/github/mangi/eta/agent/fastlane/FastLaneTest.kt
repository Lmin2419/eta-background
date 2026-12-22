package io.github.mangi.eta.agent.fastlane

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 22 号方案第 1a 期：路线执行器 [FastLane] 的规则，每条一个小屏幕。 */
@RunWith(RobolectricTestRunner::class)
class FastLaneTest {
    private class Screen {
        val nodes = JSONArray().also { it.put(JSONObject().put("i", 0).put("c", "FrameLayout").put("b", "[0,0][1080,2520]")) }

        fun add(t: String? = null, d: String? = null, c: String = "TextView", b: IntArray, f: String = ""): Int {
            val i = nodes.length()
            val node = JSONObject().put("i", i).put("c", c).put("b", "[${b[0]},${b[1]}][${b[2]},${b[3]}]")
            t?.let { node.put("t", it) }
            d?.let { node.put("d", it) }
            if (f.isNotEmpty()) node.put("f", f)
            nodes.put(node)
            return i
        }

        /** 设置类的一行：可点的行 + 标题；[switch] 是 k / u 时右边带开关，[split] 时开关单独能点。 */
        fun row(title: String, y: Int, switch: String? = null, split: Boolean = false): Pair<Int, Int?> {
            val row = add(c = "LinearLayout", b = intArrayOf(0, y, if (split) 860 else 1080, y + 200), f = "c")
            add(t = title, b = intArrayOf(60, y + 30, 800, y + 100))
            val toggle = switch?.let { add(c = "Switch", b = intArrayOf(880, y + 40, 1040, y + 160), f = (if (split) "c" else "") + it) }
            return row to toggle
        }

        fun scrollable() = add(c = "RecyclerView", b = intArrayOf(0, 280, 1080, 2400), f = "s")
    }

    private val lane = FastLane()

    private fun tapped(decision: FastLane.Decision): Int {
        assertTrue("应为点按：$decision", decision is FastLane.Decision.Tap)
        return (decision as FastLane.Decision.Tap).target.index
    }

    @Test fun theRowWinsOverThePageTitleWithTheSameName() {
        val s = Screen()
        s.add(t = "勿扰", b = intArrayOf(170, 140, 700, 220))
        val (row, _) = s.row("勿扰", 300, switch = "u")
        assertEquals(row, tapped(lane.decide(s.nodes, FastRoute.Step.Tap("勿扰"))))
    }

    @Test fun switchesFollowSynonymsAndSkipWhenAlreadyThere() {
        val s = Screen()
        val (_, toggle) = s.row("WLAN", 300, switch = "u", split = true)
        val decision = lane.decide(s.nodes, FastRoute.Step.Toggle("Wi-Fi", on = true))
        assertEquals(toggle, tapped(decision))
        assertEquals(FastLane.How.SYNONYM, (decision as FastLane.Decision.Tap).how)

        val on = Screen()
        on.row("蓝牙", 300, switch = "k", split = true)
        assertTrue(lane.decide(on.nodes, FastRoute.Step.Toggle("蓝牙", on = true)) is FastLane.Decision.Skip)
        // 「点蓝牙」是进那一行，不是拨开关。
        val (row, _) = on.row("蓝牙耳机", 520)
        assertTrue(row > 0)
        assertEquals(1, tapped(lane.decide(on.nodes, FastRoute.Step.Tap("蓝牙"))))
    }

    @Test fun aRowWhoseSwitchCannotBeTappedAloneIsTappedAsAWhole() {
        val s = Screen()
        val (row, _) = s.row("省电模式", 300, switch = "u")
        assertEquals(row, tapped(lane.decide(s.nodes, FastRoute.Step.Toggle("省电模式", on = true))))
        val plain = Screen()
        plain.row("勿扰", 300)
        val decision = lane.decide(plain.nodes, FastRoute.Step.Toggle("勿扰", on = true))
        assertEquals(FastLane.Reason.NO_SWITCH, (decision as FastLane.Decision.HandBack).reason)
    }

    @Test fun payingSendingDeletingCallingAndLoggingInAreHandedBack() {
        for (label in listOf("发送", "确认支付", "删除", "确认呼叫快车", "登录", "提交订单")) {
            val s = Screen()
            s.add(t = label, c = "Button", b = intArrayOf(40, 2200, 1040, 2380), f = "c")
            val decision = lane.decide(s.nodes, FastRoute.Step.Tap(label))
            assertEquals(label, FastLane.Reason.SENSITIVE, (decision as FastLane.Decision.HandBack).reason)
        }
    }

    @Test fun sameNamesNeedNear() {
        val s = Screen()
        s.add(t = "寻香山茶", b = intArrayOf(560, 440, 1040, 510))
        val first = s.add(t = "选规格", c = "Button", b = intArrayOf(820, 700, 1050, 800), f = "c")
        s.add(t = "伯牙绝弦", b = intArrayOf(560, 880, 1040, 950))
        val second = s.add(t = "选规格", c = "Button", b = intArrayOf(820, 1140, 1050, 1240), f = "c")
        val ambiguous = lane.decide(s.nodes, FastRoute.Step.Tap("选规格"))
        assertEquals(FastLane.Reason.AMBIGUOUS, (ambiguous as FastLane.Decision.HandBack).reason)
        assertEquals(second, tapped(lane.decide(s.nodes, FastRoute.Step.Tap("选规格", near = "伯牙绝弦"))))
        assertEquals(first, tapped(lane.decide(s.nodes, FastRoute.Step.Tap("选规格", near = "寻香山茶"))))
    }

    @Test fun missingNamesScrollThreeTimesThenHandBack() {
        val s = Screen()
        s.scrollable()
        s.row("显示", 300)
        assertEquals(FastLane.Decision.ScrollDown, lane.decide(s.nodes, FastRoute.Step.Tap("电池"), scrolled = 0))
        assertEquals(FastLane.Decision.ScrollDown, lane.decide(s.nodes, FastRoute.Step.Tap("电池"), scrolled = 2))
        val decision = lane.decide(s.nodes, FastRoute.Step.Tap("电池"), scrolled = 3)
        assertEquals(FastLane.Reason.NOT_FOUND, (decision as FastLane.Decision.HandBack).reason)
    }

    @Test fun searchBoxIsARoleNotTheSearchButton() {
        val s = Screen()
        val box = s.add(c = "LinearLayout", b = intArrayOf(40, 140, 880, 260), f = "c")
        s.add(t = "充电宝 20000毫安", b = intArrayOf(80, 170, 700, 230))
        s.add(t = "搜索", c = "Button", b = intArrayOf(890, 140, 1060, 260), f = "c")
        s.scrollable()
        val decision = lane.decide(s.nodes, FastRoute.Step.Tap("搜索框"))
        assertEquals(box, tapped(decision))
        assertEquals(FastLane.How.POSITION, (decision as FastLane.Decision.Tap).how)

        // 顶上没有宽的框时不猜，也不往下滑（搜索框不会在下面）。
        val none = Screen()
        none.add(t = "搜索", c = "Button", b = intArrayOf(890, 140, 1060, 260), f = "c")
        none.scrollable()
        val handBack = lane.decide(none.nodes, FastRoute.Step.Tap("搜索框"))
        assertEquals(FastLane.Reason.NOT_FOUND, (handBack as FastLane.Decision.HandBack).reason)
    }

    @Test fun looseMatchesNeedEnoughOverlapAndAClearWinner() {
        val s = Screen()
        s.add(t = "甜点饮品", b = intArrayOf(0, 400, 200, 600), f = "c")
        s.add(t = "美食", b = intArrayOf(200, 400, 400, 600), f = "c")
        val decision = lane.decide(s.nodes, FastRoute.Step.Tap("饮品"))
        assertEquals(FastLane.How.LOOSE, (decision as FastLane.Decision.Tap).how)

        val two = Screen()
        two.add(t = "首都机场T3航站楼-国际出发", b = intArrayOf(0, 300, 1080, 480), f = "c")
        two.add(t = "首都机场T3航站楼-国内到达", b = intArrayOf(0, 500, 1080, 680), f = "c")
        val ambiguous = lane.decide(two.nodes, FastRoute.Step.Tap("首都机场T3航站楼"))
        assertEquals(FastLane.Reason.AMBIGUOUS, (ambiguous as FastLane.Decision.HandBack).reason)
    }

    @Test fun typingNeedsExactlyOneInputUnlessNamed() {
        val s = Screen()
        val input = s.add(c = "EditText", b = intArrayOf(160, 2220, 760, 2340), f = "ce")
        val typed = lane.decide(s.nodes, FastRoute.Step.Type("晚上一起吃饭吗"))
        assertEquals(input, (typed as FastLane.Decision.Type).target.index)

        val two = Screen()
        two.add(d = "账号", c = "EditText", b = intArrayOf(100, 400, 980, 520), f = "ce")
        val password = two.add(d = "密码", c = "EditText", b = intArrayOf(100, 560, 980, 680), f = "ce")
        assertEquals(FastLane.Reason.AMBIGUOUS, (lane.decide(two.nodes, FastRoute.Step.Type("x")) as FastLane.Decision.HandBack).reason)
        assertEquals(password, (lane.decide(two.nodes, FastRoute.Step.Type("x", into = "密码")) as FastLane.Decision.Type).target.index)
        assertEquals(FastLane.Reason.NO_INPUT, (lane.decide(Screen().nodes, FastRoute.Step.Type("x")) as FastLane.Decision.HandBack).reason)
    }

    @Test fun routesParseAndNamesNormalize() {
        val steps = FastRoute.parse(JSONArray("""[{"tap":"显示"},{"switch":"蓝牙","on":false},{"type":"晴天","into":"搜索框"},{"back":true},{"tap":"选规格","near":"伯牙绝弦"}]"""))
        assertEquals(listOf(FastRoute.Step.Tap("显示"), FastRoute.Step.Toggle("蓝牙", false), FastRoute.Step.Type("晴天", "搜索框"),
            FastRoute.Step.Back, FastRoute.Step.Tap("选规格", "伯牙绝弦")), steps)
        assertNull(FastRoute.parse(JSONArray("""[{"tap":"显示"},{"swipe":true}]""")))
        assertEquals(FastLane.normalize("下午 2:00"), FastLane.normalize("下午2：00"))
        assertEquals("霸王茶姬(望京店)", FastLane.normalize("霸王茶姬（望京店）"))
    }
}
