package io.github.mangi.eta.agent.remote

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/**
 * dsh-bridge 协议 v1 的客户端视图（见仓库 dsh-bridge/PROTOCOL.md）。
 *
 * 解析全部手写且容忍未知字段：桌面端插件可以先升级，旧 App 只忽略看不懂的内容。
 */
internal object DesktopBridgeProtocol {
    const val VERSION = 1

    fun parseReading(element: JsonElement?): List<DesktopReading> =
        (element as? JsonArray).orEmpty().mapNotNull { item ->
            val json = item as? JsonObject ?: return@mapNotNull null
            val id = json.string("sessionId")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            DesktopReading(id, json.bool("unread") == true, json.bool("manual") == true, json.bool("failed") == true, json.int("completedTurn") ?: 0)
        }

    fun parseItem(json: JsonObject): DesktopItem? {
        val seq = json.long("seq") ?: return null
        val time = json.long("time") ?: 0L
        return when (json.string("k")) {
            "user" -> DesktopItem.User(
                seq = seq,
                time = time,
                id = json.string("id") ?: "u$seq",
                text = json.string("text").orEmpty(),
                images = json.int("images") ?: 0,
                files = json.array("files")?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty(),
                source = json.string("source") ?: "user",
                rpcId = json.string("rpcId"),
                imageRefs = json.array("imageRefs")?.mapNotNull { it as? JsonObject }.orEmpty(),
            )
            "assistant" -> DesktopItem.Assistant(
                seq = seq,
                time = time,
                id = json.string("id") ?: "a$seq",
                turn = json.int("turn") ?: 0,
                step = json.int("step") ?: 0,
                blocks = json.array("blocks")?.mapNotNull { parseBlock(it as? JsonObject) }.orEmpty(),
                usage = (json["usage"] as? JsonObject)?.let(::parseUsage),
                interrupted = json.bool("interrupted") == true,
                model = (json["model"] as? JsonObject)?.let { m ->
                    val provider = m.string("provider"); val model = m.string("model")
                    if (provider != null && model != null) DesktopModelSelection(provider, model, null) else null
                },
                firstTokenAt = json.long("firstTokenAt"),
                imageRefs = json.array("imageRefs")?.mapNotNull { it as? JsonObject }.orEmpty(),
            )
            "tool_result" -> DesktopItem.ToolResult(
                seq = seq,
                time = time,
                callId = json.string("callId").orEmpty(),
                isError = json.bool("isError") == true,
                text = json.string("text").orEmpty(),
                truncated = json.bool("truncated") == true,
                images = json.int("images") ?: 0,
                errorReason = (json["error"] as? JsonObject)?.let { it.string("reason") ?: it.string("code") },
                // 插件 0.8.0 起：命令的退出码（null 值表示没拿到）、被信号杀掉、中间省略的字数、文件改动。
                exit = when {
                    json.containsKey("exitCode") -> DesktopExit(json.int("exitCode"), null)
                    json.string("signal") != null -> DesktopExit(null, json.string("signal"))
                    else -> null
                },
                omitted = json.int("omitted") ?: 0,
                meta = (json["meta"] as? JsonObject)?.let(::parseToolMeta),
                imageRefs = json.array("imageRefs")?.mapNotNull { it as? JsonObject }.orEmpty(),
            )
            "turn_start" -> DesktopItem.TurnStart(seq, time, json.int("turn") ?: 0)
            "step_start" -> DesktopItem.StepStart(seq, time, json.int("turn") ?: 0, json.int("step") ?: 0)
            "tool_call" -> DesktopItem.ToolCall(seq, time, json.string("callId").orEmpty(), json.string("name").orEmpty())
            "trigger" -> DesktopItem.Trigger(
                seq = seq,
                time = time,
                id = json.string("id") ?: "t$seq",
                kind = json.string("kind").orEmpty(),
                text = json.string("text").orEmpty(),
                summary = json.string("summary"),
                stopReason = json.string("stopReason"),
                sender = json.string("sender"),
                form = json.string("form"),
                name = json.string("name"),
            )
            "turn_end" -> DesktopItem.TurnEnd(
                seq = seq,
                time = time,
                turn = json.int("turn") ?: 0,
                reason = json.string("reason") ?: "unknown",
                message = json.string("message")?.let(::safeDesktopError),
                cause = json.string("cause"),
            )
            "notice" -> DesktopItem.Notice(seq, time, json.string("code").orEmpty(), json.string("text").orEmpty(),
                id = json.string("id"), kind = json.string("kind"))
            "title" -> DesktopItem.Title(seq, time, json.string("title").orEmpty())
            "changes" -> json.int("turn")?.let { DesktopItem.Changes(seq, time, it) }
            "workflow" -> json.string("runId")?.takeIf { it.isNotEmpty() }?.let { runId ->
                DesktopItem.Workflow(
                    seq = seq,
                    time = time,
                    op = json.string("op").orEmpty(),
                    runId = runId,
                    name = json.string("name"),
                    member = json.int("member") ?: 0,
                    label = json.string("label"),
                    phase = json.string("phase"), // 保留空字符串：缺省与 "" 是两个阶段

                    childId = json.string("childId"),
                    outcome = json.string("outcome"),
                    stopReason = json.string("stopReason"),
                )
            }
            else -> null
        }
    }

