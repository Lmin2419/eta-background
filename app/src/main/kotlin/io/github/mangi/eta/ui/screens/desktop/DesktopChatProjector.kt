package io.github.mangi.eta.ui.screens.desktop

import io.github.mangi.eta.agent.remote.DesktopActionCard
import io.github.mangi.eta.agent.remote.DesktopHunk
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import io.github.mangi.eta.agent.remote.DesktopBridge
import io.github.mangi.eta.agent.remote.DesktopBlock
import io.github.mangi.eta.agent.remote.DesktopItem
import io.github.mangi.eta.agent.remote.DesktopLiveBlock
import io.github.mangi.eta.agent.remote.DesktopModelCatalog
import io.github.mangi.eta.agent.remote.DesktopSessionState
import io.github.mangi.eta.agent.remote.DesktopUsage
import io.github.mangi.eta.data.model.ProviderSourceTypes
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.AgentModelOptionUi
import io.github.mangi.eta.ui.model.AgentModelPickerUiState
import io.github.mangi.eta.ui.model.AgentModelProviderGroupUi
import io.github.mangi.eta.ui.model.QueuedMessageUi
import io.github.mangi.eta.ui.model.SystemNoticeCode
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.TokenUsageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.ToolActivityStatusUi
import io.github.mangi.eta.ui.model.UserMessageUi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 把桌面会话镜像投影为 PANG 现有聊天界面使用的消息模型，界面组件因此原样复用。 */
internal object DesktopChatProjector {
    private val lenientJson = Json { isLenient = true }

    /** 界面文案；默认中文，界面层用资源字符串覆盖，单测直接用默认值。 */
    data class Labels(
        val retryPrompt: String = "继续",
        val attachment: String = "附件",
        val image: String = "图片",
        val turnTitle: (duration: String?, tokens: String?, cacheHit: Int?) -> String = { d, tk, c ->
            listOfNotNull("本轮", d, tk, c?.let { "缓存命中 $it%" }).joinToString(" · ")
        },
        val modelLine: (String) -> String = { "模型：$it" },
        val usageLine: (input: String, cacheRead: String, cacheWrite: String?, output: String, reasoning: String?) -> String =
            { i, r, w, o, re ->
                buildString {
                    append("未缓存输入 $i · 缓存读取 $r")
                    if (w != null) append(" · 缓存写入 $w")
                    append(" · 输出 $o")
                    if (re != null) append("（其中推理 $re）")
                }
            },
        val speedLine: (ttft: String?, tps: String?, tools: String?) -> String = { f, s, tl ->
            listOfNotNull(f?.let { "首字 $it" }, s?.let { "输出 $it tok/s" }, tl?.let { "工具用时 $it" }).joinToString(" · ")
        },
        val timeLine: (start: String, steps: Int) -> String = { s, n -> "开始于 $s · 共 $n 步" },
        val trigger: (kind: String, summary: String?) -> String = { kind, summary ->
            when (kind) {
                "subagent-settled" -> "子代理已结束" + (summary?.let { "：$it" } ?: "")
                "agent-message" -> "子代理发来消息"
                "schedule" -> "定时任务"
                "goal" -> "目标续跑"
                "team" -> "团队消息"
                "webhook" -> "Webhook"
                // DSH 0.2.3 起每轮开头注入的技能目录；桌面版同样显示成一行可展开的上下文。
                "skill-catalog" -> "技能目录"
                else -> summary ?: "系统消息"
            }
        },
        val duration: (Long) -> String = ::defaultDuration,
        val clock: (Long) -> String = ::defaultClock,
        val command: (line: String, outcome: Boolean?) -> String = { line, outcome ->
            when (outcome) {
                null -> "$line · 执行中"
                true -> "$line · 已完成"
                false -> "$line · 失败"
            }
        },
        /** 工作流工具卡的标题（桌面版是「运行工作流 · 名称」）。 */
        val workflowTool: (name: String) -> String = { "运行工作流 · $it" },
        /** 工作流节点收起时的一行：名称 · N 个成员。 */
        val workflowTitle: (name: String, members: Int) -> String = { name, n -> "$name · $n 个成员" },
        /** DSH 工具卡标题（「读取 App.kt」）；返回空时用工具名。 */
        val toolTitle: (DesktopToolPresentation.Title) -> String = ::defaultToolTitle,
    )

    fun defaultToolTitle(title: DesktopToolPresentation.Title): String {
        val t = title.target
        return when (title.kind) {
            DesktopToolPresentation.TitleKind.Plain -> t
            DesktopToolPresentation.TitleKind.Read -> "读取 $t"
            DesktopToolPresentation.TitleKind.Edit -> "编辑 $t"
            DesktopToolPresentation.TitleKind.Write -> "写入 $t"
            DesktopToolPresentation.TitleKind.Create -> "新建 $t"
            DesktopToolPresentation.TitleKind.Patch -> "修改 $t"
            DesktopToolPresentation.TitleKind.PatchFiles -> "修改 ${title.count} 个文件"
            DesktopToolPresentation.TitleKind.Grep -> "搜索「$t」"
            DesktopToolPresentation.TitleKind.Glob -> "查找文件 $t"
            DesktopToolPresentation.TitleKind.Fetch -> "打开网页 $t"
            DesktopToolPresentation.TitleKind.Search -> "搜索网页「$t」"
            DesktopToolPresentation.TitleKind.Skill -> "调用技能 $t"
            DesktopToolPresentation.TitleKind.Todo -> "待办 · 完成 ${title.done}/${title.count}"
            DesktopToolPresentation.TitleKind.Job -> "后台任务 $t".trim()
            DesktopToolPresentation.TitleKind.Schedule -> "定时任务 $t".trim()
            DesktopToolPresentation.TitleKind.Terminal -> "终端 $t".trim()
            DesktopToolPresentation.TitleKind.Present -> "展示 $t"
        }
    }

