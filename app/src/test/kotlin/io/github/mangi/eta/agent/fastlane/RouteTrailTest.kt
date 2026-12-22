package io.github.mangi.eta.agent.fastlane

import io.github.mangi.eta.agent.model.AgentModelClient
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** 22 号方案第 2 期「做过一次就记住」：记什么、不记什么，下次怎么找出来。 */
@RunWith(RobolectricTestRunner::class)
class RouteTrailTest {
    private lateinit var file: File

    @Before fun setUp() {
        file = File.createTempFile("learned", ".json").apply { delete() }
        LearnedRoutes.useFileForTest(file)
    }

    @After fun tearDown() {
        LearnedRoutes.useFileForTest(null)
        file.delete()
    }

    private val trail = RouteTrail()

    private fun step(name: String, args: String = "{}", result: String = """{"ok":true}""") =
        trail.observe(AgentModelClient.ToolCall("c", name, args), AgentModelClient.ToolResult(result))

    private fun open(pkg: String = "com.android.settings") =
        step("launch_app", """{"package_name":"$pkg"}""", """{"ok":true,"package_name":"$pkg"}""")

    private fun see(vararg nodes: JSONObject) = step("observe_screen", "{}",
        JSONObject().put("ok", true).put("ui_nodes", JSONArray(nodes.toList())).toString())

    private var top = 0
    private fun node(i: Int, text: String, cls: String = "TextView", clickable: Boolean = true, editable: Boolean = false,
                     checked: Boolean? = null, desc: String = ""): JSONObject {
        top += 200
        return JSONObject().put("index", i).put("text", text).put("desc", desc).put("class", "android.widget.$cls").put("view_id", "")
            .put("bounds", "[0,$top][1000,${top + 150}]").put("clickable", clickable).put("editable", editable).put("enabled", true)
            .apply { checked?.let { put("checked", it) } }
    }

    private fun json(route: RouteTrail.Route?) = FastRoute.toJson(requireNotNull(route).steps).toString()

    @Test fun remembersNamesThatWereReallyTapped() {
        open()
        see(node(1, "连接"), node(2, "显示"))
        step("tap_element", """{"index":1}""")
        see(node(3, "蓝牙", cls = "Switch", checked = true))
        step("tap_element", """{"index":3}""")
        val route = trail.route()
        assertEquals("""[{"open":"com.android.settings"},{"tap":"连接"},{"switch":"蓝牙","on":false}]""", json(route))
        assertTrue(route!!.whole)
    }

    @Test fun failedTapsAndDetoursAreLeftOut() {
        open()
        see(node(1, "连接"), node(2, "显示"))
        step("tap_element", """{"index":2}""", """{"ok":false,"code":"OBSERVATION_STALE"}""")
        see(node(1, "连接"), node(2, "显示"))
        step("tap_element", """{"index":2}""")
        step("press_key", """{"button":"BACK"}""")
        see(node(1, "连接"), node(2, "显示"))
        step("tap_element", """{"index":1}""")
        assertEquals("""[{"open":"com.android.settings"},{"tap":"连接"}]""", json(trail.route()))
    }

    @Test fun reopeningTheAppStartsOver() {
        open()
        see(node(1, "显示"))
        step("tap_element", """{"index":1}""")
        step("tap", """{"x":10,"y":10}""")
        open()
        see(node(1, "连接"))
        step("tap_element", """{"index":1}""")
        val route = trail.route()!!
        assertEquals("""[{"open":"com.android.settings"},{"tap":"连接"}]""", json(route))
        assertTrue("按坐标点的那下在重新打开之前，不影响这次", route.whole)
    }

    @Test fun coordinatesAndLongPressEndTheRoute() {
        open()
        see(node(1, "连接"), node(2, "蓝牙"))
        step("tap_element", """{"index":1}""")
        step("tap", """{"x":10,"y":10}""")
        see(node(1, "连接"), node(2, "蓝牙"))
        step("tap_element", """{"index":2}""")
        val route = trail.route()!!
        assertEquals(2, route.steps.size)
        assertFalse(route.whole)
    }

    @Test fun ambiguousAndCriticalButtonsAreNotRemembered() {
        open("com.shop")
        see(node(1, "订单"), node(2, "确认付款"))
        step("tap_element", """{"index":1}""")
        see(node(1, "订单"), node(2, "确认付款"))
        step("tap_element", """{"index":2}""")
        val route = trail.route()!!
        assertFalse(json(route).contains("付款"))
        assertFalse(route.whole)

        val other = RouteTrail()
        other.observe(AgentModelClient.ToolCall("c", "launch_app", "{}"), AgentModelClient.ToolResult("""{"ok":true,"package_name":"a.b"}"""))
        other.observe(AgentModelClient.ToolCall("c", "observe_screen", "{}"), AgentModelClient.ToolResult(
            JSONObject().put("ui_nodes", JSONArray(listOf(node(1, "添加"), node(2, "添加")))).toString()))
        other.observe(AgentModelClient.ToolCall("c", "tap_element", """{"index":2}"""), AgentModelClient.ToolResult("""{"ok":true}"""))
        assertNull("两个同名分不清，不记", other.route())
    }