    private fun parseBlock(json: JsonObject?): DesktopBlock? {
        json ?: return null
        return when (json.string("type")) {
            "reasoning" -> DesktopBlock.Reasoning(json.string("text").orEmpty())
            "text" -> DesktopBlock.Text(json.string("text").orEmpty())
            "tool" -> DesktopBlock.Tool(
                id = json.string("id").orEmpty(),
                name = json.string("name").orEmpty(),
                args = json.string("args").orEmpty(),
                summary = json["summary"] as? JsonObject,
            )
            else -> null
        }
    }

    private fun parseToolMeta(json: JsonObject): DesktopToolMeta = DesktopToolMeta(
        path = json.string("path"),
        operation = json.string("operation"),
        stopped = json.bool("stopped") == true,
        diffs = json.array("diffs")?.mapNotNull { element ->
            val diff = element as? JsonObject ?: return@mapNotNull null
            val path = diff.string("path") ?: return@mapNotNull null
            DesktopHunk(path, diff.string("oldText"), diff.string("newText").orEmpty(), diff.bool("truncated") == true)
        }.orEmpty(),
        diffsTruncated = json.bool("diffsTruncated") == true,
        sources = json.array("sources")?.mapNotNull { element ->
            val source = element as? JsonObject ?: return@mapNotNull null
            source.string("url")?.let { DesktopWebSource(it, source.string("title")) }
        }.orEmpty(),
    )

    /** `changes.summary` 的结果；`available` 为假（电脑上的会话已关闭）时返回空。 */
    fun parseChangesSummary(json: JsonObject): DesktopChangesSummary? {
        if (json.bool("available") != true) return null
        val files = json.array("files")?.mapNotNull { element ->
            val file = element as? JsonObject ?: return@mapNotNull null
            val path = file.string("path") ?: return@mapNotNull null
            DesktopChangedFile(
                path = path,
                display = file.string("display") ?: path,
                added = file.int("added") ?: 0,
                deleted = file.int("deleted") ?: 0,
                binary = file.bool("binary") == true,
                oversized = file.bool("oversized") == true,
            )
        }.orEmpty()
        return DesktopChangesSummary(
            total = json.int("total") ?: files.size,
            added = json.int("added") ?: files.sumOf { it.added },
            deleted = json.int("deleted") ?: files.sumOf { it.deleted },
            files = files,
        )
    }

    /** `changes.diff` 的结果：文本文件的统一 diff 段，或二进制 / 过大的说明。 */
    fun parseFileDiff(json: JsonObject): DesktopFileDiff? {
        if (json.bool("available") != true) return null
        return DesktopFileDiff(
            kind = json.string("kind") ?: "text",
            display = json.string("display") ?: json.string("path").orEmpty(),
            created = json.bool("before") == false,
            deleted = json.bool("after") == false,
            coarse = json.bool("coarse") == true,
            truncated = json.bool("truncated") == true,
            hunks = json.array("hunks")?.mapNotNull { element ->
                val hunk = element as? JsonObject ?: return@mapNotNull null
                DesktopDiffHunk(
                    oldStart = hunk.int("oldStart") ?: 1,
                    newStart = hunk.int("newStart") ?: 1,
                    lines = hunk.array("lines")?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty(),
                )
            }.orEmpty(),
        )
    }

    /** 投影里的推荐卡（插件 0.8.0 起的 `cards`）。 */
    /** 会话当前的权限预设（投影 `permission`，插件 0.9.0 起）；电脑没有权限服务时为空。 */
    fun parsePermission(element: JsonElement?): String? = (element as? JsonObject)?.string("currentValue")

    fun parsePermissionCatalog(json: JsonObject): DesktopPermissionCatalog = DesktopPermissionCatalog(
        options = (json["options"] as? JsonArray)?.mapNotNull { entry ->
            val option = entry as? JsonObject ?: return@mapNotNull null
            val value = option.string("value") ?: return@mapNotNull null
            DesktopPermissionOption(value, option.string("name") ?: value, option.string("description"))
        }.orEmpty(),
        defaultPreset = json.string("defaultPreset"),
    )

    fun parsePlan(element: JsonElement?): DesktopPlanState? {
        val json = element as? JsonObject ?: return null
        return DesktopPlanState(active = json.bool("active") == true, pending = json.bool("pending") == true)
    }

    fun parseGoal(element: JsonElement?): DesktopGoal? {
        val json = element as? JsonObject ?: return null
        return DesktopGoal(
            id = json.string("id") ?: return null,
            revision = json.long("revision") ?: 0,
            objective = json.string("objective") ?: return null,
            phase = json.string("phase") ?: "active",
            blockedReason = json.string("blockedReason"),
            maxRounds = json.int("maxRounds") ?: 0,
            rounds = json.int("rounds") ?: 0,
        )
    }

    fun parseJobs(element: JsonElement?): List<DesktopJob> =
        (element as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(::parseJob) }.orEmpty()

    fun parseJob(json: JsonObject): DesktopJob? = DesktopJob(
        id = json.string("id") ?: return null,
        kind = json.string("kind").orEmpty(),
        label = json.string("label") ?: json.string("id")!!,
        status = json.string("status") ?: "running",
        progress = json.string("progress"),
        detail = json.string("detail"),
        exitCode = json.int("exitCode"),
        startedAt = json.long("startedAt") ?: 0,
        finishedAt = json.long("finishedAt"),
        outputBytes = json.long("outputBytes") ?: 0,
    )

