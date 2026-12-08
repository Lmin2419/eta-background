package io.github.mangi.eta.agent.fastlane

import org.json.JSONObject

/**
 * 22 号方案第 0b 期：把一条录下的步骤变成给本地小模型的选择题。
 *
 * 元素表重新编成定宽两位号（01–99）：每个候选正好两个 token，打分时只需「第一位数字」那几条分支，一批算完。
 * 01–03 固定是返回、往下滑、往上滑，元素从 04 起。
 *
 * 第 0c 期：录制带了元素位置（`b`）时，把可点的行里那些自己不能点的文字并进这一行（行本身多半没有文字），
 * 表里只留这一行；大模型点了行里的文字也算点这一行。没有位置的旧录制照旧。
 */
internal object FastPrompt {
    enum class Condition { TASK_ONLY, WITH_INTENT }

    /** 这一步为什么不计入一致率。 */
    enum class Skip { NOT_COVERED, NOT_IN_TABLE, NO_NODES }

    /**
     * [names]：和 [labels] 对齐，每个候选的名字（文字、描述、并进来的文字），给不用模型的对照用；
     * [intent]：清理过的这一步意图（只在 [Condition.WITH_INTENT] 下有）；[positioned]：用上了元素位置。
     */
    data class Built(
        val rest: String,
        val labels: List<String>,
        val expected: String?,
        val skip: Skip?,
        val names: List<List<String>> = emptyList(),
        val intent: String = "",
        val positioned: Boolean = false,
    )

    const val BACK = "01"
    const val SCROLL_DOWN = "02"
    const val SCROLL_UP = "03"
    private const val FIRST_ELEMENT = 4
    const val MAX_ELEMENTS = 99 - FIRST_ELEMENT + 1
    private const val TEXT_CHARS = 30
    /** 一行最多并进几段文字；一个可点元素里装了更多文字，多半是整页容器，不并。 */
    private const val FOLD_SHOWN = 3
    private const val FOLD_LIMIT = 6
    /** 占全屏超过这个比例的可点元素不当成「行」。 */
    private const val FOLD_MAX_AREA = 0.45

    /** 每步都一样的系统说明：本地模型算一次就缓存。 */
    const val PREFIX = "<|im_start|>system\n" +
        "你在帮用户操作安卓手机。给你任务和当前屏幕的元素表，每行是「两位编号 文字 [标志]」，" +
        "标志 c=可点 s=可滑 e=可输入 k=已打开 u=未打开 x=已选中 -=不可用。" +
        "01 是返回上一页，02 是往下滑，03 是往上滑。只回答下一步要选的两位编号。<|im_end|>\n"

