package io.github.mangi.eta.agent.fastlane

import io.github.mangi.eta.agent.safety.CriticalActions
import org.json.JSONArray
import org.json.JSONObject

/**
 * 22 号方案第 1a 期：路线执行。
 *
 * 大模型一次给一串「路线」——点哪个名字、开关哪个开关、输入什么、返回——快手层在每一屏上按名字找到要操作的元素，
 * 不跑模型，一步几毫秒。分几档对名字：完全一致 → 同义词 → 摘要里完全一致 → 互相包含；同名几个时按 `near` 挑离它最近的。
 * 找不到先往下滑（最多 [maxScrolls] 次），再找不到、几个同名分不清、碰到付款发送删除登录叫车、要输入却没有唯一的输入框，
 * 一律交回大模型。可选的 [picker]（本地小模型）只在名字对不上时，在屏幕上能点的几项里挑「哪个是它」。
 */
internal object FastRoute {
    sealed interface Step {
        /** 在当前屏幕上找元素去做的步，由 [FastLane.decide] 决定；其余的（[Open]、[Wait]）由执行器自己做。 */
        sealed interface OnScreen : Step
        data class Tap(val name: String, val near: String? = null) : OnScreen
        data class Toggle(val name: String, val on: Boolean?) : OnScreen
        /** [submit]：写完按回车，只在搜索框里生效（别的输入框回车可能就是发送）。 */
        data class Type(val text: String, val into: String? = null, val submit: Boolean = false) : OnScreen
        data object Back : OnScreen
        /** 打开应用：包名或应用名。 */
        data class Open(val app: String) : Step
        /** 等屏幕上出现这段文字。 */
        data class Wait(val text: String) : Step
    }

    /**
     * `[{"open":"设置"},{"tap":"显示"},{"switch":"蓝牙","on":false},{"type":"…","into":"搜索框","submit":true},{"wait":"…"},{"back":true}]`；
     * 有看不懂的一步时为 null。
     */
    fun parse(array: JSONArray): List<Step>? = (0 until array.length()).map { position ->
        parseStep(array.optJSONObject(position) ?: return null) ?: return null
    }

    fun parseStep(json: JSONObject): Step? = when {
        json.has("tap") -> json.optString("tap").trim().takeIf { it.isNotEmpty() }
            ?.let { Step.Tap(it, json.optString("near").trim().takeIf(String::isNotEmpty)) }
        json.has("switch") -> json.optString("switch").trim().takeIf { it.isNotEmpty() }
            ?.let { Step.Toggle(it, if (json.has("on")) json.optBoolean("on") else null) }
        json.has("type") -> Step.Type(json.optString("type"), json.optString("into").trim().takeIf(String::isNotEmpty),
            submit = json.optBoolean("submit"))
        json.has("open") -> json.optString("open").trim().takeIf { it.isNotEmpty() }?.let(Step::Open)
        json.has("wait") -> json.optString("wait").trim().takeIf { it.isNotEmpty() }?.let(Step::Wait)
        json.optBoolean("back") -> Step.Back
        else -> null
    }

    /** [parse] 反过来：大模型和存档看到的写法。 */
    fun toJson(steps: List<Step>): JSONArray = JSONArray().also { array ->
        steps.forEach { step ->
            array.put(when (step) {
                is Step.Tap -> JSONObject().put("tap", step.name).apply { step.near?.let { put("near", it) } }
                is Step.Toggle -> JSONObject().put("switch", step.name).apply { step.on?.let { put("on", it) } }
                is Step.Type -> JSONObject().put("type", step.text).apply {
                    step.into?.let { put("into", it) }
                    if (step.submit) put("submit", true)
                }
                is Step.Open -> JSONObject().put("open", step.app)
                is Step.Wait -> JSONObject().put("wait", step.text)
                Step.Back -> JSONObject().put("back", true)
            })
        }
    }
}

/** 名字对不上时的第二道：在 [candidates] 里挑出叫 [target] 的那个；没把握返回 null。 */
internal fun interface FastPicker {
    fun pick(target: String, candidates: List<FastPrompt.Candidate>): Picked?

    data class Picked(val candidate: FastPrompt.Candidate, val confidence: Float, val ms: Float)
}

