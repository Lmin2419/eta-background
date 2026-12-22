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
     * 第 0d 期给对照加的：[actionable] 能不能操作（和 [labels] 对齐）；[aliases] 输入框、搜索框这类叫法；
     * [switchOf] 开关借来的名字 → 开关的编号。
     */
    data class Built(
        val rest: String,
        val labels: List<String>,
        val expected: String?,
        val skip: Skip?,
        val names: List<List<String>> = emptyList(),
        val intent: String = "",
        val positioned: Boolean = false,
        val actionable: List<Boolean> = emptyList(),
        val aliases: List<List<String>> = emptyList(),
        val switchOf: Map<String, String> = emptyMap(),
    )

    /**
     * 第 1a 期：路线执行用的候选，就是表里的一行，另带原编号、主名字、开关状态和位置。
     * [primary]：自己的文字或描述；自己没有时是并进来的第一段文字；没名字的开关、勾选框是借来的名字（[borrowed] 为真）。
     * [on]：自己是开关时看自己的 k/u，不然看行里唯一那个开关；不知道为 null。
     */
    data class Candidate(
        val offset: Int,
        val index: Int,
        val primary: String,
        val names: List<String>,
        val aliases: List<String>,
        val clickable: Boolean,
        val editable: Boolean,
        val scrollable: Boolean,
        val toggle: Boolean,
        val borrowed: Boolean,
        val on: Boolean?,
        val line: String,
        val top: Int = 0,
        val bottom: Int = 0,
        val left: Int = 0,
        val right: Int = 0,
        val positioned: Boolean = false,
        /** 确定是搜索框的输入框（第 1c 期）：只有它能替大模型按回车，别的输入框回车可能就是发送。 */
        val searchBox: Boolean = false,
    )

    /** 第 1a 期：屏幕上的候选（和 [build] 里的元素表同一套行）和原编号 → 行的位置。 */
    fun candidates(nodes: org.json.JSONArray?): Pair<List<Candidate>, Map<Int, Int>> {
        val table = table(nodes)
        return table.candidates to table.offsetOf
    }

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
        val fixed = List(FIRST_ELEMENT - 1) { emptyList<String>() }
        val names = fixed + rows.map { it.names }
        val switchOf = buildMap {
            rows.forEachIndexed { offset, row -> row.switchFor?.let { putIfAbsent(it, label(FIRST_ELEMENT + offset)) } }
        }
        return Built(rest, labels, expected, skip, names, intent, table.positioned,
            actionable = List(FIRST_ELEMENT - 1) { true } + rows.map { it.actionable },
            aliases = fixed + rows.map { it.aliases }, switchOf = switchOf)
    }

    fun label(number: Int): String = number.toString().padStart(2, '0')

    /**
     * 不用模型的对照：在这一步的意图里找要点的那个候选（名字至少两个字），说到返回、往下滑、往上滑也算。没提到任何候选时为 null。
     * - 有动词「点」时，取它后面最先提到的（「点显示与亮度」）；名字里的「点」（地点、起点）和时间（七点半）不算动词；
     * - 「点」后面没提到名字（「点它右边的开关」），取全句最后提到的——意图里通常先说看到了什么、最后说要点什么；
     * - 同名时能操作的优先（标题和同名的那一行）；
     * - 说到「开关」（不是「不要点开关」）时，名字借给了同一行开关的，改成点那个开关（第 0d 期）；输入框、搜索框也能用叫法对上；
 * - 「点错」「点了」「点过」说的是做过的事，不算这一步的动词。
     */
    fun textMatch(built: Built): String? {
        val intent = built.intent
        if (intent.isEmpty()) return null
        class Hit(val label: String, val start: Int, val length: Int, val actionable: Boolean) {
            val end get() = start + length
        }
        val hits = mutableListOf<Hit>()
        fun collect(label: String, name: String, actionable: Boolean) {
            val word = name.trim()
            if (word.length < 2) return
            var at = intent.indexOf(word)
            while (at >= 0) {
                hits += Hit(label, at, word.length, actionable)
                at = intent.indexOf(word, at + 1)
            }
        }
        KEY_WORDS.forEach { (label, words) -> words.forEach { collect(label, it, true) } }
        built.labels.forEachIndexed { position, label ->
            val actionable = built.actionable.getOrElse(position) { true }
            (built.names.getOrNull(position).orEmpty() + built.aliases.getOrNull(position).orEmpty()).forEach { collect(label, it, actionable) }
        }
        if (hits.isEmpty()) return null
        val verb = intent.indices.lastOrNull { at ->
            intent[at] == '点' && hits.none { at >= it.start && at < it.end } &&
                intent.getOrNull(at - 1)?.let { it in NOT_A_VERB_BEFORE || it.isDigit() } != true &&
                intent.getOrNull(at + 1)?.let { it in DONE_AFTER } != true
        }
        val afterVerb = verb?.let { v -> hits.filter { it.start > v } }.orEmpty()
        val chosen = if (afterVerb.isNotEmpty()) {
            afterVerb.minWith(compareBy<Hit>({ it.start }, { -it.length }, { if (it.actionable) 0 else 1 }))
        } else {
            hits.maxWith(compareBy<Hit>({ it.end }, { it.length }, { if (it.actionable) 1 else 0 }))
        }
        // 「不要点开关」「别碰开关」不算。
        val wantsSwitch = Regex("开关").findAll(intent).any { m -> intent.substring((m.range.first - 3).coerceAtLeast(0), m.range.first).none { it in "不别勿" } }
        if (wantsSwitch) {
            val position = built.labels.indexOf(chosen.label)
            built.names.getOrNull(position).orEmpty().firstNotNullOfOrNull { built.switchOf[it] }?.let { return it }
        }
        return chosen.label
    }

    /** 这些字后面的「点」不是「点一下」：地点、起点、终点、重点、一点、这点、焦点、亮点、特点、观点、景点、节点，以及七点半这类时间。 */
    private const val NOT_A_VERB_BEFORE = "地起终重一这那焦亮缺特观景节优零二三四五六七八九十两几"
    /** 「点错」「点了」「点过」说的是已经做过的事，不是这一步要点什么。 */
    private const val DONE_AFTER = "错了过"


    private val KEY_WORDS = listOf(
        BACK to listOf("返回上一页", "返回", "后退"),
        SCROLL_DOWN to listOf("往下滑", "向下滑", "下滑", "往下翻", "向下滚动", "往下滚"),
        SCROLL_UP to listOf("往上滑", "向上滑", "上滑", "往上翻", "向上滚动", "往上滚"),
    )

    /** 一个候选元素：显示的一行和它的名字；[switchFor] 是没名字的开关借来的名字。 */
    private class Row(
        val line: String,
        val names: List<String>,
        val actionable: Boolean = true,
        val aliases: List<String> = emptyList(),
        val switchFor: String? = null,
    )

    /** [offsetOf]：录制里的原编号 → 在 [rows] 里的位置（并进行里的文字指向那一行）。 */
    private class Table(val rows: List<Row>, val offsetOf: Map<Int, Int>, val positioned: Boolean,
                        val candidates: List<Candidate> = emptyList())

    private class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val area: Long get() = (right - left).toLong().coerceAtLeast(0) * (bottom - top).toLong().coerceAtLeast(0)
        fun contains(other: Box): Boolean =
            other.left >= left && other.top >= top && other.right <= right && other.bottom <= bottom
    }

    private class Item(val index: Int, val text: String, val desc: String, val id: String, val className: String,
                       val flags: String, val box: Box?) {
        val editable: Boolean get() = 'e' in flags
        /** 输入框里的字是内容不是名字（第 0d 期）：只算描述。 */
        val ownNames: List<String> get() = (if (editable) listOf(desc) else listOf(text, desc)).filter { it.isNotEmpty() }.distinct()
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
        val candidates = mutableListOf<Candidate>()
        val offsetOf = mutableMapOf<Int, Int>()
        val rowOffset = mutableMapOf<Item, Int>()
        val toggles = items.filter { kindOf(it) in TOGGLE_KINDS }
        for (item in items) {
            if (item in owner) continue
            if (rows.size >= MAX_ELEMENTS) break
            val inner = folded[item].orEmpty().flatMap { it.ownNames }.distinct()
            val beside = if (item.actionable && item.ownNames.isEmpty() && inner.isEmpty()) besideName(item, items) else null
            val line = describe(item, inner, beside) ?: continue
            rowOffset[item] = rows.size
            offsetOf.putIfAbsent(item.index, rows.size)
            val names = (item.ownNames + inner).distinct()
            val isToggle = kindOf(item) in TOGGLE_KINDS
            val aliases = aliasesOf(item, names)
            rows += Row(line, names, item.actionable, aliases, switchFor = beside?.takeIf { isToggle })
            val inside = item.box?.let { outer -> toggles.filter { it !== item && it.box != null && outer.contains(it.box) } }.orEmpty()
            val primary = when {
                item.editable -> item.desc
                item.ownNames.isNotEmpty() -> item.ownNames.first()
                inner.isNotEmpty() -> inner.first()
                isToggle && beside != null -> beside
                else -> ""
            }
            candidates += Candidate(
                offset = rows.size - 1,
                index = item.index,
                primary = primary,
                names = names,
                aliases = aliases,
                clickable = 'c' in item.flags || item.editable,
                editable = item.editable,
                scrollable = 's' in item.flags,
                toggle = isToggle,
                borrowed = isToggle && item.ownNames.isEmpty() && inner.isEmpty() && beside != null,
                on = if (isToggle) stateOf(item) else inside.singleOrNull()?.let(::stateOf),
                line = line,
                top = item.box?.top ?: 0,
                bottom = item.box?.bottom ?: 0,
                left = item.box?.left ?: 0,
                right = item.box?.right ?: 0,
                positioned = item.box != null,
                searchBox = isSearchBox(item),
            )
        }
        owner.forEach { (item, row) -> rowOffset[row]?.let { offsetOf.putIfAbsent(item.index, it) } }
        return Table(rows, offsetOf, owner.isNotEmpty() || boxes.isNotEmpty(), candidates)
    }

    /**
     * 一行：文字（描述）[标志]；自己没文字的行用并进来的文字；没有文字、描述、可操作标志的容器跳过。
     * 第 0d 期：输入框写成「输入框：里面的字」，免得和同名的结果行混；自己、行里都没名字的开关、勾选框借同一行左边那段文字，
     * 写成「开关（蓝牙）」（[beside]），不然表里只有一串分不清的「Switch」。
     */
    private fun describe(item: Item, inner: List<String>, beside: String? = null): String? {
        var name = when {
            item.editable -> item.text.takeIf { it.isNotEmpty() }
            item.text.isNotEmpty() && item.desc.isNotEmpty() && item.desc != item.text -> "${item.text}（${item.desc}）"
            item.text.isNotEmpty() -> item.text
            item.desc.isNotEmpty() -> item.desc
            inner.isNotEmpty() -> inner.take(FOLD_SHOWN).joinToString(" · ")
            beside != null -> "${kindOf(item)}（$beside）"
            else -> item.id.takeIf { it.isNotBlank() }?.let { "#$it" }
        }
        if (item.editable) {
            val label = item.desc.takeIf { it.isNotEmpty() && it != item.text }
            name = listOfNotNull(label, name).joinToString("：").let { if (it.isEmpty()) "输入框" else "输入框：$it" }
        }
        if (name == null && !item.actionable) return null
        return buildString {
            append(name ?: item.className.ifBlank { "?" })
            if (item.flags.isNotEmpty()) append(" [").append(item.flags).append(']')
        }
    }

    /**
     * 意图里对输入框、搜索框的叫法：能输入的都叫输入框，字、描述或 id 里带「搜索」的还叫搜索框；
     * 不能输入但名字以「搜索」开头的（「搜索地点、公交、地铁」这类点了才弹出输入页的假搜索框）叫搜索框。
     */
    private fun aliasesOf(item: Item, names: List<String>): List<String> = when {
        item.editable -> INPUT_ALIASES +
            if (listOf(item.text, item.desc, item.id).any { "搜索" in it || "search" in it.lowercase() }) SEARCH_ALIASES else emptyList()
        item.actionable && names.any { it.startsWith("搜索") && it.length > 2 } -> SEARCH_ALIASES
        else -> emptyList()
    }

    /** 从严认搜索框：描述、id 或类名写明是搜索；框里的字只认「搜索」「搜索设置」这类短提示，免得把写着「搜索…」草稿的聊天框也算上。 */
    private fun isSearchBox(item: Item): Boolean = item.editable && (
        "搜索" in item.desc || "search" in item.desc.lowercase() ||
            item.id.lowercase().let { "search" in it || "query" in it } || "Search" in item.className ||
            item.text.length <= 8 && item.text.lowercase().let { it.startsWith("搜索") || it.startsWith("search") }
        )

    private val SEARCH_ALIASES = listOf("搜索框", "搜索栏")
    private val INPUT_ALIASES = listOf("输入框", "输入栏", "文本框")

    private fun kindOf(item: Item): String = when {
        SWITCH_CLASSES.any { item.className.endsWith(it) } -> "开关"
        item.className.endsWith("CheckBox") -> "勾选框"
        item.className.endsWith("RadioButton") -> "单选项"
        else -> item.className.ifBlank { "?" }
    }

    private fun stateOf(item: Item): Boolean? = when {
        'k' in item.flags -> true
        'u' in item.flags -> false
        else -> null
    }

    private val SWITCH_CLASSES = listOf("Switch", "SwitchCompat", "SwitchMaterial", "ToggleButton")
    private val TOGGLE_KINDS = setOf("开关", "勾选框")

    /** 和 [item] 在同一行、在它左边、离它最近的那段文字（开关旁边的标题）。没有位置时为 null。 */
    private fun besideName(item: Item, items: List<Item>): String? {
        val box = item.box ?: return null
        val middle = (box.top + box.bottom) / 2
        return items.asSequence()
            .filter { it !== item && it.ownNames.isNotEmpty() && it.box != null && !it.actionable }
            .filter { it.box!!.top <= middle && middle <= it.box.bottom && it.box.right <= box.left + 8 }
            .maxByOrNull { it.box!!.right }
            ?.ownNames?.first()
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
