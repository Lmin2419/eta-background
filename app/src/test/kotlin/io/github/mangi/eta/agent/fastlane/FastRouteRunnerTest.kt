package io.github.mangi.eta.agent.fastlane

import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.runtime.AgentRunCancelledException
import io.github.mangi.eta.agent.runtime.AgentRuntimeRunExecutor
import io.github.mangi.eta.agent.subagent.SubagentToolGuard
import io.github.mangi.eta.agent.tool.ToolExecutionDecision
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 22 号方案第 1b 期：`run_route` 在一台假手机上走路线，子调用全部经传入的工具执行器。 */
@RunWith(RobolectricTestRunner::class)
class FastRouteRunnerTest {
    /** 一屏：观察时返回的完整节点（和前台 observe_screen 同样的字段）。 */
    private class Page(val name: String) {
        val nodes = JSONArray().also { it.put(node(0, c = "FrameLayout", b = intArrayOf(0, 0, 1080, 2400))) }
        val taps = mutableMapOf<Int, String>()

        fun add(t: String = "", c: String = "TextView", b: IntArray, clickable: Boolean = false, editable: Boolean = false,
                scrollable: Boolean = false, checked: Boolean? = null): Int {
            val i = nodes.length()
            nodes.put(node(i, t, c, b, clickable, editable, scrollable, checked))
            return i
        }

        fun row(title: String, y: Int, to: String? = null, switch: Boolean? = null): Pair<Int, Int?> {
            val row = add(c = "LinearLayout", b = intArrayOf(0, y, 1080, y + 200), clickable = true)
            add(title, b = intArrayOf(60, y + 30, 800, y + 100))
            val toggle = switch?.let { add(c = "android.widget.Switch", b = intArrayOf(880, y + 40, 1040, y + 160), clickable = true, checked = it) }
            to?.let { taps[row] = it }
            return row to toggle
        }

        companion object {
            fun node(i: Int, t: String = "", c: String = "TextView", b: IntArray, clickable: Boolean = false, editable: Boolean = false,
                     scrollable: Boolean = false, checked: Boolean? = null): JSONObject = JSONObject()
                .put("index", i).put("text", t).put("desc", "").put("class", if ('.' in c) c else "android.widget.$c")
                .put("package", "com.android.settings").put("view_id", "")
                .put("bounds", "[${b[0]},${b[1]}][${b[2]},${b[3]}]")
                .put("center", JSONObject().put("x", (b[0] + b[2]) / 2).put("y", (b[1] + b[3]) / 2))
                .put("clickable", clickable).put("long_clickable", false).put("scrollable", scrollable)
                .put("focused", false).put("editable", editable).put("password", false).put("enabled", true)
                .apply { checked?.let { put("checked", it) } }
        }
    }

    private class Phone(pages: List<Page>, start: String) : AgentModelClient.ToolExecutor {
        val pages = pages.associateBy { it.name }.toMutableMap()
        var current = start
        val calls = mutableListOf<Pair<String, JSONObject>>()
        var observations = 0
        /** 第 n 次观察换成哪一屏（模拟页面加载）。 */
        val loadAt = mutableMapOf<Int, String>()
        val override = mutableMapOf<String, JSONObject>()
        var scrollResult = JSONObject().put("ok", true).put("moved", true)

        override fun execute(toolCall: AgentModelClient.ToolCall): AgentModelClient.ToolResult {
            val args = JSONObject(toolCall.argumentsJson)
            calls += toolCall.name to args
            override[toolCall.name]?.let { return AgentModelClient.ToolResult(it.toString()) }
            val json = when (toolCall.name) {
                "observe_screen" -> {
                    observations++
                    loadAt[observations]?.let { current = it }
                    JSONObject().put("ok", true).put("observation_id", "obs-$observations").put("package", "com.android.settings")
                        .put("ui_nodes", pages.getValue(current).nodes)
                }
                "tap_element" -> {
                    flipSwitch(args.getInt("index"))
                    pages.getValue(current).taps[args.getInt("index")]?.let { current = it }
                    JSONObject().put("ok", true)
                }
                "scroll" -> scrollResult
                "type_text", "press_key" -> JSONObject().put("ok", true)
                else -> JSONObject().put("ok", false).put("code", "UNKNOWN_TOOL")
            }
            return AgentModelClient.ToolResult(json.toString())
        }

        private fun flipSwitch(index: Int) {
            val node = pages.getValue(current).nodes.getJSONObject(index)
            if (node.has("checked")) node.put("checked", !node.getBoolean("checked"))
        }

        fun names() = calls.map { it.first }
    }

    private fun call(steps: String, extra: JSONObject.() -> Unit = {}) = AgentModelClient.ToolCall(
        id = "c1", name = FastRouteTool.NAME, argumentsJson = JSONObject().put("steps", JSONArray(steps)).apply(extra).toString(),
    )

