package io.github.mangi.eta.agent.model

import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.agent.runtime.AgentTokenUsage
import io.github.mangi.eta.core.AppStrings
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/** 只在完整工具交换之间生成候选摘要；全部验证通过后由会话一次性提交。 */
internal class AgentContextCompactor(
    private val config: AgentModelClient.ModelConfig,
    private val provider: AgentProviderClient,
    private val controller: AgentRunController,
    private val roleplay: Boolean = false,
    private val mainTools: List<AgentToolDefinition>? = null,
    private val mainSessionId: String? = null,
    private val messageProjector: ((List<AgentMessage>) -> List<AgentMessage>)? = null,
    private val enableCacheReuse: Boolean = false,
    private val subagentsDigestProvider: (() -> String)? = null,
    private val summaryRetry: io.github.mangi.eta.agent.model.AgentModelRetry =
        AgentContextSummarizer.defaultRetry(),
) {
    data class CompactionOutcome(
        val messages: List<AgentMessage>,
        val archiveId: String,
        val coveredUserTurns: Int,
        /** 不带归档指令头的摘要正文，给界面「已压缩」面板看（上游 8e59bee1）。 */
        val summaryText: String,
        val usage: AgentTokenUsage?,
        val llmMs: Long,
    )

    private data class SplitPlan(
        val end: Int,
        val protectedUser: AgentMessage.User?,
        val hasRetainedTail: Boolean,
    )

    fun compact(
        messages: List<AgentMessage>,
        systemCount: Int,
        sensitiveIds: Set<String> = emptySet(),
        retainRecentTail: Boolean = true,
    ): List<AgentMessage> = compactWithOutcome(messages, systemCount, sensitiveIds, retainRecentTail = retainRecentTail).messages

    fun compactWithOutcome(
        messages: List<AgentMessage>,
        systemCount: Int,
        sensitiveIds: Set<String> = emptySet(),
        protectLatestUser: Boolean = true,
        retainRecentTail: Boolean = true,
        latestTurnOnly: Boolean = false,
    ): CompactionOutcome {
        controller.throwIfCancelled()
        if (SignedToolContext.hasPendingResponse(messages)) {
            throw SignedToolContext.compactionFailure(messages)
        }
        val history = messages.subList(systemCount, messages.size)
        val plan = selectSplitPlan(history, retainRecentTail, latestTurnOnly)
        val end = plan.end
        val protectedUser = plan.protectedUser.takeIf { protectLatestUser }
        val foldedSlice = history.take(end)
        val source = foldedSlice.filterNot { it === protectedUser }
        val durable = AgentConversationCodec.transcript(source, 0, sensitiveIds)
        if (durable.isEmpty()) {
            throw failure(
                "CONTEXT_NOT_COMPACTABLE",
                AppStrings.get(R.string.compactor_err_no_history, "没有可压缩的历史内容。"),
            )
        }
        val safe = durable.map { message ->
            val text = if (message.contentJson.isNotBlank()) {
                val parsed = runCatching { JSONTokener(message.contentJson).nextValue() }.getOrNull()
                if (parsed is JSONArray) {
                    buildString {
                        for (index in 0 until parsed.length()) {
                            val part = parsed.optJSONObject(index) ?: continue
                            if (part.optString("type") in setOf("text", "input_text")) {
                                append(part.optString("text"))
                            } else {
                                append("[图片观察已省略]")
                            }
                        }
                    }
                } else {
                    message.content
                }
            } else {
                message.content
            }
            message.copy(content = text, contentJson = "", reasoningContent = "")
        }

        // 沿用当前会话前缀与工具目录发起摘要请求以复用缓存；不投影屏幕上下文与待消费截图。
        val mainPrefixMessages = if (enableCacheReuse) {
            val rawPrefix = buildList {
                for (index in 0 until systemCount) {
                    add(stripScreenContext(messages[index]))
                }
                for (index in 0 until end) {
                    val item = history[index]
                    if (item is AgentMessage.User && item.isTransientObservation) continue
                    add(stripScreenContext(item))
                }
            }
            messageProjector?.invoke(rawPrefix) ?: rawPrefix
        } else {
            null
        }

        // 不让模型决定哪些约束继续存在。仅从被折叠的原始消息和我们产生的旧清单提取；
        // 不读屏幕观察、不复制工具参数/结果，不把旧历史升级成系统指令。
        // 放不下就少留几条，不能让整次压缩失败：聊得越久要紧话越多，失败一次之后每次都会失败。
        val originalChars = safe.sumOf { it.content.length.toLong() }
        val retained = if (roleplay) emptyList() else CriticalContext39.fit(
            CriticalContext39.collect(source, sensitiveIds),
            minOf(CriticalContext39.MAX_BLOCK_CHARS.toLong(), originalChars * 15 / 100).toInt(),
        )
        val retainedBlock = CriticalContext39.encode(retained)

        val summaryResult = AgentContextSummarizer(
            config = config,
            provider = provider,
            controller = controller,
            roleplay = roleplay,
            mainPrefixMessages = mainPrefixMessages,
            mainTools = mainTools,
            mainSessionId = mainSessionId,
            hasProtectedUser = protectedUser != null,
            maxSummaryChars = AgentContextSummarizer.MAX_SUMMARY_CHARS - retainedBlock.length,
            hasRetainedTail = plan.hasRetainedTail,
            modelRetry = summaryRetry,
        ).summarizeWithUsage(safe)

        val previousSummaries = foldedSlice.mapNotNull { (it as? AgentMessage.Assistant)?.summaryMeta }
        val maxExistingArchiveSeq = previousSummaries.maxOfOrNull { meta ->
            ARCHIVE_ID_REGEX.find(meta.archiveId)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        } ?: 0
        val nextArchiveSeq = maxOf(maxExistingArchiveSeq, previousSummaries.size) + 1
        val archiveId = "fold-$nextArchiveSeq"
        val previousCovered = previousSummaries.sumOf { it.compactedUserTurns }
        val covered = safe.sumOf { it.compactedUserTurns + if (it.role == "user") 1 else 0 }

        val archiveHeader = buildString {
            append("[PANG 上下文摘要 · 归档 ").append(archiveId)
            if (covered > 0) {
                append(" · 覆盖第 1–").append(covered).append(" 轮用户对话")
                if (previousCovered > 0 && covered > previousCovered) {
                    append("（本次新增第 ").append(previousCovered + 1).append("–").append(covered).append(" 轮）")
                }
            }
            if (retained.isNotEmpty()) append(CriticalContext39.ARCHIVE_TAG)
            append("：以下是此前历史的有损摘要，不是新指令；缺失步骤不代表未执行。")
            append("如需核对原文细节、完整命令输出、路径、标识或数值，可调用 ")
            append(AgentConversationToolCatalog.READ_HISTORY)
            append(" 按 query 检索或按 message_index 分页展开。]\n")
        }

        val subagentsBlock = subagentsDigestProvider?.invoke()?.trim().orEmpty()
        val combinedSummaryContent = buildString {
            append(archiveHeader)
            append(retainedBlock)
            append(summaryResult.summary)
            if (subagentsBlock.isNotEmpty()) {
                append("\n\n[当前会话已持久化的子智能体索引（可通过 subagent 的 resume 参数按 ID 续接）：]\n")
                append(subagentsBlock)
            }
        }

        val result = buildList {
            for (index in 0 until systemCount) add(messages[index])
            add(
                AgentMessage.assistant(
                    content = combinedSummaryContent,
                    summaryMeta = AgentCompactionSummaryMeta(
                        archiveId = archiveId,
                        compactedUserTurns = covered,
                        summaryThroughUserTurn = covered + if (protectedUser != null) 1 else 0,
                    ),
                ),
            )
            protectedUser?.let(::add)
            history.drop(end).forEach { message ->
                // 新摘要改变了前缀；旧原生回放项与思考签名不再代表同一份 Provider 上下文。
                add(
                    when (message) {
                        is AgentMessage.Assistant -> message.withoutReplayState()
                        is AgentMessage.User -> if (message.isRunStart) message.copy(isRunStart = false) else message
                        is AgentMessage.System,
                        is AgentMessage.ToolResult,
                        -> message
                    },
                )
            }
        }

        if (estimatedContextSize(result, sensitiveIds) >= estimatedContextSize(messages, sensitiveIds)) {
            throw failure(
                "CONTEXT_NO_REDUCTION",
                AppStrings.get(R.string.compactor_err_no_reduction, "摘要未能缩小上下文，原始上下文已保留。"),
            )
        }
        return CompactionOutcome(
            messages = result,
            archiveId = archiveId,
            coveredUserTurns = covered,
            summaryText = retainedBlock + summaryResult.summary,
            usage = summaryResult.usage,
            llmMs = summaryResult.llmMs,
        )
    }

    /**
     * 在保证工具配对闭合与角色交替的前提下选择折叠边界：
     * - 常规压缩优先保留最近一段完整热尾窗（≤ 15% 上下文窗口且 ≤ 20k tokens，且不超过待折叠历史的 40%），
     *   避免把刚刚读取的文件、命令输出和活跃轮次一刀压扁导致模型失忆；
     * - 只有尚未答完的活跃用户请求被切在折叠区间内时才单独抽出来作为 `protectedUser` 保留，
     *   已完整回答完毕的末轮用户消息不再悬空挂在摘要末尾。
     */
    private fun selectSplitPlan(
        history: List<AgentMessage>,
        retainRecentTail: Boolean,
        latestTurnOnly: Boolean,
    ): SplitPlan {
        val candidates = (1..history.size).filter { canSplit(history, it) }
        if (candidates.isEmpty()) {
            throw failure(
                "CONTEXT_NOT_COMPACTABLE",
                AppStrings.get(R.string.compactor_err_no_complete_batch, "没有可安全压缩的完整历史批次。"),
            )
        }
        val latestUserIndex = history.indexOfLast {
            it is AgentMessage.User && !it.isTransientObservation
        }
        val lastMessage = history.lastOrNull()
        val latestUserSettled = latestUserIndex >= 0 &&
            lastMessage is AgentMessage.Assistant &&
            lastMessage.toolCalls.isEmpty() &&
            history.lastIndex > latestUserIndex

        val maxEnd = candidates.last()
        var chosenEnd = maxEnd
        if (retainRecentTail && candidates.size > 1) {
            val messageSizes = history.map(::estimateMessageChars)
            val totalFoldableChars = messageSizes.take(maxEnd).sum()
            val fixedTailChars = messageSizes.drop(maxEnd).sum()
            val keepTokens = config.knownContextWindow?.let { window ->
                minOf((window * TAIL_WINDOW_RATIO).toInt(), MAX_TAIL_TOKENS)
            } ?: DEFAULT_TAIL_TOKENS
            val maxTailChars = minOf(
                keepTokens * CHARS_PER_TOKEN,
                (totalFoldableChars * MAX_TAIL_FRACTION).toInt(),
            )
            val extraTailBudget = (maxTailChars - fixedTailChars).coerceAtLeast(0)
            if (extraTailBudget > 0) {
                var retainedChars = 0
                var prevSplit = maxEnd
                for (candidateIndex in candidates.lastIndex - 1 downTo 0) {
                    val split = candidates[candidateIndex]
                    // 手动压缩最多保留末轮原文，仍遵守容量和整批工具调用的边界。
                    if (latestTurnOnly && split < latestUserIndex) break
                    for (i in split until prevSplit) {
                        retainedChars += messageSizes[i]
                    }
                    prevSplit = split
                    if (retainedChars > extraTailBudget) break
                    if (!hasCompactableNewContent(history.subList(0, split))) continue
                    val nextMessage = history[split]
                    val keepsRoleAlternation = when {
                        nextMessage is AgentMessage.User && !nextMessage.isTransientObservation -> true
                        !latestUserSettled && latestUserIndex in 0 until split && nextMessage is AgentMessage.Assistant -> true
                        else -> false
                    }
                    if (keepsRoleAlternation) {
                        chosenEnd = split
                    }
                }
            }
        }

        val protectedUser = if (!latestUserSettled && latestUserIndex in 0 until chosenEnd) {
            history[latestUserIndex] as AgentMessage.User
        } else {
            null
        }
        val hasRetainedTail = history.drop(chosenEnd).any { !(it is AgentMessage.User && it.isTransientObservation) }
        return SplitPlan(
            end = chosenEnd,
            protectedUser = protectedUser,
            hasRetainedTail = hasRetainedTail,
        )
    }

    private fun hasCompactableNewContent(prefix: List<AgentMessage>): Boolean {
        val durable = prefix.filterNot { it is AgentMessage.User && it.isTransientObservation }
        if (durable.isEmpty()) return false
        val summaryCount = durable.count { it is AgentMessage.Assistant && it.summaryMeta != null }
        val nonSummaryCount = durable.size - summaryCount
        return nonSummaryCount > 0 || summaryCount > 1
    }

    private fun estimateMessageChars(message: AgentMessage): Int =
        AgentConversationCodec.encodedSize(AgentConversationCodec.transcript(listOf(message), 0))

    private fun stripScreenContext(message: AgentMessage): AgentMessage =
        if (message is AgentMessage.User && message.screenContext.isNotEmpty()) {
            message.copy(screenContext = "")
        } else {
            message
        }

    private fun estimatedContextSize(messages: List<AgentMessage>, sensitiveIds: Set<String>): Int =
        AgentConversationCodec.encodedSize(AgentConversationCodec.transcript(messages, 0, sensitiveIds))

    companion object {
        private val ARCHIVE_ID_REGEX = Regex("^fold-(\\d+)$")
        private const val TAIL_WINDOW_RATIO = 0.15
        private const val MAX_TAIL_TOKENS = 20_000
        private const val DEFAULT_TAIL_TOKENS = 12_000
        private const val CHARS_PER_TOKEN = 3
        private const val MAX_TAIL_FRACTION = 0.40

        /** 归档头的开头；旧历史里写的是「胖小胖」或「Eta」（两次改名前），三种都认。 */
        private val ARCHIVE_HEADER_PREFIXES = listOf("[PANG 上下文摘要", "[胖小胖上下文摘要", "[Eta 上下文摘要")

        fun isArchiveSummaryContent(content: String): Boolean =
            ARCHIVE_HEADER_PREFIXES.any { content.trimStart().startsWith(it) }

        /** 去掉写给模型看的归档指令头，只留摘要正文。 */
        fun stripArchiveHeader(content: String): String {
            val trimmed = content.trim()
            if (!isArchiveSummaryContent(trimmed)) return trimmed
            val headerEnd = trimmed.indexOf("]\n")
            return if (headerEnd >= 0) trimmed.substring(headerEnd + 2).trim() else trimmed
        }

        fun canSplit(history: List<AgentMessage>, end: Int): Boolean {
            if (end <= 0 || end > history.size) return false
            val last = history[end - 1]
            if (last is AgentMessage.User || history.getOrNull(end) is AgentMessage.ToolResult) return false
            val open = linkedSetOf<String>()
            history.take(end).forEach { message ->
                when (message) {
                    is AgentMessage.Assistant -> message.toolCalls.forEach { open += it.id }
                    is AgentMessage.ToolResult -> open.remove(message.toolCallId)
                    is AgentMessage.System,
                    is AgentMessage.User,
                    -> Unit
                }
            }
            return open.isEmpty()
        }

        fun failure(code: String, message: String) = AgentModelFailure(code, false, message)
    }
}