    fun parseJobOutput(json: JsonObject): DesktopJobOutput = DesktopJobOutput(
        text = json.string("text").orEmpty(),
        next = json.long("next") ?: 0,
        gap = json.bool("gap") == true,
        job = (json["job"] as? JsonObject)?.let(::parseJob),
    )

    fun parsePresets(json: JsonObject): List<DesktopAgentPreset> =
        (json["presets"] as? JsonArray)?.mapNotNull { entry ->
            val row = entry as? JsonObject ?: return@mapNotNull null
            val id = row.string("id") ?: return@mapNotNull null
            DesktopAgentPreset(id, row.string("name") ?: id, row.string("description"), row.bool("isDefault") == true, row.string("broken"))
        }.orEmpty()

    fun parseCards(element: JsonElement?): List<DesktopActionCard> =
        (element as? JsonArray)?.mapNotNull { entry ->
            val card = entry as? JsonObject ?: return@mapNotNull null
            val id = card.string("cardId") ?: return@mapNotNull null
            DesktopActionCard(
                cardId = id,
                turn = card.int("turn"),
                action = card.string("action").orEmpty(),
                title = card.string("title").orEmpty(),
                brief = card.string("brief").orEmpty(),
                phase = card.string("phase"),
            )
        }.orEmpty()

    private fun parseUsage(json: JsonObject) = DesktopUsage(
        input = json.int("input"),
        output = json.int("output"),
        total = json.int("total"),
        cacheRead = json.int("cacheRead"),
        reasoning = json.int("reasoning"),
        cacheWrite = json.int("cacheWrite"),
    )

    fun parseItems(element: JsonElement?): List<DesktopItem> =
        (element as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(::parseItem) }.orEmpty()

    fun parseSessionRow(json: JsonObject): DesktopSessionRow? {
        val id = json.string("id") ?: return null
        return DesktopSessionRow(
            id = id,
            title = json.string("title"),
            updatedAt = json.long("updatedAt") ?: 0L,
            running = json.bool("running") == true,
            blank = json.bool("blank") == true,
            live = json.bool("live") == true,
            cwd = json.string("cwd"),
            parentId = json.string("parentId"),
            subagent = json.bool("subagent") == true,
            workspaceId = json.string("workspaceId"),
            pinned = json.bool("pinned") == true,
            archived = json.bool("archived") == true,
            subagentsRunning = json.int("subagentsRunning") ?: 0,
        )
    }

