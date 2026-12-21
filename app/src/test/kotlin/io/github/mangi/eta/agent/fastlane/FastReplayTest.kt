package io.github.mangi.eta.agent.fastlane

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 22 号方案第 0b 期：录下的步骤变成选择题、回放统计。 */
@RunWith(RobolectricTestRunner::class)
class FastReplayTest {
    private fun node(index: Int, text: String = "", flags: String = "", desc: String = "") = JSONObject().put("i", index).apply {
        if (text.isNotEmpty()) put("t", text)
        if (desc.isNotEmpty()) put("d", desc)
        if (flags.isNotEmpty()) put("f", flags)
        put("c", "TextView")
    }

    private fun step(action: JSONObject, intent: String = "点击编号 7 的显示与亮度进入", vararg nodes: JSONObject) = JSONObject()
        .put("task", "打开深色模式").put("intent", intent)
        .put("history", JSONArray().put("tap_element 3 「设置」").put("press_key back"))
        .put("package", "com.android.settings")
        .put("nodes", JSONArray(nodes.toList()))
        .put("action", action)

    private val screen = arrayOf(node(2), node(5, "WLAN", "c"), node(7, "显示与亮度", "c"), node(9, "", "c", "更多"))

    private fun tap(index: Int) = JSONObject().put("tool", "tap_element").put("index", index)
    private fun boxed(index: Int, text: String, flags: String, bounds: String) = node(index, text, flags).put("b", bounds)

    /** 设置首页的样子：标题；两行（行本身没文字，文字在里面）；第二行里有个自己能点的开关。 */
    private val rows = arrayOf(
        boxed(6, "设置", "", "[48,60][400,140]"),
        boxed(1, "", "c", "[0,200][1080,320]"),
        boxed(2, "显示与亮度", "", "[48,220][600,300]"),
        boxed(3, "", "c", "[0,320][1080,440]"),
        boxed(4, "蓝牙", "", "[48,340][400,420]"),
        boxed(5, "", "cu", "[900,350][1040,410]"),
    )

    @Test fun buildsATwoDigitTableAndMapsTheAction() {
        val built = FastPrompt.build(step(JSONObject().put("tool", "tap_element").put("index", 7), nodes = *screen),
            FastPrompt.Condition.WITH_INTENT)
        // 01–03 是返回、下滑、上滑；没文字也不能点的容器跳过，元素从 04 起。
        assertEquals(listOf("01", "02", "03", "04", "05", "06"), built.labels)
        assertEquals("05", built.expected)
        assertNull(built.skip)
        assertTrue(built.rest, "04 WLAN [c]\n05 显示与亮度 [c]\n06 更多 [c]\n" in built.rest)
        assertTrue(built.rest, "已做：点「设置」；返回\n" in built.rest)
        // 意图里大模型自己的编号去掉了，免得和表里的号混。
        assertTrue(built.rest, "这一步：点击编号 的显示与亮度进入" in built.rest)
        assertFalse(built.rest, "7" in built.rest.substringAfter("这一步").substringBefore('\n'))
        assertTrue(built.rest.endsWith("<|im_start|>assistant\n<think>\n\n</think>\n\n"))

        val taskOnly = FastPrompt.build(step(JSONObject().put("tool", "tap_element").put("index", 7), nodes = *screen),
            FastPrompt.Condition.TASK_ONLY)
        assertFalse("这一步" in taskOnly.rest)
    }

