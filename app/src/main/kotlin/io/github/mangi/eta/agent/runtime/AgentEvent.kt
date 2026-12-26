package io.github.mangi.eta.agent.runtime

import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.CitationSource
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.core.toSafeLogToken

internal sealed interface AgentEvent {
    fun toLogLine(): String

    data class RunPerformance(val summary: RunPerformanceSummary) : AgentEvent {
        override fun toLogLine(): String =
            "run_performance elapsed_ms=${summary.elapsedMs}, requests=${summary.requests}, tools=${summary.toolCalls}"
    }

    enum class AssistantBlockKind {
        TEXT,
        THINKING,
        TOOL_CALL,
    }

    data class GuiControlChanged(val status: GuiControlStatus) : AgentEvent {
        override fun toLogLine(): String = "gui_control_changed status=${status.wireValue}"
    }

    data class ContextCompaction(
        val operationId: String,
        val phase: String,
        val tokensBefore: Int? = null,
        val tokensAfter: Int? = null,
        val reasonCode: String = "",
        val usage: AgentTokenUsage? = null,
        val archiveId: String = "",
        /** 压缩完成时的摘要正文与覆盖轮数，界面点「已压缩」时看（上游 8e59bee1）。 */
        val summaryText: String = "",
        val coveredUserTurns: Int = 0,
        /** 失败时携带受控错误文案（仅来自内部错误类型，不进入日志），自动压缩失败也可直接展示具体原因。 */
        val errorDetail: String = "",
    ) : AgentEvent {
        val displayMessage: String get() = when (phase) {
            PHASE_STARTED -> AppStrings.get(R.string.compaction_notice_running, "正在压缩上下文…")
            PHASE_BACKGROUND_STARTED -> AppStrings.get(R.string.compaction_notice_background_started, "正在后台整理较早的对话。")
            PHASE_BACKGROUND_DISCARDED -> AppStrings.get(R.string.compaction_notice_background_discarded, "后台整理结果已作废，原始上下文已保留。")
            PHASE_COMPLETED -> {
                if (archiveId.isNotBlank()) {
                    AppStrings.get(R.string.compaction_notice_done_with_id, "上下文已压缩（%1\$s），用量将在下一次模型响应后更新。", archiveId)
                } else {
                    AppStrings.get(R.string.compaction_notice_done, "上下文已压缩，用量将在下一次模型响应后更新。")
                }
            }
            else -> errorDetail.takeIf(String::isNotBlank) ?: AppStrings.get(R.string.compaction_notice_failed, "上下文压缩失败，原始上下文已保留。")
        }
        override fun toLogLine(): String = buildString {
            append("context_compaction phase=").append(phase.toSafeLogToken())
            append(", before=").append(tokensBefore)
            append(", after=").append(tokensAfter)
            append(", code=").append(reasonCode.toSafeLogToken())
            if (archiveId.isNotBlank()) append(", archive_id=").append(archiveId.toSafeLogToken())
            if (coveredUserTurns > 0) append(", covered=").append(coveredUserTurns)
            usage?.let { u ->
                append(", in=").append(u.inputTokens)
                append(", cache=").append(u.cachedTokens)
                append(", cache_write=").append(u.cacheWriteTokens)
                append(", out=").append(u.outputTokens)
            }
        }

        companion object {
            const val PHASE_STARTED = "started"
            const val PHASE_COMPLETED = "completed"
            /** 后台开始整理较早的对话；前台不锁输入、不显示「正在压缩」（etax/design/05 §6）。 */
            const val PHASE_BACKGROUND_STARTED = "background_started"
            /** 后台结果作废（被压范围被编辑/删除，或后台失败）；只用于收起界面上的后台小点。 */
            const val PHASE_BACKGROUND_DISCARDED = "background_discarded"
            fun isBackgroundPhase(phase: String) = phase == PHASE_BACKGROUND_STARTED || phase == PHASE_BACKGROUND_DISCARDED
            const val PHASE_FAILED = "failed"
            /** 进行中的展示文案同时是 UI 判定运行态的依据，改动必须与 UI 侧同步。 */
            const val RUNNING_DETAIL = "正在压缩上下文…"
        }
    }

    data class RunStarted(
        val initialImages: Int,
        val initialImageBytes: Int,
        val toolCount: Int,
        val terminalTools: Boolean
    ) : AgentEvent {
        override fun toLogLine(): String =
            "run_started images=$initialImages, image_bytes=$initialImageBytes, tools=$toolCount, terminal=$terminalTools"
    }

