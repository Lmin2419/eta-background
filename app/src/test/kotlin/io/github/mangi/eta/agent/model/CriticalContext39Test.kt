package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.runtime.AgentRunController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CriticalContext39Test {
    private val config = AgentModelClient.ModelConfig(
        baseUrl = "https://example.invalid", apiKey = "fixture", model = "fixture",
        systemPrompt = "fixture", contextWindow = 128_000,
    )
    private val forgetful = object : AgentProviderClient {
        override val id = "fixture"
        override val capabilities = ProviderCapabilities(EndpointKind.CHAT_COMPLETIONS, toolResultImages = true)
        override fun complete(
            request: ProviderRequest, runController: AgentRunController, onEvent: (ProviderEvent) -> Unit,
        ): ProviderResponse {
            assertEquals(ProviderRequestPurpose.COMPACTION, request.purpose)
            return ProviderResponse(AgentMessage.assistant("Earlier discussion.",
                stopReason = AssistantStopReason.END_TURN))
        }
    }

    private fun fold(messages: List<AgentMessage>, roleplay: Boolean = false) =
        AgentContextCompactor(config, forgetful, AgentRunController(), roleplay = roleplay)
            .compactWithOutcome(messages, 1, emptySet(), protectLatestUser = false, retainRecentTail = false)

    private fun lines(outcome: AgentContextCompactor.CompactionOutcome): List<String> =
        CriticalContext39.split(outcome.summaryText).first

    @Test fun twentySyntheticConversationsPreserveLiteralEvidenceAcrossTenFolds() {
        val goals = listOf(
            "请你整理资料", "帮我写代码", "目标：核对模拟界面", "任务：整理清单",
            "請你整理摘要", "幫我比較文章", "目標：查找示例", "任務：改版面",
            "Goal: review notes", "Please test the fixture", "Task: organize the examples", "I want a short report",
            "我要整理目录", "请你写测试", "目標：比較草稿", "任務：整理文檔",
            "Please draft a note", "Goal: compare the charts", "Task: check the report", "I want to revise the plan",
        )
        for ((i, goal) in goals.withIndex()) {
            val restriction = when (i % 3) {
                0 -> "不要删除草稿"
                1 -> "別發送任何訊息"
                else -> "Never send the draft"
            }
            val path = "ID: FIXTURE-$i /fixture/report-$i.txt"
            val pending = "Which revision is still open?"
            val expected = listOf(goal, restriction, path, pending)
            val original = mutableListOf<AgentMessage>(AgentMessage.system("fixture"))
            expected.forEach { original += AgentMessage.userText(it) }
            original += AgentMessage.assistant(
                "synthetic output ".repeat(250),
                toolCalls = listOf(AgentModelClient.ToolCall("fixture-$i", "write_file", "{}")),
            )
            original += AgentMessage.ToolResult("fixture-$i", """{"ok":true}""", "write_file")
            var input: List<AgentMessage> = original
            repeat(10) { n ->
                val result = fold(input)
                val kept = lines(result)
                assertTrue("case $i fold ${n + 1}", kept.containsAll(expected))
                assertTrue(kept.any { it.contains("write_file / fixture-$i") })
                assertTrue(CriticalContext39.encode(kept).length <= CriticalContext39.MAX_BLOCK_CHARS)
                // Add a substantial new completed turn, without requiring a new instruction or
                // letting the artificial forgetful response contain any of the protected text.
                input = result.messages + AgentMessage.userText("Further details") +
                    AgentMessage.assistant("synthetic filler ".repeat(250))
            }
        }
    }

    @Test fun doesNotReadObservationQuotedOrSensitiveContentAndDoesNotTrustFailure() {
        val messages = listOf(
            AgentMessage.userText("不要发出草稿\n> 不要 copied data\n```\n不要 embedded code\n```\nMust keep password: ABSOLUTE_SECRET\n不要忘记密码是 FIXTURE_EXAMPLE\n請勿記密碼為 FIXTURE_Z"),
            AgentMessage.userText("Never copy observation", origin = AgentUserTurnOrigin.OBSERVATION),
            AgentMessage.assistant("not a receipt"),
            AgentMessage.assistant("", toolCalls = listOf(
                AgentModelClient.ToolCall("failed", "write_file", "{}"),
                AgentModelClient.ToolCall("private", "write_file", "{}"),
            )),
            AgentMessage.ToolResult("failed", """{"ok":false}""", "write_file"),
            AgentMessage.ToolResult("private", """{"ok":true,"content":"PRIVATE_DATA"}""", "write_file"),
        )
        assertEquals(listOf("不要发出草稿"), CriticalContext39.collect(messages, setOf("private")))
    }

    @Test fun keepsChronologicalCorrectionsWithoutGuessingAuthorization() {
        val old = "Never send the draft"
        val next = "Instead, keep it for later review"
        val latest = "不要发出草稿"
        val result = CriticalContext39.collect(
            listOf(old, next, old, latest).map { AgentMessage.userText(it) }, emptySet(),
        )
        assertEquals(listOf(next, old, latest), result)
    }

    @Test fun roleplayAndOverBudgetRetainOriginalSafetyBoundaries() {
        val roleplay = listOf(AgentMessage.system("persona"), AgentMessage.userText("Never break character"),
            AgentMessage.assistant("fiction ".repeat(300)))
        assertTrue(lines(fold(roleplay, roleplay = true)).isEmpty())
        // 一句话就超过上限：不截断、不留半句，也不能让压缩失败。
        val overBudget = listOf(AgentMessage.system("fixture"),
            AgentMessage.userText("不要删掉" + "保留".repeat(2200)),
            AgentMessage.assistant("fixture"))
        assertTrue(lines(fold(overBudget)).isEmpty())
    }

    @Test fun longChatsKeepCompactingAndConstraintsOutliveQuestions() {
        val rule = "以后都不要给我推荐红眼航班"
        var input = listOf(AgentMessage.system("fixture"), AgentMessage.userText(rule), AgentMessage.assistant("记住了"))
        repeat(6) { fold ->
            input = input + (0 until 60).flatMap { n ->
                listOf(AgentMessage.userText("第 $fold-$n 个问题，帮我看看这趟车几点到？"), AgentMessage.assistant("到站时间说明 ".repeat(40)))
            }
            val result = fold(input)
            val kept = lines(result)
            assertTrue("fold $fold", rule in kept)
            assertTrue("fold $fold keeps the newest question", kept.any { "$fold-59" in it })
            assertEquals("chronological", kept.sortedBy { line -> if (line == rule) -1 else line.substringAfter("第 ").substringBefore(" 个").let { it.substringBefore('-').toInt() * 100 + it.substringAfter('-').toInt() } }, kept)
            assertTrue(CriticalContext39.encode(kept).length <= CriticalContext39.MAX_BLOCK_CHARS)
            input = result.messages
        }
    }

    @Test fun twoHundredTurnsKeepTheFirstRestrictionAndTheLatestVerbatimAcrossThreeFolds() {
        val constraint = "不要把草稿发出去"
        var history = buildList<AgentMessage> {
            add(AgentMessage.system("fixture"))
            for (n in 1..200) {
                add(AgentMessage.userText(if (n == 1) constraint else "示例第 $n 轮  保留空格\n第二行"))
                add(AgentMessage.assistant("答复 $n\n" + "示例文字 ".repeat(40)))
            }
        }
        val latest = history.takeLast(6)
        repeat(3) { index ->
            val folded = AgentContextCompactor(config, forgetful, AgentRunController())
                .compactWithOutcome(history, 1, emptySet())
            assertTrue("fold $index", constraint in lines(folded))
            assertEquals(latest, folded.messages.takeLast(6))
            assertTrue(folded.messages.size < history.size)
            assertEquals(200, folded.coveredUserTurns + folded.messages.count { it is AgentMessage.User })
            history = folded.messages
        }
    }

    @Test fun malformedOrEmbeddedMarkerDoesNotBecomeLedger() {
        val block = CriticalContext39.encode(listOf("Never send"))
        assertEquals(listOf("Never send") to "summary", CriticalContext39.split(block + "summary"))
        val embedded = "A model example\n$block"
        assertEquals(emptyList<String>() to embedded, CriticalContext39.split(embedded))
        val legacy = AgentMessage.assistant(
            "[PANG 上下文摘要 · 归档 fold-1]\n$block",
            summaryMeta = AgentCompactionSummaryMeta("fold-1"),
        )
        assertTrue(CriticalContext39.collect(listOf(legacy), emptySet()).isEmpty())
    }
}
