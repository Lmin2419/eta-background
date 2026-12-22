package io.github.mangi.eta.agent.fastlane

import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.model.AgentToolSchema
import io.github.mangi.eta.agent.runtime.AgentRunCancelledException
import org.json.JSONArray
import org.json.JSONObject

/**
 * 22 号方案第 1b 期：路线执行接进执行链路。
 *
 * 主会话的大模型看过屏幕后用 [NAME] 一次交一串步骤；手机在每一屏上重新观察、用 [FastLane] 按名字找到元素，
 * 再调用原来的 `tap_element`、`type_text`、`scroll`、`press_key` 去做（经 [tools]：前后台路由、操作权排队、安全闸照旧）。
 * 碰到要确认的动作、找不到、分不清就停下，把原因和当前屏幕交回大模型。实验开关默认关（快手层设置页）。
 */
internal object FastRouteTool {
    const val NAME = "run_route"
    const val MAX_STEPS = 12

    fun schema(): JSONObject = AgentToolSchema.function(
        name = NAME,
        description = "按路线连续操作当前屏幕（实验）。看过屏幕、后面几步要点的名字能先写出来时，用它一次交几步，" +
            "手机在每一屏上按名字找元素并点按，不用每步再问你；比逐步 tap_element 快。" +
            "每步写屏幕上看得到的名字：{\"tap\":\"显示\"}，同名几个时加 \"near\":\"旁边的文字\"；" +
            "{\"switch\":\"蓝牙\",\"on\":false}（已经是这个状态就跳过）；{\"type\":\"要输入的文字\",\"into\":\"搜索框\"}（不会按回车）；{\"back\":true}。" +
            "找不到会先往下滑几次。付款、发送、删除、叫车、下单、登录、提交这类按钮不会代点，几个同名分不清、找不到、没有唯一的输入框也会停下，" +
            "返回 stopped_at、reason 和剩下的步骤，由你接着做。结果的 screen 是最后一屏（含 observation_id，可直接用），核对结果时不必再 observe_screen。",
        parameters = JSONObject()
            .put("type", "object")
            .put("properties", JSONObject()
                .put("steps", JSONObject()
                    .put("type", "array")
                    .put("minItems", 1)
                    .put("maxItems", MAX_STEPS)
                    .put("description", "按顺序要做的步骤，最多 $MAX_STEPS 步。每步只写一种：tap、switch、type 或 back。")
                    .put("items", JSONObject()
                        .put("type", "object")
                        .put("properties", JSONObject()
                            .put("tap", JSONObject().put("type", "string").put("description", "要点的元素在屏幕上的名字。"))
                            .put("near", JSONObject().put("type", "string").put("description", "同名几个时，取靠近这段文字的那个。"))
                            .put("switch", JSONObject().put("type", "string").put("description", "要拨的开关或开关所在那一行的名字。"))
                            .put("on", JSONObject().put("type", "boolean").put("description", "要的状态；省略为切换一次。"))
                            .put("type", JSONObject().put("type", "string").put("description", "要输入的文字（整框替换）。"))
                            .put("into", JSONObject().put("type", "string").put("description", "输入框的名字；屏幕上只有一个输入框时可省略。"))
                            .put("back", JSONObject().put("type", "boolean").put("description", "true：按返回。")))
                        .put("additionalProperties", false)))
                .put("execution_location", JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray().put("foreground").put("background"))
                    .put("description", "执行位置；省略沿用本任务位置。")))
            .put("required", JSONArray().put("steps")),
    )
}

/**
 * 一次 `run_route` 调用。[tools] 是本任务的工具执行器（每个子调用都过安全闸）；[cancelled] 为真时立刻停。
 * [sleep] 只用在「这一屏还没找到，可能还在加载」时的短等（[LOAD_WAITS_MS]）。
 */
