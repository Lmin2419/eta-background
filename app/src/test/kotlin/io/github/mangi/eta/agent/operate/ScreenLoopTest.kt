package io.github.mangi.eta.agent.operate

import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.runtime.AgentRunCancelledException
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 33 号方案「边看边点」：照模型的回复在会动的假手机上做，该停的时候停。 */
@RunWith(RobolectricTestRunner::class)
class ScreenLoopTest {
    private val phone = FakePhone()
    private val asked = mutableListOf<String>()
    private val shown = mutableListOf<String>()

    /** 依次给出 [replies]；回复里的 `«名字»` 换成这一屏上那一行的编号。 */
    private fun run(goal: String, app: String = "", vararg replies: String, tools: AgentModelClient.ToolExecutor = phone, images: Boolean = false,
        checkpoint: () -> Unit = {}, interrupted: () -> Boolean = { false }): JSONObject {
        val left = ArrayDeque(replies.toList())
        val loop = ScreenLoop(
            tools = tools,
            ask = { _, user, _ ->
                asked += user
                val reply = left.removeFirstOrNull() ?: error("没有准备第 ${asked.size} 次的回复：\n$user")
                Regex("«(.+?)»").replace(reply) { match ->
                    Regex("(?m)^(\\d+) .*${Regex.escape(match.groupValues[1])}").find(user)?.groupValues?.get(1) ?: error("屏幕上没有 ${match.value}：\n$user")
                }
            },
            sees = images, checkpoint = checkpoint, interrupted = interrupted, sleep = {},
            onStep = { number, act, target -> shown += ScreenOperator.progress(number, act, target) },
        )
        val args = JSONObject().put("goal", goal).apply { if (app.isNotEmpty()) put("app", app) }
        return JSONObject(loop.execute(AgentModelClient.ToolCall("c1", ScreenOperator.NAME, args.toString())).content)
    }

    private fun JSONObject.steps() = getJSONArray("steps").let { all -> (0 until all.length()).map(all::getString) }

    @Test fun walksScreenByScreenUntilTheModelSaysDone() {
        val result = run("关掉蓝牙", "设置", """{"do":[{"tap":«连接»}]}""", """{"do":[{"off":«蓝牙»}]}""", """{"do":[{"done":"蓝牙关着"}]}""")
        assertTrue(result.getBoolean("completed"))
        assertEquals("蓝牙关着", result.getString("result"))
        assertFalse(phone.bluetooth)
        assertEquals(listOf("打开「设置」", "点「连接 · WLAN · 蓝牙 · 飞行模式」 → 换了一屏", "关掉「蓝牙」 → 现在关着"), result.steps())
        assertEquals(3, result.getInt("requests"))
        // 只看一次屏：每一步都用动作带回来的那一屏；最后一屏带着编号交回，可以接着用。
        assertEquals(listOf("launch_app", "observe_screen", "tap_element", "tap_element"), phone.calls)
        val screen = result.getJSONObject("screen")
        assertTrue(screen.getString("observation_id").isNotEmpty())
        assertTrue(screen.getJSONArray("ui_nodes").length() > 5)
        // 第二次问时带着做过的步骤，不带别的。
        assertTrue("1. 打开「设置」\n2. 点「连接" in asked[1])
        assertTrue(asked.all { it.startsWith("目标：关掉蓝牙\n") })
    }

    @Test fun oneReplyCanGoThroughSeveralScreensByName() {
        val result = run("关掉蓝牙", "设置", """{"do":[{"tap":«连接»},{"off":"蓝牙"},{"done":"蓝牙已关"}]}""")
        assertTrue(result.getBoolean("completed"))
        assertFalse(phone.bluetooth)
        assertEquals(1, result.getInt("requests"))
        assertEquals(listOf("Step 1 · Open “设置”", "Step 2 · Tap “连接”", "Step 3 · Tap “蓝牙”"), shown)
    }