    fun parseServerInfo(json: JsonObject): DesktopServerInfo {
        val dsh = json["dsh"] as? JsonObject
        return DesktopServerInfo(
            version = json.string("version"),
            runtime = json.string("runtime"),
            host = json.string("host"),
            features = json.array("features")?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }?.toSet().orEmpty(),
            dshVersion = dsh?.string("version"),
            dshApi = dsh?.array("api")?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }?.toSet(),
            tunnel = (json["tunnel"] as? JsonObject)?.let(::parseTunnel),
        )
    }

    fun parseTunnel(json: JsonObject): DesktopTunnel? =
        json.string("state")?.let { DesktopTunnel(it, json.string("message")?.let(::safeDesktopError)) }

    fun parseQuestion(json: JsonObject): DesktopQuestion? {
        val id = json.string("id") ?: return null
        val items = parseQuestionItems(json["questions"])
        if (items.isEmpty()) return null
        return DesktopQuestion(
            id = id,
            sessionId = json.string("sessionId").orEmpty(),
            callId = json.string("callId"),
            timed = json.bool("timed") == true,
            createdAt = json.long("createdAt") ?: 0L,
            items = items,
        )
    }

    fun parseQuestionItems(element: JsonElement?): List<DesktopQuestionItem> =
        (element as? JsonArray)?.mapNotNull { entry ->
            val json = entry as? JsonObject ?: return@mapNotNull null
            val id = json.string("id") ?: return@mapNotNull null
            DesktopQuestionItem(
                id = id,
                question = json.string("question").orEmpty(),
                detail = json.string("detail"),
                header = json.string("header"),
                options = json.array("options")?.mapNotNull { option ->
                    val o = option as? JsonObject ?: return@mapNotNull null
                    o.string("label")?.let { DesktopQuestionOption(it, o.string("description")) }
                }.orEmpty(),
                multiSelect = json.bool("multiSelect") == true,
                intent = (json["intent"] as? JsonObject)?.let { intent ->
                    intent.string("kind")?.let { kind ->
                        DesktopQuestionIntent(kind, intent.string("approve"), intent.string("reject"), intent.string("always"))
                    }
                },
            )
        }.orEmpty()

    /** `questions` 投影：仍可回答的限时提问（`continued` 表示前台等待已结束，回答会作为新消息送达）。 */
    fun parsePendingQuestions(element: JsonElement?): List<DesktopPendingQuestion> =
        ((element as? JsonObject)?.get("active") as? JsonArray)?.mapNotNull { entry ->
            val json = entry as? JsonObject ?: return@mapNotNull null
            val callId = json.string("callId") ?: return@mapNotNull null
            val items = parseQuestionItems(json["questions"])
            if (items.isEmpty()) null else DesktopPendingQuestion(callId, json.string("state") == "continued", items)
        }.orEmpty()

    fun parseTurn(json: JsonObject): DesktopTurnEvent? {
        val sessionId = json.string("sessionId") ?: return null
        return DesktopTurnEvent(
            sessionId = sessionId,
            turn = json.int("turn") ?: 0,
            reason = json.string("reason") ?: "completed",
            message = json.string("message")?.let(::safeDesktopError),
            text = json.string("text").orEmpty(),
            time = json.long("time") ?: System.currentTimeMillis(),
            subagentsRunning = json.int("subagentsRunning") ?: 0,
        )
    }

    fun answersJson(answers: List<DesktopQuestionAnswer>): JsonArray = buildJsonArray {
        for (answer in answers) {
            add(buildJsonObject {
                put("id", answer.id)
                put("selected", buildJsonArray { answer.selected.forEach { add(JsonPrimitive(it)) } })
                answer.custom?.takeIf { it.isNotBlank() }?.let { put("custom", it) }
            })
        }
    }

    fun parseWorkspace(json: JsonObject): DesktopWorkspace? {
        val id = json.string("id") ?: return null
        return DesktopWorkspace(id, json.string("title") ?: json.string("path").orEmpty(), json.string("path").orEmpty())
    }

    fun parseApproval(json: JsonObject): DesktopApproval? {
        val id = json.string("id") ?: return null
        val display = json["displayReason"] as? JsonObject
        return DesktopApproval(
            id = id,
            sessionId = json.string("sessionId").orEmpty(),
            toolName = json.string("toolName").orEmpty(),
            callId = json.string("callId"),
            reason = display?.string("zh") ?: display?.string("en") ?: json.string("reason"),
            createdAt = json.long("createdAt") ?: 0L,
        )
    }

    fun parseQueue(element: JsonElement?): List<DesktopQueueItem> =
        (element as? JsonArray)?.mapNotNull { entry ->
            val json = entry as? JsonObject ?: return@mapNotNull null
            DesktopQueueItem(
                id = json.string("id") ?: return@mapNotNull null,
                text = json.string("text").orEmpty(),
                steering = json.string("placement") == "steering",
                rpcId = json.string("rpcId"),
            )
        }.orEmpty()

    /** `modelSelection` 投影：`{ lastUsed, next }`，取下一步将使用的选择。 */
    fun parseModelSelection(element: JsonElement?): DesktopModelSelection? {
        val json = element as? JsonObject ?: return null
        val pick = (json["next"] as? JsonObject) ?: (json["lastUsed"] as? JsonObject) ?: json
        val provider = pick.string("provider") ?: return null
        val model = pick.string("model") ?: return null
        return DesktopModelSelection(provider, model, pick.string("reasoningEffort"))
    }

    fun parseLive(element: JsonElement?): DesktopLiveAttempt? {
        val json = element as? JsonObject ?: return null
        val attemptId = json.string("attemptId") ?: return null
        val blocks = json.array("blocks")?.mapNotNull { parseLiveBlock(it as? JsonObject) }.orEmpty()
        return DesktopLiveAttempt(attemptId, blocks, json.int("turn"), json.int("step"))
    }

    fun parseLiveBlock(json: JsonObject?): DesktopLiveBlock? {
        json ?: return null
        return DesktopLiveBlock(
            index = json.int("index") ?: return null,
            kind = json.string("kind") ?: "text",
            text = json.string("text").orEmpty(),
            toolId = json.string("id"),
            toolName = json.string("name"),
        )
    }

    fun parseStats(element: JsonElement?): DesktopSessionStats? {
        val json = element as? JsonObject ?: return null
        return DesktopSessionStats(
            turns = json.int("turns") ?: 0,
            steps = json.int("steps") ?: 0,
            llmMs = json.long("llmMs") ?: 0,
            toolMs = json.long("toolMs") ?: 0,
            ttftMs = json.long("ttftMs") ?: 0,
            ttftSteps = json.int("ttftSteps") ?: 0,
            decodeMs = json.long("decodeMs") ?: 0,
            decodeTokens = json.long("decodeTokens") ?: 0,
        )
    }

    fun parseTokenTotals(element: JsonElement?): DesktopTokenTotals? {
        val json = element as? JsonObject ?: return null
        return DesktopTokenTotals(
            uncachedInput = json.long("uncachedInputTokens") ?: 0,
            output = json.long("outputTokens") ?: 0,
            cacheRead = json.long("cacheReadTokens") ?: 0,
            cacheWrite = json.long("cacheWriteTokens") ?: 0,
        )
    }

    fun parsePressure(element: JsonElement?): DesktopContextPressure? {
        val json = element as? JsonObject ?: return null
        return DesktopContextPressure(json.long("pressureTokens"), json.long("projectedTokens"), json.long("contextWindow"))
    }

    fun parseTiming(element: JsonElement?): DesktopSubagentTiming? {
        val json = element as? JsonObject ?: return null
        val active = json["active"] as? JsonObject
        return DesktopSubagentTiming(
            settledMs = json.long("settledMs") ?: 0,
            activeSince = active?.long("since"),
            activeThrough = active?.long("through"),
            lastTurnCompleted = json.bool("lastTurnCompleted"),
        )
    }

    fun parseSubagentEntries(element: JsonElement?): List<DesktopSubagent> =
        (element as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(::parseSubagent) }.orEmpty()

    fun parseSubagent(json: JsonObject): DesktopSubagent? {
        val id = json.string("id") ?: return null
        return DesktopSubagent(
            id = id,
            mode = json.string("mode") ?: "unknown",
            label = json.string("label"),
            name = json.string("name"),
            createdAt = json.long("createdAt") ?: 0,
            title = json.string("title"),
            usage = parseTokenTotals(json["usage"]),
            timing = parseTiming(json["timing"]),
            running = json.bool("running") == true,
        )
    }

    fun parseCatalog(json: JsonObject): DesktopModelCatalog {
        val default = (json["default"] as? JsonObject)?.let { d ->
            val provider = d.string("provider")
            val model = d.string("model")
            if (provider != null && model != null) DesktopModelSelection(provider, model, d.string("reasoningEffort")) else null
        }
        val groups = json.array("groups")?.mapNotNull { entry ->
            val group = entry as? JsonObject ?: return@mapNotNull null
            val groupId = group.string("id") ?: return@mapNotNull null
            DesktopModelGroup(
                id = groupId,
                name = group.string("name") ?: groupId,
                models = group.array("models")?.mapNotNull { modelEntry ->
                    val model = modelEntry as? JsonObject ?: return@mapNotNull null
                    val reasoning = model["reasoning"] as? JsonObject
                    DesktopModel(
                        id = model.string("id") ?: return@mapNotNull null,
                        name = model.string("name") ?: model.string("id").orEmpty(),
                        efforts = reasoning?.array("efforts")?.mapNotNull { (it as? JsonObject)?.string("id") }.orEmpty(),
                        defaultEffort = reasoning?.string("defaultEffort"),
                    )
                }.orEmpty(),
            )
        }.orEmpty()
        return DesktopModelCatalog(default, groups)
    }
}