    fun messages(state: DesktopSessionState, labels: Labels = Labels()): List<AgentChatMessageUi> =
        withCards(merge(committed(state.items, labels), state, labels), state.cards)

    /** 用投影里的推荐卡（电脑认可的卡和它的处理状态）替换回答里解析出的卡片。 */
    fun withCards(messages: List<AgentChatMessageUi>, cards: List<DesktopActionCard>): List<AgentChatMessageUi> {
        if (cards.isEmpty()) return messages
        val byId = cards.associateBy { "card-${it.cardId}" }
        return messages.map { message -> byId[message.id]?.let(::cardMarker) ?: message }
    }

    /**
     * 已写进记录的部分。只取决于记录本身，界面按记录缓存它：
     * 流式输出每秒几十次的增量不会让整段历史（含每个工具参数的解析）重算。
     */
    fun committed(items: List<DesktopItem>, labels: Labels = Labels()): List<AgentChatMessageUi> {
        val results = HashMap<String, DesktopItem.ToolResult>()
        for (item in items) if (item is DesktopItem.ToolResult) results[item.callId] = item
        // 轮次结束后仍没有结果的工具（被打断）显示为未知，而不是一直转圈。
        val lastTurnEnd = items.lastOrNull { it is DesktopItem.TurnEnd }?.seq ?: -1L
        val turns = HashMap<Int, TurnAccumulator>()
        var currentTurn: TurnAccumulator? = null
        val toolStarts = HashMap<String, Long>()
        val out = ArrayList<AgentChatMessageUi>(items.size + 8)
        // 斜杠命令：命令行一条、结果一条，合成同一个小胶囊（结果到了就地替换）。
        val commandRows = HashMap<String, Pair<Int, String>>()
        // 工作流：同一 runId 的几条合成一个节点，放在开始那条的位置；结果在循环后统一填入（要看所在轮怎么结束）。
        val workflows = LinkedHashMap<String, WorkflowRun>()
        val earlyWorkflow = HashMap<String, MutableList<DesktopItem.Workflow>>()
        val turnEndReasons = HashMap<Int, String>()
        // 「改动的文件」：工具结果里的改动按轮汇总；一轮结束时先用它们出卡片，电脑的改动统计到了再换上。
        val callTurns = HashMap<String, Int>()
        val turnHunks = HashMap<Int, MutableList<DesktopHunk>>()
        val changeRows = HashMap<Int, Int>()
        for (item in items) {
            when (item) {
                is DesktopItem.User -> out += userMessage(item, labels)
                is DesktopItem.Trigger -> if (item.kind !in HIDDEN_TRIGGERS) out += triggerMarker(item, labels)
                is DesktopItem.Assistant -> {
                    val turnClosed = lastTurnEnd > item.seq
                    out += assistantMessages(item, results, turnClosed, labels)
                    turns.getOrPut(item.turn) { TurnAccumulator(item.turn) }.addAssistant(item)
                    for (block in item.blocks) if (block is DesktopBlock.Tool) callTurns[block.id] = item.turn
                }
                is DesktopItem.Changes -> {
                    val row = changesMarker(item.turn, item.seq, turnHunks[item.turn].orEmpty())
                    val index = changeRows[item.turn]
                    if (index != null) out[index] = row else { changeRows[item.turn] = out.size; out += row }
                }
                is DesktopItem.TurnStart -> currentTurn = turns.getOrPut(item.turn) { TurnAccumulator(item.turn) }.also { it.startedAt = item.time }
                is DesktopItem.StepStart -> turns.getOrPut(item.turn) { TurnAccumulator(item.turn) }.stepStarts[item.step] = item.time
                is DesktopItem.ToolCall -> toolStarts[item.callId] = item.time
                is DesktopItem.ToolResult -> {
                    toolStarts.remove(item.callId)?.let { start ->
                        currentTurn?.let { it.toolMs += (item.time - start).coerceAtLeast(0) }
                    }
                    val diffs = item.meta?.diffs
                    if (!item.isError && !diffs.isNullOrEmpty()) callTurns[item.callId]?.let { turn -> turnHunks.getOrPut(turn) { ArrayList() } += diffs }
                }
                is DesktopItem.TurnEnd -> {
                    turnEndReasons[item.turn] = item.reason
                    turnEndNotice(item)?.let(out::add)
                    turns[item.turn]?.let { turn ->
                        turn.endedAt = item.time
                        turnUsageMarker(turn, item.seq, labels)?.let(out::add)
                    }
                    turnHunks[item.turn]?.takeIf { it.isNotEmpty() && item.turn !in changeRows }?.let { hunks ->
                        changeRows[item.turn] = out.size
                        out += changesMarker(item.turn, null, hunks)
                    }
                }
                is DesktopItem.Notice -> when (item.code) {
                    "command" -> {
                        val id = item.id ?: "${item.seq}"
                        commandRows[id] = out.size to item.text
                        out += marker("cmd-$id", MARKER_COMMAND, labels.command(item.text, null), "")
                    }
                    "command_done" -> {
                        val id = item.id ?: "${item.seq}"
                        val (index, line) = commandRows[id] ?: (-1 to "")
                        val row = marker("cmd-$id", MARKER_COMMAND, labels.command(line.ifBlank { "/" }, item.kind != "error"), item.text)
                        if (index >= 0) out[index] = row else out += row
                    }
                    else -> noticeMessage(item)?.let(out::add)
                }
                is DesktopItem.Title -> Unit
                is DesktopItem.Workflow -> if (item.op == "run-start") {
                    if (item.runId !in workflows) {
                        val run = WorkflowRun(item.runId, item.name.orEmpty(), currentTurn?.turn, out.size)
                        workflows[item.runId] = run
                        out += marker("workflow-${item.runId}", MARKER_WORKFLOW, "", "") // 占位，循环后替换
                        earlyWorkflow.remove(item.runId)?.forEach(run::apply)
                    }
                } else {
                    // 开始那条还没到（分页从中间开始）时先存着，和桌面一样等开始到了再显示。
                    workflows[item.runId]?.apply(item) ?: earlyWorkflow.getOrPut(item.runId) { ArrayList() }.add(item)
                }
            }
        }
        for (run in workflows.values) out[run.index] = workflowMarker(run, turnEndReasons, labels)
        return out.distinctBy { it.id }
    }

