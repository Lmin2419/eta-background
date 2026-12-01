package io.github.mangi.eta.agent.runtime

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 一次运行（或一天、一个模型）的用量合计。 */
internal data class UsageTotals(
    val input: Long = 0,
    val output: Long = 0,
    val cached: Long = 0,
    val reasoning: Long = 0,
    val runs: Int = 0,
) {
    val total: Long get() = input + output
    /** 缓存命中率：命中的输入 / 全部输入；没有输入时为 null。 */
    val cacheHitRate: Double? get() = if (input > 0) cached.coerceAtMost(input).toDouble() / input else null
    val isEmpty: Boolean get() = input == 0L && output == 0L

    operator fun plus(other: UsageTotals) = UsageTotals(input + other.input, output + other.output,
        cached + other.cached, reasoning + other.reasoning, runs + other.runs)
}

/**
 * 一次运行里的用量：UsageReceived 带的是「这一段」累计到现在的数（每一步都在涨）；步数变小或请求种类变了
 * 说明开始了新的一段（压缩、重试的新一轮），把上一段记下来再开新段。和 [AgentRunTiming] 的分段规则一致。
 */
internal class RunUsageAccumulator {
    private data class Segment(val steps: Int, val input: Long, val output: Long, val cached: Long, val reasoning: Long, val priceable: Boolean)
    private val open = mutableMapOf<String, Segment>()
    private var committed = UsageTotals()
    private var receivedTokenCounts = false
    private var committedCountsKnown = true

    @Synchronized fun accept(event: AgentEvent) {
        if (event !is AgentEvent.UsageReceived) return
        val usage = event.usage
        if (usage.inputTokens != null || usage.outputTokens != null) receivedTokenCounts = true
        val kind = usage.requestKind ?: AgentTokenUsage.REQUEST_KIND_CHAT
        val steps = usage.stepCount ?: 0
        val next = Segment(steps, (usage.inputTokens ?: 0).toLong(), (usage.outputTokens ?: 0).toLong(),
            (usage.cachedTokens ?: 0).toLong(), (usage.reasoningTokens ?: 0).toLong(),
            usage.inputTokens != null && usage.outputTokens != null && usage.inputTokens >= 0 && usage.outputTokens >= 0)
        val previous = open[kind]
        if (previous != null && steps in 1..previous.steps) commit(previous)
        open[kind] = next
    }

    private fun commit(segment: Segment) {
        committedCountsKnown = committedCountsKnown && segment.priceable
        committed += UsageTotals(segment.input, segment.output, segment.cached, segment.reasoning)
    }

    @Synchronized fun hasPriceableCounts(): Boolean = committedCountsKnown && open.isNotEmpty() && open.values.all { it.priceable }

    @Synchronized fun reportedTokenCount(): Long? = if (receivedTokenCounts) total().total else null

    @Synchronized fun total(): UsageTotals {
        var sum = committed
        open.values.forEach { sum += UsageTotals(it.input, it.output, it.cached, it.reasoning) }
        return sum
    }
}

/** 记账的一笔：哪天、哪个模型、多少 token。 */
internal data class UsageRecord(val atMs: Long, val runId: String, val model: String, val usage: UsageTotals,
    val savingsMode: Boolean = false, val estimatedSavingsCny: Double? = null) {
    fun toJson(): JSONObject = JSONObject().put("at", atMs).put("run", runId).put("model", model)
        .put("in", usage.input).put("out", usage.output).put("cached", usage.cached).put("reasoning", usage.reasoning)
        .also { json ->
            if (savingsMode) json.put("savings", true)
            estimatedSavingsCny?.let { json.put("savingsCny", it) }
        }

    companion object {
        fun fromJson(json: JSONObject): UsageRecord? = runCatching {
            UsageRecord(json.getLong("at"), json.optString("run"), json.optString("model"),
                UsageTotals(json.optLong("in"), json.optLong("out"), json.optLong("cached"), json.optLong("reasoning"), 1),
                json.optBoolean("savings"), json.optDouble("savingsCny").takeIf(Double::isFinite))
        }.getOrNull()
    }
}

/** 用量页要的数：今天、最近 7 天每天、按模型（今天和 7 天）。 */
internal data class UsageSummary(
    val today: UsageTotals,
    val days: List<Pair<LocalDate, UsageTotals>>,
    val byModelToday: List<Pair<String, UsageTotals>>,
    val byModelWeek: List<Pair<String, UsageTotals>>,
    val savingsRuns: Int = 0,
    val pricedRuns: Int = 0,
    val estimatedSavingsCny: Double = 0.0,
)

/**
 * 17.3 用量记账（09 号方案第六期的做法）：从这一版开始，每次运行结束记一笔到
 * `filesDir/usage/yyyy-MM.jsonl`（按月分文件，不加数据库表）；同一个 runId 只记一次；之前的不补。
 * 只算手机上的对话和任务（电脑会话的用量在电脑那边）。
 */