    @Test fun aNameThatIsNotThereMeansLookingAgain() {
        run("看型号", "设置", """{"do":[{"tap":«连接»},{"tap":"移动网络"},{"done":"好了"}]}""", """{"do":[{"stop":"没有移动网络"}]}""").let { result ->
            assertFalse(result.getBoolean("completed"))
            assertEquals(ScreenLoop.MODEL_STOPPED, result.getString("stopped"))
        }
        // 没找到就把那一屏给模型看，不猜一个差不多的点。
        assertTrue("移动热点和网络共享" in asked[1])
        assertEquals(2, phone.calls.count { it == "tap_element" }.plus(1))
    }

    @Test fun neverTapsASimilarNameOrAnUnseenSwitch() {
        // 「张三」不能点成「张三丰」；几个同名的也不猜。
        val rows = ScreenTable.rows(nodes("张三丰", "李四"))
        assertEquals(null, ScreenTable.named("张三", rows))
        assertEquals(null, ScreenTable.named("晴天", ScreenTable.rows(nodes("晴天", "晴天"))))
        assertEquals(1, ScreenTable.named("Wi-Fi 设置", ScreenTable.rows(nodes("连接", "wi-fi设置")))?.index)
        // 没看到状态的开关不点，免得把关着的又打开。
        phone.bluetooth = false
        val result = run("关掉蓝牙", "设置", """{"do":[{"tap":«连接»},{"tap":"蓝牙"}]}""", """{"do":[{"done":"蓝牙本来就关着"}]}""")
        assertTrue(result.getBoolean("completed"))
        assertFalse(phone.bluetooth)
        assertTrue("蓝牙 开关，关着" in asked[1])
    }

    @Test fun switchesAlreadyInPlaceAreLeftAlone() {
        phone.bluetooth = false
        val result = run("关掉蓝牙", "设置", """{"do":[{"tap":«连接»},{"off":"蓝牙"},{"done":"蓝牙关着"}]}""")
        assertTrue(result.getBoolean("completed"))
        assertFalse(phone.bluetooth)
        assertEquals("关掉「蓝牙」 → 本来就关着，没有点", result.steps().last())
    }

    @Test fun keypadsAreTappedByWhatIsOnTheKeys() {
        val result = run("算 37 乘 48", "计算器", """{"do":[{"tap":"3"},{"tap":"7"},{"tap":"×"},{"tap":"4"},{"tap":"8"},{"tap":"="}]}""", """{"do":[{"done":"1776"}]}""")
        assertTrue(result.getBoolean("completed"))
        assertEquals("1776", phone.display)
        // 键不给编号，免得和键上的数字搞混。
        assertTrue("按键（按名字点）：\"AC\" \"⌫\" \"%\" \"÷\" \"7\" \"8\"" in asked[0])
        assertFalse(Regex("(?m)^\\d+ 7$").containsMatchIn(asked[0]))
    }

    @Test fun scrollsUntilTheWantedRowShows() {
        val result = run("看型号", "设置", """{"do":[{"scroll":"down","until":"关于手机"},{"tap":"关于手机"}]}""", """{"do":[{"done":"型号 SM-F9660"}]}""")
        assertTrue(result.getBoolean("completed"))
        assertEquals(2, phone.calls.count { it == "scroll" })
        assertTrue("SM-F9660" in asked[1])
        assertEquals("关于手机", phone.stack.last())
    }

    @Test fun scrollingToTheEndWithoutFindingAsksAgain() {
        val result = run("找开发者选项", "设置", """{"do":[{"scroll":"down","until":"开发者选项"},{"tap":"开发者选项"}]}""", """{"do":[{"stop":"没有开发者选项"}]}""")
        assertEquals(ScreenLoop.MODEL_STOPPED, result.getString("stopped"))
        assertTrue("已经到头了，没有动" in asked[1])
        assertTrue("刚才那步没有反应" in asked[1])
    }