internal sealed interface DesktopItem {
    val seq: Long
    val time: Long

    data class User(
        override val seq: Long,
        override val time: Long,
        val id: String,
        val text: String,
        val images: Int,
        val files: List<String>,
        val source: String,
        val rpcId: String?,
        /** 电脑上存好的图片附件引用（插件 0.5.0 起），手机按需取图预览。 */
        val imageRefs: List<JsonObject> = emptyList(),
    ) : DesktopItem

    data class Assistant(
        override val seq: Long,
        override val time: Long,
        val id: String,
        val turn: Int,
        val step: Int,
        val blocks: List<DesktopBlock>,
        val usage: DesktopUsage?,
        val interrupted: Boolean,
        val model: DesktopModelSelection? = null,
        val firstTokenAt: Long? = null,
        /** 回答里的图片附件引用（插件 0.9.0 起；现在的模型还不会输出图片，留作兼容）。 */
        val imageRefs: List<JsonObject> = emptyList(),
    ) : DesktopItem

    data class ToolResult(
        override val seq: Long,
        override val time: Long,
        val callId: String,
        val isError: Boolean,
        val text: String,
        val truncated: Boolean,
        val images: Int,
        val errorReason: String?,
        /** 命令行工具的结束状态；插件旧或结果里没有标记时为空（命令行工具没有标记即退出码 0）。 */
        val exit: DesktopExit? = null,
        /** 中间省略的字数（插件 0.8.0 起保留开头和结尾）；0 表示没省略或插件旧。 */
        val omitted: Int = 0,
        val meta: DesktopToolMeta? = null,
        /** 工具返回的图片附件引用（插件 0.9.0 起，最多 6 张），手机按需取图预览。 */
        val imageRefs: List<JsonObject> = emptyList(),
    ) : DesktopItem

    data class TurnStart(override val seq: Long, override val time: Long, val turn: Int) : DesktopItem

    data class StepStart(override val seq: Long, override val time: Long, val turn: Int, val step: Int) : DesktopItem

    data class ToolCall(override val seq: Long, override val time: Long, val callId: String, val name: String) : DesktopItem

    /** 运行时触发的输入（子代理结束、定时任务、团队消息等），不是用户本人发的。 */
    data class Trigger(
        override val seq: Long,
        override val time: Long,
        val id: String,
        val kind: String,
        val text: String,
        val summary: String?,
        val stopReason: String?,
        val sender: String?,
        /** 注入内容的形式（instructions / catalog / snapshot / notice / relay / recall）。 */
        val form: String? = null,
        /** 桌面版这一行写的名字：技能名、改动的说明文件、引用的会话。 */
        val name: String? = null,
    ) : DesktopItem

    /** 一轮结束后电脑统计的改动文件（摘要留在电脑上，用 `changes.summary` 按这条的序号取）。 */
    data class Changes(override val seq: Long, override val time: Long, val turn: Int) : DesktopItem

    data class TurnEnd(
        override val seq: Long,
        override val time: Long,
        val turn: Int,
        val reason: String,
        val message: String?,
        val cause: String?,
    ) : DesktopItem