    private fun settings(): List<Page> {
        val home = Page("home")
        home.add(c = "androidx.recyclerview.widget.RecyclerView", b = intArrayOf(0, 200, 1080, 2400), scrollable = true)
        home.row("连接", 300, to = "connect")
        home.row("显示", 500, to = "display")
        val connect = Page("connect")
        connect.row("蓝牙", 300, switch = true)
        connect.row("WLAN", 500, switch = false)
        return listOf(home, connect, Page("display"))
    }

    @Test
    fun walksRouteAndReturnsLastScreen() {
        val phone = Phone(settings(), "home")
        val sleeps = mutableListOf<Long>()
        val result = FastRouteRunner(phone, sleep = { sleeps += it }).execute(call("""[{"tap":"连接"},{"switch":"蓝牙","on":false}]"""))
        val json = JSONObject(result.content)
        assertTrue(json.toString(), json.getBoolean("ok"))
        assertTrue(json.getBoolean("completed"))
        assertEquals(2, json.getInt("steps_done"))
        assertEquals(listOf("observe_screen", "tap_element", "observe_screen", "tap_element", "observe_screen"), phone.names())
        // 每个动作都带当时那一屏的 observation_id。
        assertEquals("obs-1", phone.calls[1].second.getString("observation_id"))
        assertEquals("obs-2", phone.calls[3].second.getString("observation_id"))
        // 拨的是开关本身，不是整行。
        assertEquals("Switch", phone.pages.getValue("connect").nodes.getJSONObject(phone.calls[3].second.getInt("index"))
            .getString("class").substringAfterLast('.'))
        val screen = json.getJSONObject("screen")
        assertEquals("obs-3", screen.getString("observation_id"))
        assertFalse("交回的屏幕不带位置框", screen.getJSONArray("ui_nodes").getJSONObject(1).has("bounds"))
        assertEquals(emptyList<Long>(), sleeps)
    }

    @Test
    fun skipsSwitchAlreadyInWantedState() {
        val phone = Phone(settings(), "connect")
        val json = JSONObject(FastRouteRunner(phone, sleep = {}).execute(call("""[{"switch":"蓝牙","on":true}]""")).content)
        assertTrue(json.getBoolean("completed"))
        assertEquals("skip", json.getJSONArray("done").getJSONObject(0).getString("did"))
        assertEquals(listOf("observe_screen"), phone.names())
    }

    @Test
    fun typesWithoutSubmitAndHandsBackBeforeSend() {
        val chat = Page("chat")
        chat.add("张三", b = intArrayOf(0, 100, 1080, 200))
        val input = chat.add(c = "EditText", b = intArrayOf(40, 2200, 860, 2320), clickable = true, editable = true)
        chat.add("发送", c = "Button", b = intArrayOf(880, 2200, 1040, 2320), clickable = true)
        val phone = Phone(listOf(chat), "chat")
        val json = JSONObject(FastRouteRunner(phone, sleep = {}).execute(call("""[{"type":"晚上一起吃饭吗"},{"tap":"发送"}]""")).content)
        assertTrue("交回不算失败", json.getBoolean("ok"))
        assertFalse(json.getBoolean("completed"))
        assertEquals(2, json.getInt("stopped_at"))
        assertEquals("SENSITIVE", json.getString("reason"))
        assertEquals(JSONArray("""[{"tap":"发送"}]""").toString(), json.getJSONArray("remaining").toString())
        val typed = phone.calls.single { it.first == "type_text" }.second
        assertEquals(input, typed.getInt("index"))
        assertEquals("replace", typed.getString("mode"))
        assertFalse(typed.getBoolean("submit"))
        assertFalse(phone.names().contains("tap_element"))
        assertTrue(json.has("screen"))
    }

    @Test
    fun waitsForLoadingPageBeforeScrolling() {
        val loading = Page("loading")
        loading.add(c = "androidx.recyclerview.widget.RecyclerView", b = intArrayOf(0, 200, 1080, 2400), scrollable = true)
        val phone = Phone(settings() + loading, "loading")
        phone.loadAt[2] = "home"
        val sleeps = mutableListOf<Long>()
        val json = JSONObject(FastRouteRunner(phone, sleep = { sleeps += it }).execute(call("""[{"tap":"显示"}]""")).content)
        assertTrue(json.getBoolean("completed"))
        assertEquals(listOf(400L), sleeps)
        assertFalse(phone.names().contains("scroll"))
    }

    @Test
    fun scrollsThreeTimesThenHandsBack() {
        val phone = Phone(settings(), "home")
        val sleeps = mutableListOf<Long>()
        val json = JSONObject(FastRouteRunner(phone, sleep = { sleeps += it }).execute(call("""[{"tap":"关于手机"}]""")).content)
        assertEquals("NOT_FOUND", json.getString("reason"))
        assertEquals(1, json.getInt("stopped_at"))
        assertEquals(listOf(400L, 800L), sleeps)
        assertEquals(3, phone.names().count { it == "scroll" })
        assertTrue(phone.calls.filter { it.first == "scroll" }.all { it.second.getString("direction") == "down" })
    }