    /** 一次工作流运行的累积状态；成员按序号去重，[turn] 是开始时所在的轮次。 */
    private class WorkflowRun(val runId: String, val name: String, val turn: Int?, val index: Int) {
        class Member(val label: String, val phase: String?, val childId: String?) { var outcome: String? = null }
        val members = LinkedHashMap<Int, Member>()
        var stopReason: String? = null

        fun apply(item: DesktopItem.Workflow) {
            when (item.op) {
                "agent-start" -> members[item.member] = Member(item.label.orEmpty(), item.phase, item.childId)
                "agent-end" -> members[item.member]?.outcome = item.outcome ?: "completed"
                "run-end" -> stopReason = item.stopReason ?: "completed"
            }
        }
    }

    /**
     * 与桌面版同一套状态：有结束就按结束原因；没有结束、但开始所在的那一轮以中断或分支收场时算「已中断」，
     * 否则仍在运行（后台运行的工作流会比所在那一轮活得久，普通的轮次结束说明不了什么）。
     */
    private fun workflowMarker(run: WorkflowRun, turnEndReasons: Map<Int, String>, labels: Labels): SystemNoticeMessageUi {
        val abandoned = run.turn?.let(turnEndReasons::get).let { it == "interrupted" || it == "forked" }
        val idle = if (abandoned) WORKFLOW_INTERRUPTED else WORKFLOW_RUNNING
        val status = when (run.stopReason) {
            null -> idle
            "cancelled" -> WORKFLOW_CANCELLED
            "error" -> WORKFLOW_FAILED
            else -> WORKFLOW_COMPLETED
        }
        // 阶段按首次出现的顺序分组；缺省（null）与空字符串是两个阶段。
        val phases = LinkedHashMap<String?, MutableList<JsonObject>>()
        for (member in run.members.values) {
            val memberStatus = when (member.outcome) {
                null -> idle
                "cancelled" -> WORKFLOW_CANCELLED
                "failed" -> WORKFLOW_FAILED
                else -> WORKFLOW_COMPLETED
            }
            phases.getOrPut(member.phase) { ArrayList() } += JsonObject(buildMap {
                put("label", JsonPrimitive(member.label))
                put("status", JsonPrimitive(memberStatus))
                member.childId?.let { put("child", JsonPrimitive(it)) }
            })
        }
        val workflow = JsonObject(mapOf(
            "name" to JsonPrimitive(run.name),
            "status" to JsonPrimitive(status),
            "phases" to JsonArray(phases.map { (phase, members) ->
                JsonObject(mapOf("phase" to (phase?.let(::JsonPrimitive) ?: JsonNull), "members" to JsonArray(members)))
            }),
        ))
        return SystemNoticeMessageUi(
            id = "workflow-${run.runId}",
            code = SystemNoticeCode.Marker,
            detail = JsonObject(mapOf(
                "icon" to JsonPrimitive(MARKER_WORKFLOW),
                "title" to JsonPrimitive(labels.workflowTitle(run.name, run.members.size)),
                "details" to JsonPrimitive(""),
                "workflow" to workflow,
            )).toString(),
            // 和桌面一样一直看得见：一轮结束后过程收成一行时，这个节点不跟着收起来。
            keepVisible = true,
        )
    }

    /** 在已记录的消息后面接上还没落定的部分：刚发出的回显、正在生成的内容、已插队待送达的消息。 */
    fun merge(committed: List<AgentChatMessageUi>, state: DesktopSessionState, labels: Labels = Labels()): List<AgentChatMessageUi> {
        val steering = state.steering
        if (state.live == null && steering.isEmpty() && state.echoes.none { !it.queued }) return committed
        val out = ArrayList<AgentChatMessageUi>(committed.size + 8)
        out += committed
        for (echo in state.echoes) {
            if (!echo.queued) out += UserMessageUi(id = "echo-${echo.requestId}", content = echo.text, images = echo.images)
        }
        state.live?.let { live -> out += liveMessages(live.attemptId, live.blocks, labels) }
        // 已插队的消息：桌面把它显示为已发出、等当前这一步结束送达的气泡，手机同样放在对话末尾。
        for (item in steering) out += UserMessageUi(id = "steer-${item.id}", content = item.text)
        // 列表 key 必须唯一：持久条目与临时行短暂并存时，以持久条目为准。
        return out.distinctBy { it.id }
    }