internal class FastLane(private val picker: FastPicker? = null, private val maxScrolls: Int = 3) {
    enum class How { EXACT, SYNONYM, SUMMARY, LOOSE, POSITION, MODEL }

    enum class Reason { NOT_FOUND, AMBIGUOUS, SENSITIVE, NO_INPUT, NO_SWITCH }

    sealed interface Decision {
        data class Tap(val target: FastPrompt.Candidate, val how: How, val modelMs: Float = 0f) : Decision
        data class Type(val target: FastPrompt.Candidate, val text: String) : Decision
        data object Back : Decision
        data object ScrollDown : Decision
        /** 开关已经是要的状态，这一步什么都不做。 */
        data class Skip(val target: FastPrompt.Candidate) : Decision
        data class HandBack(val reason: Reason, val detail: String = "") : Decision
    }

    /** [scrolled]：为这一步已经往下滑了几次。 */
    fun decide(nodes: JSONArray?, step: FastRoute.Step.OnScreen, scrolled: Int = 0): Decision {
        val (candidates, _) = FastPrompt.candidates(nodes)
        return when (step) {
            FastRoute.Step.Back -> Decision.Back
            is FastRoute.Step.Type -> type(candidates, step)
            is FastRoute.Step.Tap -> tap(candidates, step, scrolled)
            is FastRoute.Step.Toggle -> toggle(candidates, step, scrolled)
        }
    }

    private fun tap(candidates: List<FastPrompt.Candidate>, step: FastRoute.Step.Tap, scrolled: Int): Decision {
        // 借了名字的开关不当「点这个名字」的目标：「点蓝牙」是进蓝牙那一行，不是拨开关。
        val pool = candidates.filter { !it.borrowed }
        var modelMs = 0f
        val (target, how) = when (val match = match(step.name, pool, step.near, candidates)) {
            is Match.One -> match.candidate to match.how
            is Match.Many -> return Decision.HandBack(Reason.AMBIGUOUS, match.lines)
            Match.None -> {
                val box = if (normalize(step.name) in SEARCH_WORDS) searchBoxByPosition(candidates) else null
                if (box != null) box to How.POSITION
                else {
                    val picked = picker?.takeIf { pool.any { it.clickable } }
                        ?.pick(step.name, pool.filter { it.clickable && !it.toggle })
                        ?: return if (normalize(step.name) in ROLE_WORDS) Decision.HandBack(Reason.NOT_FOUND, step.name)
                        else notFound(candidates, scrolled, step.name)
                    modelMs = picked.ms
                    picked.candidate to How.MODEL
                }
            }
        }
        if (sensitive(target.primary) || sensitive(step.name)) return Decision.HandBack(Reason.SENSITIVE, target.line)
        return Decision.Tap(target, how, modelMs)
    }

    private fun toggle(candidates: List<FastPrompt.Candidate>, step: FastRoute.Step.Toggle, scrolled: Int): Decision {
        val toggles = candidates.filter { it.toggle && it.clickable }
        val direct = match(step.name, toggles, null, candidates)
        var modelMs = 0f
        var how = if (direct is Match.One) direct.how else How.EXACT
        val target: FastPrompt.Candidate = when (direct) {
            is Match.One -> direct.candidate
            is Match.Many -> return Decision.HandBack(Reason.AMBIGUOUS, direct.lines)
            Match.None -> {
                val rows = candidates.filter { !it.toggle }
                val r = when (val row = match(step.name, rows, null, candidates)) {
                    is Match.Many -> return Decision.HandBack(Reason.AMBIGUOUS, row.lines)
                    is Match.One -> row.candidate
                    Match.None -> {
                        val picked = picker?.pick(step.name, candidates.filter { it.clickable && (!it.toggle || it.borrowed) })
                            ?: return notFound(candidates, scrolled, step.name)
                        modelMs = picked.ms
                        how = How.MODEL
                        picked.candidate
                    }
                }
                if (r.toggle) r
                else toggleOf(r, toggles) ?: return Decision.HandBack(Reason.NO_SWITCH, r.line)
            }
        }
        if (step.on != null && target.on == step.on) return Decision.Skip(target)
        return Decision.Tap(target, how, modelMs)
    }