internal class FastRouteRunner(
    private val tools: AgentModelClient.ToolExecutor,
    private val cancelled: () -> Boolean = { false },
    private val sleep: (Long) -> Unit = Thread::sleep,
    private val now: () -> Long = System::currentTimeMillis,
    private val lane: FastLane = FastLane(),
) {
    private class Screen(val json: JSONObject, val result: AgentModelClient.ToolResult) {
        val id: String = json.optString("observation_id")
        val nodes: JSONArray = FastStepRecorder.compact(json.optJSONArray("ui_nodes"))
    }

    private var sensitive = false

    fun execute(call: AgentModelClient.ToolCall): AgentModelClient.ToolResult {
        val started = now()
        val args = runCatching { JSONObject(call.argumentsJson.ifBlank { "{}" }) }.getOrNull()
            ?: return invalid("参数不是 JSON 对象")
        val raw = args.optJSONArray("steps") ?: return invalid("缺少 steps")
        if (raw.length() == 0) return invalid("steps 为空")
        if (raw.length() > FastRouteTool.MAX_STEPS) return invalid("steps 最多 ${FastRouteTool.MAX_STEPS} 步")
        val steps = FastRoute.parse(raw)
            ?: return invalid("有看不懂的步骤：每步写 {\"tap\":名字}、{\"switch\":名字,\"on\":true/false}、{\"type\":文字}、{\"back\":true} 之一")
        val location = args.optString("execution_location").takeIf { it == "foreground" || it == "background" }
        val done = JSONArray()
        var screen = observe(location) ?: return stopped(started, done, steps.size, 0, raw, OBSERVE_FAILED, lastFailure, null)
        steps.forEachIndexed { position, step ->
            var scrolled = 0
            var waited = 0
            while (true) {
                if (cancelled()) throw AgentRunCancelledException()
                val decision = lane.decide(screen.nodes, step, scrolled)
                val notFound = decision is FastLane.Decision.ScrollDown ||
                    (decision is FastLane.Decision.HandBack && decision.reason == FastLane.Reason.NOT_FOUND)
                // 刚换的屏可能还在加载：先短等再看，等过还找不到才往下滑。
                if (notFound && scrolled == 0 && waited < LOAD_WAITS_MS.size) {
                    sleep(LOAD_WAITS_MS[waited++])
                    screen = observe(location) ?: return stopped(started, done, steps.size, position, raw, OBSERVE_FAILED, lastFailure, null)
                    continue
                }
                val action: Pair<String, JSONObject>? = when (decision) {
                    is FastLane.Decision.Tap -> "tap_element" to JSONObject().put("index", decision.target.index)
                    is FastLane.Decision.Type -> "type_text" to JSONObject().put("index", decision.target.index)
                        .put("text", decision.text).put("mode", "replace").put("submit", false)
                    FastLane.Decision.Back -> "press_key" to JSONObject().put("button", "BACK")
                    FastLane.Decision.ScrollDown -> "scroll" to JSONObject().put("direction", "down")
                    is FastLane.Decision.Skip -> null
                    is FastLane.Decision.HandBack ->
                        return stopped(started, done, steps.size, position, raw, decision.reason.name, null, screen,
                            detail = decision.detail)
                }
                if (action == null) {
                    done.put(record(position, step, decision))
                    break
                }
                val (name, actionArgs) = action
                actionArgs.put("observation_id", screen.id)
                location?.let { actionArgs.put("execution_location", it) }
                val result = run(name, actionArgs)
                val json = runCatching { JSONObject(result.content) }.getOrNull()
                if (json == null || !json.optBoolean("ok", false)) {
                    return stopped(started, done, steps.size, position, raw, ACTION_FAILED, json ?: JSONObject().put("message", result.content.take(300)), null)
                }
                if (decision == FastLane.Decision.ScrollDown) {
                    // 已经到底、没滑动：不再滑，按找不到交回。
                    if (json.optBoolean("at_boundary") || (json.has("moved") && !json.optBoolean("moved"))) {
                        screen = observe(location) ?: return stopped(started, done, steps.size, position, raw, OBSERVE_FAILED, lastFailure, null)
                        return stopped(started, done, steps.size, position, raw, FastLane.Reason.NOT_FOUND.name, null, screen,
                            detail = nameOf(step))
                    }
                    scrolled++
                    screen = observe(location) ?: return stopped(started, done, steps.size, position, raw, OBSERVE_FAILED, lastFailure, null)
                    continue
                }
                done.put(record(position, step, decision))
                screen = observe(location) ?: return stopped(started, done, steps.size, position + 1, raw, OBSERVE_FAILED, lastFailure, null)
                break
            }
        }
        return finish(started, done, steps.size, screen)
    }

    private var lastFailure: JSONObject? = null

    private fun observe(location: String?): Screen? {
        if (cancelled()) throw AgentRunCancelledException()
        val args = JSONObject().put("include_screenshot", false).put("max_nodes", OBSERVE_NODES)
        location?.let { args.put("execution_location", it) }
        val result = run("observe_screen", args)
        val json = runCatching { JSONObject(result.content) }.getOrNull()
        if (json == null || !json.optBoolean("ok", true) || json.optString("observation_id").isBlank()) {
            lastFailure = json ?: JSONObject().put("message", result.content.take(300))
            return null
        }
        return Screen(json, result)
    }

    private var sequence = 0

    private fun run(name: String, args: JSONObject): AgentModelClient.ToolResult {
        val result = tools.execute(AgentModelClient.ToolCall(
            id = "route-${++sequence}",
            name = name,
            argumentsJson = args.toString(),
        ))
        if (result.sensitive) sensitive = true
        return result
    }

    private fun record(position: Int, step: FastRoute.Step, decision: FastLane.Decision): JSONObject =
        JSONObject().put("step", position + 1).apply {
            when (decision) {
                is FastLane.Decision.Tap -> put("did", if (step is FastRoute.Step.Toggle) "switch" else "tap")
                    .put("target", decision.target.line.take(LINE_CHARS)).put("match", decision.how.name.lowercase())
                is FastLane.Decision.Type -> put("did", "type").put("into", decision.target.line.take(LINE_CHARS))
                FastLane.Decision.Back -> put("did", "back")
                is FastLane.Decision.Skip -> put("did", "skip").put("target", decision.target.line.take(LINE_CHARS))
                    .put("note", "已经是要的状态")
                else -> Unit
            }
        }

    private fun finish(started: Long, done: JSONArray, total: Int, screen: Screen): AgentModelClient.ToolResult =
        result(JSONObject()
            .put("ok", true)
            .put("completed", true)
            .put("steps_done", done.length())
            .put("steps_total", total)
            .put("done", done)
            .put("elapsed_ms", now() - started)
            .put("screen", project(screen))
            .put("note", "路线已走完；先看 screen 核对结果，对上了就直接收尾"), screen)

    private fun stopped(
        started: Long,
        done: JSONArray,
        total: Int,
        position: Int,
        raw: JSONArray,
        reason: String,
        failure: JSONObject?,
        screen: Screen?,
        detail: String = "",
    ): AgentModelClient.ToolResult {
        val remaining = JSONArray().also { out -> for (i in position until raw.length()) out.put(raw.opt(i)) }
        val json = JSONObject()
            .put("ok", failure == null)
            .put("completed", false)
            .put("steps_done", done.length())
            .put("steps_total", total)
            .put("done", done)
            .put("stopped_at", position + 1)
            .put("reason", reason)
            .put("reason_text", REASON_TEXT[reason] ?: reason)
            .put("remaining", remaining)
            .put("elapsed_ms", now() - started)
        if (detail.isNotBlank()) json.put("detail", detail.take(DETAIL_CHARS))
        failure?.let { f ->
            f.optString("code").takeIf { it.isNotBlank() }?.let { json.put("code", it) }
            f.optString("message").takeIf { it.isNotBlank() }?.let { json.put("message", it.take(DETAIL_CHARS)) }
            f.optString("kind").takeIf { it.isNotBlank() }?.let { json.put("kind", it) }
        }
        if (screen != null) json.put("screen", project(screen))
        else json.put("note", "当前屏幕没有附上：先 observe_screen 再接着做剩下的步骤")
        return result(json, screen)
    }

    private fun result(json: JSONObject, screen: Screen?): AgentModelClient.ToolResult =
        AgentModelClient.ToolResult(
            content = json.toString(),
            images = screen?.result?.images.orEmpty(),
            sensitive = sensitive,
        )

    /** 交给大模型的最后一屏：和动作后的精简观察一样的字段，省掉位置框（`center` 足够点坐标）。 */
    private fun project(screen: Screen): JSONObject {
        val out = JSONObject()
        for (key in SCREEN_KEYS) screen.json.opt(key)?.let { out.put(key, it) }
        val nodes = screen.json.optJSONArray("ui_nodes") ?: JSONArray()
        out.put("ui_nodes", JSONArray().also { array ->
            for (i in 0 until nodes.length()) {
                val node = nodes.optJSONObject(i) ?: continue
                array.put(JSONObject().apply {
                    put("index", node.optInt("index", i))
                    for (key in listOf("text", "desc", "hint")) node.optString(key).takeIf { it.isNotBlank() }?.let { put(key, it) }
                    node.optString("class").substringAfterLast('.').takeIf { it.isNotBlank() }?.let { put("class", it) }
                    node.optString("view_id").substringAfterLast('/').takeIf { it.isNotBlank() }?.let { put("view_id", it) }
                    node.optJSONObject("center")?.let { put("center", it) }
                    for (flag in TRUE_FLAGS) if (node.optBoolean(flag)) put(flag, true)
                    if (!node.optBoolean("enabled", true)) put("enabled", false)
                    if (node.has("checked")) put("checked", node.optBoolean("checked"))
                })
            }
        })
        return out
    }

    private fun nameOf(step: FastRoute.Step): String = when (step) {
        is FastRoute.Step.Tap -> step.name
        is FastRoute.Step.Toggle -> step.name
        is FastRoute.Step.Type -> step.into.orEmpty()
        FastRoute.Step.Back -> ""
    }

    private fun invalid(message: String) = AgentModelClient.ToolResult(
        JSONObject().put("ok", false).put("code", "INVALID_ARGUMENT").put("message", message).toString(),
    )

    companion object {
        /** 没找到时先等这几下再看（页面可能还在加载），等完才往下滑。 */
        val LOAD_WAITS_MS = longArrayOf(400, 800)
        const val OBSERVE_NODES = 120
        const val OBSERVE_FAILED = "OBSERVE_FAILED"
        const val ACTION_FAILED = "ACTION_FAILED"
        private const val LINE_CHARS = 60
        private const val DETAIL_CHARS = 300
        private val SCREEN_KEYS = listOf("observation_id", "package", "focus", "keyboard", "ui_tree_truncated",
            "execution_location", "coordinate_contract", "screenshot")
        private val TRUE_FLAGS = listOf("clickable", "long_clickable", "scrollable", "editable", "focused", "password", "selected")
        val REASON_TEXT = mapOf(
            "NOT_FOUND" to "这一屏上找不到这个名字（已等加载、往下滑过）",
            "AMBIGUOUS" to "几个同名分不清；加 near 或自己点",
            "SENSITIVE" to "要确认的动作（付款、发送、删除、叫车、下单、登录、提交等），不代点；需要的话你自己点",
            "NO_INPUT" to "屏幕上没有唯一的输入框",
            "NO_SWITCH" to "那一行没有开关",
            OBSERVE_FAILED to "看屏幕失败",
            ACTION_FAILED to "动作没成功（见 code、message）",
        )
    }
}

/** 运行时里每次 `run_route` 新建一个 [FastRouteRunner]；[tools] 是本任务带安全闸的工具执行器。 */
internal class FastRouteRunnerFactory(private val tools: AgentModelClient.ToolExecutor) {
    fun run(
        call: AgentModelClient.ToolCall,
        controller: io.github.mangi.eta.agent.runtime.AgentRunController,
    ): AgentModelClient.ToolResult = FastRouteRunner(tools, cancelled = { controller.isCancelled }).execute(call)
}