    /** 一轮内的用量与耗时，口径与桌面「本轮用量」一致。 */
    private class TurnAccumulator(val turn: Int) {
        var startedAt: Long? = null
        var endedAt: Long? = null
        val stepStarts = HashMap<Int, Long>()
        var input = 0L
        var output = 0L
        var cacheRead = 0L
        var cacheWrite = 0L
        var reasoning = 0L
        var hasUsage = false
        var hasCacheWrite = false
        var toolMs = 0L
        var ttftMs = 0L
        var ttftSamples = 0
        var decodeMs = 0L
        var decodeTokens = 0L
        var steps = 0
        val models = LinkedHashSet<String>()

        fun addAssistant(item: DesktopItem.Assistant) {
            steps++
            item.model?.let { models += "${it.provider} / ${it.model}" }
            item.usage?.let { usage ->
                hasUsage = true
                input += usage.input ?: 0
                output += usage.output ?: 0
                cacheRead += usage.cacheRead ?: 0
                usage.cacheWrite?.let { cacheWrite += it; if (it > 0) hasCacheWrite = true }
                reasoning += usage.reasoning ?: 0
            }
            val first = item.firstTokenAt ?: return
            stepStarts[item.step]?.let { start -> ttftMs += (first - start).coerceAtLeast(0); ttftSamples++ }
            val out = item.usage?.output ?: 0
            if (out > 0 && item.time > first) {
                decodeMs += item.time - first
                decodeTokens += out
            }
        }
    }

    private fun turnUsageMarker(turn: TurnAccumulator, seq: Long, labels: Labels): SystemNoticeMessageUi? {
        if (!turn.hasUsage && turn.steps == 0) return null
        val promptSide = turn.input + turn.cacheRead + turn.cacheWrite
        val cacheHit = if (promptSide > 0) kotlin.math.round(turn.cacheRead * 100.0 / promptSide).toInt() else null
        val duration = turn.startedAt?.let { start -> turn.endedAt?.let { end -> labels.duration((end - start).coerceAtLeast(0)) } }
        val total = promptSide + turn.output
        val title = labels.turnTitle(duration, if (turn.hasUsage) "${compactTokens(total)} tok" else null, if (turn.hasUsage) cacheHit else null)
        val details = buildList {
            if (turn.models.isNotEmpty()) add(labels.modelLine(turn.models.joinToString("，")))
            if (turn.hasUsage) add(labels.usageLine(
                exactTokens(turn.input),
                exactTokens(turn.cacheRead),
                if (turn.hasCacheWrite) exactTokens(turn.cacheWrite) else null,
                exactTokens(turn.output),
                if (turn.reasoning > 0) exactTokens(turn.reasoning) else null,
            ))
            val ttft = if (turn.ttftSamples > 0) labels.duration(turn.ttftMs / turn.ttftSamples) else null
            val tps = if (turn.decodeMs > 0) formatRate(turn.decodeTokens * 1000.0 / turn.decodeMs) else null
            val tools = if (turn.toolMs > 0) labels.duration(turn.toolMs) else null
            labels.speedLine(ttft, tps, tools).takeIf { it.isNotBlank() }?.let(::add)
            turn.startedAt?.let { add(labels.timeLine(labels.clock(it), turn.steps)) }
        }.joinToString("\n")
        return marker("usage-$seq", MARKER_USAGE, title, details)
    }

    private fun triggerMarker(item: DesktopItem.Trigger, labels: Labels): SystemNoticeMessageUi {
        val icon = when (item.kind) {
            "subagent-settled", "agent-message" -> MARKER_SUBAGENT
            "schedule" -> MARKER_SCHEDULE
            "skill-invocation", "skill-catalog" -> MARKER_SKILL
            "agent-instructions", "session-reference", "plugin-reference" -> MARKER_CONTEXT
            else -> MARKER_TRIGGER
        }
        val summary = item.name ?: item.summary ?: item.stopReason
        val details = listOf(labels.clock(item.time), item.text).filter { it.isNotBlank() }.joinToString("\n")
        return marker("trigger-${item.seq}", icon, labels.trigger(item.kind, summary), details)
    }

    /**
     * 一轮改动的文件。[seq] 是电脑上那条 `workspace/changes` 的序号（有它就能取电脑的统计和逐文件对比），
     * [hunks] 是这一轮文件工具自己带回的改动，电脑的统计拿不到时用它。
     */
    private fun changesMarker(turn: Int, seq: Long?, hunks: List<DesktopHunk>): SystemNoticeMessageUi {
        val files = DesktopToolPresentation.fileDiffs(hunks)
        val byPath = hunks.groupBy { it.path }
        val changes = JsonObject(buildMap {
            put("turn", JsonPrimitive(turn))
            seq?.let { put("seq", JsonPrimitive(it)) }
            put("files", JsonArray(files.map { file ->
                JsonObject(mapOf(
                    "path" to JsonPrimitive(file.path),
                    "added" to JsonPrimitive(file.added),
                    "deleted" to JsonPrimitive(file.deleted),
                    "hunks" to JsonArray(byPath[file.path].orEmpty().map { hunk ->
                        JsonObject(mapOf("o" to (hunk.oldText?.let(::JsonPrimitive) ?: JsonNull), "n" to JsonPrimitive(hunk.newText)))
                    }),
                ))
            }))
        })
        return SystemNoticeMessageUi(
            id = "changes-$turn",
            code = SystemNoticeCode.Marker,
            detail = JsonObject(mapOf("icon" to JsonPrimitive(MARKER_CHANGES), "title" to JsonPrimitive(""), "details" to JsonPrimitive(""),
                "changes" to changes)).toString(),
            keepVisible = true,
        )
    }

