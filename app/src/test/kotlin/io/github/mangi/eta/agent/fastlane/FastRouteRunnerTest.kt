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
    private class Page(val name: String, val pkg: String = "com.android.settings") {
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
        /** 只用一次的返回，按工具名排队。 */
        val once = mutableMapOf<String, ArrayDeque<JSONObject>>()
        var scrollResult = JSONObject().put("ok", true).put("moved", true)
        /** 往下 / 往上滑一次之后换成哪一屏。 */
        val scrollTo = mutableMapOf<Pair<String, String>, String>()
        /** 动作后像真的工具一样把新一屏放进 `after`。 */
        var withAfter = false
        /** 点了开关状态也不变。 */
        var stuckSwitch = false
        val launches = mutableMapOf<String, String>()

        override fun execute(toolCall: AgentModelClient.ToolCall): AgentModelClient.ToolResult {
            val args = JSONObject(toolCall.argumentsJson)
            calls += toolCall.name to args
            once[toolCall.name]?.removeFirstOrNull()?.let { return AgentModelClient.ToolResult(it.toString()) }
            override[toolCall.name]?.let { return AgentModelClient.ToolResult(it.toString()) }
            val json = when (toolCall.name) {
                "observe_screen" -> look().put("ok", true)
                "launch_app" -> {
                    val pkg = args.optString("package_name").ifBlank { "com.android.settings" }
                    launches[pkg]?.let { current = it }
                    JSONObject().put("ok", true).put("app_name", "设置").put("package_name", pkg)
                }
                "tap_element" -> {
                    flipSwitch(args.getInt("index"))
                    pages.getValue(current).taps[args.getInt("index")]?.let { current = it }
                    JSONObject().put("ok", true)
                }
                "scroll" -> {
                    scrollTo[current to args.getString("direction")]?.let { current = it }
                    JSONObject(scrollResult.toString())
                }
                "type_text", "press_key" -> JSONObject().put("ok", true)
                else -> JSONObject().put("ok", false).put("code", "UNKNOWN_TOOL")
            }
            if (withAfter && toolCall.name in setOf("tap_element", "scroll", "type_text", "press_key")) json.put("after", look())
            return AgentModelClient.ToolResult(json.toString())
        }

        private fun look(): JSONObject {
            observations++
            loadAt[observations]?.let { current = it }
            return JSONObject().put("observation_id", "obs-$observations").put("package", pages.getValue(current).pkg)
                // 存一份当时的样子：真的观察不会跟着之后的点按一起变。
                .put("ui_nodes", JSONArray(pages.getValue(current).nodes.toString()))
        }

        private fun flipSwitch(index: Int) {
            if (stuckSwitch) return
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
        // 一个很长的列表：每滑一次露出新的一屏。
        (1..5).forEach { n ->
            val page = Page("long$n")
            page.add(c = "androidx.recyclerview.widget.RecyclerView", b = intArrayOf(0, 200, 1080, 2400), scrollable = true)
            page.row("第 $n 段", 400)
            phone.pages["long$n"] = page
            phone.scrollTo[(if (n == 1) "home" else "long${n - 1}") to "down"] = "long$n"
        }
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
        // 第一下就滑不动：可能本来就在最下面，再往上试一次。
        assertEquals(listOf("down", "up"), phone.calls.filter { it.first == "scroll" }.map { it.second.getString("direction") })
        assertTrue(json.has("screen"))
    }

    @Test
    fun usesScreenThatComesWithActionInsteadOfObservingAgain() {
        val phone = Phone(settings(), "home").apply { withAfter = true }
        // 字太少的一屏交回前会再看一次（好带上截图），这里让它像真的设置页。
        listOf("WLAN", "NFC", "投屏", "打印", "VPN", "更多连接").forEachIndexed { i, name -> phone.pages.getValue("connect").row(name, 900 + i * 200) }
        val json = run(phone, """[{"tap":"连接"},{"switch":"蓝牙","on":false}]""")
        assertTrue(json.toString(), json.getBoolean("completed"))
        assertEquals("只在开头看一次", listOf("observe_screen", "tap_element", "tap_element"), phone.names())
        assertEquals("obs-2", phone.calls[2].second.getString("observation_id"))
        assertEquals("obs-3", json.getJSONObject("screen").getString("observation_id"))
        assertEquals(FastRouteRunner.OBSERVE_NODES, phone.calls[1].second.getInt(FastRouteRunner.AFTER_NODES))
    }

    @Test
    fun compactAfterWithoutPositionsIsNotUsed() {
        val phone = Phone(settings(), "home")
        phone.once["tap_element"] = ArrayDeque(listOf(JSONObject().put("ok", true).put("after", JSONObject()
            .put("observation_id", "a1").put("ui_nodes", JSONArray().put(JSONObject().put("index", 0).put("text", "显示"))))))
        phone.loadAt[2] = "connect"
        val json = run(phone, """[{"tap":"连接"}]""")
        assertEquals("obs-2", json.getJSONObject("screen").getString("observation_id"))
    }

    @Test
    fun findsTargetOnTheLastScreenOfAList() {
        val end = Page("end")
        end.add(c = "androidx.recyclerview.widget.RecyclerView", b = intArrayOf(0, 200, 1080, 2400), scrollable = true)
        end.row("关于手机", 1_900, to = "about")
        val phone = Phone(settings() + end + Page("about"), "home")
        phone.scrollTo["home" to "down"] = "end"
        // 真的无障碍滑动：这一下滑动了，同时已经到底。
        phone.scrollResult = JSONObject().put("ok", true).put("moved", true).put("at_boundary", true)
        val json = run(phone, """[{"tap":"关于手机"}]""")
        assertTrue(json.toString(), json.getBoolean("completed"))
        assertEquals("about", phone.current)
        assertEquals(1, phone.names().count { it == "scroll" })
    }

    @Test
    fun looksUpwardWhenAlreadyAtTheBottom() {
        val end = Page("end")
        end.add(c = "androidx.recyclerview.widget.RecyclerView", b = intArrayOf(0, 200, 1080, 2400), scrollable = true)
        end.row("关于手机", 1_900)
        val phone = Phone(settings() + end, "end")
        phone.once["scroll"] = ArrayDeque(listOf(JSONObject().put("ok", true).put("moved", false).put("at_boundary", true)))
        phone.scrollTo["end" to "up"] = "home"
        val json = run(phone, """[{"tap":"连接"}]""")
        assertTrue(json.toString(), json.getBoolean("completed"))
        assertEquals("connect", phone.current)
    }

    @Test
    fun staleObservationIsRefreshedAndRetried() {
        for (code in listOf("OBSERVATION_STALE", "STALE_CONTENT", "NO_OBSERVATION")) {
            val phone = Phone(settings(), "home")
            phone.once["tap_element"] = ArrayDeque(listOf(JSONObject().put("ok", false).put("code", code)))
            val json = run(phone, """[{"tap":"连接"}]""")
            assertTrue("$code：$json", json.getBoolean("completed"))
            assertEquals(2, phone.names().count { it == "tap_element" })
            assertEquals("第二次用新的编号", "obs-2", phone.calls.last { it.first == "tap_element" }.second.getString("observation_id"))
        }
    }

    @Test
    fun staleForeverStopsWithScreen() {
        val phone = Phone(settings(), "home")
        phone.override["tap_element"] = JSONObject().put("ok", false).put("code", "OBSERVATION_STALE")
        val json = run(phone, """[{"tap":"连接"}]""")
        assertEquals("ACTION_FAILED", json.getString("reason"))
        assertEquals(3, phone.names().count { it == "tap_element" })
        assertTrue("带上当前屏幕，省一轮", json.has("screen"))
    }

    @Test
    fun uncertainTapIsNeverRepeated() {
        val phone = Phone(settings(), "home")
        phone.override["tap_element"] = JSONObject().put("ok", false).put("code", "ACTION_OUTCOME_UNKNOWN").put("operationMayHaveRun", true)
        val json = run(phone, """[{"tap":"连接"},{"tap":"蓝牙"}]""")
        assertEquals("ACTION_FAILED", json.getString("reason"))
        assertEquals("ACTION_OUTCOME_UNKNOWN", json.getString("code"))
        assertEquals(1, phone.names().count { it == "tap_element" })
    }

    @Test
    fun switchThatDidNotFlipIsReported() {
        val phone = Phone(settings(), "connect").apply { stuckSwitch = true }
        val sleeps = mutableListOf<Long>()
        val json = JSONObject(FastRouteRunner(phone, sleep = { sleeps += it })
            .execute(call("""[{"switch":"蓝牙","on":false},{"back":true}]""")).content)
        assertEquals("NOT_APPLIED", json.getString("reason"))
        assertEquals(1, json.getInt("stopped_at"))
        assertEquals("没拨过去的这一步还算没做", 2, json.getJSONArray("remaining").length())
        assertEquals("不重复点", 1, phone.names().count { it == "tap_element" })
        assertTrue(sleeps.sum() >= 1_200)
    }

    @Test
    fun switchThatFlipsLateCounts() {
        val phone = Phone(settings(), "connect").apply { stuckSwitch = true }
        val late = Page("late")
        late.row("蓝牙", 300, switch = false)
        phone.pages["late"] = late
        phone.loadAt[4] = "late"
        val json = run(phone, """[{"switch":"蓝牙","on":false}]""")
        assertTrue(json.toString(), json.getBoolean("completed"))
    }

    @Test
    fun tapWithoutEffectStopsBeforeGoingBack() {
        val phone = Phone(settings(), "display")
        phone.pages.getValue("display").row("字体", 300)
        val json = run(phone, """[{"tap":"字体"},{"back":true}]""")
        assertEquals("NO_CHANGE", json.getString("reason"))
        assertFalse("没点上就不能再返回，会退到更外面", phone.names().contains("press_key"))
    }

    @Test
    fun tapWithoutEffectStillContinuesWhenNextStepIsHere() {
        // 点单页的规格：选中了，但界面没把选中状态报出来。
        val phone = Phone(settings(), "display")
        val page = phone.pages.getValue("display")
        page.row("去冰", 300)
        page.row("加入购物车", 600, to = "home")
        val json = run(phone, """[{"tap":"去冰"},{"tap":"加入购物车"}]""")
        assertTrue(json.toString(), json.getBoolean("completed"))
        assertTrue(json.getJSONArray("done").getJSONObject(0).getBoolean("no_change"))
        assertFalse(phone.names().contains("scroll"))
    }

    @Test
    fun opensAppFirstWithoutLookingAtTheOldScreen() {
        val launcher = Page("launcher", pkg = "com.launcher")
        val phone = Phone(settings() + launcher, "launcher")
        // 打开后第一眼还是桌面，第二眼才是设置。
        phone.loadAt[2] = "home"
        val json = run(phone, """[{"open":"设置"},{"tap":"连接"}]""")
        assertTrue(json.toString(), json.getBoolean("completed"))
        assertEquals("launch_app", phone.names().first())
        assertEquals("设置", phone.calls.first().second.getString("app_name"))
        assertEquals(2, json.getInt("steps_done"))
    }

    @Test
    fun appThatNeverComesUpIsReported() {
        val phone = Phone(settings() + Page("launcher", pkg = "com.launcher"), "launcher")
        val json = run(phone, """[{"open":"com.tencent.mm"},{"tap":"通讯录"}]""")
        assertEquals("com.tencent.mm", phone.calls.first().second.getString("package_name"))
        assertEquals("NOT_OPENED", json.getString("reason"))
        assertTrue(json.getString("detail").contains("com.launcher"))
    }

    @Test
    fun ambiguousAppNameHandsBackCandidates() {
        val phone = Phone(settings(), "home")
        phone.override["launch_app"] = JSONObject().put("ok", false).put("code", "AMBIGUOUS_APP")
            .put("candidates", JSONArray().put(JSONObject().put("app_name", "音乐")))
        val json = run(phone, """[{"open":"音乐"}]""")
        assertEquals("AMBIGUOUS_APP", json.getString("code"))
        assertEquals(1, json.getJSONArray("candidates").length())
    }

    @Test
    fun waitsForTextAndGivesUp() {
        val phone = Phone(settings(), "display")
        phone.loadAt[3] = "connect"
        assertTrue(run(phone, """[{"wait":"蓝牙"}]""").getBoolean("completed"))
        val other = Phone(settings(), "display")
        val json = run(other, """[{"wait":"支付成功"}]""")
        assertEquals("NOT_SHOWN", json.getString("reason"))
        assertEquals("支付成功", json.getString("detail"))
    }

    @Test
    fun submitOnlyPressesEnterInSearchBoxes() {
        val search = Page("search")
        search.add("搜索设置", c = "EditText", b = intArrayOf(40, 100, 860, 220), clickable = true, editable = true)
        val phone = Phone(listOf(search), "search")
        val json = run(phone, """[{"type":"字体","submit":true}]""")
        assertTrue(json.getBoolean("completed"))
        assertTrue(phone.calls.single { it.first == "type_text" }.second.getBoolean("submit"))

        val chat = Page("chat")
        chat.add("搜索一下附近的餐厅好不好", c = "EditText", b = intArrayOf(40, 2200, 860, 2320), clickable = true, editable = true)
        val other = Phone(listOf(chat), "chat")
        val stopped = run(other, """[{"type":"晚上见","into":"搜索框","submit":true},{"back":true}]""")
        assertFalse("聊天框里不能替用户按回车", other.calls.single { it.first == "type_text" }.second.getBoolean("submit"))
        assertEquals("SENSITIVE", stopped.getString("reason"))
        assertEquals("字已经写好，剩下的从下一步算", 1, stopped.getJSONArray("remaining").length())
        assertEquals(1, stopped.getInt("steps_done"))
    }

    @Test
    fun shortToastsReachTheModel() {
        val phone = Phone(settings(), "home")
        phone.once["tap_element"] = ArrayDeque(listOf(JSONObject().put("ok", true).put("action_feedback", JSONObject()
            .put("texts", JSONArray().put(JSONObject().put("kind", "toast").put("text", "网络不可用"))))))
        val json = run(phone, """[{"tap":"连接"}]""")
        assertEquals("网络不可用", json.getJSONArray("feedback").getString(0))
    }

    @Test
    fun reportsEachStepAsItStarts() {
        val phone = Phone(settings(), "home")
        val seen = mutableListOf<String>()
        FastRouteRunner(phone, sleep = {}, onStep = { position, total, step -> seen += "$position/$total $step" })
            .execute(call("""[{"tap":"连接"},{"switch":"蓝牙","on":false}]"""))
        assertEquals(2, seen.size)
        assertTrue(seen[1].startsWith("1/2"))
    }

    @Test
    fun statsCountSavedRoundsAndReasons() {
        val file = java.io.File.createTempFile("routes", ".json").apply { delete() }
        FastRouteStats.useFileForTest(file)
        try {
            FastRouteStats.record(run(Phone(settings(), "home"), """[{"tap":"连接"},{"switch":"蓝牙","on":false}]"""))
            FastRouteStats.record(run(Phone(settings(), "home"), """[{"tap":"关于手机"}]"""))
            FastRouteStats.record(JSONObject().put("ok", false).put("code", "INVALID_ARGUMENT"))
            val totals = FastRouteStats.totals()
            assertEquals(2, totals.runs)
            assertEquals(1, totals.completed)
            assertEquals("两步只问一轮，省一轮", 1, totals.roundsSaved)
            assertEquals("NOT_FOUND" to 1, totals.topReason)
            assertFalse("只记数，不记名字", file.readText().contains("蓝牙"))
        } finally {
            FastRouteStats.useFileForTest(null)
            file.delete()
        }
    }

    private fun run(phone: Phone, steps: String): JSONObject =
        JSONObject(FastRouteRunner(phone, sleep = {}).execute(call(steps)).content)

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
