package io.github.mangi.eta.agent.remote

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * 电脑工作台（插件 1.0.0，21 号 D12）：电脑上的定时任务、Agent Team 看板、上下文占用明细、
 * 每轮耗时账本和会话工作区里的文件。这里只放数据和解析，调用在 [DesktopBridge]。
 */

/** 电脑上的一个定时任务（桌面「自动化」页那一份）。 */
internal data class DesktopSchedule(
    val id: String,
    val title: String,
    val prompt: String,
    /** daily / weekly / every / after / at / cron / rrule */
    val kind: String,
    /** active / paused / ended */
    val status: String,
    /** 下次执行时间（ISO）；没有下次时为空。 */
    val scheduledAt: String?,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val running: Boolean = false,
    val rule: DesktopScheduleRule = DesktopScheduleRule(),
    val target: DesktopScheduleTarget = DesktopScheduleTarget("new_once"),
    val lastDelivery: DesktopScheduleDelivery? = null,
) {
    val active: Boolean get() = status == "active"
    val paused: Boolean get() = status == "paused"
    val ended: Boolean get() = status == "ended"
}

internal data class DesktopScheduleRule(
    /** `HH:mm:ss(.SSS)` */
    val time: String? = null,
    val timeZone: String? = null,
    /** 1 是周一，7 是周日。 */
    val weekdays: List<Int> = emptyList(),
    val everySeconds: Long? = null,
    val afterSeconds: Long? = null,
    val expression: String? = null,
    val rrule: String? = null,
) {
    /** 时间的 `HH:mm` 部分。 */
    val clock: String? get() = time?.takeIf { it.length >= 5 }?.substring(0, 5)
}

/** 投到哪里：`session` 已有会话；`new_once` 第一次新建、之后都投到它；`new` 每次新建。 */
internal data class DesktopScheduleTarget(
    val kind: String,
    val sessionId: String? = null,
    val cwd: String? = null,
    val agentPreset: String? = null,
)

internal data class DesktopScheduleDelivery(
    val scheduledAt: String,
    val deliveredAt: String,
    val targetSessionId: String,
    val prompt: String? = null,
)

internal data class DesktopScheduleList(
    val items: List<DesktopSchedule>,
    /** 「每次新会话」两次投递之间的最短间隔。 */
    val newSessionIntervalSeconds: Long? = null,
)

internal data class DesktopScheduleHistory(
    val records: List<DesktopScheduleDelivery>,
    val pruned: Boolean,
    val nextBefore: String?,
)

/** 手机发给电脑的执行时间。 */
internal sealed interface DesktopScheduleTiming {
    data class Daily(val time: String, val timeZone: String) : DesktopScheduleTiming
    data class Weekly(val time: String, val timeZone: String, val weekdays: List<Int>) : DesktopScheduleTiming
    data class Every(val seconds: Long) : DesktopScheduleTiming
    data class At(val at: String) : DesktopScheduleTiming
    data class Cron(val expression: String, val timeZone: String) : DesktopScheduleTiming

    fun toJson(): JsonObject = JsonObject(when (this) {
        is Daily -> mapOf("kind" to JsonPrimitive("daily"), "time" to JsonPrimitive(time), "timeZone" to JsonPrimitive(timeZone))
        is Weekly -> mapOf(
            "kind" to JsonPrimitive("weekly"), "time" to JsonPrimitive(time), "timeZone" to JsonPrimitive(timeZone),
            "weekdays" to JsonArray(weekdays.map(::JsonPrimitive)),
        )
        is Every -> mapOf("kind" to JsonPrimitive("every"), "everySeconds" to JsonPrimitive(seconds))
        is At -> mapOf("kind" to JsonPrimitive("at"), "at" to JsonPrimitive(at))
        is Cron -> mapOf("kind" to JsonPrimitive("cron"), "expression" to JsonPrimitive(expression), "timeZone" to JsonPrimitive(timeZone))
    })
}

/** Agent Team 看板：主会话开了团队后，成员认领和完成的任务。 */
internal data class DesktopTeamBoard(
    val enabled: Boolean,
    val tasks: List<DesktopTeamTask>,
    val failure: String? = null,
)

internal data class DesktopTeamTask(
    val id: String,
    val subject: String,
    val description: String,
    /** pending / in_progress / completed */
    val status: String,
    val owner: String?,
    val blockedBy: List<String>,
    val ready: Boolean,
)

