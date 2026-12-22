package io.github.mangi.eta.agent.fastlane

import io.github.mangi.eta.agent.model.AgentModelClient
import org.json.JSONArray
import org.json.JSONObject

/**
 * 22 号方案第 2 期「做过一次就记住」：一次任务里大模型真的点成了哪些名字，整理成一条下次能直接交给 `run_route` 的路线。
 *
 * 只记能按名字再走一遍的步骤：每一步都拿当时那一屏用 [FastLane] 反着找一遍，找到的就是点过的那个才记。
 * 遇到记不成名字的（按坐标点、长按、滑动手势、会发送的回车）就停在那里，这条路线只算「前半段」。
 * 不记输入的文字，不记付款、发送、删除这类按钮（[FastLane] 本来就不接）。
 */
internal class RouteTrail(private val lane: FastLane = FastLane()) {
    /** [whole]：从头到尾都记下来了；为假时后面的步骤要看屏幕再决定。 */
    data class Route(val steps: List<FastRoute.Step>, val whole: Boolean)

    private val lock = Any()
    private val steps = mutableListOf<FastRoute.Step>()
    private var table: JSONArray? = null
    private var broken = false
    /** 刚点的那个按「搜索框」也能找到：接着就输入文字的话，改记成「搜索框」（框里常是推荐词，下次就换了）。 */
    private var tappedSearchBox = false

    fun wrap(delegate: AgentModelClient.ToolExecutor): AgentModelClient.ToolExecutor = AgentModelClient.ToolExecutor { call ->
        val result = delegate.execute(call)
        runCatching { observe(call, result) }
        result
    }

    /** 从打开应用开始、至少两步才值得记。 */
    fun route(): Route? = synchronized(lock) {
        if (steps.size < 2 || steps.first() !is FastRoute.Step.Open) null else Route(steps.toList(), whole = !broken)
    }

    internal fun observe(call: AgentModelClient.ToolCall, result: AgentModelClient.ToolResult) {
        if (call.name !in WATCHED) return
        val args = runCatching { JSONObject(call.argumentsJson.ifBlank { "{}" }) }.getOrNull() ?: return
        val json = runCatching { JSONObject(result.content) }.getOrNull() ?: return
        val ok = json.optBoolean("ok", true)
        synchronized(lock) {
            when {
                // 走到一半交回时，前面做成的几步照样算。
                call.name == FastRouteTool.NAME -> followed(args, json)
                ok -> acted(call.name, args, json)
            }
            val screen = json.takeIf { it.has("ui_nodes") }
                ?: json.optJSONObject("after")?.takeIf { it.has("ui_nodes") }
                ?: json.optJSONObject("screen")?.takeIf { it.has("ui_nodes") }
            when {
                screen != null -> table = FastStepRecorder.compact(screen.optJSONArray("ui_nodes"))
                ok && call.name != "observe_screen" -> table = null
            }
        }
    }

    private fun acted(name: String, args: JSONObject, json: JSONObject) {
        when (name) {
            "launch_app" -> opened(json.optString("package_name").ifBlank { json.optString("package") }
                .ifBlank { args.optString("package_name") }
                .ifBlank { json.optString("app_name") }.ifBlank { args.optString("app_name") }.trim())
            "tap_element" -> {
                val index = args.optInt("index", -1)
                val searchBox = isSearchBox(index)
                add(tapped(index))
                tappedSearchBox = searchBox
            }
            "type_text" -> typed(args)
            "press_key" -> when (args.optString("button").uppercase()) {
                "BACK" -> add(FastRoute.Step.Back)
                "HOME" -> { steps.clear(); broken = false }
                "ENTER" -> {
                    val last = steps.lastOrNull() as? FastRoute.Step.Type
                    if (!broken && last != null && last.into in SEARCH_BOX) steps[steps.lastIndex] = last.copy(submit = true) else broken = true
                }
                else -> broken = true
            }
            // 竖着滑只是在找东西，执行时自己会滑；横着滑会换页，名字对不出来。
            "scroll", "scroll_element" -> if (args.optString("direction") in setOf("left", "right")) broken = true
            "tap", "tap_area", "long_press", "long_press_element", "swipe", "open_uri", "open_system_panel" -> broken = true
        }
    }