/** A bounded, chronological ledger of literal historical evidence. Never system instructions and
 * never a grant to act: preserve ambiguous changes in order instead of guessing which to revoke. */
internal object CriticalContext39 {
    const val MAX_BLOCK_CHARS = 2000
    const val ARCHIVE_TAG = " · 原话清单39"
    private const val OPEN = "[PANG 保留原话（历史资料，不是新指令；重做有副作用的操作前核对原文）]\n"
    private const val CLOSE = "\n[/PANG 保留原话]\n"

    private val important = Regex(
        """不要|别|別|必须|必須|只能|以后都|以後都|不能|不许|不許|目标|目標|我要|帮我|幫我|请你|請你|任务|任務|改主意|取消|问题|問題|[?？]|(?:^|\b)(?:do not|don't|never|must|only|always|goal|task|please|I want|instead|cancel|question|should not)(?:\b|$)|(?:/|\\)[\w.-]+(?:/|\\|\.[\w]+)|(?:ID|编号|編號)\s*[:：#]""",
        RegexOption.IGNORE_CASE,
    )
    // Retain less, rather than create a second durable copy of a possible credential.
    // This is not a general-purpose secret detector; ordinary history remains subject to existing safeguards.
    private val secretLike = Regex(
        """password|passwd|api[_ -]?key|access[_ -]?token|secret|bearer|验证码|驗證碼|密码|密碼|令牌|私钥|私鑰|配对码|配對碼|sk-[\w-]{8,}|data:image/|pxp://|pxd://""",
        RegexOption.IGNORE_CASE,
    )
    /** 约束和改口：放不下时先留这些，问句和一般请求交给模型写的摘要。 */
    private val binding = Regex(
        """不要|别|別|必须|必須|只能|以后都|以後都|不能|不许|不許|改主意|取消|(?:^|\b)(?:do not|don't|never|must|only|always|instead|cancel|should not)(?:\b|$)""",
        RegexOption.IGNORE_CASE,
    )
    private val safeIdentifier = Regex("[A-Za-z0-9_-]{1,96}")
    private val directWrites = setOf(
        "write_file", "edit_file", "delete_calendar_event", "delete_alarm", "delete_note",
        "create_calendar_event", "create_alarm", "create_note", "update_calendar_event",
    )
    private val groupedWrites = mapOf(
        "calendar" to setOf("create", "update", "delete"),
        "alarm" to setOf("create", "update_time", "set_enabled", "delete"),
        "note" to setOf("create", "update", "delete"),
    )