    /** 屏幕上有没有这段文字（输入框里自己写的不算）。 */
    fun shows(nodes: JSONArray?, text: String): Boolean {
        val target = normalize(text)
        if (target.isEmpty() || nodes == null) return false
        return (0 until nodes.length()).any { position ->
            val node = nodes.optJSONObject(position) ?: return@any false
            'e' !in node.optString("f") && (target in normalize(node.optString("t")) || target in normalize(node.optString("d")))
        }
    }

    /** 一行的开关：借了这一行名字的开关；不然是和这一行在同一高度的唯一一个开关；都没有时，行里有不能单点的开关就点这一行。 */
    private fun toggleOf(row: FastPrompt.Candidate, toggles: List<FastPrompt.Candidate>): FastPrompt.Candidate? =
        toggles.firstOrNull { it.borrowed && same(it.primary, row.primary) }
            ?: toggles.filter { row.positioned && it.positioned && overlapsVertically(it, row) }.singleOrNull()
            ?: row.takeIf { it.on != null && it.clickable }

    /**
     * 「搜索框」没对上叫法时按位置找：屏幕最上面八分之一里、宽度过半、能点的那一个（淘宝、网易云这类框里只有推荐词）。
     * 有两个以上时不猜。
     */
    private fun searchBoxByPosition(candidates: List<FastPrompt.Candidate>): FastPrompt.Candidate? {
        val placed = candidates.filter { it.positioned }
        if (placed.isEmpty()) return null
        val width = placed.maxOf { it.right } - placed.minOf { it.left }
        val height = placed.maxOf { it.bottom } - placed.minOf { it.top }
        if (width <= 0 || height <= 0) return null
        return placed.filter { it.clickable && !it.toggle && it.bottom <= height / 8 + placed.minOf { c -> c.top } &&
            (it.right - it.left) * 2 > width }.singleOrNull()
    }

    private fun type(candidates: List<FastPrompt.Candidate>, step: FastRoute.Step.Type): Decision {
        val inputs = candidates.filter { it.editable }
        val target = when {
            step.into != null -> when (val match = match(step.into, inputs, null, candidates)) {
                is Match.One -> match.candidate
                is Match.Many -> return Decision.HandBack(Reason.AMBIGUOUS, match.lines)
                Match.None -> inputs.singleOrNull() ?: return Decision.HandBack(Reason.NO_INPUT, step.into)
            }
            inputs.size == 1 -> inputs.single()
            inputs.isEmpty() -> return Decision.HandBack(Reason.NO_INPUT)
            else -> return Decision.HandBack(Reason.AMBIGUOUS, inputs.joinToString(" | ") { it.line })
        }
        return Decision.Type(target, step.text)
    }

    private fun notFound(candidates: List<FastPrompt.Candidate>, scrolled: Int, name: String): Decision =
        if (scrolled < maxScrolls && candidates.any { it.scrollable }) Decision.ScrollDown
        else Decision.HandBack(Reason.NOT_FOUND, name)

    // ---------- 对名字 ----------

    private sealed interface Match {
        data class One(val candidate: FastPrompt.Candidate, val how: How) : Match
        data class Many(val lines: String) : Match
        data object None : Match
    }