    fun build(step: JSONObject, condition: Condition): Built {
        val table = table(step.optJSONArray("nodes"))
        val rows = table.rows
        val labels = (1 until FIRST_ELEMENT + rows.size).map(::label)
        val intent = if (condition == Condition.WITH_INTENT) cleanIntent(step.optString("intent")) else ""
        val rest = buildString {
            append("<|im_start|>user\n任务：").append(step.optString("task").trim()).append('\n')
            if (intent.isNotEmpty()) append("这一步：").append(intent).append('\n')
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
            rows.forEachIndexed { offset, row -> append(label(FIRST_ELEMENT + offset)).append(' ').append(row.line).append('\n') }
            append("<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n")
        }
        val action = step.optJSONObject("action") ?: JSONObject()
        val expected: String?
        val skip: Skip?
        when (action.optString("tool")) {
            "tap_element" -> {
                val offset = table.offsetOf[action.optInt("index", -1)] ?: -1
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
        val names = List(FIRST_ELEMENT - 1) { emptyList<String>() } + rows.map { it.names }
        return Built(rest, labels, expected, skip, names, intent, table.positioned)
    }

    fun label(number: Int): String = number.toString().padStart(2, '0')

    /**
     * 不用模型的对照：在这一步的意图里找最后提到的候选名字（至少两个字），说到返回、往下滑、往上滑也算。
     * 意图里通常先列看到了什么、最后说要点什么，所以取最后提到的。没提到任何候选时为 null。
     */
    fun textMatch(built: Built): String? {
        val intent = built.intent
        if (intent.isEmpty()) return null
        var best: String? = null
        var bestEnd = -1
        var bestLength = 0
        fun consider(label: String, name: String) {
            val word = name.trim()
            if (word.length < 2) return
            val at = intent.lastIndexOf(word)
            if (at < 0) return
            val end = at + word.length
            if (end > bestEnd || (end == bestEnd && word.length > bestLength)) {
                best = label
                bestEnd = end
                bestLength = word.length
            }
        }
        KEY_WORDS.forEach { (label, words) -> words.forEach { consider(label, it) } }
        built.labels.forEachIndexed { position, label -> built.names.getOrNull(position).orEmpty().forEach { consider(label, it) } }
        return best
    }

    private val KEY_WORDS = listOf(
        BACK to listOf("返回上一页", "返回", "后退"),
        SCROLL_DOWN to listOf("往下滑", "向下滑", "下滑", "往下翻", "向下滚动", "往下滚"),
        SCROLL_UP to listOf("往上滑", "向上滑", "上滑", "往上翻", "向上滚动", "往上滚"),
    )

    /** 一个候选元素：显示的一行和它的名字。 */
    private class Row(val line: String, val names: List<String>)

    /** [offsetOf]：录制里的原编号 → 在 [rows] 里的位置（并进行里的文字指向那一行）。 */
    private class Table(val rows: List<Row>, val offsetOf: Map<Int, Int>, val positioned: Boolean)

    private class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val area: Long get() = (right - left).toLong().coerceAtLeast(0) * (bottom - top).toLong().coerceAtLeast(0)
        fun contains(other: Box): Boolean =
            other.left >= left && other.top >= top && other.right <= right && other.bottom <= bottom
    }

    private class Item(val index: Int, val text: String, val desc: String, val id: String, val className: String,
                       val flags: String, val box: Box?) {
        val ownNames: List<String> get() = listOf(text, desc).filter { it.isNotEmpty() }.distinct()
        val actionable: Boolean get() = flags.any { it in "cse" }
    }

    private val boxPattern = Regex("""\[(-?\d+),(-?\d+)]\[(-?\d+),(-?\d+)]""")

    private fun box(raw: String): Box? = boxPattern.matchEntire(raw.trim())?.groupValues?.let { (_, l, t, r, b) ->
        Box(l.toInt(), t.toInt(), r.toInt(), b.toInt()).takeIf { it.area > 0 }
    }

    private fun table(nodes: org.json.JSONArray?): Table {
        val items = buildList {
            if (nodes != null) for (position in 0 until nodes.length()) {
                val node = nodes.optJSONObject(position) ?: continue
                add(Item(
                    index = node.optInt("i", -1),
                    text = node.optString("t").trim().take(TEXT_CHARS),
                    desc = node.optString("d").trim().take(TEXT_CHARS),
                    id = node.optString("id").trim(),
                    className = node.optString("c"),
                    flags = node.optString("f").filter { it in "csekux-" },
                    box = box(node.optString("b")),
                ))
            }
        }
        // 自己不能点的文字 → 包着它的最小的可点元素（行）。
        val owner = mutableMapOf<Item, Item>()
        val boxes = items.mapNotNull { it.box }
        if (boxes.isNotEmpty()) {
            val screen = Box(boxes.minOf { it.left }, boxes.minOf { it.top }, boxes.maxOf { it.right }, boxes.maxOf { it.bottom })
            val rowsWithBox = items.filter { 'c' in it.flags && it.box != null && it.box.area <= screen.area * FOLD_MAX_AREA }
            items.filter { !it.actionable && it.ownNames.isNotEmpty() && it.box != null }.forEach { item ->
                rowsWithBox.filter { it !== item && it.box!!.contains(item.box!!) }
                    .minByOrNull { it.box!!.area }?.let { owner[item] = it }
            }
            owner.values.groupingBy { it }.eachCount().filterValues { it > FOLD_LIMIT }.keys
                .forEach { crowded -> owner.entries.removeAll { it.value === crowded } }
        }
        val folded = owner.entries.groupBy({ it.value }, { it.key })
        val rows = mutableListOf<Row>()
        val offsetOf = mutableMapOf<Int, Int>()
        val rowOffset = mutableMapOf<Item, Int>()
        for (item in items) {
            if (item in owner) continue
            if (rows.size >= MAX_ELEMENTS) break
            val inner = folded[item].orEmpty().flatMap { it.ownNames }.distinct()
            val line = describe(item, inner) ?: continue
            rowOffset[item] = rows.size
            offsetOf.putIfAbsent(item.index, rows.size)
            rows += Row(line, (item.ownNames + inner).distinct())
        }
        owner.forEach { (item, row) -> rowOffset[row]?.let { offsetOf.putIfAbsent(item.index, it) } }
        return Table(rows, offsetOf, owner.isNotEmpty() || boxes.isNotEmpty())
    }

    /** 一行：文字（描述）[标志]；自己没文字的行用并进来的文字；没有文字、描述、可操作标志的容器跳过。 */
    private fun describe(item: Item, inner: List<String>): String? {
        val name = when {
            item.text.isNotEmpty() && item.desc.isNotEmpty() && item.desc != item.text -> "${item.text}（${item.desc}）"
            item.text.isNotEmpty() -> item.text
            item.desc.isNotEmpty() -> item.desc
            inner.isNotEmpty() -> inner.take(FOLD_SHOWN).joinToString(" · ")
            else -> item.id.takeIf { it.isNotBlank() }?.let { "#$it" }
        }
        if (name == null && !item.actionable) return null
        return buildString {
            append(name ?: item.className.ifBlank { "?" })
            if (item.flags.isNotEmpty()) append(" [").append(item.flags).append(']')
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