internal object UsageLedger {
    private val monthFormat = DateTimeFormatter.ofPattern("yyyy-MM")
    private val lock = Any()
    private val recordedRuns = LinkedHashSet<String>()
    private val version = MutableStateFlow(0)
    val changes: StateFlow<Int> get() = version
    @Volatile internal var directoryOverride: File? = null

    private fun dir(context: Context): File = directoryOverride ?: File(context.applicationContext.filesDir, "usage")

    fun record(context: Context, record: UsageRecord, zone: ZoneId = ZoneId.systemDefault()) {
        if (record.usage.isEmpty && !record.savingsMode) return
        synchronized(lock) {
            if (!recordedRuns.add(record.runId)) return
            while (recordedRuns.size > 256) recordedRuns.remove(recordedRuns.first())
            runCatching {
                val folder = dir(context).apply { mkdirs() }
                val month = Instant.ofEpochMilli(record.atMs).atZone(zone).format(monthFormat)
                File(folder, "$month.jsonl").appendText(record.toJson().toString() + "\n")
            }
        }
        version.value++
    }

    /** 读最近 [days] 天的记录（最多碰两个月份文件）。坏行跳过。 */
    fun records(context: Context, nowMs: Long = System.currentTimeMillis(), days: Long = 7,
        zone: ZoneId = ZoneId.systemDefault()): List<UsageRecord> {
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val from = today.minusDays(days - 1)
        val months = listOf(from, today).map { it.format(monthFormat) }.distinct()
        val seen = HashSet<String>()
        return synchronized(lock) {
            months.flatMap { month ->
                runCatching { File(dir(context), "$month.jsonl").takeIf { it.exists() }?.readLines().orEmpty() }.getOrDefault(emptyList())
            }
        }.mapNotNull { line -> runCatching { UsageRecord.fromJson(JSONObject(line)) }.getOrNull() }
            .filter { Instant.ofEpochMilli(it.atMs).atZone(zone).toLocalDate() in from..today }
            .filter { seen.add(it.runId) }
    }

    fun summarize(records: List<UsageRecord>, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): UsageSummary {
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        fun dayOf(r: UsageRecord) = Instant.ofEpochMilli(r.atMs).atZone(zone).toLocalDate()
        val byDay = records.groupBy(::dayOf).mapValues { (_, list) -> list.fold(UsageTotals()) { a, r -> a + r.usage } }
        val days = (6 downTo 0).map { today.minusDays(it.toLong()) }.map { it to (byDay[it] ?: UsageTotals()) }
        fun byModel(list: List<UsageRecord>) = list.groupBy { it.model.ifBlank { "?" } }
            .mapValues { (_, l) -> l.fold(UsageTotals()) { a, r -> a + r.usage } }
            .toList().sortedByDescending { it.second.total }
        val economy = records.filter { it.savingsMode && dayOf(it) in today.minusDays(6)..today }
        val estimates = economy.mapNotNull { it.estimatedSavingsCny }
        return UsageSummary(byDay[today] ?: UsageTotals(), days, byModel(records.filter { dayOf(it) == today }), byModel(records),
            economy.size, estimates.size, estimates.sum())
    }

    // ---- 每日提醒线：今天的 token 超过它时提醒一次（出厂不设，0 = 关）----

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("eta_usage", Context.MODE_PRIVATE)

    fun dailyLimit(context: Context): Long = prefs(context).getLong("daily_limit_tokens", 0L)

    fun setDailyLimit(context: Context, tokens: Long) {
        prefs(context).edit().putLong("daily_limit_tokens", tokens.coerceAtLeast(0L)).apply()
        version.value++
    }

    /** 今天超过提醒线、而且今天还没提醒过：返回 true 并记下「今天提醒过了」。 */
    fun shouldAlert(context: Context, todayTotal: Long, nowMs: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val limit = dailyLimit(context)
        if (limit <= 0 || todayTotal < limit) return false
        val day = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate().toString()
        val p = prefs(context)
        if (p.getString("last_alert_day", null) == day) return false
        p.edit().putString("last_alert_day", day).apply()
        return true
    }
}

/** 「12.3 万」「4,560」这类简短写法（中文按万，其他语言按 K / M）。 */
internal fun formatTokens(value: Long, chinese: Boolean = java.util.Locale.getDefault().language == "zh"): String = when {
    chinese && value >= 10_000 -> String.format(java.util.Locale.ROOT, "%.1f 万", value / 10_000.0).replace(".0 万", " 万")
    !chinese && value >= 1_000_000 -> String.format(java.util.Locale.ROOT, "%.1fM", value / 1_000_000.0).replace(".0M", "M")
    !chinese && value >= 1_000 -> String.format(java.util.Locale.ROOT, "%.1fK", value / 1_000.0).replace(".0K", "K")
    else -> value.toString()
}