    /** 提示行：模型重试、上下文压缩、斜杠命令（`command` 是命令行，`command_done` 是结果，[id] 把两条配成一对）。 */
    data class Notice(
        override val seq: Long,
        override val time: Long,
        val code: String,
        val text: String,
        val id: String? = null,
        val kind: String? = null,
    ) : DesktopItem

    data class Title(override val seq: Long, override val time: Long, val title: String) : DesktopItem

    /**
     * 「运行工作流」的一步进度（插件 0.7.1 起）：[op] 是 `run-start` / `agent-start` / `agent-end` / `run-end`。
     * 同一 [runId] 的几条在界面上合成一个节点；[member] 是成员序号，[phase] 为 null 与 "" 是不同阶段。
     */
    data class Workflow(
        override val seq: Long,
        override val time: Long,
        val op: String,
        val runId: String,
        val name: String? = null,
        val member: Int = 0,
        val label: String? = null,
        val phase: String? = null,
        val childId: String? = null,
        val outcome: String? = null,
        val stopReason: String? = null,
    ) : DesktopItem
}

internal sealed interface DesktopBlock {
    data class Reasoning(val text: String) : DesktopBlock
    data class Text(val text: String) : DesktopBlock
    /** [summary] 是插件在截断参数前抽出的短字段（路径、命令、说明、待办等），插件 0.8.0 起有。 */
    data class Tool(val id: String, val name: String, val args: String, val summary: JsonObject? = null) : DesktopBlock
}

/** 命令的结束状态：[code] 为空且 [signal] 为空表示退出码没拿到。 */
internal data class DesktopExit(val code: Int?, val signal: String?)

/** 一段改动：[oldText] 为空表示纯新增；两边都带三行上下文。 */
internal data class DesktopHunk(val path: String, val oldText: String?, val newText: String, val truncated: Boolean = false)

internal data class DesktopWebSource(val url: String, val title: String?)

/** DSH 随工具结果存下的展示信息。 */
internal data class DesktopToolMeta(
    val path: String? = null,
    val operation: String? = null,
    val stopped: Boolean = false,
    val diffs: List<DesktopHunk> = emptyList(),
    val diffsTruncated: Boolean = false,
    val sources: List<DesktopWebSource> = emptyList(),
)

internal data class DesktopChangedFile(
    val path: String,
    val display: String,
    val added: Int,
    val deleted: Int,
    val binary: Boolean = false,
    val oversized: Boolean = false,
)

internal data class DesktopChangesSummary(val total: Int, val added: Int, val deleted: Int, val files: List<DesktopChangedFile>)

/** 一段统一 diff：每行带 `+` / `-` / 空格前缀。 */
internal data class DesktopDiffHunk(val oldStart: Int, val newStart: Int, val lines: List<String>)

internal data class DesktopFileDiff(
    val kind: String,
    val display: String,
    val created: Boolean,
    val deleted: Boolean,
    val coarse: Boolean,
    val truncated: Boolean,
    val hunks: List<DesktopDiffHunk>,
)

/** 回答末尾的推荐卡：[phase] 是最近一次决定（已忽略、已启用…），没处理过为空。 */
internal data class DesktopActionCard(
    val cardId: String,
    val turn: Int?,
    val action: String,
    val title: String,
    val brief: String,
    val phase: String?,
)

internal data class DesktopCardResult(val status: String, val reason: String?, val phase: String?)

/** 一个可选的权限预设（电脑的进程级目录）。 */
internal data class DesktopPermissionOption(val value: String, val name: String, val description: String?)

internal data class DesktopPermissionCatalog(val options: List<DesktopPermissionOption>, val defaultPreset: String?)

/** 计划模式：[pending] 表示已申请、从下一步起生效。 */
internal data class DesktopPlanState(val active: Boolean, val pending: Boolean)

/** 会话目标：内容、阶段（active / paused / blocked / complete）和已用轮数。 */
internal data class DesktopGoal(
    val id: String,
    val revision: Long,
    val objective: String,
    val phase: String,
    val blockedReason: String?,
    val maxRounds: Int,
    val rounds: Int,
) {
    val active: Boolean get() = phase == "active"
    val paused: Boolean get() = phase == "paused" || phase == "blocked"
    val complete: Boolean get() = phase == "complete"
}

/** 电脑上的一个后台任务（开发服务器、长命令、工作流等）。 */
internal data class DesktopJob(
    val id: String,
    val kind: String,
    val label: String,
    val status: String,
    val progress: String?,
    val detail: String?,
    val exitCode: Int?,
    val startedAt: Long,
    val finishedAt: Long?,
    val outputBytes: Long,
) {
    val live: Boolean get() = status == "running" || status == "stopping"
}

internal data class DesktopJobOutput(val text: String, val next: Long, val gap: Boolean, val job: DesktopJob?)

/** 新建会话时可选的 Agent 预设。 */
internal data class DesktopAgentPreset(
    val id: String,
    val name: String,
    val description: String?,
    val isDefault: Boolean,
    val broken: String?,
)

internal data class DesktopUsage(
    val input: Int?,
    val output: Int?,
    val total: Int?,
    val cacheRead: Int?,
    val reasoning: Int?,
    val cacheWrite: Int? = null,
)

