package io.github.mangi.eta.agent.fastlane

import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.model.AgentToolSchema
import io.github.mangi.eta.agent.runtime.AgentRunCancelledException
import io.github.mangi.eta.agent.runtime.GuiRounds
import org.json.JSONArray
import org.json.JSONObject

/**
 * 22 号方案第 1b、1c 期：路线执行接进执行链路。
 *
 * 主会话的大模型用 [NAME] 一次交一串步骤；手机在每一屏上重新观察、用 [FastLane] 按名字找到元素，
 * 再调用原来的 `launch_app`、`tap_element`、`type_text`、`scroll`、`press_key` 去做（经 [FastRouteRunner.tools]：
 * 前后台路由、操作权排队、安全闸照旧）。碰到要确认的动作、找不到、分不清、开关没拨过去就停下，
 * 把原因和当前屏幕交回大模型。实验开关默认关（快手层设置页）。
 */
internal object FastRouteTool {
    const val NAME = "run_route"
    const val MAX_STEPS = 12

    /** 开着时加进主会话的系统提示：什么时候用、停下后怎么接。 */
    const val GUIDE =
        "操作手机时，后面几步要点的名字能先写出来（系统设置项、应用里固定的入口和按钮），就用 run_route 一次交几步，第一步可以直接是打开应用；" +
            "它停下时已经带回当前屏幕和剩下的步骤，从那里接着做，不要从头重来。" +
            "只点一下、要看图片才知道点哪里、要先读内容再决定，或者要付款、发送、删除时，还是用 tap_element 这些单步工具。"

    fun schema(): JSONObject = AgentToolSchema.function(
        name = NAME,
        description = "按路线连续操作手机（实验）：一次交几步，手机在每一屏上按名字找元素并点按，不用每步再问你，比逐步 tap_element 快得多。" +
            "每步写屏幕上看得到的名字：{\"open\":\"设置\"} 打开应用并等它出来；{\"tap\":\"显示\"}，同名几个时加 \"near\":\"旁边的文字\"；" +
            "{\"switch\":\"蓝牙\",\"on\":false}（已经是这个状态就跳过，拨完会核对）；" +
            "{\"type\":\"要输入的文字\",\"into\":\"搜索框\",\"submit\":true}（submit 只在搜索框里按回车）；" +
            "{\"wait\":\"会出现的文字\"} 等加载，放在最后一步可以确认结果；{\"back\":true}。" +
            "找不到会先等加载、再上下滑着找。付款、发送、删除、叫车、下单、登录、提交这类按钮不会代点，几个同名分不清、找不到、点了没反应也会停下，" +
            "返回 stopped_at、reason 和剩下的步骤，由你接着做。结果的 screen 是当前这一屏（含 observation_id，可直接用），不必再 observe_screen；" +
            "feedback 是途中弹出的短提示。",
        parameters = JSONObject()
            .put("type", "object")
            .put("properties", JSONObject()
                .put("steps", JSONObject()
                    .put("type", "array")
                    .put("minItems", 1)
                    .put("maxItems", MAX_STEPS)
                    .put("description", "按顺序要做的步骤，最多 $MAX_STEPS 步。每步只写一种：open、tap、switch、type、wait 或 back。")
                    .put("items", JSONObject()
                        .put("type", "object")
                        .put("properties", JSONObject()
                            .put("open", text("要打开的应用：包名最准，也可以写应用名；后台执行时必须写包名。"))
                            .put("tap", text("要点的元素在屏幕上的名字。"))
                            .put("near", text("同名几个时，取靠近这段文字的那个。"))
                            .put("switch", text("要拨的开关或开关所在那一行的名字。"))
                            .put("on", flag("要的状态；省略为切换一次。"))
                            .put("type", text("要输入的文字（整框替换）。"))
                            .put("into", text("输入框的名字；屏幕上只有一个输入框时可省略。"))
                            .put("submit", flag("true：写完按回车，只对搜索框有效。"))
                            .put("wait", text("等这段文字出现（最多约 6 秒）。"))
                            .put("back", flag("true：按返回。")))
                        .put("additionalProperties", false)))
                .put("execution_location", JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray().put("foreground").put("background"))
                    .put("description", "执行位置；省略沿用本任务位置。")))
            .put("required", JSONArray().put("steps")),
    )

    private fun text(description: String) = JSONObject().put("type", "string").put("description", description)
    private fun flag(description: String) = JSONObject().put("type", "boolean").put("description", description)
}