    @Test fun sendingStopsWithTheButtonForTheMainModel() {
        val result = run("给张三发：晚上一起吃饭吗", "微信", """{"do":[{"tap":"张三"},{"type":"晚上一起吃饭吗"},{"tap":"发送"}]}""", """{"do":[{"tap":«发送»}]}""")
        assertFalse(result.getBoolean("completed"))
        assertEquals("SENSITIVE", result.getString("stopped"))
        assertEquals(emptyList<Pair<String, String>>(), phone.sent)
        assertEquals("晚上一起吃饭吗", phone.typed["chat"])
        val next = result.getJSONObject("next")
        assertEquals("发送", next.getString("name"))
        // 交回的编号当场就能用。
        phone.execute(AgentModelClient.ToolCall("x", "tap_element", JSONObject().put("index", next.getInt("index"))
            .put("observation_id", result.getJSONObject("screen").getString("observation_id")).toString()))
        assertEquals(listOf("张三" to "晚上一起吃饭吗"), phone.sent)
    }

    @Test fun enterIsOnlyPressedWhereItSearches() {
        // 搜索页旁边有「搜索」按钮：可以按回车。
        run("放晴天", "网易云音乐", """{"do":[{"tap":«晴天 周杰伦»},{"type":"晴天 周杰伦","enter":true}]}""", """{"do":[{"done":"看到结果了"}]}""")
        assertEquals("结果", phone.stack.last())
        // 聊天框的回车可能就是发送。
        asked.clear()
        run("写给张三", "微信", """{"do":[{"tap":"张三"},{"type":"在吗","enter":true}]}""", """{"do":[{"done":"写好了"}]}""")
        assertEquals(emptyList<Pair<String, String>>(), phone.sent)
        assertTrue("没有按回车" in asked[1])
    }

    @Test fun typingSkipsTheUselessTapOnTheBox() {
        run("搜充电宝", "淘宝", """{"do":[{"tap":«充电宝 20000毫安»}]}""", """{"do":[{"tap":«输入框»},{"type":"充电宝"},{"tap":«搜索»}]}""", """{"do":[{"done":"到了结果页"}]}""")
        assertEquals(2, phone.calls.count { it == "tap_element" })
        assertEquals("结果", phone.stack.last())
    }

    @Test fun aScreenThatChangedMeanwhileIsReadAgainBeforeTapping() {
        // 模型在想的时候屏幕被别的东西重新看过：原来的编号过期，要点的还在就照点。
        phone.beforeAction = { phone.execute(AgentModelClient.ToolCall("o", "observe_screen", "{}")) }
        assertTrue(run("进连接", "设置", """{"do":[{"tap":«连接»}]}""", """{"do":[{"done":"到了"}]}""").getBoolean("completed"))
        // 要点的已经不在了：没有乱点，重新问。
        phone.beforeAction = { phone.launch("com.miui.calculator"); phone.execute(AgentModelClient.ToolCall("o", "observe_screen", "{}")) }
        asked.clear()
        run("进显示", "设置", """{"do":[{"tap":«显示»}]}""", """{"do":[{"stop":"到了别的应用"}]}""")
        assertTrue("com.miui.calculator" in asked[1])
        assertEquals("0", phone.display)
    }

    @Test fun unusableRepliesAreAskedOnceMoreThenHandedBack() {
        val recovered = run("进连接", "设置", "我觉得应该点连接", """{"do":[{"tap":«连接»},{"done":"到了"}]}""")
        assertTrue(recovered.getBoolean("completed"))
        assertTrue("注意：上一次的回复不是要求的 JSON" in asked[1])
        val confused = run("进连接", "设置", """{"do":[{"tap":99}]}""", """{"do":[{"tap":98}]}""")
        assertEquals("CONFUSED", confused.getString("stopped"))
    }

    @Test fun goingNowhereStops() {
        // 同一屏上同一个动作最多两次。
        val same = """{"do":[{"tap":«电池»}]}"""
        assertEquals("LOOPING", run("看电池", "设置", same, same, same).getString("stopped"))
        // 换着点也一直没变化。
        val idle = listOf("电池", "通知", "声音和振动", "三星账户").map { """{"do":[{"tap":«$it»}]}""" }.toTypedArray()
        val result = run("看电池", "设置", *idle)
        assertEquals("NO_CHANGE", result.getString("stopped"))
        assertTrue(result.getJSONObject("screen").getJSONArray("ui_nodes").length() > 0)
    }

