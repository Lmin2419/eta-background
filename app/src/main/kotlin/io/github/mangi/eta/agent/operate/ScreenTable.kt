package io.github.mangi.eta.agent.operate

import org.json.JSONArray
import org.json.JSONObject

/**
 * 屏幕上的一行：给模型看的一句话，加上执行时要用的东西。
 * [index] 就是观察里的节点编号，点按时直接用；[line] 是名字和状态（不含编号）。
 */
internal data class ScreenRow(
    val index: Int,
    val name: String,
    val line: String,
    val kind: String,
    val actionable: Boolean,
    val editable: Boolean = false,
    val scrollable: Boolean = false,
    /** 确定是搜索框：只有它能替用户按回车，别的输入框回车可能就是发送。 */
    val searchBox: Boolean = false,
    /** 开关、勾选框的状态；行里只有一个开关时是那个开关的状态；不知道为 null。 */
    val on: Boolean? = null,
    val selected: Boolean = false,
    val password: Boolean = false,
    val top: Int = 0,
    val left: Int = 0,
) {
    val toggle: Boolean get() = on != null && kind.isNotEmpty()
}

/**
 * 33 号方案：把无障碍节点折成一行一行的表，一屏几百个字。
 *
 * 可点的行把里面自己不能点的文字并进来；没名字的开关、勾选框借同一行左边那段文字；输入框写明「输入框」和里面的字；
 * 没有文字也不能操作的容器不列。
 */
internal object ScreenTable {
    const val MAX_ROWS = 100
    private const val TEXT_CHARS = 60
    /** 一行最多并进几段文字；装了更多文字的多半是整页容器，只借第一段当名字。 */
    private const val FOLD_SHOWN = 4
    private const val FOLD_LIMIT = 6
    /** 占全屏超过这个比例的可点元素不当成「行」。 */
    private const val FOLD_MAX_AREA = 0.45

    fun rows(nodes: JSONArray?): List<ScreenRow> {
        val items = (0 until (nodes?.length() ?: 0)).mapNotNull { nodes?.optJSONObject(it)?.let { node -> Item(node) } }
        val boxes = items.mapNotNull { it.box }
        // 自己不能点的文字 → 包着它的最小的可点元素（行）。
        val owner = mutableMapOf<Item, Item>()
        val crowded = mutableMapOf<Item, String>()
        if (boxes.isNotEmpty()) {
            val screen = Box(boxes.minOf { it.left }, boxes.minOf { it.top }, boxes.maxOf { it.right }, boxes.maxOf { it.bottom })
            val rows = items.filter { it.clickable && it.box != null && it.box.area <= screen.area * FOLD_MAX_AREA }
            items.filter { !it.actionable && it.names.isNotEmpty() && it.box != null }.forEach { item ->
                rows.filter { it !== item && it.box!!.contains(item.box!!) }.minByOrNull { it.box!!.area }?.let { owner[item] = it }
            }
            owner.entries.groupBy({ it.value }, { it.key }).filterValues { it.size > FOLD_LIMIT }.forEach { (row, inner) ->
                crowded[row] = inner.first().names.first()
                inner.forEach(owner::remove)
            }
        }
        val folded = owner.entries.groupBy({ it.value }, { it.key })
        val toggles = items.filter { it.toggle }
        return items.filter { it !in owner }.mapNotNull { item ->
            val inner = folded[item].orEmpty().flatMap { it.names }.distinct()
            val inside = item.box?.let { outer -> toggles.filter { it !== item && it.box != null && outer.contains(it.box) } }.orEmpty()
            row(item, inner, crowded[item], items, inside.singleOrNull()?.checked)
        }
    }

    /**
     * 给模型看的整张表：「编号 名字，状态」；不能操作的编号写「-」。
     * 数字键盘上的键不给编号，排成一行按名字点：键上本来就是数字，再配一个编号，模型会把两个搞混。
     */
    fun render(rows: List<ScreenRow>): String = buildString {
        var previous = ""
        val keys = keys(rows)
        rows.take(MAX_ROWS).forEach { row ->
            if (row in keys) {
                if (row === keys.first()) append("按键（按名字点）：").append(keys.joinToString(" ") { "\"${it.name}\"" }).append('\n')
                return@forEach
            }
            val text = "${if (row.actionable) row.index.toString() else "-"} ${row.line}"
            if (text != previous) append(text).append('\n')
            previous = text
        }
        if (rows.size > MAX_ROWS) append("（下面还有 ").append(rows.size - MAX_ROWS).append(" 行没列出，往下滑再看）\n")
    }