    @Test fun foldsTextIntoTheClickableRowAroundIt() {
        val viaText = FastPrompt.build(step(tap(2), nodes = *rows), FastPrompt.Condition.WITH_INTENT)
        assertTrue(viaText.positioned)
        assertTrue(viaText.rest, "04 设置\n05 显示与亮度 [c]\n06 蓝牙 [c]\n07 TextView（蓝牙） [cu]\n" in viaText.rest)
        // 点行里的文字和点这一行算同一个；开关自己是一行。
        assertEquals("05", viaText.expected)
        assertEquals("05", FastPrompt.build(step(tap(1), nodes = *rows), FastPrompt.Condition.WITH_INTENT).expected)
        assertEquals("07", FastPrompt.build(step(tap(5), nodes = *rows), FastPrompt.Condition.WITH_INTENT).expected)
        assertEquals(listOf("显示与亮度"), viaText.names[viaText.labels.indexOf("05")])

        // 占满整屏的可点容器不当成行，里面的文字照旧各占一行。
        val page = arrayOf(boxed(1, "", "c", "[0,0][1080,2400]"), boxed(2, "WLAN", "", "[48,220][600,300]"),
            boxed(3, "蓝牙", "", "[48,340][400,420]"))
        val built = FastPrompt.build(step(tap(3), nodes = *page), FastPrompt.Condition.TASK_ONLY)
        assertTrue(built.rest, "04 TextView [c]\n05 WLAN\n06 蓝牙\n" in built.rest)
        assertEquals("06", built.expected)
    }

    /** 第 0d 期：输入框里的字不当名字，和同名的结果行分得开；没名字的开关借同一行左边的标题。 */
    @Test fun inputBoxesAndBareSwitchesAreNamedForTheSmallModel() {
        val screen = arrayOf(
            boxed(1, "北京南站", "ce", "[130,160][880,300]").put("c", "EditText"),
            boxed(2, "", "c", "[0,340][1080,530]"),
            boxed(3, "北京南站", "", "[60,370][800,440]"),
            boxed(4, "火车站", "", "[60,445][900,500]"),
            boxed(5, "", "c", "[0,560][860,760]"),
            boxed(6, "蓝牙", "", "[60,590][800,660]"),
            boxed(7, "", "ck", "[880,600][1040,720]").put("c", "Switch"),
        )
        val built = FastPrompt.build(step(tap(3), "联想结果里点「北京南站」这一行", *screen), FastPrompt.Condition.WITH_INTENT)
        assertTrue(built.rest, "04 输入框：北京南站 [ce]\n05 北京南站 · 火车站 [c]\n06 蓝牙 [c]\n07 开关（蓝牙） [ck]\n" in built.rest)
        assertEquals("05", built.expected)
        // 意图里说的「北京南站」只对得上结果行，不会落到输入框上。
        assertEquals("05", FastPrompt.textMatch(built))
    }

    @Test fun textMatchPicksTheLastNamedCandidate() {
        fun match(action: JSONObject, intent: String) =
            FastPrompt.textMatch(FastPrompt.build(step(action, intent, *rows), FastPrompt.Condition.WITH_INTENT))
        assertEquals("05", match(tap(2), "这一页有WLAN和蓝牙，要打开深色模式得先点显示与亮度"))
        assertEquals("06", match(tap(4), "显示与亮度里没有，回来点蓝牙"))
        assertEquals("02", match(JSONObject().put("tool", "scroll").put("direction", "down"), "没看到，往下滑找找"))
        assertNull(match(tap(2), "看一下"))
        assertNull(FastPrompt.textMatch(FastPrompt.build(step(tap(2), nodes = *rows), FastPrompt.Condition.TASK_ONLY)))
    }