/** 当前上下文里系统提示、工具定义、消息各占的 token。 */
internal data class DesktopContextBreakdown(val system: Long, val tools: Long, val messages: Long) {
    val total: Long get() = system + tools + messages
}

/** 一轮的耗时和 token（桌面「统计」页的一行）。 */
internal data class DesktopTurnLedger(
    val turn: Int,
    val seq: Long,
    val startedAt: Long,
    val endedAt: Long?,
    val prompt: String,
    val scheduled: Boolean,
    val steps: Int,
    val llmMs: Long,
    val toolMs: Long,
    val toolCalls: Int,
    val ttftMs: Long,
    val ttftSteps: Int,
    val decodeMs: Long,
    val decodeTokens: Long,
    val inputTokens: Long,
    val outputTokens: Long,
    val cacheReadTokens: Long,
    val cacheWriteTokens: Long,
    val peakContext: Long,
) {
    val wallMs: Long? get() = endedAt?.let { (it - startedAt).coerceAtLeast(0) }
    val averageTtftMs: Long? get() = if (ttftSteps > 0) ttftMs / ttftSteps else null
    val tokensPerSecond: Double? get() = if (decodeMs > 0 && decodeTokens > 0) decodeTokens * 1000.0 / decodeMs else null

    /** 缓存命中：读缓存占输入的比例。 */
    val cacheHitPercent: Int? get() = if (inputTokens > 0) (cacheReadTokens * 100 / inputTokens).toInt() else null
}

internal data class DesktopLedgerPage(val turns: List<DesktopTurnLedger>, val hasMore: Boolean, val nextBefore: Long?)

internal data class DesktopDirEntry(val name: String, val type: String, val size: Long?) {
    val directory: Boolean get() = type == "directory"
}

internal data class DesktopDirectory(val path: String, val entries: List<DesktopDirEntry>, val truncated: Boolean)

internal data class DesktopTextPage(
    val path: String,
    val text: String,
    /** 这一页从第几行开始（1 起）。 */
    val offset: Int,
    val lines: Int,
    val eof: Boolean,
    val bytes: Long?,
    val truncated: Boolean,
)

internal data class DesktopSearchMatch(val path: String, val type: String)

internal object DesktopDeskProtocol {
    fun parseScheduleList(json: JsonObject): DesktopScheduleList = DesktopScheduleList(
        items = json.array("items").orEmpty().mapNotNull { (it as? JsonObject)?.let(::parseSchedule) },
        newSessionIntervalSeconds = json.long("newSessionIntervalSeconds"),
    )

    fun parseSchedule(json: JsonObject): DesktopSchedule? {
        val rule = json["rule"] as? JsonObject
        val target = json["target"] as? JsonObject
        return DesktopSchedule(
            id = json.string("id")?.takeIf { it.isNotEmpty() } ?: return null,
            title = json.string("title").orEmpty(),
            prompt = json.string("prompt").orEmpty(),
            kind = json.string("kind").orEmpty(),
            status = json.string("status") ?: "active",
            scheduledAt = json.string("scheduledAt"),
            createdAt = json.string("createdAt"),
            updatedAt = json.string("updatedAt"),
            running = json.bool("running") == true,
            rule = DesktopScheduleRule(
                time = rule?.string("time"),
                timeZone = rule?.string("timeZone"),
                weekdays = rule?.array("weekdays").orEmpty().mapNotNull { (it as? JsonPrimitive)?.intOrNull },
                everySeconds = rule?.long("everySeconds"),
                afterSeconds = rule?.long("afterSeconds"),
                expression = rule?.string("expression"),
                rrule = rule?.string("rrule"),
            ),
            target = DesktopScheduleTarget(
                kind = target?.string("kind") ?: "new_once",
                sessionId = target?.string("sessionId"),
                cwd = target?.string("cwd"),
                agentPreset = target?.string("agentPreset"),
            ),
            lastDelivery = (json["lastDelivery"] as? JsonObject)?.let(::parseDelivery),
        )
    }

    fun parseDelivery(json: JsonObject): DesktopScheduleDelivery? = DesktopScheduleDelivery(
        scheduledAt = json.string("scheduledAt").orEmpty(),
        deliveredAt = json.string("deliveredAt").orEmpty(),
        targetSessionId = json.string("targetSessionId")?.takeIf { it.isNotEmpty() } ?: return null,
        prompt = json.string("prompt"),
    )

