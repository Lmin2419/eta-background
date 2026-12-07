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
        assertEquals(report, FastReplay.Report.fromJson(report.toJson()))
    }

    @Test fun softmaxAndPercentileHandleEdges() {
        val p = FastReplay.softmax(floatArrayOf(0f, 0f, Float.NEGATIVE_INFINITY))
        assertEquals(0.5f, p[0], 1e-6f)
        assertEquals(0f, p[2], 0f)
        assertEquals(0f, FastReplay.percentile(emptyList(), 0.5f), 0f)
        assertEquals(3f, FastReplay.percentile(listOf(5f, 1f, 3f, 2f, 4f), 0.5f), 0f)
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