    /** 第 0d 期：「点」后面的宾语优先、同名时能操作的优先、说到开关就点开关、输入框按叫法对上、七点半的「点」不是动词。 */
    @Test fun textMatchFollowsTheVerbAndKnowsSwitchesAndInputBoxes() {
        val screen = arrayOf(
            boxed(1, "勿扰", "", "[170,140][700,220]"),
            boxed(2, "", "c", "[0,280][1080,480]"),
            boxed(3, "勿扰", "", "[60,310][800,380]"),
            boxed(4, "", "cu", "[880,320][1040,440]").put("c", "Switch"),
            boxed(5, "", "c", "[0,500][1080,700]"),
            boxed(6, "上午 7:30", "", "[60,530][800,600]"),
            boxed(7, "", "ck", "[880,540][1040,660]").put("c", "Switch"),
            boxed(8, "", "ce", "[40,2200][900,2320]").put("c", "EditText"),
            boxed(9, "搜索地点、公交", "c", "[40,160][880,300]"),
            boxed(10, "目的地", "c", "[40,760][880,900]"),
        )
        fun match(intent: String) = FastPrompt.textMatch(FastPrompt.build(step(tap(2), intent, *screen), FastPrompt.Condition.WITH_INTENT))
        val lines = FastPrompt.build(step(tap(2), "x", *screen), FastPrompt.Condition.WITH_INTENT).rest.lines()
        fun labelOf(part: String) = lines.first { part in it }.take(2)
        val title = lines.first { it.endsWith(" 勿扰") }.take(2)
        val row = labelOf("勿扰 [c]")
        val dndSwitch = labelOf("开关（勿扰）")
        val alarmSwitch = labelOf("开关（上午 7:30）")
        val input = labelOf("输入框 [ce]")
        val search = labelOf("搜索地点、公交")
        assertTrue(lines.toString(), title != row)
        // 标题和那一行同名：点能操作的那一行。
        assertEquals(row, match("勿扰现在是关的，点「勿扰」这一行打开。"))
        // 说到开关：改点同一行的开关；「点」后面没名字时取最后提到的那个。
        assertEquals(dndSwitch, match("点勿扰这一行右边的开关把它打开"))
        assertEquals(alarmSwitch, match("闹钟列表里「上午 7:30」开着，点它右边的开关关掉。"))
        // 输入框、搜索框按叫法对上；「点」后面最先提到的是宾语，不是句尾的「目的地」。
        assertEquals(input, match("进入聊天了，点底部的输入框准备打字。"))
        assertEquals(search, match("首页，点顶部的搜索框输入目的地。"))
        // 「七点半」的「点」不是动词：仍按最后提到的选。
        assertEquals(row, match("七点半之前先把勿扰打开"))
        // 「不要点开关」不改成开关；「刚才点错进了…」说的是做过的事。
        assertEquals(row, match("点「勿扰」这一行的文字，不要点开关。"))
        assertEquals(FastPrompt.BACK, match("刚才点错进了「目的地」，勿扰在上一页，先返回上一页。"))
    }

    @Test fun mapsBackAndScrollAndSkipsTheRest() {
        fun expected(action: JSONObject) = FastPrompt.build(step(action, nodes = *screen), FastPrompt.Condition.TASK_ONLY)
        assertEquals("01", expected(JSONObject().put("tool", "press_key").put("button", "back")).expected)
        assertEquals("02", expected(JSONObject().put("tool", "scroll").put("direction", "down")).expected)
        assertEquals("03", expected(JSONObject().put("tool", "scroll_element").put("index", 5).put("direction", "up")).expected)
        assertEquals(FastPrompt.Skip.NOT_COVERED, expected(JSONObject().put("tool", "type_text").put("text_len", 4)).skip)
        assertEquals(FastPrompt.Skip.NOT_COVERED, expected(JSONObject().put("tool", "press_key").put("button", "home")).skip)
        assertEquals(FastPrompt.Skip.NOT_IN_TABLE, expected(JSONObject().put("tool", "tap_element").put("index", 2)).skip)
        assertEquals(FastPrompt.Skip.NO_NODES,
            FastPrompt.build(step(JSONObject().put("tool", "tap_element").put("index", 1)), FastPrompt.Condition.TASK_ONLY).skip)
    }

    @Test fun keepsAtMostNinetySixElements() {
        val many = Array(130) { node(it, "项 $it", "c") }
        val built = FastPrompt.build(step(JSONObject().put("tool", "tap_element").put("index", 120), nodes = *many),
            FastPrompt.Condition.TASK_ONLY)
        assertEquals("99", built.labels.last())
        assertEquals(99, built.labels.size)
        assertEquals(FastPrompt.Skip.NOT_IN_TABLE, built.skip)
    }

    @Test fun historyIsWrittenInPlainWords() {
        assertEquals("点「显示与亮度」", FastPrompt.historyLine("tap_element 3 「显示与亮度」"))
        assertEquals("往下滑", FastPrompt.historyLine("scroll down"))
        assertEquals("往上滑", FastPrompt.historyLine("scroll_element 4 up"))
        assertEquals("返回", FastPrompt.historyLine("press_key back"))
        assertEquals("输入文字", FastPrompt.historyLine("type_text 2"))
    }