/** 整个会话的累计 token（DSH `tokenUsage` 投影）。 */
internal data class DesktopTokenTotals(val uncachedInput: Long, val output: Long, val cacheRead: Long, val cacheWrite: Long) {
    val promptSide: Long get() = uncachedInput + cacheRead + cacheWrite
    val total: Long get() = promptSide + output

    /** 与桌面一致：缓存读取 ÷ 全部输入侧 token，没有输入时为 null。 */
    val cacheHitPercent: Int? get() = if (promptSide <= 0) null else ((cacheRead * 100.0) / promptSide).let { kotlin.math.round(it).toInt() }
}

/** DSH `sessionStats` 投影：整段日志的轮次、步数与耗时。 */
internal data class DesktopSessionStats(
    val turns: Int,
    val steps: Int,
    val llmMs: Long,
    val toolMs: Long,
    val ttftMs: Long,
    val ttftSteps: Int,
    val decodeMs: Long,
    val decodeTokens: Long,
) {
    val averageTtftMs: Long? get() = if (ttftSteps > 0) ttftMs / ttftSteps else null
    val tokensPerSecond: Double? get() = if (decodeMs > 0 && decodeTokens > 0) decodeTokens * 1000.0 / decodeMs else null
}

internal data class DesktopContextPressure(val pressureTokens: Long?, val projectedTokens: Long?, val contextWindow: Long?)

internal data class DesktopSubagentTiming(
    val settledMs: Long,
    val activeSince: Long?,
    val activeThrough: Long?,
    val lastTurnCompleted: Boolean?,
)

/** 主会话下的一个子代理（目录条目，附带状态、用量与耗时）。 */
internal data class DesktopSubagent(
    val id: String,
    val mode: String,
    val label: String?,
    val name: String?,
    val createdAt: Long,
    val title: String? = null,
    val usage: DesktopTokenTotals? = null,
    val timing: DesktopSubagentTiming? = null,
    val running: Boolean = false,
) {
    val displayTitle: String get() = label?.takeIf { it.isNotBlank() } ?: title?.takeIf { it.isNotBlank() } ?: name ?: id
    val continuable: Boolean get() = mode == "continuable"
    val openable: Boolean get() = mode != "external"
}

internal data class DesktopSessionRow(
    val id: String,
    val title: String?,
    val updatedAt: Long,
    val running: Boolean,
    val blank: Boolean,
    val live: Boolean,
    val cwd: String?,
    val parentId: String?,
    val subagent: Boolean,
    val workspaceId: String?,
    val pinned: Boolean,
    val archived: Boolean = false,
    /** 还在干活的直属子代理数（插件 1.1.0 起）：父会话这一轮已结束、子代理在后台跑时不为 0。 */
    val subagentsRunning: Int = 0,
) {
    /** 会话自己在跑，或者还有子代理在跑：列表转圈、电脑任务计数、完成提醒都按它算（和电脑上一致）。 */
    val busy: Boolean get() = running || subagentsRunning > 0
}

/** 插件自报的信息：版本、运行在桌面版（desktop）还是独立 dsh 进程（node）。 */
/** 电脑共享的一条已读记录（插件 0.9.0 + DSH 0.2.3 起，和桌面侧栏的未读标记是同一份）。 */
internal data class DesktopReading(
    val sessionId: String,
    val unread: Boolean,
    /** 手动标的未读：打开会话才清掉，跑完一轮不算看过。 */
    val manual: Boolean,
    val failed: Boolean,
    val completedTurn: Int,
)

internal data class DesktopServerInfo(
    val version: String?,
    val runtime: String?,
    val host: String?,
    val features: Set<String>,
    /** 电脑上 DSH 的版本；插件读不到时为空。 */
    val dshVersion: String? = null,
    /** DSH 提供的会话接口；空表示插件太旧，没有上报。 */
    val dshApi: Set<String>? = null,
    /** 插件管理的 frpc 通道状态（插件 0.5.0 起）。 */
    val tunnel: DesktopTunnel? = null,
) {
    /** 插件是否支持某项能力；老插件不报能力列表时按不支持处理。 */
    fun supports(feature: String): Boolean = feature in features
}

internal data class DesktopQuestionOption(val label: String, val description: String?)

/** 提问的呈现意图：`plan-review` 是计划审阅，`approval` 是授权；其余按普通选择题显示。 */
internal data class DesktopQuestionIntent(val kind: String, val approve: String?, val reject: String?, val always: String?)

internal data class DesktopQuestionItem(
    val id: String,
    val question: String,
    val detail: String?,
    val header: String?,
    val options: List<DesktopQuestionOption>,
    val multiSelect: Boolean,
    val intent: DesktopQuestionIntent?,
) {
    val isPlanReview: Boolean get() = intent?.kind == "plan-review"
}

/** Agent 正在等待回答的一次提问（一批问题），手机和桌面先答者生效。 */
internal data class DesktopQuestion(
    val id: String,
    val sessionId: String,
    val callId: String?,
    val timed: Boolean,
    val createdAt: Long,
    val items: List<DesktopQuestionItem>,
) {
    val isPlanReview: Boolean get() = items.any { it.isPlanReview }
}

/** 投影里仍可回答的限时提问；[continued] 时只能经 `question.reply` 回答。 */
internal data class DesktopPendingQuestion(val callId: String, val continued: Boolean, val items: List<DesktopQuestionItem>)

