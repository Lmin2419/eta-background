package io.github.mangi.eta.ui.components

import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.SystemNoticeCode
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.ToolActivityStatusUi
import io.github.mangi.eta.ui.model.UserMessageUi
import org.junit.Assert.assertEquals
import org.junit.Test

class AgentChatFinalResultTest {

    @Test
    fun onlyLastAgentMessageOfEachTurnIsFinalResult() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "查一下资料"),
            AgentMessageUi(id = "agent-1", content = "我来帮你搜索。"),
            toolActivity("tool-1"),
            AgentMessageUi(id = "agent-2", content = "从搜索结果可以看到……"),
            toolActivity("tool-2"),
            AgentMessageUi(id = "agent-3", content = "最终答案"),
        )

        assertEquals(setOf("agent-3"), resolveFinalResultMessageIds(messages))
    }

    @Test
    fun aTurnOpenedByATriggerMarkerEndsThePreviousTurn() {
        // 电脑会话：子代理结束开启的新一轮前面没有用户消息，靠轮次开头标记分界。
        val messages = listOf(
            UserMessageUi(id = "u-1", content = "派个子代理"),
            AgentMessageUi(id = "a-1", content = "已派出"),
            io.github.mangi.eta.ui.model.SystemNoticeMessageUi(id = "trigger-6",
                code = io.github.mangi.eta.ui.model.SystemNoticeCode.Marker, detail = null),
            AgentMessageUi(id = "a-2", content = "子代理做完了"),
        )
        assertEquals(setOf("a-2"), resolveFinalResultMessageIds(messages))
        assertEquals(setOf("a-1", "a-2"), resolveFinalResultMessageIds(messages, boundaryIds = setOf("trigger-6")))
    }

    @Test
    fun multipleTurnsEachHaveTheirOwnFinalResult() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "第一问"),
            AgentMessageUi(id = "agent-1", content = "第一答"),
            UserMessageUi(id = "user-2", content = "第二问"),
            AgentMessageUi(id = "agent-2", content = "中间步骤"),
            toolActivity("tool-1"),
            AgentMessageUi(id = "agent-3", content = "第二答"),
        )

        assertEquals(setOf("agent-1", "agent-3"), resolveFinalResultMessageIds(messages))
    }

    @Test
    fun turnInterruptedAfterToolKeepsPreviousAgentMessageAsFinalResult() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "任务"),
            AgentMessageUi(id = "agent-1", content = "我先试试。"),
            toolActivity("tool-1"),
        )

        assertEquals(setOf("agent-1"), resolveFinalResultMessageIds(messages))
    }

    @Test
    fun turnWithoutAgentMessageProducesNoFinalResult() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "任务"),
            toolActivity("tool-1"),
        )

        assertEquals(emptySet<String>(), resolveFinalResultMessageIds(messages))
    }

    @Test
    fun streamingTurnDoesNotMarkIntermediateMessageAsFinalResult() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "任务"),
            AgentMessageUi(id = "agent-1", content = "我来帮你搜索。"),
            toolActivity("tool-1"),
        )

        assertEquals(
            emptySet<String>(),
            resolveFinalResultMessageIds(messages, isStreaming = true),
        )
    }

    @Test
    fun streamingKeepsFinalResultOfCompletedEarlierTurns() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "第一问"),
            AgentMessageUi(id = "agent-1", content = "第一答"),
            UserMessageUi(id = "user-2", content = "第二问"),
            AgentMessageUi(id = "agent-2", content = "中间步骤"),
            toolActivity("tool-1"),
        )

        assertEquals(
            setOf("agent-1"),
            resolveFinalResultMessageIds(messages, isStreaming = true),
        )
    }

    @Test
    fun streamingEndRestoresFinalResultOfLastTurn() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "任务"),
            AgentMessageUi(id = "agent-1", content = "中间步骤"),
            toolActivity("tool-1"),
            AgentMessageUi(id = "agent-2", content = "最终答案"),
        )

        assertEquals(
            emptySet<String>(),
            resolveFinalResultMessageIds(messages, isStreaming = true),
        )
        assertEquals(
            setOf("agent-2"),
            resolveFinalResultMessageIds(messages, isStreaming = false),
        )
    }

    /** 28.2（上游 54378acd）：停止、报错、中断、空结果的那一轮也有操作行，可以直接重试。 */
    @Test
    fun stoppedAndFailedNoticesAreFinalResultsSoRetryAppears() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "你好"),
            SystemNoticeMessageUi(id = "stopped-1", code = SystemNoticeCode.Stopped),
            UserMessageUi(id = "user-2", content = "再试一次"),
            SystemNoticeMessageUi(id = "retry-1", code = SystemNoticeCode.ModelRetry, detail = "第 1 次"),
            SystemNoticeMessageUi(id = "failed-2", code = SystemNoticeCode.RuntimeFailed, detail = "网络中断"),
            UserMessageUi(id = "user-3", content = "恢复"),
            SystemNoticeMessageUi(id = "interrupted-3", code = SystemNoticeCode.Interrupted),
            UserMessageUi(id = "user-4", content = "空回复"),
            SystemNoticeMessageUi(id = "empty-4", code = SystemNoticeCode.EmptyResult),
        )
        assertEquals(
            setOf("stopped-1", "failed-2", "interrupted-3", "empty-4"),
            resolveFinalResultMessageIds(messages, isStreaming = false),
        )
    }

    @Test
    fun failureAfterPartialAnswerMovesTheActionsToTheFailureNotice() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "查资料"),
            AgentMessageUi(id = "agent-partial", content = "正在查询"),
            toolActivity("tool-1"),
            SystemNoticeMessageUi(id = "failed-1", code = SystemNoticeCode.RuntimeFailed, detail = "超时"),
        )
        assertEquals(emptySet<String>(), resolveFinalResultMessageIds(messages, isStreaming = true))
        assertEquals(setOf("failed-1"), resolveFinalResultMessageIds(messages, isStreaming = false))
    }

    /** 压缩、执行统计、通用小胶囊、角色扮演「改写失败」都不抢这一轮回答的操作行。 */
    @Test
    fun maintenanceNoticesDoNotStealTheAnswerActions() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "你好"),
            AgentMessageUi(id = "agent-1", content = "正常回答"),
            SystemNoticeMessageUi(id = "compaction-1", code = SystemNoticeCode.ContextCompaction, archiveId = "fold-1"),
            SystemNoticeMessageUi(id = "assistant-run-performance", code = SystemNoticeCode.RunPerformance, detail = "{}"),
            SystemNoticeMessageUi(id = "marker-1", code = SystemNoticeCode.Marker, detail = "{\"title\":\"复核\"}"),
            SystemNoticeMessageUi(id = "rewrite-result-run1", code = SystemNoticeCode.RuntimeFailed, detail = "改写失败"),
        )
        assertEquals(setOf("agent-1"), resolveFinalResultMessageIds(messages, isStreaming = false))
    }

    private fun toolActivity(id: String): AgentChatMessageUi = ToolActivityMessageUi(
        id = id,
        toolName = "browser_use",
        status = ToolActivityStatusUi.Success,
        argumentsSummary = "query",
    )
}
