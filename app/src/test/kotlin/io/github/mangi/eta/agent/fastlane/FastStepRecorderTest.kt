package io.github.mangi.eta.agent.fastlane

import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.runtime.AgentEvent
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.nio.file.Files

/** 22 号方案第 0a 期：决策录制把屏幕编号表和大模型的选择配成一条，不记密码框文字和输入的文字。 */
@RunWith(RobolectricTestRunner::class)
class FastStepRecorderTest {
    private val steps = mutableListOf<JSONObject>()
    private val recorder = FastStepRecorder(task = "打开设置把深色模式打开", sink = { steps += it }, now = { 1_000L })
    private var id = 0

    private fun call(name: String, args: String = "{}") = AgentModelClient.ToolCall(id = "c${id++}", name = name, argumentsJson = args)
    private fun ok(json: JSONObject, sensitive: Boolean = false) = AgentModelClient.ToolResult(json.put("ok", true).toString(), sensitive = sensitive)
    private fun failed(code: String) = AgentModelClient.ToolResult(JSONObject().put("ok", false).put("code", code).toString())

    private fun screen(vararg nodes: JSONObject) = JSONObject()
        .put("execution_location", "background")
        .put("focus", JSONObject().put("package", "com.android.settings"))
        .put("ui_nodes", JSONArray(nodes.toList()))

    private fun node(index: Int, text: String, vararg flags: Pair<String, Boolean>) = JSONObject()
        .put("index", index).put("text", text).put("desc", "").put("class", "android.widget.TextView")
        .apply { flags.forEach { (key, value) -> put(key, value) } }

    @Test fun pairsTheLatestScreenWithTheNextAction() {
        recorder.accept(AgentEvent.AssistantReceived(1, 0, "先进入显示设置", listOf("tap_element")))
        recorder.observe(call("observe_screen"), ok(screen(node(3, "显示与亮度", "clickable" to true), node(4, "声音"))))
        recorder.observe(call("tap_element", """{"index":3,"observation_id":"o1"}"""),
            ok(JSONObject().put("execution_location", "background")
                .put("after", JSONObject().put("package", "com.android.settings")
                    .put("ui_nodes", JSONArray().put(node(7, "深色模式", "clickable" to true, "checked" to false))))))
        recorder.observe(call("tap_element", """{"index":7}"""), failed("BACKGROUND_OBSERVATION_CHANGED"))

        assertEquals(2, steps.size)
        val first = steps[0]
        assertEquals("打开设置把深色模式打开", first.getString("task"))
        assertEquals("先进入显示设置", first.getString("intent"))
        assertEquals("com.android.settings", first.getString("package"))
        assertTrue(first.getBoolean("bg"))
        assertEquals(3, first.getJSONObject("action").getInt("index"))
        assertEquals("显示与亮度", first.getJSONArray("nodes").getJSONObject(0).getString("t"))
        assertEquals("c", first.getJSONArray("nodes").getJSONObject(0).getString("f"))
        // 第二条用的是动作后带回来的新屏幕，历史里有上一步点了什么。
        val second = steps[1]
        assertEquals(7, second.getJSONArray("nodes").getJSONObject(0).getInt("i"))
        assertEquals("cu", second.getJSONArray("nodes").getJSONObject(0).getString("f"))
        assertEquals("tap_element 3 「显示与亮度」", second.getJSONArray("history").getString(0))
        assertFalse(second.getBoolean("ok"))
        assertEquals("BACKGROUND_OBSERVATION_CHANGED", second.getString("code"))
    }

    @Test fun dropsPasswordTextAndTypedText() {
        recorder.observe(call("observe_screen"), ok(screen(
            node(1, "secret123", "editable" to true, "password" to true),
            node(2, "登录", "clickable" to true),
        )))
        recorder.observe(call("type_text", """{"index":1,"text":"hunter2-password"}"""), failed("BACKGROUND_OBSERVATION_CHANGED"))
        val saved = steps.single().toString()
        assertFalse(saved, "secret123" in saved)
        assertFalse(saved, "hunter2" in saved)
        assertEquals(16, steps.single().getJSONObject("action").getInt("text_len"))
        assertEquals("ep", steps.single().getJSONArray("nodes").getJSONObject(0).getString("f"))
    }

    @Test fun anActionWithoutAFreshScreenIsNotPairedWithAStaleOne() {
        recorder.observe(call("observe_screen"), ok(screen(node(1, "下一步", "clickable" to true))))
        recorder.observe(call("press_key", """{"button":"back"}"""), ok(JSONObject()))
        recorder.observe(call("tap_element", """{"index":1}"""), ok(JSONObject()))
        assertEquals(1, steps.size)
        assertEquals("back", steps.single().getJSONObject("action").getString("button"))
        // 别的敏感工具（读短信之类）整条跳过，之后的动作也不配更早的屏幕。
        recorder.observe(call("observe_screen"), ok(screen(node(1, "下一步"))))
        recorder.observe(call("read_sms_code"), ok(JSONObject().put("code", "123456"), sensitive = true))
        recorder.observe(call("tap_element", """{"index":1}"""), ok(JSONObject()))
        assertEquals(1, steps.size)
        assertFalse(steps.toString(), "123456" in steps.toString())
    }