    /** 回答末尾的推荐卡（桌面把 action-card 代码块画成卡片，手机同样）；[card] 来自投影时带着处理状态。 */
    fun cardMarker(card: DesktopActionCard): SystemNoticeMessageUi =
        SystemNoticeMessageUi(
            id = "card-${card.cardId}",
            code = SystemNoticeCode.Marker,
            detail = JsonObject(mapOf(
                "icon" to JsonPrimitive(MARKER_CARD),
                "title" to JsonPrimitive(card.title),
                "details" to JsonPrimitive(card.brief),
                "card" to JsonObject(buildMap {
                    put("cardId", JsonPrimitive(card.cardId))
                    put("action", JsonPrimitive(card.action))
                    card.phase?.let { put("phase", JsonPrimitive(it)) }
                }),
            )).toString(),
            keepVisible = true,
        )

    /** 居中的小胶囊行（与「执行统计」同一种样式），点开看详情。 */
    fun marker(id: String, icon: String, title: String, details: String): SystemNoticeMessageUi =
        SystemNoticeMessageUi(
            id = id,
            code = SystemNoticeCode.Marker,
            detail = JsonObject(mapOf(
                "icon" to JsonPrimitive(icon),
                "title" to JsonPrimitive(title),
                "details" to JsonPrimitive(details),
            )).toString(),
        )

    const val MARKER_USAGE = "usage"
    const val MARKER_SUBAGENT = "subagent"
    const val MARKER_SCHEDULE = "schedule"
    const val MARKER_TRIGGER = "trigger"
    const val MARKER_COMMAND = "command"
    const val MARKER_WORKFLOW = "workflow"
    const val MARKER_CHANGES = "changes"
    const val MARKER_CARD = "card"
    const val MARKER_SKILL = "skill"
    const val MARKER_CONTEXT = "context"

    /**
     * 只给模型看的内部提醒，桌面也只折成一行、没有可读的内容，手机不显示：
     * 待办 / 重复调用提醒、工具注册表、PTC 模式、卡片状态回执、压缩检查点、电脑操作的内部信号等。
     */
    val HIDDEN_TRIGGERS = setOf(
        "todo-reminder", "repeat-tool-reminder", "tool-registry", "ptc-mode", "action-cards", "timeline-priority",
        "compact-checkpoint", "cua-activity", "cua-held-inputs", "cua-inputs-released", "dsh-session-title-llm",
        "cordis-host-runner",
    )

    const val WORKFLOW_RUNNING = "running"
    const val WORKFLOW_COMPLETED = "completed"
    const val WORKFLOW_FAILED = "failed"
    const val WORKFLOW_CANCELLED = "cancelled"
    const val WORKFLOW_INTERRUPTED = "interrupted"

    /**
     * 电脑会话里能做「分支 / 重新回答 / 编辑重发」的位置，按 DSH 的事件序号算切点（与桌面一致）：
     * - 分支：每个已结束、没出错的轮次里最后一段有字的回复，切在该轮 `turn_end`；
     * - 重新回答：轮次里任一段回复，切在这一轮开始之前，重发开启这一轮的那条（几条）消息；
     * - 编辑重发：用户消息，切在它所在轮次开始之前（中途插入的消息切在它自己前面）。
     * 切点为空表示前面没有可保留的内容，改为新建会话。
     * 另外记下由子代理结束、定时任务等触发（不是用户消息）开启的轮次开头，界面按轮分界时用。
     */
    fun branchPoints(items: List<DesktopItem>): DesktopBranchPoints {
        val branchAt = HashMap<String, Long>()
        val turnOpeners = HashSet<String>()
        val reask = HashMap<String, DesktopRewind>()
        val edit = HashMap<String, DesktopRewind>()
        var turn: Int? = null
        var turnStartSeq: Long? = null
        var opening = false
        var candidate: String? = null
        val openers = ArrayList<DesktopItem.User>()
        val replies = ArrayList<String>()
        var failed: DesktopPrompt? = null
        fun cut(seq: Long?): Long? = seq?.takeIf { it >= 0 }
        for (item in items) {
            when (item) {
                is DesktopItem.TurnStart -> {
                    turn = item.turn; turnStartSeq = item.seq; opening = true
                    candidate = null; openers.clear(); replies.clear()
                }
                is DesktopItem.User -> {
                    val prompt = DesktopPrompt(item.text, item.imageRefs, item.files)
                    val inOpening = turn != null && opening
                    if (inOpening) openers += item
                    edit["u-${item.seq}"] = DesktopRewind(cut(if (inOpening) turnStartSeq?.minus(1) else item.seq - 1), prompt)
                    failed = null
                }
                is DesktopItem.Assistant -> {
                    opening = false
                    val lastText = item.blocks.indexOfLast { it is DesktopBlock.Text && it.text.isNotBlank() }
                    item.blocks.forEachIndexed { index, block -> if (block is DesktopBlock.Text && block.text.isNotBlank()) replies += "a-${item.seq}-$index" }
                    if (lastText >= 0) {
                        // 这一段回复之后又调了工具：它不是这一轮的收尾，不能从这里分支。
                        candidate = if (item.blocks.drop(lastText + 1).any { it is DesktopBlock.Tool }) null else "a-${item.seq}-$lastText"
                    } else if (item.blocks.any { it is DesktopBlock.Tool }) candidate = null
                }
                is DesktopItem.ToolCall, is DesktopItem.ToolResult -> candidate = null
                // 这段回复之后模型又重试了一次：和桌面一样，不从这里分支。
                is DesktopItem.Notice -> if (item.code == "retry") candidate = null
                // 轮次外、或一轮开头还没有用户消息和回复时到的触发：它开启了这一轮。
                is DesktopItem.Trigger -> if (turn == null || (opening && openers.isEmpty())) turnOpeners += "trigger-${item.seq}"
                is DesktopItem.TurnEnd -> {
                    if (item.reason != "error") candidate?.let { branchAt[it] = item.seq }
                    val prompt = openers.takeIf { it.isNotEmpty() }?.let { users ->
                        DesktopPrompt(
                            text = users.map { it.text }.filter { it.isNotBlank() }.joinToString("\n\n"),
                            imageRefs = users.flatMap { it.imageRefs }.take(6),
                            files = users.flatMap { it.files },
                        )
                    }
                    val start = turnStartSeq
                    if (prompt != null && start != null) {
                        val rewind = DesktopRewind(cut(start - 1), prompt)
                        replies.forEach { reask[it] = rewind }
                    }
                    failed = prompt.takeIf { item.reason == "error" }
                    turn = null; turnStartSeq = null; opening = false; candidate = null
                    openers.clear(); replies.clear()
                }
                else -> Unit
            }
        }
        return DesktopBranchPoints(branchAt, reask, edit, failed, turnOpeners)
    }

