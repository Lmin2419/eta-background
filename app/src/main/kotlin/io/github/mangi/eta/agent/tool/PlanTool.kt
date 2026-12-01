package io.github.mangi.eta.agent.tool

import io.github.mangi.eta.agent.model.AgentToolSchema
import org.json.JSONArray
import org.json.JSONObject

/**
 * 17.3「计划清单」：多步任务开始前列出步骤，做的过程中逐条更新状态；对话的「过程」里画成打勾清单。
 * 不碰屏幕、不存别处：清单就是这次调用的参数，界面从工具摘要（[summarize]）里读。
 */
internal object PlanTool {
    const val NAME = "update_plan"
    const val MAX_STEPS = 8
    /** 摘要里每步最多这么多字（会话存工具摘要时截到 256 字，8 步 × 26 字放得下）。 */
    private const val SUMMARY_STEP_CHARS = 24

    enum class Status(val wire: String, val glyph: Char) {
        TODO("todo", '○'), DOING("doing", '▸'), DONE("done", '✓'), SKIPPED("skipped", '–');

        companion object {
            fun of(value: String?): Status = entries.firstOrNull { it.wire == value?.trim()?.lowercase() } ?: TODO
            fun ofGlyph(glyph: Char): Status? = entries.firstOrNull { it.glyph == glyph }
        }
    }

    data class Step(val text: String, val status: Status)

    data class Progress(val current: Int, val total: Int, val text: String)

    fun progressFromSummary(summary: String): Progress? {
        val lines = summary.lines().filter(String::isNotBlank)
        if (lines.isEmpty() || lines.size > MAX_STEPS || lines.any { Status.ofGlyph(it.first()) == null }) return null
        val steps = fromSummary(summary)
        val active = steps.indexOfFirst { it.status == Status.DOING }
        val index = if (active >= 0) active else steps.indexOfFirst { it.status == Status.TODO }
        return if (index < 0) null else Progress(index + 1, steps.size, steps[index].text)
    }

    fun appendTo(tools: JSONArray) {
        val step = JSONObject().put("type", "object").put("properties", JSONObject()
            .put("text", JSONObject().put("type", "string").put("maxLength", 60).put("description", "这一步做什么，一句话"))
            .put("status", JSONObject().put("type", "string").put("enum", JSONArray(Status.entries.map { it.wire }))))
            .put("required", JSONArray().put("text").put("status"))
        tools.put(AgentToolSchema.function(NAME,
            "计划清单：任务要 3 步以上的手机或网页操作时，开始前用它列出步骤（每步一句话，最多 $MAX_STEPS 步），" +
                "之后每完成、开始或跳过一步，就用完整列表再调用一次更新状态（todo/doing/done/skipped）。" +
                "用户在对话里能看到这张清单。简单问答、一两步的事不要用；不要为了更新清单而停下真正要做的事。",
            JSONObject().put("type", "object").put("properties", JSONObject()
                .put("steps", JSONObject().put("type", "array").put("maxItems", MAX_STEPS).put("items", step)))
                .put("required", JSONArray().put("steps"))))
    }

    fun parse(args: JSONObject?): List<Step> {
        val array = args?.optJSONArray("steps") ?: return emptyList()
        return (0 until minOf(array.length(), MAX_STEPS)).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull array.optString(i).trim().takeIf { it.isNotEmpty() }
                ?.let { Step(it.take(60), Status.TODO) }
            val text = item.optString("text").trim().replace(Regex("\\s+"), " ").take(60)
            if (text.isEmpty()) null else Step(text, Status.of(item.optString("status")))
        }
    }

    fun execute(args: JSONObject): String {
        val steps = parse(args)
        if (steps.isEmpty()) return JSONObject().put("ok", false).put("code", "INVALID_ARGUMENT")
            .put("message", "steps 不能为空：每步给 text 和 status").toString()
        return JSONObject().put("ok", true).put("total", steps.size)
            .put("done", steps.count { it.status == Status.DONE || it.status == Status.SKIPPED })
            .put("current", steps.indexOfFirst { it.status == Status.DOING }.takeIf { it >= 0 }?.plus(1) ?: JSONObject.NULL)
            .toString()
    }

    /** 工具摘要：每步一行「状态符号 + 文字」，界面按行解析成清单。 */
    fun summarize(argumentsJson: String): String {
        val steps = parse(runCatching { JSONObject(argumentsJson) }.getOrNull())
        return steps.joinToString("\n") { "${it.status.glyph}${it.text.take(SUMMARY_STEP_CHARS)}" }
    }

    /** 从工具摘要还原清单（解析不了的行当作未开始）。 */
    fun fromSummary(summary: String): List<Step> = summary.lines().map(String::trim).filter(String::isNotEmpty).map { line ->
        val status = Status.ofGlyph(line.first())
        if (status != null) Step(line.drop(1).trim(), status) else Step(line, Status.TODO)
    }
}