    data class RoundStarted(
        val round: Int,
        val messageCount: Int
    ) : AgentEvent {
        override fun toLogLine(): String =
            "round_started round=$round, messages=$messageCount"
    }

    data class ModelRetryScheduled(
        val round: Int,
        val attempt: Int,
        val maxAttempts: Int,
        val delayMs: Int,
        val reasonCode: String,
    ) : AgentEvent {
        val displayMessage: String
            get() = AppStrings.get(R.string.model_retry_notice, "模型请求暂时中断，%1\$d 秒后重试（%2\$d/%3\$d）；此前工具结果已保留。", delayMs / 1000, attempt, maxAttempts)

        override fun toLogLine(): String =
            "model_retry_scheduled round=$round, attempt=$attempt, delay_ms=$delayMs, code=${reasonCode.toSafeLogToken()}"
    }

    data class ProviderRequestStarted(
        val round: Int
    ) : AgentEvent {
        override fun toLogLine(): String =
            "provider_request_started round=$round"
    }

    data class ProviderResponseStarted(
        val round: Int,
        val httpCode: Int
    ) : AgentEvent {
        override fun toLogLine(): String =
            "provider_response_started round=$round, http_code=$httpCode"
    }

    data class AssistantBlockStart(
        val round: Int,
        val kind: AssistantBlockKind,
        val index: Int,
        val blockId: String? = null,
        val name: String? = null,
        val startedAtEpochMs: Long? = null,
    ) : AgentEvent {
        override fun toLogLine(): String =
            "assistant_block_start round=$round, kind=$kind, index=$index, " +
                "name=${name.toSafeLogToken()}"
    }

    data class AssistantBlockDelta(
        val round: Int,
        val kind: AssistantBlockKind,
        val index: Int,
        val deltaChars: Int,
        val delta: String,
    ) : AgentEvent {
        override fun toLogLine(): String =
            "assistant_block_delta round=$round, kind=$kind, index=$index, chars=$deltaChars"
    }

    data class AssistantBlockEnd(
        val round: Int,
        val kind: AssistantBlockKind,
        val index: Int,
        val blockId: String? = null,
        val name: String? = null,
        val contentChars: Int,
        val replacementContent: String? = null,
        val elapsedMs: Long? = null,
        val sources: List<CitationSource> = emptyList(),
    ) : AgentEvent {
        override fun toLogLine(): String =
            "assistant_block_end round=$round, kind=$kind, index=$index, " +
                "name=${name.toSafeLogToken()}, chars=$contentChars" +
                if (sources.isNotEmpty()) ", sources=${sources.size}" else ""
    }

    data class AssistantReceived(
        val round: Int,
        val contentChars: Int,
        val reasoningContent: String,
        val toolNames: List<String>
    ) : AgentEvent {
        override fun toLogLine(): String =
            "assistant_received round=$round, content_chars=$contentChars, " +
                "reasoning_chars=${reasoningContent.length}, tool_count=${toolNames.size}, " +
                "tools=${toolNames.take(MAX_LOGGED_TOOL_NAMES).map { it.toSafeLogToken() }}"
    }

    data class UsageReceived(
        val round: Int,
        val usage: AgentTokenUsage
    ) : AgentEvent {
        override fun toLogLine(): String =
            "usage_received round=$round, kind=${(usage.requestKind ?: AgentTokenUsage.REQUEST_KIND_CHAT).toSafeLogToken()}, " +
                "ctx=${usage.contextTokens}, in=${usage.inputTokens}, out=${usage.outputTokens}, " +
                "reasoning=${usage.reasoningTokens}, cache=${usage.cachedTokens}, cache_write=${usage.cacheWriteTokens}"
    }

    /**
     * 交卷前自检触发了一次（etax/design/10 第一期）：模型准备交卷时还有没解决的失败，运行时让它先复核再答。
     * [failures] 是列给模型的失败条数，[reason] 是 [io.github.mangi.eta.agent.model.CompletionGate.Reason.wire]。
     */
    data class CompletionReview(
        val round: Int,
        val failures: Int,
        val reason: String,
    ) : AgentEvent {
        override fun toLogLine(): String =
            "completion_review round=$round, failures=$failures, reason=${reason.toSafeLogToken()}"
    }

    data class UserSupplementReceived(
        val index: Int,
        val text: String
    ) : AgentEvent {
        override fun toLogLine(): String =
            "user_supplement_received index=$index, chars=${text.length}"
    }