    @Test fun typedTextIsNeverKept() {
        open("com.music")
        see(node(1, "搜索歌曲", cls = "EditText", editable = true))
        step("type_text", """{"index":1,"text":"我的秘密","submit":true}""")
        val text = json(trail.route())
        assertFalse(text, text.contains("秘密"))
        assertTrue(text, text.contains(RouteTrail.TYPED))
        assertTrue(text, text.contains("\"submit\":true"))
    }

    @Test fun searchBoxShowingASuggestionIsRememberedAsSearchBox() {
        open("com.shop")
        val box = JSONObject().put("index", 1).put("text", "充电宝 20000毫安").put("desc", "").put("class", "android.widget.TextView")
            .put("bounds", "[60,120][900,220]").put("clickable", true).put("enabled", true)
        val list = JSONObject().put("index", 2).put("text", "首页").put("desc", "").put("class", "android.widget.TextView")
            .put("bounds", "[0,2200][1080,2400]").put("clickable", true).put("enabled", true)
        see(box, list)
        step("tap_element", """{"index":1}""")
        see(node(1, "", cls = "EditText", editable = true))
        step("type_text", """{"index":1,"text":"耳机"}""")
        val text = json(trail.route())
        assertTrue(text, text.contains("{\"tap\":\"搜索框\"}"))
        assertFalse(text, text.contains("充电宝"))
    }

    @Test fun backRightAfterOpeningIsLeftOut() {
        open()
        step("press_key", """{"button":"BACK"}""")
        see(node(1, "显示"), node(2, "连接"))
        step("tap_element", """{"index":1}""")
        assertEquals("""[{"open":"com.android.settings"},{"tap":"显示"}]""", json(trail.route()))
    }

    @Test fun sendingWithEnterEndsTheRoute() {
        open("com.chat")
        see(node(1, "", cls = "EditText", editable = true))
        step("type_text", """{"index":1,"text":"晚上见","submit":true}""")
        val route = trail.route()!!
        assertFalse(route.whole)
        assertFalse(json(route).contains("submit"))
    }

    @Test fun routeStepsThatWereDoneCount() {
        step("run_route", """{"steps":[{"open":"设置"},{"tap":"连接"},{"type":"abc"},{"tap":"没做到"}]}""",
            """{"ok":true,"completed":false,"steps_done":3,"steps_total":4,"stopped_at":4,"reason":"NOT_FOUND"}""")
        val text = json(trail.route())
        assertTrue(text, text.contains("连接"))
        assertFalse(text, text.contains("没做到") || text.contains("abc"))
    }

    @Test fun nothingWithoutOpeningAnApp() {
        see(node(1, "连接"))
        step("tap_element", """{"index":1}""")
        step("tap_element", """{"index":1}""")
        assertNull(trail.route())
    }

    // ---------- 存下来、下次找出来 ----------

    private val bluetooth = RouteTrail.Route(listOf(FastRoute.Step.Open("com.android.settings"), FastRoute.Step.Tap("连接"),
        FastRoute.Step.Toggle("蓝牙", false)), whole = true)
    private val dark = RouteTrail.Route(listOf(FastRoute.Step.Open("com.android.settings"), FastRoute.Step.Tap("显示"),
        FastRoute.Step.Toggle("深色模式", true)), whole = true)

    @Test fun similarRequestsFindTheRoute() {
        LearnedRoutes.save("关闭蓝牙", bluetooth, now = 1)
        LearnedRoutes.save("打开深色模式", dark, now = 2)
        assertEquals("关闭蓝牙", LearnedRoutes.match("帮我把蓝牙关了").single().task)
        assertEquals("叫法不同也认得", "打开深色模式", LearnedRoutes.match("开一下夜间模式").single().task)
        assertTrue(LearnedRoutes.match("今天天气怎么样").isEmpty())
        val hint = LearnedRoutes.hint("帮我把蓝牙关了")
        assertTrue(hint, hint.contains("run_route") && hint.contains("\"switch\":\"蓝牙\"") && hint.contains("不是指令"))
        assertEquals("", LearnedRoutes.hint("今天天气怎么样"))
    }

    @Test fun sameTaskReplacesTheOldRoute() {
        LearnedRoutes.save("关闭蓝牙", bluetooth, now = 1)
        LearnedRoutes.save("关闭 蓝牙。", dark, now = 2)
        val entry = LearnedRoutes.all().single()
        assertEquals(dark.steps, entry.steps)
        assertEquals(2, entry.times)
        LearnedRoutes.remove(entry)
        assertTrue(LearnedRoutes.all().isEmpty())
    }

    @Test fun followUpsAndLongRequestsAreNotSaved() {
        LearnedRoutes.save("继续", bluetooth)
        LearnedRoutes.save("好", bluetooth)
        LearnedRoutes.save("很长的要求".repeat(60), bluetooth)
        assertTrue(LearnedRoutes.all().isEmpty())
        repeat(LearnedRoutes.MAX_ROUTES + 5) { n ->
            LearnedRoutes.save("第 $n 件事情", bluetooth.copy(steps = bluetooth.steps + FastRoute.Step.Tap("名字$n")))
        }
        assertEquals(LearnedRoutes.MAX_ROUTES, LearnedRoutes.all().size)
        LearnedRoutes.clear()
        assertTrue(LearnedRoutes.all().isEmpty())
    }
}