    @Test fun userWordsAndStopComeFirst() {
        var heard = false
        val result = run("进连接", "设置", """{"do":[{"tap":«连接»},{"tap":"WLAN"}]}""", interrupted = { heard.also { heard = asked.isNotEmpty() } })
        assertEquals("USER_MESSAGE", result.getString("stopped"))
        // 停止任务：直接抛出去，不再碰屏幕。
        val before = phone.calls.size
        assertThrows(AgentRunCancelledException::class.java) {
            run("进连接", "设置", """{"do":[{"tap":«连接»}]}""", checkpoint = { if (asked.size > 1) throw AgentRunCancelledException() })
        }
        assertEquals(before + 2, phone.calls.size)
    }

    @Test fun requestFailuresAreRetriedThenHandedBack() {
        val loop = ScreenLoop(tools = phone, ask = { _, _, _ -> error("断线") }, sleep = {})
        val result = JSONObject(loop.execute(AgentModelClient.ToolCall("c", ScreenOperator.NAME, """{"goal":"进连接","app":"设置"}""")).content)
        assertEquals("MODEL_FAILED", result.getString("stopped"))
        assertTrue(result.getInt("requests") >= 2)
        assertTrue(result.getJSONObject("screen").getString("observation_id").isNotEmpty())
    }

    @Test fun missingAppAndMissingGoalSayWhy() {
        val result = run("看看", "不存在的应用")
        assertFalse(result.getBoolean("ok"))
        assertEquals("APP_NOT_FOUND", result.getString("code"))
        assertFalse(run("").getBoolean("ok"))
    }

    /** 读不出字的页面（网页、小程序）：等一等，再带截图看；能看图的模型按位置点。 */
    @Test fun unreadableScreensUseAScreenshotWhenTheModelCanSee() {
        val blank = JSONObject().put("ok", true).put("observation_id", "o1").put("package", "com.web").put("ui_nodes", JSONArray())
        val calls = mutableListOf<Pair<String, JSONObject>>()
        val tools = AgentModelClient.ToolExecutor { call ->
            val args = JSONObject(call.argumentsJson)
            calls += call.name to args
            val picture = if (args.optBoolean("include_screenshot")) listOf(AgentModelClient.ModelImage(reference = "x", mimeType = "image/png", bytes = 1)) else emptyList()
            AgentModelClient.ToolResult(blank.toString(), images = picture)
        }
        val seen = run("点开始", replies = arrayOf("""{"do":[{"xy":[500,900],"name":"开始"}]}""", """{"do":[{"done":"开始了"}]}"""), tools = tools, images = true)
        assertTrue(seen.getBoolean("completed"))
        assertTrue("后面这张截图" in asked[0])
        val tap = calls.first { it.first == "tap" }.second
        assertEquals(900, tap.getInt("y"))
        assertEquals("normalized", tap.getString("coordinate_space"))
        // 不能看图的模型：交回，说读不出来。
        asked.clear()
        assertEquals("UNREADABLE", run("点开始", tools = tools).getString("stopped"))
        assertTrue(asked.isEmpty())
        // 截图上的付款按钮一样要停下。
        val pay = run("付款", replies = arrayOf("""{"do":[{"xy":[500,900],"name":"立即支付"}]}"""), tools = tools, images = true)
        assertEquals("SENSITIVE", pay.getString("stopped"))
    }

    @Test fun repliesAreReadLeniently() {
        fun acts(raw: String) = ScreenAsk.parse(raw)?.acts
        assertEquals(listOf(ScreenAct.Tap(Spot(3))), acts("""{"do":[{"tap":3}]}"""))
        assertEquals(listOf(ScreenAct.Tap(Spot(name = "3"))), acts("""好的 {"do":{"tap":"3"}} 就这样"""))
        assertEquals(listOf(ScreenAct.Back), acts("""{"back":true}"""))
        assertEquals(listOf(ScreenAct.Type("a}b", Spot(2), true)), acts("""```json
{"do":[{"type":"a}b","into":2,"enter":true}]}
```"""))
        assertEquals(listOf(ScreenAct.Scroll("down", null, "语言")), acts("""{"do":[{"scroll":"down","until":"语言"}]}"""))
        assertEquals(null, acts("""{"do":[{"fly":1}]}"""))
        // 字数到顶断掉的：说到一半的「做完了」照读，断在动作里的不照做。
        assertEquals(listOf(ScreenAct.Done("第一条 52 分钟，第二")), acts("""{"do":[{"done":"第一条 52 分钟，第二"""))
        assertEquals(null, acts("""{"do":[{"tap":3},{"tap":1"""))
        assertEquals(null, acts("""{"do":[{"xy":[12,30],"name":"发"""))
        assertEquals(null, acts("点第三个"))
        assertEquals("价格 79", ScreenAsk.parse("""{"do":[{"back":true}],"note":"价格 79"}""")!!.note)
    }