    fun compactTokens(value: Long): String = when {
        value >= 1_000_000 -> trimDecimal(value / 1_000_000.0) + "M"
        value >= 1_000 -> trimDecimal(value / 1_000.0) + "k"
        else -> value.toString()
    }

    fun exactTokens(value: Long): String = "%,d".format(Locale.ROOT, value)

    fun formatRate(value: Double): String = if (value >= 100) value.toLong().toString() else trimDecimal(value)

    private fun trimDecimal(value: Double): String {
        val rounded = kotlin.math.round(value * 10) / 10
        return if (rounded == kotlin.math.floor(rounded)) rounded.toLong().toString() else rounded.toString()
    }

    fun defaultDuration(ms: Long): String {
        if (ms < 1_000) return "${ms}毫秒"
        val seconds = ms / 1000.0
        if (seconds < 60) return trimDecimal(seconds) + "秒"
        val total = (ms / 1000)
        return if (total < 3600) "${total / 60}分${total % 60}秒" else "${total / 3600}小时${(total % 3600) / 60}分"
    }

    fun defaultClock(epochMs: Long): String {
        val zone = ZoneId.systemDefault()
        val time = Instant.ofEpochMilli(epochMs).atZone(zone)
        val today = LocalDate.now(zone)
        val pattern = if (time.toLocalDate() == today) "HH:mm" else "M月d日 HH:mm"
        return time.format(DateTimeFormatter.ofPattern(pattern))
    }

    private fun userMessage(item: DesktopItem.User, labels: Labels): UserMessageUi {
        val extras = buildList {
            // 有附件引用的图片直接显示缩略图；老插件只报数量时保留文字标记。
            val unseen = item.images - item.imageRefs.size
            if (unseen > 0) add("[${labels.image} ×$unseen]")
            item.files.forEach { add("[${labels.attachment}] $it") }
        }
        val text = item.text.ifBlank { if (item.source == "retry") labels.retryPrompt else "" }
        val content = (listOf(text) + extras).filter { it.isNotBlank() }.joinToString("\n")
        return UserMessageUi(id = "u-${item.seq}", content = content, images = item.imageRefs.map(DesktopBridge::imageAddress))
    }

    private fun assistantMessages(
        item: DesktopItem.Assistant,
        results: Map<String, DesktopItem.ToolResult>,
        turnClosed: Boolean,
        labels: Labels,
    ): List<AgentChatMessageUi> {
        val out = ArrayList<AgentChatMessageUi>(item.blocks.size)
        val lastTextIndex = item.blocks.indexOfLast { it is DesktopBlock.Text && it.text.isNotBlank() }
        item.blocks.forEachIndexed { index, block ->
            val id = "a-${item.seq}-$index"
            when (block) {
                is DesktopBlock.Reasoning -> if (block.text.isNotBlank()) {
                    out += ThinkingMessageUi(id = id, content = block.text.trim(), isStreaming = false, collapsed = true)
                }
                is DesktopBlock.Text -> if (block.text.isNotBlank()) {
                    val (text, fences) = ActionCardFences.split(block.text)
                    if (text.isNotBlank()) out += AgentMessageUi(
                        id = id,
                        content = text.trimEnd(),
                        usage = if (index == lastTextIndex) item.usage?.toUi() else null,
                    )
                    // 一条回复最多一张卡，卡的 id 就是这条回复的 id（和桌面一致）。
                    fences.firstNotNullOfOrNull { ActionCardFences.parse(item.id, it) }?.let { out += cardMarker(it) }
                }
                is DesktopBlock.Tool -> {
                    val result = results[block.id]
                    out += toolMessage(
                        id = "t-${block.id.ifBlank { id }}",
                        name = block.name,
                        summary = block.summary,
                        args = block.args,
                        result = result,
                        status = when {
                            result == null && turnClosed -> ToolActivityStatusUi.Unknown
                            result == null -> ToolActivityStatusUi.Running
                            result.isError -> ToolActivityStatusUi.Failed
                            else -> ToolActivityStatusUi.Success
                        },
                        labels = labels,
                    )
                }
            }
        }
        if (item.imageRefs.isNotEmpty()) {
            // 回答里的图片挂在最后一段正文上；没有正文时单独成一条。
            val images = item.imageRefs.map(DesktopBridge::imageAddress)
            val last = out.indexOfLast { it is AgentMessageUi }
            if (last >= 0) out[last] = (out[last] as AgentMessageUi).copy(images = images)
            else out += AgentMessageUi(id = "a-${item.seq}-images", content = "", images = images)
        }
        if (item.interrupted) out += SystemNoticeMessageUi(id = "n-${item.seq}", code = SystemNoticeCode.Interrupted)
        return out
    }

