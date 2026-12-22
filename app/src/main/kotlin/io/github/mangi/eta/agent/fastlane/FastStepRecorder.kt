package io.github.mangi.eta.agent.fastlane

import android.content.Context
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.runtime.AgentEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 22 号方案第 0a 期「决策录制」：每一步界面动作记下大模型当时看到的屏幕编号表和它的选择，
 * 给第 0b 期的离线回放用（让手机上的小模型重选一遍，比耗时和一致率）。
 *
 * 默认关；只存在应用私有目录；密码框不记文字，输入的文字只记长度；诊断导出不带这些记录。
 */
internal class FastStepRecorder(
    private val task: String,
    private val sink: (JSONObject) -> Unit = FastStepStore::append,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private var table: JSONArray? = null
    private var tablePackage = ""
    private var intent = ""
    private val history = ArrayDeque<String>()

    /** 大模型这一轮的推理结尾，作为「这一步想干什么」。 */
    fun accept(event: AgentEvent) {
        if (event is AgentEvent.AssistantReceived) synchronized(lock) { intent = event.reasoningContent.trim().takeLast(INTENT_CHARS) }
    }

    fun wrap(delegate: AgentModelClient.ToolExecutor): AgentModelClient.ToolExecutor = AgentModelClient.ToolExecutor { call ->
        val result = delegate.execute(call)
        runCatching { observe(call, result) }
        result
    }

    internal fun observe(call: AgentModelClient.ToolCall, result: AgentModelClient.ToolResult) {
        // 看屏幕、点滑按这几样工具的 sensitive 只是因为结果里带了截图或动作后的提示文字：这两样本来就不记，
        // 编号表照常记（后台屏几乎每步都带截图，以前因此整步丢掉，几乎录不到）。
        // 其它敏感工具（读短信、读设置……）的结果一概不碰，它之后的动作也不配更早的屏幕。
        if (result.sensitive && call.name !in SCREEN_TOOLS) { synchronized(lock) { table = null }; return }
        val args = runCatching { JSONObject(call.argumentsJson.ifBlank { "{}" }) }.getOrElse { JSONObject() }
        val json = runCatching { JSONObject(result.content) }.getOrNull() ?: return
        val ok = json.optBoolean("ok", true)
        synchronized(lock) {
            if (call.name in ACTIONS) {
                val seen = table
                if (seen != null) {
                    sink(JSONObject()
                        .put("v", 1)
                        .put("at", now())
                        .put("task", task.trim().take(TASK_CHARS))
                        .put("intent", intent)
                        .put("history", JSONArray(history.toList()))
                        .put("package", tablePackage)
                        .put("bg", json.optString("execution_location") == "background")
                        .put("nodes", seen)
                        .put("action", action(call.name, args))
                        .put("ok", ok)
                        .apply { json.optString("code").takeIf { it.isNotBlank() && !ok }?.let { put("code", it) } })
                }
                history.addLast(describe(call.name, args, seen))
                while (history.size > HISTORY) history.removeFirst()
            }
            val screen = json.takeIf { it.has("ui_nodes") } ?: json.optJSONObject("after")?.takeIf { it.has("ui_nodes") }
                // run_route 交回的最后一屏（没有位置框）；没带屏幕时旧表已经不准。
                ?: json.optJSONObject("screen")?.takeIf { call.name == FastRouteTool.NAME && it.has("ui_nodes") }
            when {
                screen != null -> {
                    table = compact(screen.optJSONArray("ui_nodes"))
                    tablePackage = screen.optJSONObject("focus")?.optString("package").orEmpty()
                        .ifBlank { screen.optString("package") }
                }
                // 动作成功了却没有带回新屏幕：旧表已经不准，下一个动作前必须有新的观察才配对。
                call.name in ACTIONS && ok -> table = null
                call.name == FastRouteTool.NAME -> table = null
            }
        }
    }

    private fun describe(name: String, args: JSONObject, seen: JSONArray?): String {
        val index = args.optInt("index", -1)
        val label = if (index >= 0 && seen != null) labelOf(seen, index) else ""
        return buildString {
            append(name)
            if (index >= 0) append(' ').append(index)
            if (label.isNotBlank()) append(" 「").append(label.take(20)).append('」')
            args.optString("direction").takeIf { it.isNotBlank() }?.let { append(' ').append(it) }
            args.optString("button").takeIf { it.isNotBlank() }?.let { append(' ').append(it) }
        }
    }

    /** 元素自己的文字或描述；自己没有时（可点的行）用位置在它里面的第一段文字。 */
    private fun labelOf(seen: JSONArray, index: Int): String {
        val nodes = (0 until seen.length()).mapNotNull(seen::optJSONObject)
        val target = nodes.firstOrNull { it.optInt("i", -1) == index } ?: return ""
        fun own(node: JSONObject) = node.optString("t").ifBlank { node.optString("d") }
        own(target).takeIf { it.isNotBlank() }?.let { return it }
        val outer = bounds(target.optString("b")) ?: return ""
        return nodes.asSequence().filter { it !== target }.firstOrNull { node ->
            own(node).isNotBlank() && bounds(node.optString("b"))?.let { inner ->
                inner[0] >= outer[0] && inner[1] >= outer[1] && inner[2] <= outer[2] && inner[3] <= outer[3]
            } == true
        }?.let(::own).orEmpty()
    }

    private fun bounds(raw: String): List<Int>? =
        Regex("""-?\d+""").findAll(raw).map { it.value.toInt() }.toList().takeIf { it.size == 4 }

    companion object {
        /** 会配上一张编号表记下来的动作。 */
        val ACTIONS = setOf(
            "tap_element", "long_press_element", "tap", "long_press", "swipe", "scroll", "scroll_element", "press_key", "type_text",
        )
        /** 结果里可能带编号表的工具：动作之外再加看屏幕。 */
        val SCREEN_TOOLS = ACTIONS + "observe_screen"
        const val TASK_CHARS = 500
        const val INTENT_CHARS = 400
        const val HISTORY = 3
        private const val NODE_LIMIT = 120
        private const val TEXT_CHARS = 60

        /** 编号表只留回放要用的：编号、文字、描述、类名、几个标志。密码框不记文字。 */
        fun compact(nodes: JSONArray?): JSONArray = JSONArray().also { out ->
            if (nodes == null) return@also
            for (position in 0 until minOf(nodes.length(), NODE_LIMIT)) {
                val node = nodes.optJSONObject(position) ?: continue
                val password = node.optBoolean("password")
                out.put(JSONObject().apply {
                    put("i", node.optInt("index", position))
                    if (!password) node.optString("text").trim().takeIf { it.isNotEmpty() }?.let { put("t", it.take(TEXT_CHARS)) }
                    node.optString("desc").trim().takeIf { it.isNotEmpty() }?.let { put("d", it.take(TEXT_CHARS)) }
                    node.optString("class").substringAfterLast('.').takeIf { it.isNotEmpty() }?.let { put("c", it) }
                    node.optString("view_id").substringAfterLast('/').takeIf { it.isNotEmpty() }?.let { put("id", it.take(TEXT_CHARS)) }
                    // 第 0c 期：位置「[左,上][右,下]」，回放时把行里的文字并进这一行。前台动作后的精简表没有位置，就不记。
                    node.optString("bounds").trim().takeIf { it.startsWith("[") }?.let { put("b", it) }
                    val flags = buildString {
                        if (node.optBoolean("clickable")) append('c')
                        if (node.optBoolean("long_clickable")) append('l')
                        if (node.optBoolean("scrollable")) append('s')
                        if (node.optBoolean("editable")) append('e')
                        if (password) append('p')
                        if (node.optBoolean("selected")) append('x')
                        if (node.has("checked")) append(if (node.optBoolean("checked")) 'k' else 'u')
                        if (!node.optBoolean("enabled", true)) append('-')
                    }
                    if (flags.isNotEmpty()) put("f", flags)
                })
            }
        }

        /** 动作只记形状：工具、编号、方向、按键、有没有坐标；输入的文字只记长度。 */
        fun action(name: String, args: JSONObject): JSONObject = JSONObject().put("tool", name).apply {
            args.optInt("index", -1).takeIf { it >= 0 }?.let { put("index", it) }
            args.optString("direction").takeIf { it.isNotBlank() }?.let { put("direction", it) }
            args.optString("button").takeIf { it.isNotBlank() }?.let { put("button", it) }
            if (name == "type_text") put("text_len", args.optString("text").length)
            if (args.has("x") || args.has("y") || args.has("start_x")) put("coords", true)
        }
    }
}

