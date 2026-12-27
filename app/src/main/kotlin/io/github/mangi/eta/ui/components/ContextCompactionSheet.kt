package io.github.mangi.eta.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.AgentContextCompactor
import io.github.mangi.eta.agent.model.CriticalContext39
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.ui.markdown.MarkdownTone
import io.github.mangi.eta.ui.markdown.StaticMarkdown
import io.github.mangi.eta.ui.model.CompactionStatus
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.model.compactionStatus
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Text

/** 对话 history 里某次压缩留下的摘要（去掉了写给模型的归档指令头）。 */
@Immutable
internal data class CompactionHistoryEntry(
    val archiveId: String,
    val summaryText: String,
    val coveredUserTurns: Int?,
)

@Immutable
internal data class CompactionHistoryIndex(val byArchiveId: Map<String, CompactionHistoryEntry> = emptyMap()) {
    fun resolve(archiveId: String): CompactionHistoryEntry? = archiveId.takeIf(String::isNotBlank)?.let(byArchiveId::get)

    companion object {
        val Empty = CompactionHistoryIndex()
    }
}

/**
 * 28.2 之前压缩的对话，提示里没存摘要正文；从当前对话的 history 里按归档号反查（上游 8e59bee1）。
 * 只能找回还在 history 里的那份——被后来的压缩合并掉的旧归档找不回，面板里如实说明。
 */
internal val LocalCompactionHistorySummaries = staticCompositionLocalOf { CompactionHistoryIndex.Empty }

internal fun extractCompactionHistoryIndex(history: List<AgentModelClient.ConversationMessage>): CompactionHistoryIndex {
    if (history.isEmpty()) return CompactionHistoryIndex.Empty
    val byArchiveId = linkedMapOf<String, CompactionHistoryEntry>()
    history.forEach { message ->
        if (message.compactionArchiveId.isBlank()) return@forEach
        if (!message.contextSummary && !AgentContextCompactor.isArchiveSummaryContent(message.content)) return@forEach
        val cleaned = AgentContextCompactor.stripArchiveHeader(message.content)
        if (cleaned.isBlank()) return@forEach
        byArchiveId[message.compactionArchiveId] = CompactionHistoryEntry(
            archiveId = message.compactionArchiveId,
            summaryText = cleaned,
            coveredUserTurns = message.compactedUserTurns.takeIf { it > 0 },
        )
    }
    return if (byArchiveId.isEmpty()) CompactionHistoryIndex.Empty else CompactionHistoryIndex(byArchiveId)
}

/** 完成的压缩才有归档号；进行中、失败的没有，胶囊不可点。 */
internal fun SystemNoticeMessageUi.canInspectCompaction(): Boolean = compactionStatus() == CompactionStatus.Succeeded && archiveId.isNotBlank()

/** 胶囊上的短字：「上下文已压缩 · 覆盖 12 轮」，不知道轮数时带归档号。 */
@Composable
internal fun compactionMarkerLabel(message: SystemNoticeMessageUi, coveredUserTurns: Int?): String = buildList {
    add(stringResource(R.string.compaction_marker_done))
    when {
        coveredUserTurns != null && coveredUserTurns > 0 ->
            add(pluralStringResource(R.plurals.compaction_covered_turns_short, coveredUserTurns, coveredUserTurns))
        message.archiveId.isNotBlank() -> add(message.archiveId)
    }
}.joinToString(" · ")

/**
 * 压缩摘要面板：标题下一行写覆盖轮数、压缩前用量、摘要长度和耗时；正文按 Markdown 排版、可选择；
 * 左上「复制」复制整份摘要。没存正文的老记录说明原因，不放空白。
 */
@Composable
internal fun ContextCompactionSheet(
    show: Boolean,
    message: SystemNoticeMessageUi,
    summaryText: String?,
    coveredUserTurns: Int?,
    onDismiss: () -> Unit,
) {
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val (retainedLines, body) = remember(summaryText) { CriticalContext39.split(summaryText?.trim().orEmpty()) }
    val retainedTitle = stringResource(R.string.history_compaction_retained_title)
    val copyContent = if (retainedLines.isEmpty()) body else buildString {
        append(retainedTitle).append('\n')
        retainedLines.forEach { append("• ").append(it).append('\n') }
        append('\n').append(body)
    }
    var copied by remember(copyContent) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1_400L)
            copied = false
        }
    }
    val meta = buildList {
        if (coveredUserTurns != null && coveredUserTurns > 0) {
            add(pluralStringResource(R.plurals.compaction_sheet_covered_turns, coveredUserTurns, coveredUserTurns))
        }
        message.tokensBefore?.takeIf { it > 0 }?.let { before ->
            add(stringResource(R.string.compaction_sheet_tokens_before, formatExactTokenCount(before)))
        }
        message.usage?.outputTokens?.takeIf { it > 0 }?.let { out ->
            add(stringResource(R.string.compaction_sheet_summary_tokens, formatExactTokenCount(out)))
        }
        message.usage?.llmMs?.takeIf { it > 0L }?.let { add(formatStatDuration(it)) }
    }.joinToString(" · ").takeIf(String::isNotBlank)
    EtaSheet(
        show = show,
        title = stringResource(R.string.compaction_sheet_title),
        summary = meta,
        onDismissRequest = onDismiss,
        scrollContent = true,
        startAction = if (copyContent.isEmpty()) null else {
            {
                EtaSheetTextAction(stringResource(if (copied) R.string.copy_copied else R.string.ui_copy_4edd1d), {
                    clipboardManager.setText(AnnotatedString(copyContent))
                    copied = true
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                })
            }
        },
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            if (copyContent.isNotEmpty()) {
                SelectionContainer {
                    Column(Modifier.fillMaxWidth()) {
                        if (retainedLines.isNotEmpty()) {
                            Text(retainedTitle, style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary)
                            retainedLines.forEach { line ->
                                Text("• $line", modifier = Modifier.padding(top = 8.dp),
                                    style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary)
                            }
                            Text(stringResource(R.string.history_compaction_retained_note),
                                modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
                                style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
                        }
                        StaticMarkdown(content = body, tone = MarkdownTone.Answer, modifier = Modifier.fillMaxWidth())
                    }
                }
            } else {
                Text(
                    stringResource(R.string.compaction_sheet_empty_legacy),
                    style = EtaTheme.type.body,
                    color = EtaTheme.colors.textSecondary,
                )
            }
            Text(
                stringResource(R.string.compaction_sheet_footer_note),
                modifier = Modifier.padding(top = 16.dp),
                style = EtaTheme.type.footnote,
                color = EtaTheme.colors.textTertiary,
            )
        }
    }
}