/**
 * 一次 `run_route` 调用。[tools] 是本任务的工具执行器（每个子调用都过安全闸）；[cancelled] 为真时立刻停。
 * [sleep] 用在「可能还在加载」时的短等；[onStep] 每开始一步报一次（第几步、共几步、这一步是什么）。
 */
internal class FastRouteRunner(
    private val tools: AgentModelClient.ToolExecutor,
    private val cancelled: () -> Boolean = { false },
    private val sleep: (Long) -> Unit = Thread::sleep,
    private val now: () -> Long = System::currentTimeMillis,
    private val lane: FastLane = FastLane(),
    private val onStep: (position: Int, total: Int, step: FastRoute.Step) -> Unit = { _, _, _ -> },
) {
    /** 一屏：[json] 是观察结果（或动作结果里的 `after`），[nodes] 是对名字用的精简表。 */
    private class Screen(val json: JSONObject, val result: AgentModelClient.ToolResult, val fromAction: Boolean) {
        val id: String = json.optString("observation_id")
        val raw: JSONArray = json.optJSONArray("ui_nodes") ?: JSONArray()
        val nodes: JSONArray = FastStepRecorder.compact(raw)
        val pkg: String = json.optJSONObject("focus")?.optString("package").orEmpty().ifBlank { json.optString("package") }
        /** 看得见的内容和状态，用来判断动作之后屏幕变没变。 */
        val signature: String by lazy {
            buildString {
                append(pkg)
                for (i in 0 until raw.length()) {
                    val node = raw.optJSONObject(i) ?: continue
                    append('\n').append(node.optString("text")).append('|').append(node.optString("desc")).append('|')
                        .append(node.optString("bounds")).append('|')
                    for (flag in STATE_FLAGS) append(if (node.optBoolean(flag)) '1' else '0')
                }
            }
        }
        /** 读得出几段文字；太少多半是网页、Flutter 这类，交回前重新观察一次好带上截图。 */
        val readable: Int by lazy {
            (0 until nodes.length()).count { i -> nodes.optJSONObject(i)?.let { it.has("t") || it.has("d") } == true }
        }
    }

    /** 一步做完之后：接着走，或者停下交回。 */
    private sealed interface Outcome {
        class Done(val record: JSONObject, val screen: Screen) : Outcome
        /** [stepDone]：这一步其实已经做了（例如点了没反应），剩下的从下一步算。 */
        class Stop(val reason: String, val screen: Screen?, val detail: String = "", val failure: JSONObject? = null,
                   val stepDone: JSONObject? = null) : Outcome
    }

    private var location: String? = null
    private var sensitive = false
    private var sequence = 0
    private var lastFailure: JSONObject? = null
    private val feedback = JSONArray()
    /** 上一步点了之后屏幕没变：这一屏上要是找不到下一步，就是没点上，不用再等、再滑。 */
    private var unchanged = false
    /** 刚打开应用：启动画面久一点，多等几下。 */
    private var launching = false

    fun execute(call: AgentModelClient.ToolCall): AgentModelClient.ToolResult {
        val started = now()
        val args = runCatching { JSONObject(call.argumentsJson.ifBlank { "{}" }) }.getOrNull()
            ?: return invalid("参数不是 JSON 对象")
        val raw = args.optJSONArray("steps") ?: return invalid("缺少 steps")
        if (raw.length() == 0) return invalid("steps 为空")
        if (raw.length() > FastRouteTool.MAX_STEPS) return invalid("steps 最多 ${FastRouteTool.MAX_STEPS} 步")
        val steps = FastRoute.parse(raw) ?: return invalid("有看不懂的步骤：每步写 {\"open\":应用}、{\"tap\":名字}、" +
            "{\"switch\":名字,\"on\":true/false}、{\"type\":文字}、{\"wait\":文字}、{\"back\":true} 之一")
        location = args.optString("execution_location").takeIf { it == "foreground" || it == "background" }
        val done = JSONArray()
        // 第一步就是打开应用时，不用先看现在这一屏。
        var screen: Screen? = null
        steps.forEachIndexed { position, step ->
            checkCancelled()
            onStep(position, steps.size, step)
            val outcome = if (step is FastRoute.Step.Open) open(step)
            else {
                val current = screen ?: observe()
                when {
                    current == null -> Outcome.Stop(OBSERVE_FAILED, null, failure = lastFailure ?: JSONObject())
                    step is FastRoute.Step.Wait -> wait(step, current)
                    else -> act(step as FastRoute.Step.OnScreen, current)
                }
            }
            when (outcome) {
                is Outcome.Done -> {
                    done.put(outcome.record.put("step", position + 1))
                    screen = outcome.screen
                }
                is Outcome.Stop -> {
                    outcome.stepDone?.let { done.put(it.put("step", position + 1)) }
                    val next = if (outcome.stepDone != null) position + 1 else position
                    return stopped(started, done, steps.size, position, next, raw, outcome)
                }
            }
        }
        return finish(started, done, steps.size, requireNotNull(screen))
    }

    // ---------- 每一种步 ----------

    private fun open(step: FastRoute.Step.Open): Outcome {
        val args = JSONObject().put(if (PACKAGE_NAME.matches(step.app)) "package_name" else "app_name", step.app)
        val result = run("launch_app", args)
        val json = parse(result)
        if (json == null || !json.optBoolean("ok", false)) return failed(json, result, null)
        // 主屏锁着时会改在后台打开：之后的步骤跟着去后台，不再带原来的位置。
        if (json.optBoolean("moved_to_background")) location = null
        unchanged = false
        launching = true
        val record = JSONObject().put("did", "open")
            .put("target", json.optString("app_name").ifBlank { step.app }.take(LINE_CHARS))
        val expected = json.optString("package_name").ifBlank { json.optString("package") }
            .ifBlank { step.app.takeIf(PACKAGE_NAME::matches).orEmpty() }
        after(result, json)?.let { shown -> if (expected.isBlank() || shown.pkg == expected) return Outcome.Done(record, shown) }
        var screen: Screen? = null
        for (wait in OPEN_WAITS_MS) {
            pause(wait)
            screen = observe() ?: screen
            if (screen != null && (expected.isBlank() || screen.pkg == expected)) return Outcome.Done(record, screen)
        }
        return if (screen == null) Outcome.Stop(OBSERVE_FAILED, null, failure = lastFailure ?: JSONObject())
        else Outcome.Stop(NOT_OPENED, screen, detail = "现在在 ${screen.pkg.ifBlank { "?" }}")
    }

    private fun wait(step: FastRoute.Step.Wait, start: Screen): Outcome {
        var screen = start
        var turn = 0
        while (!lane.shows(screen.nodes, step.text)) {
            if (turn >= WAIT_STEP_MS.size) return Outcome.Stop(NOT_SHOWN, screen, detail = step.text)
            pause(WAIT_STEP_MS[turn++])
            screen = observe() ?: return Outcome.Stop(OBSERVE_FAILED, null, failure = lastFailure ?: JSONObject())
        }
        unchanged = false
        launching = false
        return Outcome.Done(JSONObject().put("did", "wait").put("target", step.text.take(LINE_CHARS)), screen)
    }

    private fun act(step: FastRoute.Step.OnScreen, start: Screen): Outcome {
        var screen = start
        var waited = 0
        var stale = 0
        val scroll = Scrolling()
        // 上一步点了没反应，再按返回会退到更外面去：停下让大模型看。
        if (unchanged && step == FastRoute.Step.Back) return Outcome.Stop(NO_CHANGE, screen, detail = "返回")
        while (true) {
            checkCancelled()
            val decision = lane.decide(screen.nodes, step, scroll.count)
            val notFound = decision is FastLane.Decision.ScrollDown ||
                (decision is FastLane.Decision.HandBack && decision.reason == FastLane.Reason.NOT_FOUND)
            // 换了屏还没有输入框，多半是输入页还在弹出来。
            val noInput = decision is FastLane.Decision.HandBack && decision.reason == FastLane.Reason.NO_INPUT
            if ((notFound || noInput) && !scroll.started) {
                if (unchanged) return Outcome.Stop(NO_CHANGE, screen, detail = nameOf(step))
                // 刚换的屏可能还在加载：先短等再看，等过还找不到才滑。
                val waits = if (launching) LAUNCH_WAITS_MS else LOAD_WAITS_MS
                if (waited < waits.size) {
                    pause(waits[waited++])
                    screen = observe() ?: return Outcome.Stop(OBSERVE_FAILED, null, failure = lastFailure ?: JSONObject())
                    continue
                }
            }
            val (name, args) = when (decision) {
                is FastLane.Decision.Tap -> "tap_element" to JSONObject().put("index", decision.target.index)
                is FastLane.Decision.Type -> "type_text" to JSONObject().put("index", decision.target.index)
                    .put("text", decision.text).put("mode", "replace").put("submit", submits(step, decision))
                FastLane.Decision.Back -> "press_key" to JSONObject().put("button", "BACK")
                FastLane.Decision.ScrollDown -> "scroll" to JSONObject().put("direction", scroll.direction)
                is FastLane.Decision.Skip -> {
                    unchanged = false
                    launching = false
                    return Outcome.Done(record(step, decision), screen)
                }
                is FastLane.Decision.HandBack -> return Outcome.Stop(decision.reason.name, screen, detail = decision.detail)
            }
            val result = run(name, args.put("observation_id", screen.id).put(AFTER_NODES, OBSERVE_NODES))
            val json = parse(result)
            val ok = json?.optBoolean("ok", false) == true
            val uncertain = json?.optString("code") == "ACTION_OUTCOME_UNKNOWN"
            // 动作前屏幕已经换了、观察过期：没有执行，重新看一眼再找一次。
            if (json != null && !ok && !uncertain && isStale(json) && stale < MAX_STALE) {
                stale++
                screen = observe() ?: return Outcome.Stop(OBSERVE_FAILED, null, failure = lastFailure ?: JSONObject())
                continue
            }
            if (!ok && !uncertain) return failed(json, result, screen)
            if (decision == FastLane.Decision.ScrollDown) {
                val next = after(result, json) ?: observe()
                    ?: return Outcome.Stop(OBSERVE_FAILED, null, failure = lastFailure ?: JSONObject())
                val still = (json?.has("moved") == true && !json.optBoolean("moved") && !uncertain) || next.signature == screen.signature
                scroll.moved(still, atEnd = json?.optBoolean("at_boundary") == true)
                screen = next
                continue
            }
            return confirm(step, decision, screen, result, json, uncertain)
        }
    }

    /** 动作提交之后：取新的一屏，核对它生效了没有。 */
    private fun confirm(
        step: FastRoute.Step.OnScreen,
        decision: FastLane.Decision,
        before: Screen,
        result: AgentModelClient.ToolResult,
        json: JSONObject?,
        uncertain: Boolean,
    ): Outcome {
        val record = record(step, decision)
        launching = false
        var screen = after(result, json) ?: observe()
            ?: return Outcome.Stop(OBSERVE_FAILED, null, failure = lastFailure ?: JSONObject(), stepDone = record)
        // 后台的点按自己已经多看过两次；前台没变时再看一眼，还没变就再等一下。
        val waits = if (json?.has("late_change_checks") == true) longArrayOf() else RECHECK_WAITS_MS
        var turn = 0
        while (screen.signature == before.signature && turn < waits.size) {
            pause(waits[turn++])
            screen = observe() ?: return Outcome.Stop(OBSERVE_FAILED, null, failure = lastFailure ?: JSONObject(), stepDone = record)
        }
        val same = screen.signature == before.signature
        if (decision is FastLane.Decision.Tap && step is FastRoute.Step.Toggle) {
            // 没写要开还是关时，要的就是和原来相反。
            val wanted = step.on ?: decision.target.on?.not()
            if (wanted != null) {
                val check = FastRoute.Step.Toggle(step.name, wanted)
                turn = 0
                while (stillWrong(screen, check)) {
                    if (turn >= SWITCH_WAITS_MS.size) return Outcome.Stop(NOT_APPLIED, screen, detail = decision.target.line)
                    pause(SWITCH_WAITS_MS[turn++])
                    screen = observe() ?: return Outcome.Stop(OBSERVE_FAILED, null, failure = lastFailure ?: JSONObject(), stepDone = record)
                }
                unchanged = false
                return Outcome.Done(record, screen)
            }
        }
        if (uncertain && same) return Outcome.Stop(ACTION_FAILED, screen, failure = json)
        if (step is FastRoute.Step.Type) {
            unchanged = false
            if (step.submit && !submits(step, decision)) {
                return Outcome.Stop(FastLane.Reason.SENSITIVE.name, screen, stepDone = record,
                    detail = "字已经写好，没有按回车：这个输入框不是搜索框，回车可能就是发送")
            }
            return Outcome.Done(record, screen)
        }
        // 点输入框、点已经选中的那一格，本来就可能没有变化。
        unchanged = same && !(decision is FastLane.Decision.Tap && decision.target.let { it.editable || "x" in flagsOf(before, it.index) })
        if (unchanged) record.put("no_change", true)
        return Outcome.Done(record, screen)
    }

    private fun stillWrong(screen: Screen, wanted: FastRoute.Step.Toggle): Boolean =
        lane.decide(screen.nodes, wanted, Int.MAX_VALUE) is FastLane.Decision.Tap

    private fun submits(step: FastRoute.Step, decision: FastLane.Decision): Boolean =
        step is FastRoute.Step.Type && step.submit && decision is FastLane.Decision.Type && decision.target.searchBox

    private fun flagsOf(screen: Screen, index: Int): String =
        (0 until screen.nodes.length()).firstNotNullOfOrNull { i ->
            screen.nodes.optJSONObject(i)?.takeIf { it.optInt("i", -1) == index }?.optString("f")
        }.orEmpty()

    /**
     * 找一个名字时怎么滑：先往下；第一下就滑不动（已经在最下面）改往上；滑到头了，把新露出来的这一屏找过再停。
     * [count] 交给 [FastLane.decide]：到头之后给最大值，它就不再要求滑。
     */
    private class Scrolling {
        var direction = "down"
            private set
        var count = 0
            private set
        val started: Boolean get() = count > 0 || direction == "up"

        fun moved(still: Boolean, atEnd: Boolean) {
            if (still && count == 0 && direction == "down") { direction = "up"; return }
            count = if (still || atEnd) Int.MAX_VALUE else count + 1
        }
    }

    // ---------- 看屏幕、调工具 ----------

    private fun observe(): Screen? {
        repeat(OBSERVE_TRIES) { attempt ->
            checkCancelled()
            val result = run("observe_screen", JSONObject().put("include_screenshot", false).put("max_nodes", OBSERVE_NODES))
            val json = parse(result)
            if (json != null && json.optBoolean("ok", true) && json.optString("observation_id").isNotBlank()) {
                return Screen(json, result, fromAction = false)
            }
            lastFailure = json ?: JSONObject().put("message", result.content.take(DETAIL_CHARS))
            // 只有「看的时候窗口正好在变」才值得马上再看一次。
            if (json == null || !isStale(json) || attempt == OBSERVE_TRIES - 1) return null
            pause(OBSERVE_RETRY_MS)
        }
        return null
    }

    /** 动作结果里顺带的新一屏：有编号、有位置才用（没有位置对不了名字），省掉一次单独的观察。 */
    private fun after(result: AgentModelClient.ToolResult, json: JSONObject?): Screen? {
        val after = json?.optJSONObject("after") ?: return null
        val nodes = after.optJSONArray("ui_nodes") ?: return null
        if (after.optString("observation_id").isBlank() || nodes.length() == 0) return null
        if ((0 until nodes.length()).none { nodes.optJSONObject(it)?.optString("bounds").orEmpty().startsWith("[") }) return null
        if (!after.has("execution_location")) json.optString("execution_location").takeIf { it.isNotBlank() }
            ?.let { after.put("execution_location", it) }
        return Screen(after, result, fromAction = true)
    }

    private fun run(name: String, args: JSONObject): AgentModelClient.ToolResult {
        checkCancelled()
        location?.let { args.put("execution_location", it) }
        val result = tools.execute(AgentModelClient.ToolCall(
            id = "route-${++sequence}",
            name = name,
            argumentsJson = args.toString(),
        ))
        if (result.sensitive) sensitive = true
        parse(result)?.optJSONObject("action_feedback")?.optJSONArray("texts")?.let { texts ->
            for (i in 0 until texts.length()) {
                val text = texts.optJSONObject(i)?.optString("text").orEmpty().trim()
                if (text.isNotEmpty() && feedback.length() < MAX_FEEDBACK) feedback.put(text.take(DETAIL_CHARS))
            }
        }
        return result
    }

    private fun parse(result: AgentModelClient.ToolResult): JSONObject? = runCatching { JSONObject(result.content) }.getOrNull()

    private fun checkCancelled() { if (cancelled()) throw AgentRunCancelledException() }

    private fun pause(ms: Long) {
        checkCancelled()
        if (ms > 0) sleep(ms)
    }

    private fun isStale(json: JSONObject): Boolean {
        if (json.optBoolean("operationMayHaveRun")) return false
        val code = json.optString("code")
        return code.startsWith("STALE_") || code == "NO_OBSERVATION" || code == "NO_ACTIVE_WINDOW" || GuiRounds.isStale(code)
    }

    /**
     * 动作没做成：带上当前屏幕交回，省掉大模型再看一次的那一轮。被安全闸拦下的没有碰屏幕，[current] 照样有效；
     * 其他情况重新看一眼（看不了就不带）。
     */
    private fun failed(json: JSONObject?, result: AgentModelClient.ToolResult, current: Screen?): Outcome {
        val failure = json ?: JSONObject().put("message", result.content.take(DETAIL_CHARS))
        val screen = when {
            current != null && failure.optString("code") in UNTOUCHED_CODES -> current
            failure.optString("code") in NO_LOOK_CODES -> null
            else -> after(result, json) ?: observe()
        }
        return Outcome.Stop(ACTION_FAILED, screen, failure = failure)
    }

    // ---------- 交回 ----------

    private fun record(step: FastRoute.Step, decision: FastLane.Decision): JSONObject = JSONObject().apply {
        when (decision) {
            is FastLane.Decision.Tap -> put("did", if (step is FastRoute.Step.Toggle) "switch" else "tap")
                .put("target", decision.target.line.take(LINE_CHARS)).put("match", decision.how.name.lowercase())
            is FastLane.Decision.Type -> put("did", "type").put("into", decision.target.line.take(LINE_CHARS))
                .apply { if (submits(step, decision)) put("submitted", true) }
            FastLane.Decision.Back -> put("did", "back")
            is FastLane.Decision.Skip -> put("did", "skip").put("target", decision.target.line.take(LINE_CHARS))
                .put("note", "已经是要的状态")
            else -> Unit
        }
    }

    private fun finish(started: Long, done: JSONArray, total: Int, last: Screen): AgentModelClient.ToolResult {
        val screen = readable(last)
        return result(JSONObject()
            .put("ok", true)
            .put("completed", true)
            .put("steps_done", done.length())
            .put("steps_total", total)
            .put("done", done)
            .put("elapsed_ms", now() - started)
            .put("screen", project(screen))
            .put("note", if (unchanged) "路线已走完，但最后一步点了之后屏幕没有变化；先看 screen 和 feedback 判断有没有生效"
                else "路线已走完；先看 screen 核对结果，对上了就直接收尾"), screen)
    }

    private fun stopped(
        started: Long,
        done: JSONArray,
        total: Int,
        position: Int,
        next: Int,
        raw: JSONArray,
        stop: Outcome.Stop,
    ): AgentModelClient.ToolResult {
        val remaining = JSONArray().also { out -> for (i in next until raw.length()) out.put(raw.opt(i)) }
        val screen = stop.screen?.let(::readable)
        val json = JSONObject()
            .put("ok", stop.failure == null)
            .put("completed", false)
            .put("steps_done", done.length())
            .put("steps_total", total)
            .put("done", done)
            .put("stopped_at", position + 1)
            .put("reason", stop.reason)
            .put("reason_text", REASON_TEXT[stop.reason] ?: stop.reason)
            .put("remaining", remaining)
            .put("elapsed_ms", now() - started)
        if (stop.detail.isNotBlank()) json.put("detail", stop.detail.take(DETAIL_CHARS))
        stop.failure?.let { f ->
            for (key in listOf("code", "kind")) f.optString(key).takeIf { it.isNotBlank() }?.let { json.put(key, it) }
            f.optString("message").takeIf { it.isNotBlank() }?.let { json.put("message", it.take(DETAIL_CHARS)) }
            f.optJSONArray("candidates")?.let { json.put("candidates", it) }
        }
        if (screen != null) json.put("screen", project(screen))
        else json.put("note", "当前屏幕没有附上：先 observe_screen 再接着做剩下的步骤")
        return result(json, screen)
    }

    /** 交回前：动作顺带的那一屏几乎读不出字时重新观察一次，观察会自己补上截图。 */
    private fun readable(screen: Screen): Screen =
        if (screen.fromAction && screen.readable < MIN_READABLE && screen.result.images.isEmpty()) observe() ?: screen else screen

    private fun result(json: JSONObject, screen: Screen?): AgentModelClient.ToolResult {
        if (feedback.length() > 0) json.put("feedback", feedback)
        return AgentModelClient.ToolResult(
            content = json.toString(),
            images = screen?.result?.images.orEmpty(),
            sensitive = sensitive,
        )
    }

    /** 交给大模型的最后一屏：和动作后的精简观察一样的字段，省掉位置框（`center` 足够点坐标）。 */
    private fun project(screen: Screen): JSONObject {
        val out = JSONObject()
        for (key in SCREEN_KEYS) screen.json.opt(key)?.let { out.put(key, it) }
        out.put("ui_nodes", JSONArray().also { array ->
            for (i in 0 until screen.raw.length()) {
                val node = screen.raw.optJSONObject(i) ?: continue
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
        is FastRoute.Step.Open -> step.app
        is FastRoute.Step.Wait -> step.text
        FastRoute.Step.Back -> ""
    }

    private fun invalid(message: String) = AgentModelClient.ToolResult(
        JSONObject().put("ok", false).put("code", "INVALID_ARGUMENT").put("message", message).toString(),
    )

    companion object {
        /** 没找到时先等这几下再看（页面可能还在加载），等完才滑。 */
        val LOAD_WAITS_MS = longArrayOf(400, 800)
        /** 刚打开应用的第一屏：启动画面、首屏加载更久。 */
        val LAUNCH_WAITS_MS = longArrayOf(400, 800, 1_200, 1_600)
        /** 打开应用后等它到前台，一共约 4.4 秒。 */
        val OPEN_WAITS_MS = longArrayOf(300, 500, 800, 1_200, 1_600)
        /** `wait` 步：一共约 6 秒。 */
        val WAIT_STEP_MS = longArrayOf(400, 800, 1_200, 1_600, 2_000)
        /** 点了没变化：先立刻再看一眼（动作工具等提示时已经等了约 1 秒），再等一下。 */
        val RECHECK_WAITS_MS = longArrayOf(0, 500)
        /** 开关拨完状态没跟上：蓝牙、Wi-Fi 这类要一会儿才变。 */
        val SWITCH_WAITS_MS = longArrayOf(400, 800)
        const val OBSERVE_NODES = 120
        /** 子动作的内部参数：动作后的那一屏要这么多节点、带位置（见 AgentLocalTools.afterAction）。 */
        const val AFTER_NODES = "after_nodes"
        const val OBSERVE_FAILED = "OBSERVE_FAILED"
        const val ACTION_FAILED = "ACTION_FAILED"
        const val NOT_OPENED = "NOT_OPENED"
        const val NOT_SHOWN = "NOT_SHOWN"
        const val NO_CHANGE = "NO_CHANGE"
        const val NOT_APPLIED = "NOT_APPLIED"
        private const val OBSERVE_TRIES = 3
        private const val OBSERVE_RETRY_MS = 300L
        private const val MAX_STALE = 2
        private const val MIN_READABLE = 4
        private const val MAX_FEEDBACK = 8
        private const val LINE_CHARS = 60
        private const val DETAIL_CHARS = 300
        private val PACKAGE_NAME = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")
        /** 安全闸、防重试在动作之前拦下的：屏幕没有动过。 */
        private val UNTOUCHED_CODES = setOf("USER_CONFIRMATION_REQUIRED", "NO_PROGRESS")
        /** 看屏幕也会被同样拒绝的，不用再试。 */
        private val NO_LOOK_CODES = setOf("APP_PROTECTED", "SCREEN_LOCKED", "TOOL_DISABLED", "ENTRY_SURFACE_NOT_READY",
            "ACCESSIBILITY_UNAVAILABLE", "ACCESSIBILITY_DISCONNECTED")
        private val STATE_FLAGS = listOf("checked", "selected", "focused", "enabled")
        private val SCREEN_KEYS = listOf("observation_id", "package", "focus", "keyboard", "ui_tree_truncated",
            "execution_location", "coordinate_contract", "screenshot", "screenshot_reason", "frame_id")
        private val TRUE_FLAGS = listOf("clickable", "long_clickable", "scrollable", "editable", "focused", "password", "selected")
        val REASON_TEXT = mapOf(
            "NOT_FOUND" to "这一屏上找不到这个名字（已等加载、上下滑过）",
            "AMBIGUOUS" to "几个同名分不清；加 near 或自己点",
            "SENSITIVE" to "要确认的动作（付款、发送、删除、叫车、下单、登录、提交等），不代点；需要的话你自己点",
            "NO_INPUT" to "屏幕上没有唯一的输入框",
            "NO_SWITCH" to "那一行没有开关",
            NOT_OPENED to "应用没有到前台（可能弹了系统确认，或打开得很慢）",
            NOT_SHOWN to "等了约 6 秒，这段文字没有出现",
            NO_CHANGE to "上一步点了之后屏幕没有变化，下一步在这一屏上接不上；看看是不是没点上",
            NOT_APPLIED to "开关点过了，状态没有变成要的那样",
            OBSERVE_FAILED to "看屏幕失败",
            ACTION_FAILED to "动作没成功（见 code、message）",
        )
    }
}

/**
 * 运行时里每次 `run_route` 新建一个 [FastRouteRunner]；[tools] 是本任务带安全闸的工具执行器。
 * [onProgress] 报「第几步、共几步、在做什么」，给对话和胶囊显示；走完把这一次记进 [FastRouteStats]。
 */
internal class FastRouteRunnerFactory(
    private val onProgress: (call: AgentModelClient.ToolCall, position: Int, total: Int, step: FastRoute.Step) -> Unit = { _, _, _, _ -> },
    private val tools: AgentModelClient.ToolExecutor,
) {
    fun run(
        call: AgentModelClient.ToolCall,
        controller: io.github.mangi.eta.agent.runtime.AgentRunController,
    ): AgentModelClient.ToolResult = FastRouteRunner(
        tools,
        cancelled = { controller.isCancelled },
        onStep = { position, total, step -> runCatching { onProgress(call, position, total, step) } },
    ).execute(call).also { result -> runCatching { FastRouteStats.record(JSONObject(result.content)) } }
}