    private fun liveMessages(attemptId: String, blocks: List<DesktopLiveBlock>, labels: Labels): List<AgentChatMessageUi> {
        val lastIndex = blocks.lastOrNull()?.index
        return blocks.mapNotNull { block ->
            val id = "live-$attemptId-${block.index}"
            val streaming = block.index == lastIndex
            when (block.kind) {
                "reasoning" -> block.text.takeIf { it.isNotBlank() }?.let {
                    ThinkingMessageUi(id = id, content = it.trim(), isStreaming = streaming, collapsed = !streaming)
                }
                "tool" -> toolMessage(
                    id = "t-${block.toolId ?: id}",
                    name = block.toolName.orEmpty(),
                    summary = null,
                    args = block.text,
                    result = null,
                    status = ToolActivityStatusUi.Running,
                    labels = labels,
                )
                // 正在生成的推荐卡代码块先藏起来，落定后换成卡片。
                else -> ActionCardFences.split(block.text).first.takeIf { it.isNotBlank() }?.let {
                    AgentMessageUi(id = id, content = it, isStreaming = streaming)
                }
            }
        }
    }

    private fun turnEndNotice(item: DesktopItem.TurnEnd): SystemNoticeMessageUi? = when (item.reason) {
        "aborted" -> SystemNoticeMessageUi(id = "n-${item.seq}", code = SystemNoticeCode.Stopped)
        "interrupted" -> SystemNoticeMessageUi(id = "n-${item.seq}", code = SystemNoticeCode.Interrupted)
        "error" -> SystemNoticeMessageUi(id = "n-${item.seq}", code = SystemNoticeCode.RuntimeFailed, detail = item.message)
        else -> null
    }

    private fun noticeMessage(item: DesktopItem.Notice): SystemNoticeMessageUi? = when (item.code) {
        "retry" -> SystemNoticeMessageUi(id = "n-${item.seq}", code = SystemNoticeCode.ModelRetry, detail = item.text.ifBlank { null })
        "compaction" -> SystemNoticeMessageUi(id = "n-${item.seq}", code = SystemNoticeCode.ContextCompaction)
        else -> null
    }

    private fun DesktopUsage.toUi(): TokenUsageUi = TokenUsageUi(
        // 与桌面上下文占用口径一致：输入侧（未缓存 + 缓存读写）加本次输出。
        contextTokens = total ?: ((input ?: 0) + (cacheRead ?: 0) + (cacheWrite ?: 0) + (output ?: 0)).takeIf { it > 0 },
        inputTokens = input,
        outputTokens = output,
        reasoningTokens = reasoning,
        cachedTokens = cacheRead,
    )

    /** 一张 DSH 工具卡：按工具种类出标题、命令和展开后的内容（见 [DesktopToolPresentation]）。 */
    private fun toolMessage(
        id: String,
        name: String,
        summary: JsonObject?,
        args: String,
        result: DesktopItem.ToolResult?,
        status: ToolActivityStatusUi,
        labels: Labels,
    ): ToolActivityMessageUi {
        val resultText = result?.let { r ->
            val text = r.text.ifBlank { r.errorReason.orEmpty() }
            // 插件 0.8.0 起截断时保留开头和结尾、中间已经放了省略号；旧插件只截开头。
            if (r.truncated && r.omitted == 0) "$text\n…" else text
        }
        if (name == "workflow") {
            val (title, command) = toolSummary(name, args, labels)
            return ToolActivityMessageUi(id = id, toolName = name, status = status, argumentsSummary = title, command = command,
                resultSummary = resultText, imageCount = result?.images ?: 0)
        }
        val fields = DesktopToolPresentation.fields(summary, args)
        return ToolActivityMessageUi(
            id = id,
            toolName = name,
            status = status,
            argumentsSummary = labels.toolTitle(DesktopToolPresentation.title(name, fields, result)),
            command = DesktopToolPresentation.command(name, fields),
            resultSummary = resultText,
            imageCount = result?.images ?: 0,
            detail = DesktopToolPresentation.detail(name, fields, result),
        )
    }