    /**
     * 按档对名字，取第一档有结果的：完全一致（主名字或叫法）→ 同义词 → 摘要里完全一致 → 互相包含（取重合比例最高的）。
     * 同一档里能点的优先；还剩几个时按 [near] 取离那段文字最近的，没有 [near] 就算分不清。
     */
    private fun match(name: String, pool: List<FastPrompt.Candidate>, near: String?, all: List<FastPrompt.Candidate>): Match {
        val target = normalize(name)
        if (target.isEmpty()) return Match.None
        val synonyms = synonymsOf(target)
        val tiers: List<Pair<How, (FastPrompt.Candidate) -> Float>> = listOf(
            How.EXACT to { c -> if (normalize(c.primary) == target || c.aliases.any { normalize(it) == target }) 1f else 0f },
            How.SYNONYM to { c -> if (normalize(c.primary).let { it.isNotEmpty() && it in synonyms }) 1f else 0f },
            How.SUMMARY to { c -> if (c.names.drop(1).any { normalize(it) == target }) 1f else 0f },
            // 「搜索框」「输入框」是叫法不是名字：只按叫法对，不拿去和「搜索」按钮互相包含。
            How.LOOSE to { c -> if (target in ROLE_WORDS) 0f else loose(target, normalize(c.primary)) },
        )
        for ((how, score) in tiers) {
            val scored = pool.map { it to score(it) }.filter { it.second > 0f }
            if (scored.isEmpty()) continue
            val best = scored.maxOf { it.second }
            var hits = scored.filter { it.second >= best }.map { it.first }
            if (hits.any { it.clickable }) hits = hits.filter { it.clickable }
            hits = hits.distinctBy { it.offset }
            if (hits.size == 1) return Match.One(hits.single(), how)
            if (near != null) nearest(hits, near, all)?.let { return Match.One(it, how) }
            return Match.Many(hits.joinToString(" | ") { it.line })
        }
        return Match.None
    }

    /** 互相包含：短的至少两个字、占长的至少三分之一；分数是重合比例。 */
    private fun loose(target: String, name: String): Float {
        if (target.length < 2 || name.length < 2) return 0f
        val (short, long) = if (target.length <= name.length) target to name else name to target
        if (short !in long || short.length * 3 < long.length) return 0f
        return short.length.toFloat() / long.length
    }

    /**
     * 名字里带 [near] 的那个优先；不然取离写着 [near] 的元素最近的（包着它的行算距离 0）。
     * 按阅读顺序，按钮属于它上面或左边的那段文字：写着 [near] 的元素在按钮下面时距离按三倍算。
     */
    private fun nearest(hits: List<FastPrompt.Candidate>, near: String, all: List<FastPrompt.Candidate>): FastPrompt.Candidate? {
        val key = normalize(near)
        hits.filter { hit -> hit.names.any { key in normalize(it) } }.singleOrNull()?.let { return it }
        val anchors = all.filter { c -> c.positioned && c.names.any { key in normalize(it) } && hits.none { it.offset == c.offset } }
        if (anchors.isEmpty() || hits.any { !it.positioned }) return null
        fun distance(hit: FastPrompt.Candidate, anchor: FastPrompt.Candidate): Int {
            val dy = maxOf(0, maxOf(hit.top, anchor.top) - minOf(hit.bottom, anchor.bottom))
            val dx = maxOf(0, maxOf(hit.left, anchor.left) - minOf(hit.right, anchor.right))
            val below = anchor.top >= hit.bottom
            return dy * (if (below) 6 else 2) + dx
        }
        val ranked = hits.map { hit -> hit to anchors.minOf { distance(hit, it) } }.sortedBy { it.second }
        return ranked.first().first.takeIf { ranked.size == 1 || ranked[1].second > ranked[0].second }
    }

    private fun overlapsVertically(a: FastPrompt.Candidate, b: FastPrompt.Candidate): Boolean {
        val middle = (a.top + a.bottom) / 2
        return middle in b.top..b.bottom
    }

    private fun same(a: String, b: String) = normalize(a) == normalize(b) && normalize(a).isNotEmpty()