    @Test fun handBackLabelsCoverMoneyAndIdentityButNotPlainNavigation() {
        listOf("发送", "立即支付", "删除", "呼叫快车", "登录", "提交订单", "拨打", "注销账号", "Sign in", "Buy").forEach { assertTrue(it, HandBackLabels.matches(it)) }
        listOf("搜索", "连接", "蓝牙", "确定", "下一步", "Signature", "通话记录").forEach { assertFalse(it, HandBackLabels.matches(it)) }
        // 对话框里的「确定」看这一屏在问什么。
        assertTrue(HandBackLabels.matches("确定", ScreenTable.rows(nodes("要删除这条记录吗", "取消", "确定"))))
        assertFalse(HandBackLabels.matches("确定", ScreenTable.rows(nodes("选择日期", "取消", "确定"))))
    }

    /** 2026122602 提速：滑到头先提醒一句让它换办法，再滑一样的才交回主会话。 */
    @Test fun scrollingPastTheEndHintsOnceBeforeHandingBack() {
        val down = """{"do":[{"scroll":"down"}]}"""
        val result = run("找一个没有的选项", "设置", *Array(12) { down })
        assertEquals(ScreenLoop.LIST_END, result.getString("stopped"))
        assertEquals(1, asked.count { "已经滑到头了" in it })
        assertTrue("提醒以后还问了一次才交回", "已经滑到头了" in asked.last())
    }

    /** 一次回复里还有下一步要做时，这一步做完不等页面静下来；最后一步照常等。 */
    @Test fun onlyTheLastActOfAReplyWaitsForThePageToSettle() {
        val hurried = mutableListOf<Boolean>()
        val watch = AgentModelClient.ToolExecutor { call ->
            if (call.name == "tap_element") hurried += JSONObject(call.argumentsJson).optBoolean(ScreenLoop.HURRY)
            phone.execute(call)
        }
        run("算 37", "计算器", """{"do":[{"tap":"3"},{"tap":"7"},{"tap":"="}]}""", """{"do":[{"done":"37"}]}""", tools = watch)
        assertEquals(listOf(true, true, false), hurried)
    }

    /** 「失败时多留一份画面」开着时，做成的任务不多看一次屏：以前每一步都多截一张，整个任务慢一倍。 */
    @Test fun keepingFramesDoesNotAddLooksToASuccessfulRun() {
        val folder = ReviewArchive.directory
        ReviewArchive.init(org.robolectric.RuntimeEnvironment.getApplication())
        val before = ReviewArchive.enhanced
        try {
            ReviewArchive.enhanced = true
            val result = run("关掉蓝牙", "设置", """{"do":[{"tap":«连接»}]}""", """{"do":[{"off":«蓝牙»}]}""", """{"do":[{"done":"蓝牙关着"}]}""")
            assertTrue(result.getBoolean("completed"))
            assertEquals(listOf("launch_app", "observe_screen", "tap_element", "tap_element"), phone.calls)
        } finally { ReviewArchive.enhanced = before; ReviewArchive.directory = folder }
    }

    private fun nodes(vararg names: String) = JSONArray().also { all ->
        names.forEachIndexed { i, name ->
            all.put(JSONObject().put("index", i).put("text", name).put("class", "android.widget.Button").put("clickable", true).put("bounds", "[0,${i * 100}][500,${i * 100 + 90}]"))
        }
    }
}