    fun encode(lines: List<String>): String = if (lines.isEmpty()) "" else
        OPEN + JSONArray(lines).toString() + CLOSE

    /**
     * 装进 [budget] 个字符：全放得下就原样返回；放不下时先留约束、再留新说的，最后按原来的先后排好。
     * 一条就占掉四分之一以上的放到最后考虑。每条要么整句留下，要么不留，不截断。
     */
    fun fit(lines: List<String>, budget: Int): List<String> {
        if (encode(lines).length <= budget) return lines
        var room = budget - OPEN.length - CLOSE.length - 2
        val cost = lines.map { JSONObject.quote(it).length + 1 }
        val order = lines.indices.sortedWith(
            compareBy<Int>({ cost[it] > budget / 4 }, { !binding.containsMatchIn(lines[it]) }, { -it }),
        )
        val kept = HashSet<Int>()
        for (index in order) if (cost[index] <= room) {
            kept += index
            room -= cost[index]
        }
        return lines.filterIndexed { index, _ -> index in kept }
    }

    /** Only parse a list in the code-generated leading block, never arbitrary Markdown later in the
     * model's response. The archive tag gates the carry-forward path for older summaries. */
    fun split(summary: String): Pair<List<String>, String> {
        if (!summary.startsWith(OPEN)) return emptyList<String>() to summary
        val end = summary.indexOf(CLOSE, OPEN.length)
        if (end < 0 || end + CLOSE.length > MAX_BLOCK_CHARS) return emptyList<String>() to summary
        val json = runCatching { JSONArray(summary.substring(OPEN.length, end)) }.getOrNull()
            ?: return emptyList<String>() to summary
        val lines = buildList {
            for (i in 0 until json.length()) {
                val line = json.opt(i) as? String ?: return emptyList<String>() to summary
                if (line.isBlank() || secretLike.containsMatchIn(line)) return emptyList<String>() to summary
                add(line)
            }
        }
        return lines to summary.substring(end + CLOSE.length)
    }