    @Test fun replayCountsAgreementLatencyAndThresholds() = runBlocking {
        // 假模型：任务原话下只认「返回」，有意图时选对；把握分别是 0.95 和 0.6。
        val scorer = FastScorer { _, rest, candidates ->
            val withIntent = "这一步" in rest
            val target = if (withIntent) rest.substringAfter("目标=").take(2) else "01"
            val confident = "WLAN" in rest
            val logprob = FloatArray(candidates.size) { if (candidates[it] == target) 0f else if (confident) -6f else -2.2f }
            FastScores(logprob, IntArray(candidates.size) { 2 }, promptTokens = if (withIntent) 300 else 250,
                reusedTokens = 80, branchTokens = 1, branches = 1, prefillMs = 300f, branchMs = 40f,
                totalMs = if (withIntent) 500f else 400f)
        }
        val steps = listOf(
            step(JSONObject().put("tool", "tap_element").put("index", 7), "目标=05", *screen),
            step(JSONObject().put("tool", "press_key").put("button", "back"), "目标=01", *screen),
            step(JSONObject().put("tool", "tap_element").put("index", 3), "目标=04", node(3, "蓝牙", "c")),
            step(JSONObject().put("tool", "type_text").put("text_len", 3), "目标=04", *screen),
            step(JSONObject().put("tool", "tap_element").put("index", 42), "目标=04", *screen),
        )
        var progress = 0 to 0
        val report = FastReplay(scorer).run(steps, "Qwen3.5 0.8B", now = { 9L }) { done, total -> progress = done to total }
        assertEquals(5 to 5, progress)
        assertEquals(5, report.steps)
        assertEquals(3, report.covered)
        assertEquals(1, report.notCovered)
        assertEquals(1, report.notInTable)
        assertEquals(1, report.agreedTaskOnly)   // 只有「返回」那步
        assertEquals(3, report.agreedWithIntent)
        assertEquals(400, report.medianMs)
        assertEquals(500, report.p90Ms)
        // 有 WLAN 的两步把握高，蓝牙那步把握低。
        val byConfidence = report.thresholds.associateBy { it.confidence }
        assertEquals(2, byConfidence.getValue(0.9f).handled)
        assertEquals(2, byConfidence.getValue(0.9f).agreed)
        assertEquals(3, byConfidence.getValue(0.5f).handled)
        assertEquals(67, report.percent(2, 3))
        // 第 0c 期：三步都有意图文字、都没有位置；大模型选的都排第一；意图里没有元素名字，对照一步也没选。
        assertEquals(3, report.withIntentText)
        assertEquals(0, report.withPositions)
        assertEquals(3, report.top3WithIntent)
        assertEquals(0, report.matchPicked)
        assertEquals(FastReplay.VERSION, report.version)
        assertEquals(report, FastReplay.Report.fromJson(report.toJson()))
    }

    @Test fun softmaxAndPercentileHandleEdges() {
        val p = FastReplay.softmax(floatArrayOf(0f, 0f, Float.NEGATIVE_INFINITY))
        assertEquals(0.5f, p[0], 1e-6f)
        assertEquals(0f, p[2], 0f)
        assertEquals(0f, FastReplay.percentile(emptyList(), 0.5f), 0f)
        assertEquals(3f, FastReplay.percentile(listOf(5f, 1f, 3f, 2f, 4f), 0.5f), 0f)
    }

    @Test fun oldReportsReadAsVersionOne() {
        val old = FastReplay.Report.fromJson(JSONObject().put("v", 1).put("model", "Qwen3.5 2B").put("steps", 41))
        assertEquals(1, old.version)
        assertEquals(0, old.top3WithIntent)
    }

    @Test fun nativeScoreLayoutIsParsed() {
        val raw = floatArrayOf(-0.1f, -2f, 2f, 2f, 300f, 80f, 2f, 1f, 250f, 40f, 290f)
        val scores = FastScores.parse(raw, 2)
        assertEquals(-2f, scores.logprob[1], 0f)
        assertEquals(2, scores.tokens[0])
        assertEquals(300, scores.promptTokens)
        assertEquals(80, scores.reusedTokens)
        assertEquals(290f, scores.totalMs, 0f)
    }
}