    @Test
    fun stopsScrollingAtBottom() {
        val phone = Phone(settings(), "home")
        phone.scrollResult = JSONObject().put("ok", true).put("moved", false).put("at_boundary", true)
        val json = JSONObject(FastRouteRunner(phone, sleep = {}).execute(call("""[{"tap":"关于手机"}]""")).content)
        assertEquals("NOT_FOUND", json.getString("reason"))
        assertEquals(1, phone.names().count { it == "scroll" })
        assertTrue(json.has("screen"))
    }

    @Test
    fun refusedActionStopsWithItsCode() {
        val phone = Phone(settings(), "home")
        phone.override["tap_element"] = JSONObject().put("ok", false).put("code", "USER_CONFIRMATION_REQUIRED").put("message", "要先问你")
        val json = JSONObject(FastRouteRunner(phone, sleep = {}).execute(call("""[{"tap":"连接"},{"tap":"蓝牙"}]""")).content)
        assertFalse(json.getBoolean("ok"))
        assertEquals("ACTION_FAILED", json.getString("reason"))
        assertEquals("USER_CONFIRMATION_REQUIRED", json.getString("code"))
        assertEquals(1, json.getInt("stopped_at"))
        assertEquals(2, json.getJSONArray("remaining").length())
    }

    @Test
    fun observeFailureIsReported() {
        val phone = Phone(settings(), "home")
        phone.override["observe_screen"] = JSONObject().put("ok", false).put("code", "ACCESSIBILITY_DISCONNECTED")
        val json = JSONObject(FastRouteRunner(phone, sleep = {}).execute(call("""[{"tap":"连接"}]""")).content)
        assertFalse(json.getBoolean("ok"))
        assertEquals("OBSERVE_FAILED", json.getString("reason"))
        assertEquals("ACCESSIBILITY_DISCONNECTED", json.getString("code"))
    }

    @Test
    fun backgroundLocationReachesEverySubCall() {
        val phone = Phone(settings(), "home")
        FastRouteRunner(phone, sleep = {}).execute(call("""[{"tap":"连接"},{"back":true}]""") { put("execution_location", "background") })
        assertTrue(phone.calls.all { it.second.optString("execution_location") == "background" })
        val back = phone.calls.single { it.first == "press_key" }.second
        assertEquals("BACK", back.getString("button"))
        assertEquals("obs-2", back.getString("observation_id"))
    }

    @Test
    fun rejectsBadSteps() {
        val phone = Phone(settings(), "home")
        val runner = FastRouteRunner(phone, sleep = {})
        assertEquals("INVALID_ARGUMENT", JSONObject(runner.execute(call("""[{"click":"连接"}]""")).content).getString("code"))
        assertEquals("INVALID_ARGUMENT", JSONObject(runner.execute(call("[]")).content).getString("code"))
        val many = JSONArray().also { a -> repeat(FastRouteTool.MAX_STEPS + 1) { a.put(JSONObject().put("back", true)) } }
        assertEquals("INVALID_ARGUMENT", JSONObject(runner.execute(call(many.toString())).content).getString("code"))
        assertTrue(phone.calls.isEmpty())
    }

    @Test(expected = AgentRunCancelledException::class)
    fun cancellationStops() {
        val phone = Phone(settings(), "home")
        var cancel = false
        phone.override.clear()
        FastRouteRunner(object : AgentModelClient.ToolExecutor {
            override fun execute(toolCall: AgentModelClient.ToolCall): AgentModelClient.ToolResult =
                phone.execute(toolCall).also { if (toolCall.name == "tap_element") cancel = true }
        }, cancelled = { cancel }, sleep = {}).execute(call("""[{"tap":"连接"},{"tap":"蓝牙"}]"""))
    }

    @Test
    fun toolIsOnlyListedWhenSwitchedOnAndNeverForSubagents() {
        fun names(tools: JSONArray) = (0 until tools.length()).map { tools.getJSONObject(it).getJSONObject("function").getString("name") }
        val off = AgentRuntimeRunExecutor.buildRunTools(JSONArray(), subagentAllowed = false, includeHistoryTool = false,
            includeCharacterMemoryTools = false)
        assertFalse(FastRouteTool.NAME in names(off))
        val on = AgentRuntimeRunExecutor.buildRunTools(JSONArray(), subagentAllowed = false, includeHistoryTool = false,
            includeCharacterMemoryTools = false, includeRouteTool = true)
        assertTrue(FastRouteTool.NAME in names(on))
        assertFalse(FastRouteTool.NAME in names(AgentRuntimeRunExecutor.withoutRouteTool(on)))
        val decision = SubagentToolGuard.evaluate(FastRouteTool.NAME, "{}", readonly = false)
        assertTrue(decision is ToolExecutionDecision.Reject)
        assertEquals(SubagentToolGuard.GUI_UNAVAILABLE, (decision as ToolExecutionDecision.Reject).code)
    }
}