    /** 计算器、拨号、密码键盘上的键：至少有九个数字键时，和它们一样只有一两个字、名字不重复的按钮都算。 */
    private fun keys(rows: List<ScreenRow>): List<ScreenRow> {
        val short = rows.take(MAX_ROWS).filter { it.actionable && it.kind.isEmpty() && !it.selected && it.line == it.name && it.name.length in 1..2 }
            .groupBy { it.name }.values.mapNotNull { it.singleOrNull() }
        return if (short.count { it.name.length == 1 && it.name[0].isDigit() } >= DIGIT_KEYS) short else emptyList()
    }

    /** 换了一屏之后，原来那一行现在在哪：编号和名字都没变就是它；不然找名字、种类都一样的，几个同名时取位置最近的。 */
    fun find(row: ScreenRow, rows: List<ScreenRow>): ScreenRow? {
        fun same(other: ScreenRow) = other.actionable && other.kind == row.kind && other.name == row.name
        rows.firstOrNull { it.index == row.index && same(it) }?.let { return it }
        // 没有名字的（只有图标）只认同一个编号，不猜。
        if (row.name.isBlank()) return null
        return rows.filter(::same).minByOrNull { kotlin.math.abs(it.top - row.top) + kotlin.math.abs(it.left - row.left) }
    }

    /**
     * 按名字找一行（模型还没看到这一屏，只给了名字）：名字要一样（不计大小写和空格），而且只有一行对得上；
     * 差一点的不算——「张三」不能点成「张三丰」。[toggle] 时只找开关和勾选。
     */
    fun named(name: String, rows: List<ScreenRow>, toggle: Boolean = false): ScreenRow? {
        val wanted = name.plain()
        if (wanted.isEmpty()) return null
        val possible = rows.take(MAX_ROWS).filter { it.actionable && if (toggle) it.toggle else !it.scrollable }
        val exact = possible.filter { it.name.plain() == wanted }
        if (exact.isNotEmpty()) return exact.singleOrNull()
        // Match the complete rendered row only. A bare duplicate button name remains ambiguous.
        return possible.singleOrNull { it.name.isNotEmpty() && it.line.plain() == wanted &&
            (it.line.contains(" · ") || it.line.contains("（")) }
    }

    /** 这一屏上按回车就是搜索：框自己写明是搜索框；或者旁边有「搜索」按钮、又没有「发送」。 */
    fun entersSearch(box: ScreenRow, rows: List<ScreenRow>): Boolean = box.searchBox ||
        rows.any { it.actionable && !it.editable && it.name.plain() in SEARCH_BUTTONS } && rows.none { it.name.plain() in SEND_BUTTONS }

    private fun String.plain() = replace(BLANKS, "").lowercase()