    /**
     * 工具卡标题与命令：DSH 的 bash 要求模型写 `description`，正好作为一句话标题；
     * 参数还在流式拼接、不是完整 JSON 时退回工具名。
     */
    fun toolSummary(name: String, args: String, labels: Labels = Labels()): Pair<String, String?> {
        val json = runCatching { lenientJson.parseToJsonElement(args) as? JsonObject }.getOrNull()
            ?: return "" to null
        fun field(key: String) = (json[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
        if (name == "workflow") {
            val meta = json["meta"] as? JsonObject
            val title = (meta?.get("name") as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
            return (title?.let(labels.workflowTool) ?: "") to null
        }
        val command = field("command") ?: field("cmd")
        val summary = field("description")
            ?: field("path")
            ?: field("file_path")
            ?: field("pattern")
            ?: field("query")
            ?: field("url")
            ?: ""
        return summary to command
    }

    fun queued(state: DesktopSessionState): List<QueuedMessageUi> =
        state.visibleQueue.map { QueuedMessageUi(id = it.id, content = it.text, immediateInterrupt = it.steering) }

    // ---- 模型选择 ----------------------------------------------------------

    fun optionId(provider: String, model: String) = "$provider\u0000$model"

    fun parseOptionId(id: String): Pair<String, String>? {
        val parts = id.split('\u0000', limit = 2)
        return if (parts.size == 2) parts[0] to parts[1] else null
    }

    fun modelPicker(catalog: DesktopModelCatalog?, state: DesktopSessionState): AgentModelPickerUiState {
        catalog ?: return AgentModelPickerUiState()
        val groups = catalog.groups.map { group ->
            val sourceType = sourceTypeFor(group.id)
            AgentModelProviderGroupUi(
                providerId = group.id,
                providerName = group.name,
                providerSourceType = sourceType,
                models = group.models.map { model ->
                    AgentModelOptionUi(
                        id = optionId(group.id, model.id),
                        providerId = group.id,
                        providerName = group.name,
                        providerSourceType = sourceType,
                        modelId = model.id,
                        displayName = model.name,
                        contextWindow = state.pressure?.contextWindow?.toInt(),
                        reasoning = model.efforts.any { it != "off" },
                    )
                },
            )
        }
        val selection = state.model ?: catalog.default
        val selected = selection?.let { s -> groups.firstOrNull { it.providerId == s.provider }?.models?.firstOrNull { it.modelId == s.model } }
        return AgentModelPickerUiState(providerGroups = groups, selectedModel = selected)
    }

    fun reasoningEfforts(catalog: DesktopModelCatalog?, state: DesktopSessionState): Pair<List<ReasoningEffort>, ReasoningEffort> {
        val selection = state.model ?: catalog?.default ?: return emptyList<ReasoningEffort>() to ReasoningEffort.DEFAULT
        val model = catalog?.find(selection.provider, selection.model) ?: return emptyList<ReasoningEffort>() to ReasoningEffort.DEFAULT
        val efforts = model.efforts.mapNotNull { id -> ReasoningEffort.entries.firstOrNull { it.wireValue == id } }
        val current = (selection.reasoningEffort ?: model.defaultEffort)
            ?.let { id -> ReasoningEffort.entries.firstOrNull { it.wireValue == id } }
            ?: efforts.firstOrNull()
            ?: ReasoningEffort.DEFAULT
        return efforts to current
    }

    private fun sourceTypeFor(providerId: String): String {
        val id = providerId.lowercase()
        return when {
            "deepseek" in id -> ProviderSourceTypes.DEEPSEEK
            "anthropic" in id || "claude" in id -> ProviderSourceTypes.ANTHROPIC
            "gemini" in id || "google" in id -> ProviderSourceTypes.GEMINI
            "openai" in id || "codex" in id -> ProviderSourceTypes.OPENAI
            "moonshot" in id || "kimi" in id -> ProviderSourceTypes.MOONSHOT
            "volcengine" in id || "doubao" in id || "ark" == id -> ProviderSourceTypes.VOLCENGINE
            "zhipu" in id || "bigmodel" in id || "glm" in id || "zai" == id -> ProviderSourceTypes.ZHIPU
            "hunyuan" in id || "tencent" in id -> ProviderSourceTypes.HUNYUAN
            "openrouter" in id -> ProviderSourceTypes.OPENROUTER
            else -> ProviderSourceTypes.CUSTOM
        }
    }
}

/** 一条（或开启同一轮的几条）用户消息的原样内容：文字、电脑上的图片附件引用、文件名。 */
internal data class DesktopPrompt(val text: String, val imageRefs: List<JsonObject>, val files: List<String>)

/** 回到某一处重新来：[atSeq] 是分支切点（含），为空时新建会话；[prompt] 是要重发（或放进编辑框）的内容。 */
internal data class DesktopRewind(val atSeq: Long?, val prompt: DesktopPrompt)

internal class DesktopBranchPoints(
    /** 回复 id → 分支切点（该轮 `turn_end` 的序号）。 */
    val branchAt: Map<String, Long>,
    /** 回复 id → 重新回答。 */
    val reask: Map<String, DesktopRewind>,
    /** 用户消息 id → 编辑重发。 */
    val edit: Map<String, DesktopRewind>,
    /** 最后一轮出错时，开启它的那条消息（用来「重试」）；没出错为空。 */
    val failedPrompt: DesktopPrompt?,
    /** 不是用户消息、却开启了一轮的触发标记 id（`trigger-序号`）。 */
    val turnOpeners: Set<String> = emptySet(),
)