    @Test fun theNextActionAfterARoutePairsWithTheRoutesLastScreen() {
        recorder.observe(call("observe_screen"), ok(screen(node(1, "连接", "clickable" to true))))
        recorder.observe(call(FastRouteTool.NAME, """{"steps":[{"tap":"连接"}]}"""), ok(JSONObject().put("completed", true)
            .put("screen", JSONObject().put("observation_id", "o9").put("ui_nodes", JSONArray().put(node(6, "蓝牙", "clickable" to true))))))
        recorder.observe(call("tap_element", """{"index":6,"observation_id":"o9"}"""), ok(JSONObject()))
        assertEquals("蓝牙", steps.single().getJSONArray("nodes").getJSONObject(0).getString("t"))
        // 路线没带屏幕：旧表作废，下一步不记。
        recorder.observe(call(FastRouteTool.NAME, """{"steps":[{"back":true}]}"""), ok(JSONObject().put("completed", false)))
        recorder.observe(call("tap_element", """{"index":6}"""), ok(JSONObject()))
        assertEquals(1, steps.size)
    }

    @Test fun screenResultsWithScreenshotsOrToastsAreStillRecorded() {
        // 后台屏看屏幕时带截图、动作后弹提示，结果都标了 sensitive；编号表和动作照样记，截图和提示不记。
        recorder.observe(call("observe_screen"), ok(screen(node(3, "蓝牙", "clickable" to true)), sensitive = true))
        recorder.observe(call("tap_element", """{"index":3}"""), ok(JSONObject()
            .put("action_feedback", JSONObject().put("texts", JSONArray().put("已开启")))
            .put("after", JSONObject().put("ui_nodes", JSONArray().put(node(5, "返回", "clickable" to true)))), sensitive = true))
        recorder.observe(call("press_key", """{"button":"back"}"""), ok(JSONObject()))
        assertEquals(2, steps.size)
        assertEquals(3, steps[0].getJSONObject("action").getInt("index"))
        assertEquals(5, steps[1].getJSONArray("nodes").getJSONObject(0).getInt("i"))
        assertFalse(steps.toString(), "已开启" in steps.toString())
    }

    @Test fun keepsPositionsAndNamesUnlabeledRowsInHistory() {
        // 第 0c 期：记下位置；点的是没文字的行时，历史里用行里的文字。
        recorder.observe(call("observe_screen"), ok(screen(
            node(1, "", "clickable" to true).put("bounds", "[0,200][1080,320]"),
            node(2, "显示与亮度").put("bounds", "[48,220][600,300]"),
        )))
        recorder.observe(call("tap_element", """{"index":1}"""), ok(JSONObject()
            .put("after", JSONObject().put("ui_nodes", JSONArray().put(node(5, "深色模式").put("bounds", ""))))))
        recorder.observe(call("press_key", """{"button":"back"}"""), ok(JSONObject()))
        assertEquals(2, steps.size)
        assertEquals("[0,200][1080,320]", steps[0].getJSONArray("nodes").getJSONObject(0).getString("b"))
        assertFalse(steps[1].getJSONArray("nodes").getJSONObject(0).has("b"))
        assertEquals("tap_element 1 「显示与亮度」", steps[1].getJSONArray("history").getString(0))
    }

    @Test fun readOnlyToolsAreNotRecorded() {
        recorder.observe(call("observe_screen"), ok(screen(node(1, "a"))))
        recorder.observe(call("read_file", """{"path":"x"}"""), ok(JSONObject()))
        recorder.observe(call("wait"), ok(JSONObject()))
        assertTrue(steps.isEmpty())
    }

    private var temp: File? = null
    @After fun tearDown() { FastStepStore.useFileForTest(null); temp?.deleteRecursively() }

    @Test fun storeKeepsTheNewestStepsAndClears() {
        val dir = Files.createTempDirectory("fastlane").toFile().also { temp = it }
        FastStepStore.useFileForTest(File(dir, "steps.jsonl"))
        repeat(FastStepStore.MAX_STEPS + 150) { FastStepStore.append(JSONObject().put("n", it)) }
        val kept = FastStepStore.steps()
        assertTrue(kept.size <= FastStepStore.MAX_STEPS + 100)
        assertEquals(FastStepStore.MAX_STEPS + 149, kept.last().getInt("n"))
        assertEquals(kept.size, FastStepStore.usage().steps)
        FastStepStore.clear()
        assertEquals(0, FastStepStore.usage().steps)
    }
}