    private class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val area: Long get() = (right - left).toLong().coerceAtLeast(0) * (bottom - top).toLong().coerceAtLeast(0)
        fun contains(other: Box): Boolean =
            other.left >= left && other.top >= top && other.right <= right && other.bottom <= bottom
    }

    private class Item(node: JSONObject) {
        val index = node.optInt("index", -1)
        val password = node.optBoolean("password")
        val text = node.optString("text").squeeze()
        val desc = node.optString("desc").squeeze()
        val hint = node.optString("hint").squeeze()
        val id = node.optString("view_id").substringAfterLast('/').trim()
        val className = node.optString("class").substringAfterLast('.')
        val clickable = node.optBoolean("clickable")
        val longClickable = node.optBoolean("long_clickable")
        val editable = node.optBoolean("editable")
        val scrollable = node.optBoolean("scrollable")
        val checked: Boolean? = if (node.has("checked")) node.optBoolean("checked") else null
        val selected = node.optBoolean("selected")
        val enabled = node.optBoolean("enabled", true)
        val box = box(node.optString("bounds"))
        val kind = when {
            SWITCHES.any { className.endsWith(it) } -> SWITCH
            className.endsWith("CheckBox") -> CHECK
            className.endsWith("RadioButton") -> "单选"
            editable -> "输入框"
            else -> ""
        }
        val toggle = kind == SWITCH || kind == CHECK
        val actionable = clickable || longClickable || editable || scrollable
        /** 输入框里的字是内容不是名字：只算描述和提示。 */
        val names: List<String> = (if (editable) listOf(desc, hint) else listOf(text, desc)).filter { it.isNotEmpty() }.distinct()

        private fun String.squeeze() = replace(BLANKS, " ").trim().take(TEXT_CHARS)
    }

    private fun row(item: Item, inner: List<String>, crowded: String?, items: List<Item>, insideOn: Boolean?): ScreenRow? {
        val beside = if (item.actionable && !item.editable && item.names.isEmpty() && inner.isEmpty() && crowded == null) besideName(item, items) else null
        val name = when {
            item.editable -> item.names.firstOrNull().orEmpty()
            item.names.isNotEmpty() -> item.names.first()
            inner.isNotEmpty() -> inner.first()
            crowded != null -> crowded
            beside != null -> beside
            else -> ""
        }
        if (name.isEmpty() && !item.actionable) return null
        val label = when {
            item.editable -> {
                val content = when {
                    item.text.isEmpty() || item.text == item.hint -> "空"
                    item.password -> "已填"
                    else -> "「${item.text}」"
                }
                "输入框" + (if (name.isNotEmpty() && name != item.text) "（$name）" else "") + "：" + content
            }
            item.names.isNotEmpty() -> item.names.first() + item.names.drop(1).joinToString("") { "（$it）" }
            inner.isNotEmpty() -> inner.take(FOLD_SHOWN).joinToString(" · ")
            crowded != null -> "$crowded…（整块）"
            beside != null -> "$beside ${item.kind.ifEmpty { "旁边的按钮" }}"
            item.scrollable && !item.clickable -> "列表"
            item.id.isNotEmpty() -> "#${item.id}"
            else -> item.kind.ifEmpty { "没有名字的按钮" }
        }
        val states = buildList {
            if (item.toggle && beside == null) add(item.kind)
            item.checked?.let { add(if (item.kind == SWITCH) (if (it) "开着" else "关着") else if (it) "已勾" else "未勾") }
            if (item.selected) add("已选中")
            if (!item.enabled) add("灰的")
            if (item.scrollable && !item.clickable) add("可滑")
        }
        return ScreenRow(
            index = item.index,
            name = name,
            line = (listOf(label) + states).joinToString("，"),
            kind = item.kind,
            actionable = item.actionable,
            editable = item.editable,
            scrollable = item.scrollable,
            searchBox = isSearchBox(item),
            on = if (item.toggle) item.checked else insideOn,
            selected = item.selected,
            password = item.password,
            top = item.box?.top ?: 0,
            left = item.box?.left ?: 0,
        )
    }

    /** 从严认搜索框：描述、id 或类名写明是搜索；框里的字只认「搜索」「搜索设置」这类短提示，免得把写着「搜索…」草稿的聊天框也算上。 */
    private fun isSearchBox(item: Item): Boolean = item.editable && (
        listOf(item.desc, item.hint).any { "搜索" in it || "search" in it.lowercase() } ||
            item.id.lowercase().let { "search" in it || "query" in it } || "Search" in item.className ||
            item.text.length <= 8 && item.text.lowercase().let { it.startsWith("搜索") || it.startsWith("search") }
        )

    /** 和 [item] 在同一行、在它左边、离它最近的那段文字（开关旁边的标题）。 */
    private fun besideName(item: Item, items: List<Item>): String? {
        val box = item.box ?: return null
        val middle = (box.top + box.bottom) / 2
        return items.asSequence()
            .filter { it !== item && it.names.isNotEmpty() && it.box != null && !it.actionable }
            .filter { it.box!!.top <= middle && middle <= it.box.bottom && it.box.right <= box.left + 8 }
            .maxByOrNull { it.box!!.right }
            ?.names?.first()
    }

    private fun box(raw: String): Box? = BOUNDS.matchEntire(raw.trim())?.groupValues?.let { (_, l, t, r, b) ->
        Box(l.toInt(), t.toInt(), r.toInt(), b.toInt()).takeIf { it.area > 0 }
    }

    private val SEARCH_BUTTONS = setOf("搜索", "搜寻", "搜尋", "search")
    private val SEND_BUTTONS = setOf("发送", "發送", "傳送", "send")
    private const val DIGIT_KEYS = 9
    private const val SWITCH = "开关"
    private const val CHECK = "勾选"
    private val SWITCHES = listOf("Switch", "SwitchCompat", "SwitchMaterial", "ToggleButton")
    private val BOUNDS = Regex("""\[(-?\d+),(-?\d+)]\[(-?\d+),(-?\d+)]""")
    private val BLANKS = Regex("\\s+")
}
