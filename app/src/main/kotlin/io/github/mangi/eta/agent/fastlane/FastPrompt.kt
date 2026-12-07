package io.github.mangi.eta.agent.fastlane

import org.json.JSONObject

/**
 * 22 号方案第 0b 期：把一条录下的步骤变成给本地小模型的选择题。
 *
 * 元素表重新编成定宽两位号（01–99）：每个候选正好两个 token，打分时只需「第一位数字」那几条分支，一批算完。
 * 01–03 固定是返回、往下滑、往上滑，元素从 04 起。
 */
internal object FastPrompt {
    enum class Condition { TASK_ONLY, WITH_INTENT }

    /** 这一步为什么不计入一致率。 */
    enum class Skip { NOT_COVERED, NOT_IN_TABLE, NO_NODES }

    data class Built(val rest: String, val labels: List<String>, val expected: String?, val skip: Skip?)

    const val BACK = "01"
    const val SCROLL_DOWN = "02"
    const val SCROLL_UP = "03"
    private const val FIRST_ELEMENT = 4
    const val MAX_ELEMENTS = 99 - FIRST_ELEMENT + 1
    private const val TEXT_CHARS = 30

    /** 每步都一样的系统说明：本地模型算一次就缓存。 */
    const val PREFIX = "<|im_start|>system\n" +
        "你在帮用户操作安卓手机。给你任务和当前屏幕的元素表，每行是「两位编号 文字 [标志]」，" +
        "标志 c=可点 s=可滑 e=可输入 k=已打开 u=未打开 x=已选中 -=不可用。" +
        "01 是返回上一页，02 是往下滑，03 是往上滑。只回答下一步要选的两位编号。<|im_end|>\n"

    fun build(step: JSONObject, condition: Condition): Built {
        val nodes = step.optJSONArray("nodes")
        val rows = mutableListOf<Pair<Int, String>>()
        if (nodes != null) for (position in 0 until nodes.length()) {
            val node = nodes.optJSONObject(position) ?: continue
            if (rows.size >= MAX_ELEMENTS) break
            val line = describe(node) ?: continue
            rows += node.optInt("i", -1) to line
        }
        val labels = (1 until FIRST_ELEMENT + rows.size).map(::label)
        val rest = buildString {
            append("<|im_start|>user\n任务：").append(step.optString("task").trim()).append('\n')
            if (condition == Condition.WITH_INTENT) {
                cleanIntent(step.optString("intent")).takeIf { it.isNotEmpty() }?.let { append("这一步：").append(it).append('\n') }
            }
            val history = step.optJSONArray("history")
            if (history != null && history.length() > 0) {
                append("已做：")
                append((0 until history.length()).joinToString("；") { historyLine(history.optString(it)) })
                append('\n')
            }
            append("屏幕：").append(step.optString("package").ifBlank { "?" }).append('\n')
            append(BACK).append(" 返回上一页\n")
            append(SCROLL_DOWN).append(" 往下滑\n")
            append(SCROLL_UP).append(" 往上滑\n")
            rows.forEachIndexed { offset, (_, line) -> append(label(FIRST_ELEMENT + offset)).append(' ').append(line).append('\n') }
            append("<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n")
        }
        val action = step.optJSONObject("action") ?: JSONObject()
        val expected: String?
        val skip: Skip?
        when (action.optString("tool")) {
            "tap_element" -> {
                val index = action.optInt("index", -1)
                val offset = rows.indexOfFirst { it.first == index }
                expected = if (offset >= 0) label(FIRST_ELEMENT + offset) else null
                skip = when {
                    offset >= 0 -> null
                    rows.isEmpty() -> Skip.NO_NODES
                    else -> Skip.NOT_IN_TABLE
                }
            }
            "press_key" -> {
                expected = BACK.takeIf { action.optString("button") == "back" }
                skip = if (expected == null) Skip.NOT_COVERED else null
            }
            "scroll", "scroll_element" -> {
                expected = when (action.optString("direction")) {
                    "down" -> SCROLL_DOWN
                    "up" -> SCROLL_UP
                    else -> null
                }
                skip = if (expected == null) Skip.NOT_COVERED else null
            }
            else -> { expected = null; skip = Skip.NOT_COVERED }
        }
        return Built(rest, labels, expected, skip)
    }

    fun label(number: Int): String = number.toString().padStart(2, '0')

    /** 一行：文字（描述）[标志]；没有文字、描述、可操作标志的容器跳过。 */
    private fun describe(node: JSONObject): String? {
        val text = node.optString("t").trim().take(TEXT_CHARS)
        val desc = node.optString("d").trim().take(TEXT_CHARS)
        val flags = node.optString("f").filter { it in "csekux-" }
        val name = when {
            text.isNotEmpty() && desc.isNotEmpty() && desc != text -> "$text（$desc）"
            text.isNotEmpty() -> text
            desc.isNotEmpty() -> desc
            else -> node.optString("id").takeIf { it.isNotBlank() }?.let { "#$it" }
        }
        if (name == null && flags.none { it in "cse" }) return null
        return buildString {
            append(name ?: node.optString("c").ifBlank { "?" })
            if (flags.isNotEmpty()) append(" [").append(flags).append(']')
        }
    }

    /** 录制里的「tap_element 3 「显示与亮度」」写成「点「显示与亮度」」：小模型看不到原编号，也不需要工具名。 */
    internal fun historyLine(raw: String): String {
        val label = Regex("「[^」]*」").find(raw)?.value.orEmpty()
        val words = raw.replace(Regex("「[^」]*」"), " ").trim().split(Regex("\\s+"))
        val extra = words.drop(1).filter { word -> word.any { !it.isDigit() } }
        return when (words.firstOrNull()) {
            "tap_element", "tap" -> "点$label".ifBlank { "点" }
            "long_press_element", "long_press" -> "长按$label"
            "scroll", "scroll_element" -> when {
                "down" in extra -> "往下滑"
                "up" in extra -> "往上滑"
                else -> "滑动"
            }
            "swipe" -> "滑动"
            "type_text" -> "输入文字"
            "press_key" -> when {
                "back" in extra -> "返回"
                "home" in extra -> "回桌面"
                else -> "按键"
            }
            else -> stripIndex(raw)
        }
    }

    /** 意图里大模型自己的元素编号和本表编号不是一回事，去掉免得误导。 */
    private fun cleanIntent(intent: String): String =
        stripIndex(intent).replace(Regex("\\s+"), " ").trim()

    private val indexReference = Regex("(index|编号|元素|序号|#)\\s*[:：=]?\\s*\\d+", RegexOption.IGNORE_CASE)

    private fun stripIndex(text: String): String =
        indexReference.replace(text) { it.groupValues[1].takeIf { word -> word != "#" }.orEmpty() }
            .replace(Regex("(tap_element|long_press_element|scroll_element)\\s+\\d+"), "$1")
}
