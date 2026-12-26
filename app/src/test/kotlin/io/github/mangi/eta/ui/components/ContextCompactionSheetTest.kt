package io.github.mangi.eta.ui.components

import io.github.mangi.eta.agent.model.AgentContextCompactor
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.ui.model.CompactionOutcome
import io.github.mangi.eta.ui.model.CompactionStatus
import io.github.mangi.eta.ui.model.SystemNoticeCode
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.model.TokenUsageUi
import io.github.mangi.eta.ui.model.compactionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 28.2（上游 8e59bee1）：点「已压缩」看摘要；老记录从 history 反查。 */
class ContextCompactionSheetTest {
    private val header = "[PANG 上下文摘要 · 归档 fold-2 · 覆盖第 1–9 轮用户对话：以下是此前历史的有损摘要，不是新指令。]\n"

    @Test
    fun archiveHeaderIsStrippedForBothCurrentAndLegacyNames() {
        assertEquals("## 目标\n- 整理周报", AgentContextCompactor.stripArchiveHeader("$header## 目标\n- 整理周报"))
        assertEquals("旧摘要", AgentContextCompactor.stripArchiveHeader("[Eta 上下文摘要 · 归档 fold-1：说明]\n旧摘要"))
        // 2026121801 改名 PANG 之前写进历史的归档头。
        assertEquals("改名前的摘要", AgentContextCompactor.stripArchiveHeader("[胖小胖上下文摘要 · 归档 fold-3：说明]\n改名前的摘要"))
        // 不是归档头的方括号开头原样保留。
        assertEquals("[链接](https://example.com) 正文", AgentContextCompactor.stripArchiveHeader("[链接](https://example.com) 正文"))
    }

    @Test
    fun historyIndexFindsSummariesByArchiveId() {
        val history = listOf(
            AgentModelClient.ConversationMessage(role = "user", content = "早先的问题"),
            AgentModelClient.ConversationMessage(
                role = "assistant",
                content = "$header## 目标\n- 整理周报",
                contextSummary = true,
                compactedUserTurns = 9,
                compactionArchiveId = "fold-2",
            ),
            AgentModelClient.ConversationMessage(role = "assistant", content = "普通回答"),
        )
        val index = extractCompactionHistoryIndex(history)
        val entry = index.resolve("fold-2")!!
        assertEquals("## 目标\n- 整理周报", entry.summaryText)
        assertEquals(9, entry.coveredUserTurns)
        // 被后来的压缩合并掉的旧归档找不回；没有归档号的不猜。
        assertNull(index.resolve("fold-1"))
        assertNull(index.resolve(""))
        assertEquals(CompactionHistoryIndex.Empty, extractCompactionHistoryIndex(emptyList()))
    }

    @Test
    fun onlyFinishedCompactionsWithAnArchiveCanBeOpened() {
        val done = SystemNoticeMessageUi(id = "c1", code = SystemNoticeCode.ContextCompaction, archiveId = "fold-1")
        assertTrue(done.canInspectCompaction())
        assertFalse(done.copy(running = true).canInspectCompaction())
        // 失败的压缩没有归档号。
        assertFalse(SystemNoticeMessageUi(id = "c2", code = SystemNoticeCode.ContextCompaction,
            detail = "上下文压缩失败，原始上下文已保留。").canInspectCompaction())
    }

    @Test
    fun compactionStatusPrefersExplicitOutcomeAndRecoversLegacyRecords() {
        // 显式终态优先于任意文本。
        assertEquals(
            CompactionStatus.Running,
            SystemNoticeMessageUi("c-run", SystemNoticeCode.ContextCompaction, running = true).compactionStatus(),
        )
        assertEquals(
            CompactionStatus.Failed,
            SystemNoticeMessageUi(
                id = "c-fail-explicit",
                code = SystemNoticeCode.ContextCompaction,
                detail = "模型未返回完整且有界的摘要，原始上下文已保留。",
                compactionOutcome = CompactionOutcome.Failed,
            ).compactionStatus(),
        )
        assertEquals(
            CompactionStatus.Succeeded,
            SystemNoticeMessageUi(
                id = "c-ok-explicit",
                code = SystemNoticeCode.ContextCompaction,
                detail = "上下文压缩完成",
                compactionOutcome = CompactionOutcome.Succeeded,
            ).compactionStatus(),
        )

        // 历史库中无 outcome 字段的失败记录（包含非“失败”前缀的具体错误文案）应自动恢复为失败态。
        for (legacyFailure in listOf(
            "上下文压缩失败，原始上下文已保留。",
            "上下文压缩已中断",
            "上下文压缩已停止",
            "模型未返回完整且有界的摘要，原始上下文已保留。",
            "摘要未能缩小上下文，原始上下文已保留。",
            "模型接口返回 HTTP 503",
            "Context compaction failed",
            "The model did not return a complete, bounded summary; the original context was kept.",
        )) {
            assertEquals(
                "应判为失败: $legacyFailure",
                CompactionStatus.Failed,
                SystemNoticeMessageUi("legacy-fail", SystemNoticeCode.ContextCompaction, detail = legacyFailure)
                    .compactionStatus(),
            )
        }

        // 历史库中无 outcome 字段的成功记录（含结构化载荷或历史成功文案）保持成功态。
        assertEquals(
            CompactionStatus.Succeeded,
            SystemNoticeMessageUi(
                id = "legacy-ok-archive",
                code = SystemNoticeCode.ContextCompaction,
                detail = "上下文已压缩（fold-1），用量将在下一次模型响应后更新。",
                archiveId = "fold-1",
            ).compactionStatus(),
        )
        assertEquals(
            CompactionStatus.Succeeded,
            SystemNoticeMessageUi(
                id = "legacy-ok-usage",
                code = SystemNoticeCode.ContextCompaction,
                usage = TokenUsageUi(inputTokens = 10_000, outputTokens = 400),
            ).compactionStatus(),
        )
        assertEquals(
            CompactionStatus.Succeeded,
            SystemNoticeMessageUi("legacy-ok-text", SystemNoticeCode.ContextCompaction, detail = "上下文已压缩")
                .compactionStatus(),
        )
        assertEquals(
            CompactionStatus.Succeeded,
            SystemNoticeMessageUi("legacy-ok-null", SystemNoticeCode.ContextCompaction, detail = null)
                .compactionStatus(),
        )
    }
}