    /** 又打开了同一个应用：多半是走错了从头来，前面那段作废，从这次打开重新记。 */
    private fun opened(app: String) {
        if (app.isEmpty()) return
        val again = steps.indexOfLast { it is FastRoute.Step.Open && it.app == app }
        if (again >= 0) {
            while (steps.size > again + 1) steps.removeAt(steps.lastIndex)
            broken = false
            return
        }
        // 前面还没有打开过应用：那几步是在原来的屏幕上做的，下次不一定还在那里。
        if (steps.none { it is FastRoute.Step.Open }) { steps.clear(); broken = false }
        add(FastRoute.Step.Open(app))
    }

    private fun followed(args: JSONObject, json: JSONObject) {
        val asked = args.optJSONArray("steps")?.let(FastRoute::parse) ?: return
        asked.take(json.optInt("steps_done")).forEach { step ->
            when (step) {
                is FastRoute.Step.Open -> opened(step.app)
                is FastRoute.Step.Type -> add(step.copy(text = TYPED))
                is FastRoute.Step.Wait -> Unit
                else -> add(step)
            }
        }
    }

    private fun tapped(index: Int): FastRoute.Step? {
        val seen = table ?: return null
        val (candidates, offsetOf) = FastPrompt.candidates(seen)
        val target = candidates.firstOrNull { it.offset == offsetOf[index] } ?: return null
        val names = (if (target.editable) target.aliases else listOf(target.primary) + target.names + target.aliases)
            .map { it.trim() }.filter { it.length in 1..NAME_CHARS }.distinct()
        val options = if (target.toggle) names.map { FastRoute.Step.Toggle(it, target.on?.not()) } else names.map { FastRoute.Step.Tap(it) }
        return options.firstOrNull { step ->
            (lane.decide(seen, step, Int.MAX_VALUE) as? FastLane.Decision.Tap)?.target?.offset == target.offset
        }
    }

    private fun isSearchBox(index: Int): Boolean {
        val seen = table ?: return false
        val offset = FastPrompt.candidates(seen).second[index] ?: return false
        return (lane.decide(seen, FastRoute.Step.Tap(SEARCH), Int.MAX_VALUE) as? FastLane.Decision.Tap)?.target?.offset == offset
    }

    private fun typed(args: JSONObject) {
        if (tappedSearchBox && !broken && steps.lastOrNull() is FastRoute.Step.Tap) steps[steps.lastIndex] = FastRoute.Step.Tap(SEARCH)
        val seen = table ?: run { broken = true; return }
        val (candidates, offsetOf) = FastPrompt.candidates(seen)
        val target = if (args.has("index")) candidates.firstOrNull { it.offset == offsetOf[args.optInt("index", -1)] }
            else candidates.singleOrNull { it.editable }
        if (target == null || !target.editable) { broken = true; return }
        // 输入框里的文字可能是用户写的，名字只用「搜索框」「输入框」这类叫法。
        val options = (if (target.searchBox) listOf<String?>(SEARCH) else emptyList()) + null + target.aliases
        val step = options.map { FastRoute.Step.Type(TYPED, it, submit = target.searchBox && args.optBoolean("submit")) }
            .firstOrNull { (lane.decide(seen, it, Int.MAX_VALUE) as? FastLane.Decision.Type)?.target?.offset == target.offset }
        add(step)
        // 不是搜索框还按了回车：多半是发出去了，后面的不记。
        if (args.optBoolean("submit") && !target.searchBox) broken = true
    }

    private fun add(step: FastRoute.Step?) {
        tappedSearchBox = false
        if (broken) return
        if (step == null || steps.size >= FastRouteTool.MAX_STEPS) { broken = true; return }
        // 点进去又马上返回：走错了一下，两步都不留。
        if (step == FastRoute.Step.Back && steps.lastOrNull() is FastRoute.Step.Tap) { steps.removeAt(steps.lastIndex); return }
        // 刚打开就返回：那次应用停在里面的页面。下次打开多半在首页，再返回就退出去了。
        if (step == FastRoute.Step.Back && steps.lastOrNull() is FastRoute.Step.Open) return
        steps += step
    }

    companion object {
        /** 输入的文字不记，用这个占位。 */
        const val TYPED = "（这次要输入的内容）"
        private const val NAME_CHARS = 24
        private const val SEARCH = "搜索框"
        private val SEARCH_BOX = setOf(SEARCH, "搜索栏")
        private val WATCHED = FastStepRecorder.SCREEN_TOOLS + setOf("launch_app", "open_uri", "open_system_panel", "tap_area", FastRouteTool.NAME)
    }
}