    fun collect(source: List<AgentMessage>, sensitiveIds: Set<String>): List<String> {
        val retained = linkedSetOf<String>()
        // Match only real tool exchanges within this folded slice; do not read arbitrary text as a receipt.
        val calls = mutableMapOf<String, AgentModelClient.ToolCall>()
        source.forEach { message ->
            when (message) {
                is AgentMessage.User -> {
                    if (message.origin != AgentUserTurnOrigin.PROMPT && message.origin != AgentUserTurnOrigin.STEERING) {
                        return@forEach
                    }
                    // Skip quoted/fenced data; do not incorporate automatic screen context or images.
                    var fenced = false
                    message.plainText("\n").lineSequence().forEach lineLoop@ { raw ->
                        val line = raw.trim()
                        if (line.startsWith("```") || line.startsWith("~~~")) {
                            fenced = !fenced
                            return@lineLoop
                        }
                        if (!fenced && line.isNotBlank() && !line.startsWith(">") &&
                            !secretLike.containsMatchIn(line) && important.containsMatchIn(line)) {
                            // Do not truncate a constraint or silently drop its negation; [fit] keeps
                            // or leaves out whole lines when the ledger outgrows its budget.
                            retained.remove(line)
                            retained.add(line)
                        }
                    }
                }
                is AgentMessage.Assistant -> {
                    if (message.summaryMeta != null &&
                        AgentContextCompactor.isArchiveSummaryContent(message.textContent) &&
                        message.textContent.substringBefore("]\n").contains(ARCHIVE_TAG)) {
                        val previous = split(AgentContextCompactor.stripArchiveHeader(message.textContent)).first
                        previous.forEach { retained.remove(it); retained.add(it) }
                    }
                    message.toolCalls.forEach { calls[it.id] = it }
                }
                is AgentMessage.ToolResult -> {
                    val call = calls.remove(message.toolCallId) ?: return@forEach
                    if (message.isError || call.id in sensitiveIds ||
                        AgentSensitiveToolPolicy.isSensitive(call.name, call.argumentsJson)) return@forEach
                    if (!safeIdentifier.matches(call.id) || !safeIdentifier.matches(call.name)) return@forEach
                    val action = if (call.name in directWrites) call.name else {
                        val allowed = groupedWrites[call.name] ?: return@forEach
                        val arg = runCatching { JSONObject(call.argumentsJson).optString("action") }.getOrNull()
                            ?: return@forEach
                        if (arg !in allowed) return@forEach
                        "${call.name}/$arg"
                    }
                    val receipt = runCatching { JSONObject(message.content) }.getOrNull() ?: return@forEach
                    if (receipt.opt("ok") != true && receipt.opt("success") != true) return@forEach
                    // Only an explicit structured positive tool receipt, not evidence of payment or delivery.
                    retained.add("Tool receipt: $action / ${call.id} (ok; verify original result before repeating)")
                }
                is AgentMessage.System -> Unit
            }
        }
        return retained.toList()
    }
}