internal data class DesktopQuestionAnswer(val id: String, val selected: List<String>, val custom: String? = null)

/** 任一会话的一轮结束（插件全局推送），用于完成提醒。 */
internal data class DesktopTurnEvent(
    val sessionId: String,
    val turn: Int,
    val reason: String,
    val message: String?,
    val text: String,
    val time: Long,
    /** 这一轮结束时还在后台跑的子代理数：不为 0 时任务还没完，手机不提示「已完成」。 */
    val subagentsRunning: Int = 0,
)

internal data class DesktopWorkspace(val id: String, val title: String, val path: String)

internal data class DesktopApproval(
    val id: String,
    val sessionId: String,
    val toolName: String,
    val callId: String?,
    val reason: String?,
    val createdAt: Long,
)

internal data class DesktopQueueItem(val id: String, val text: String, val steering: Boolean, val rpcId: String? = null)

/** 一条正从插队队列交接到记录里的消息，以及它离开队列的时间。 */
internal data class DesktopHandoff(val item: DesktopQueueItem, val at: Long)

/** 手机刚发出、桌面还没确认的消息；[queued] 表示发送时会话正在运行，会进入待处理队列。 */
internal data class DesktopEcho(
    val requestId: String,
    val text: String,
    val queued: Boolean,
    /** 刚发出的图片（data URL），落定前先用本地图预览。 */
    val images: List<String> = emptyList(),
)

/** 插件里 frpc 通道的状态：absent / starting / connected / error / stopped。 */
internal data class DesktopTunnel(val state: String, val message: String?)

/** 手机要发给电脑的一个文件：名字和原始字节的 base64。 */
internal data class DesktopFile(val name: String, val base64: String)

internal data class DesktopModelSelection(val provider: String, val model: String, val reasoningEffort: String?)

internal data class DesktopLiveBlock(
    val index: Int,
    val kind: String,
    val text: String,
    val toolId: String? = null,
    val toolName: String? = null,
)

internal data class DesktopLiveAttempt(
    val attemptId: String,
    val blocks: List<DesktopLiveBlock>,
    val turn: Int? = null,
    val step: Int? = null,
) {
    /** 追加一批增量；同 index 的文本拼接，工具名与 id 以首次出现为准。 */
    fun append(deltas: List<DesktopLiveBlock>): DesktopLiveAttempt {
        if (deltas.isEmpty()) return this
        val byIndex = blocks.associateByTo(LinkedHashMap()) { it.index }
        for (delta in deltas) {
            val existing = byIndex[delta.index]
            byIndex[delta.index] = if (existing == null) {
                delta
            } else {
                existing.copy(
                    text = existing.text + delta.text,
                    toolId = existing.toolId ?: delta.toolId,
                    toolName = existing.toolName ?: delta.toolName,
                )
            }
        }
        return copy(blocks = byIndex.values.sortedBy { it.index })
    }
}

internal data class DesktopModel(val id: String, val name: String, val efforts: List<String>, val defaultEffort: String?)

internal data class DesktopModelGroup(val id: String, val name: String, val models: List<DesktopModel>)

internal data class DesktopModelCatalog(val default: DesktopModelSelection?, val groups: List<DesktopModelGroup>) {
    fun find(provider: String, model: String): DesktopModel? =
        groups.firstOrNull { it.id == provider }?.models?.firstOrNull { it.id == model }
}

internal fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull && it.isString }?.content

internal fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.let { it.longOrNull ?: it.doubleOrNull?.toLong() }

internal fun JsonObject.int(key: String): Int? = long(key)?.toInt()

internal fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

internal fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray

/** 电脑会话可用的斜杠命令（桌面输入框里的同一份列表）。 */
internal data class DesktopCommand(val name: String, val description: String, val hint: String? = null)

/** 一次斜杠命令的结果。 */
internal data class DesktopCommandResult(val success: Boolean, val text: String?)

/** Older plugins could stringify an absent create result as "undefined" or "null". */
internal fun desktopCreatedSessionId(value: JsonElement): String? =
    (value as? JsonObject)?.string("sessionId")?.takeIf {
        it.isNotBlank() && it != "undefined" && it != "null"
    }


internal data class DesktopCreatedSession(val sessionId: String, val workspaceMoved: Boolean = false)

private val legacyWorkspaceCreated = Regex(
    """^session "([A-Za-z0-9_-]{1,160})" was (?:created|forked) but could not attach to workspace "[^"\r\n]+":""",
)

internal fun desktopLegacyWorkspaceCreatedSessionId(code: String, message: String): String? {
    if (code != DESKTOP_WORKSPACE_ATTACH_FAILED) return null
    val id = legacyWorkspaceCreated.find(message)?.groupValues?.get(1) ?: return null
    return id.takeUnless { it == "null" || it == "undefined" }
}

internal fun desktopCreatedSession(value: JsonElement): DesktopCreatedSession? {
    val id = desktopCreatedSessionId(value) ?: return null
    return DesktopCreatedSession(id, (value as? JsonObject)?.get("workspaceMoved") is JsonObject)
}

internal fun desktopRecoveredWorkspaceSession(error: DesktopBridgeException): DesktopCreatedSession? =
    error.workspaceCreatedSessionId?.let { DesktopCreatedSession(it, workspaceMoved = true) }