    companion object {
        /** 去掉空白、全角转半角、转小写：「下午 2:00」和「下午2:00」、「（」和「(」算一样。 */
        fun normalize(text: String): String = buildString {
            for (raw in text) {
                val ch = when (raw) {
                    in '\uFF01'..'\uFF5E' -> raw - 0xFEE0
                    else -> raw
                }
                if (!ch.isWhitespace()) append(ch.lowercaseChar())
            }
        }

        private val ROLE_WORDS = setOf("搜索框", "搜索栏", "输入框", "输入栏", "文本框")
        private val SEARCH_WORDS = setOf("搜索框", "搜索栏")

        /** 不同手机对同一个设置项的叫法。只收常见、不会点错的。 */
        private val SYNONYM_GROUPS: List<Set<String>> = listOf(
            setOf("wlan", "wi-fi", "wifi", "无线网络", "无线局域网"),
            setOf("蓝牙", "bluetooth"),
            setOf("勿扰", "勿扰模式", "免打扰", "请勿打扰"),
            setOf("深色模式", "深色", "暗色模式", "夜间模式", "暗黑模式"),
            setOf("护眼模式", "护眼舒适", "护眼", "阅读模式"),
            setOf("省电模式", "低电量模式", "节电模式"),
            setOf("飞行模式", "飞行"),
            setOf("位置信息", "定位服务", "位置服务", "定位"),
            setOf("关于手机", "关于本机", "我的设备"),
            setOf("移动数据", "蜂窝数据"),
            setOf("个人热点", "移动热点", "热点"),
        ).map { group -> group.map(::normalize).toSet() }

        fun synonymsOf(normalized: String): Set<String> =
            SYNONYM_GROUPS.filter { normalized in it }.flatten().toSet() - normalized

        /** 付款、发送、删除（和安全闸同一套）以外，快手层还不碰的：叫车、下单、登录、提交、购买。 */
        private val LANE_SENSITIVE = listOf("呼叫", "叫车", "下单", "登录", "登入", "提交", "购买")

        fun sensitive(label: String): Boolean {
            if (CriticalActions.classify(label) != null) return true
            val text = normalize(label)
            return text.length <= 12 && LANE_SENSITIVE.any { it in text }
        }
    }
}

/**
 * 第 1a 期的第二道：名字对不上时，让本地小模型在屏幕上能点的元素里挑「哪个是 [target]」。
 * 提示只有目标和候选名字（不带任务、意图、标志），比第 0 期整张表短得多；「00 都不是」也是候选，
 * 它排第一或最高把握不到 [threshold] 时不接。
 */
internal class ScorerPicker(
    private val scorer: FastScorer,
    private val threshold: Float = 0.8f,
    private val maxCandidates: Int = 30,
) : FastPicker {
    data class Trace(val target: String, val lines: List<String>, val best: String, val confidence: Float, val ms: Float, val tokens: Int)

    /** 最近一次的打分明细（开发机统计用）。 */
    var last: Trace? = null
        private set

    override fun pick(target: String, candidates: List<FastPrompt.Candidate>): FastPicker.Picked? {
        val shown = candidates.filter { it.clickable }.take(maxCandidates)
        if (shown.isEmpty()) return null
        val lines = shown.map { candidate -> candidate.names.take(2).joinToString(" · ").ifBlank { candidate.primary }.ifBlank { "?" } }
        val labels = listOf(NONE) + shown.indices.map { FastPrompt.label(it + 1) }
        val rest = buildString {
            append("<|im_start|>user\n目标：").append(target.trim()).append('\n')
            append(NONE).append(" 都不是\n")
            lines.forEachIndexed { k, line -> append(labels[k + 1]).append(' ').append(line).append('\n') }
            append("<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n")
        }
        val scores = scorer.score(PREFIX, rest, labels)
        val probabilities = FastReplay.softmax(scores.logprob)
        val best = probabilities.indices.maxByOrNull { probabilities[it] } ?: return null
        last = Trace(target, lines, if (best == 0) "都不是" else lines[best - 1], probabilities[best], scores.totalMs, scores.promptTokens)
        if (best == 0 || probabilities[best] < threshold) return null
        return FastPicker.Picked(shown[best - 1], probabilities[best], scores.totalMs)
    }

    companion object {
        const val NONE = "00"
        const val PREFIX = "<|im_start|>system\n" +
            "你在帮用户操作安卓手机。给你要点的目标和屏幕上能点的元素，每行是「两位编号 名字」。" +
            "找出就是这个目标的那一项（叫法可能不同，比如 Wi-Fi 和 WLAN）；没有就选 00。只回答两位编号。<|im_end|>\n"
    }
}