/** 录下来的步骤：`files/fastlane/steps.jsonl`，最多 [MAX_STEPS] 条、[MAX_BYTES] 字节，超出丢最早的。 */
internal object FastStepStore {
    const val MAX_STEPS = 2_000
    const val MAX_BYTES = 8L * 1024 * 1024
    private const val TRIM_EVERY = 100
    private var appendsSinceCheck = 0
    @Volatile private var file: File? = null
    private val lock = Any()
    private val version = MutableStateFlow(0)
    val changes: StateFlow<Int> get() = version

    fun init(context: Context) {
        if (file == null) file = File(File(context.applicationContext.filesDir, "fastlane"), "steps.jsonl")
    }

    internal fun useFileForTest(target: File?) { file = target; appendsSinceCheck = 0 }

    fun append(step: JSONObject) {
        val target = file ?: return
        synchronized(lock) {
            runCatching {
                target.parentFile?.mkdirs()
                target.appendText(step.toString() + "\n")
                if (++appendsSinceCheck >= TRIM_EVERY || target.length() > MAX_BYTES) {
                    appendsSinceCheck = 0
                    trim(target)
                }
            }
        }
        version.value++
    }

    private fun trim(target: File) {
        val lines = target.readLines().filter { it.isNotBlank() }
        var kept = lines.takeLast(MAX_STEPS)
        // 字节超了就再丢最早的，留到上限的四分之三，免得每写一条都重写文件。
        var bytes = kept.sumOf { it.toByteArray().size + 1L }
        if (bytes > MAX_BYTES) {
            val drop = kept.indexOfFirst { line -> bytes -= line.toByteArray().size + 1L; bytes <= MAX_BYTES * 3 / 4 }
            kept = kept.drop(drop + 1)
        }
        if (kept.size != lines.size) target.writeText(kept.joinToString("\n", postfix = "\n"))
    }

    data class Usage(val steps: Int, val bytes: Long)

    fun usage(): Usage {
        val target = file ?: return Usage(0, 0)
        return synchronized(lock) {
            runCatching {
                if (!target.exists()) Usage(0, 0)
                else Usage(target.useLines { lines -> lines.count { it.isNotBlank() } }, target.length())
            }.getOrDefault(Usage(0, 0))
        }
    }

    /** 回放用：按写入顺序读出所有步骤，坏行跳过。 */
    fun steps(): List<JSONObject> {
        val target = file ?: return emptyList()
        return synchronized(lock) {
            runCatching { target.takeIf { it.exists() }?.readLines().orEmpty() }.getOrDefault(emptyList())
        }.mapNotNull { line -> line.takeIf { it.isNotBlank() }?.let { runCatching { JSONObject(it) }.getOrNull() } }
    }

    fun clear() {
        synchronized(lock) { runCatching { file?.delete() } }
        version.value++
    }
}