    data class ToolStarted(
        val round: Int,
        val toolCallId: String,
        val name: String,
        val argsPreview: String,
        val command: String? = null,
    ) : AgentEvent {
        override fun toLogLine(): String =
            "tool_started round=$round, name=${name.toSafeLogToken()}, " +
                "args_chars=${argsPreview.length}, command_chars=${command?.length ?: 0}"
    }

    data class ToolFinished(
        val round: Int,
        val toolCallId: String,
        val name: String,
        val resultSummary: String,
        val imageCount: Int,
        val imageBytes: Int,
        /** 可选：旧版本 Runtime 不发送，消费端缺省时回退到摘要文本判断。 */
        val success: Boolean? = null,
        val command: String? = null,
        /** Bounded tool subphase durations; no result content or arbitrary metric names. */
        val timingMs: Map<String, Long> = emptyMap(),
        /** 失败时的错误码（只记码，不记内容），供运行摘要统计失败原因（etax/design/11 第零期）。 */
        val failureCode: String? = null,
    ) : AgentEvent {
        override fun toLogLine(): String =
            "tool_finished round=$round, name=${name.toSafeLogToken()}, " +
                "${resultSummary.toSafeResultLogFields()}, images=$imageCount, image_bytes=$imageBytes"
    }

    data class SubagentProgress(
        val round: Int,
        val toolCallId: String,
        val subagentId: String,
        val subagentType: String,
        val snapshotJson: String,
    ) : AgentEvent {
        override fun toLogLine(): String =
            "subagent_progress round=$round, id=${subagentId.toSafeLogToken()}, " +
                "type=${subagentType.toSafeLogToken()}, chars=${snapshotJson.length}"
    }

    /** 一次工具调用做到哪了（按路线操作：第几步、在点什么）。只改正在跑的那一行，不进恢复存档。 */
    data class ToolProgress(
        val round: Int,
        val toolCallId: String,
        val name: String,
        val text: String,
    ) : AgentEvent {
        override fun toLogLine(): String =
            "tool_progress round=$round, name=${name.toSafeLogToken()}, chars=${text.length}"
    }

    data class HostedToolStarted(
        val round: Int,
        val toolCallId: String,
        val name: String,
    ) : AgentEvent {
        override fun toLogLine(): String =
            "hosted_tool_started round=$round, name=${name.toSafeLogToken()}"
    }

    data class HostedToolFinished(
        val round: Int,
        val toolCallId: String,
        val name: String,
        val success: Boolean,
    ) : AgentEvent {
        override fun toLogLine(): String =
            "hosted_tool_finished round=$round, name=${name.toSafeLogToken()}, success=$success"
    }

    data class ToolImagesAttached(
        val round: Int,
        val toolName: String,
        val imageCount: Int,
        val imageBytes: Int
    ) : AgentEvent {
        override fun toLogLine(): String =
            "tool_images_attached round=$round, name=${toolName.toSafeLogToken()}, " +
                "images=$imageCount, image_bytes=$imageBytes"
    }

    data class RunFinished(
        val round: Int,
        val contentChars: Int
    ) : AgentEvent {
        override fun toLogLine(): String =
            "run_finished round=$round, content_chars=$contentChars"
    }

    data class RunFailed(
        val reason: String
    ) : AgentEvent {
        override fun toLogLine(): String =
            "run_failed reason_chars=${reason.length}"
    }
}

private const val MAX_LOGGED_TOOL_NAMES = 8
private const val RESULT_CODE_MARKER = "code="

/** 摘要字段分隔符：旧格式用逗号，人文化摘要用间隔号。 */
private val RESULT_FIELD_SEPARATORS = listOf(", ", " · ")

private fun String.toSafeResultLogFields(): String = buildString {
    append("summary_chars=").append(this@toSafeResultLogFields.length)
    extractResultCode()?.let { resultCode ->
        append(", code=").append(resultCode.toSafeLogToken())
    }
}

private fun String.extractResultCode(): String? {
    val fieldStart = when {
        startsWith(RESULT_CODE_MARKER) -> 0
        else -> RESULT_FIELD_SEPARATORS
            .mapNotNull { separator ->
                indexOf(separator + RESULT_CODE_MARKER)
                    .takeIf { it >= 0 }
                    ?.plus(separator.length)
            }
            .minOrNull() ?: return null
    }
    val valueStart = fieldStart + RESULT_CODE_MARKER.length
    val valueEnd = RESULT_FIELD_SEPARATORS
        .mapNotNull { separator ->
            indexOf(separator, startIndex = valueStart).takeIf { it >= 0 }
        }
        .minOrNull() ?: length
    return substring(valueStart, valueEnd)
}