    fun parseHistory(json: JsonObject): DesktopScheduleHistory = DesktopScheduleHistory(
        records = json.array("records").orEmpty().mapNotNull { (it as? JsonObject)?.let(::parseDelivery) },
        pruned = json.bool("pruned") == true,
        nextBefore = json.string("nextBefore"),
    )

    /** 投影和快照里的 `team`；没有团队服务时为 null。 */
    fun parseTeam(element: JsonElement?): DesktopTeamBoard? {
        val json = element as? JsonObject ?: return null
        return DesktopTeamBoard(
            enabled = json.bool("enabled") == true,
            tasks = json.array("tasks").orEmpty().mapNotNull { item ->
                val task = item as? JsonObject ?: return@mapNotNull null
                DesktopTeamTask(
                    id = task.string("id") ?: return@mapNotNull null,
                    subject = task.string("subject").orEmpty(),
                    description = task.string("description").orEmpty(),
                    status = task.string("status") ?: "pending",
                    owner = task.string("owner"),
                    blockedBy = task.array("blockedBy").orEmpty().mapNotNull { (it as? JsonPrimitive)?.content },
                    ready = task.bool("ready") == true,
                )
            },
            failure = json.string("failure"),
        )
    }

    fun parseBreakdown(element: JsonElement?): DesktopContextBreakdown? {
        val json = element as? JsonObject ?: return null
        return DesktopContextBreakdown(json.long("system") ?: 0, json.long("tools") ?: 0, json.long("messages") ?: 0)
    }

    fun parseLedger(json: JsonObject): DesktopLedgerPage = DesktopLedgerPage(
        turns = json.array("turns").orEmpty().mapNotNull { (it as? JsonObject)?.let(::parseTurn) },
        hasMore = json.bool("hasMore") == true,
        nextBefore = json.long("nextBefore"),
    )

    fun parseTurn(json: JsonObject): DesktopTurnLedger? = DesktopTurnLedger(
        turn = json.int("turn") ?: return null,
        seq = json.long("seq") ?: return null,
        startedAt = json.long("startedAt") ?: 0,
        endedAt = json.long("endedAt"),
        prompt = json.string("prompt").orEmpty(),
        scheduled = json.bool("scheduled") == true,
        steps = json.int("steps") ?: 0,
        llmMs = json.long("llmMs") ?: 0,
        toolMs = json.long("toolMs") ?: 0,
        toolCalls = json.int("toolCalls") ?: 0,
        ttftMs = json.long("ttftMs") ?: 0,
        ttftSteps = json.int("ttftSteps") ?: 0,
        decodeMs = json.long("decodeMs") ?: 0,
        decodeTokens = json.long("decodeTokens") ?: 0,
        inputTokens = json.long("inputTokens") ?: 0,
        outputTokens = json.long("outputTokens") ?: 0,
        cacheReadTokens = json.long("cacheReadTokens") ?: 0,
        cacheWriteTokens = json.long("cacheWriteTokens") ?: 0,
        peakContext = json.long("peakContext") ?: 0,
    )

    fun parseDirectory(json: JsonObject): DesktopDirectory = DesktopDirectory(
        path = json.string("path").orEmpty(),
        entries = json.array("entries").orEmpty().mapNotNull { item ->
            val entry = item as? JsonObject ?: return@mapNotNull null
            DesktopDirEntry(entry.string("name") ?: return@mapNotNull null, entry.string("type") ?: "other", entry.long("size"))
        },
        truncated = json.bool("truncated") == true,
    )

    fun parseTextPage(json: JsonObject): DesktopTextPage = DesktopTextPage(
        path = json.string("path").orEmpty(),
        text = json.string("text").orEmpty(),
        offset = json.int("offset") ?: 1,
        lines = json.int("lines") ?: 0,
        eof = json.bool("eof") == true,
        bytes = json.long("bytes"),
        truncated = json.bool("truncated") == true,
    )

    fun parseSearch(json: JsonObject): Pair<List<DesktopSearchMatch>, Boolean> =
        json.array("matches").orEmpty().mapNotNull { item ->
            val match = item as? JsonObject ?: return@mapNotNull null
            DesktopSearchMatch(match.string("path")?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null, match.string("type") ?: "file")
        } to (json.bool("truncated") == true)

    /** 子路径：根目录是空串。 */
    fun child(directory: String, name: String): String = if (directory.isEmpty()) name else "$directory/$name"

    fun parent(path: String): String = path.substringBeforeLast('/', "")
}

private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()
