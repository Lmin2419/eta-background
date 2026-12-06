package io.github.mangi.eta.agent.remote

import io.github.mangi.eta.ui.components.AgentTimelineEntry
import io.github.mangi.eta.ui.components.WorkflowRunView
import io.github.mangi.eta.ui.components.foldFinishedTurns
import io.github.mangi.eta.ui.components.parseWorkflowRun
import io.github.mangi.eta.ui.components.toTimelineEntries
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.screens.desktop.DesktopChatProjector
import kotlinx.serialization.json.Json
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 电脑会话的「运行工作流」节点：与 DSH 桌面版同一套合并、状态与显示规则。 */
@RunWith(RobolectricTestRunner::class)
class DesktopWorkflowRunTest {
    private fun items(text: String): List<DesktopItem> =
        DesktopBridgeProtocol.parseItems(Json.parseToJsonElement(text))

    private fun workflowOf(messages: List<io.github.mangi.eta.ui.model.AgentChatMessageUi>, runId: String): WorkflowRunView {
        val marker = messages.filterIsInstance<SystemNoticeMessageUi>().single { it.id == "workflow-$runId" }
        return parseWorkflowRun(JSONObject(marker.detail!!).optJSONObject("workflow"))!!
    }

    // 与真 DSH 0.2.3 经插件转出的顺序一致：工具调用 → run-start → 成员起止 → run-end → 工具结果。
    private val completedRun = """
        {"k":"turn_start","seq":5,"time":1,"turn":1},
        {"k":"user","seq":9,"time":1,"id":"u1","text":"跑个工作流","images":0,"files":[],"source":"user"},
        {"k":"assistant","seq":17,"time":2,"id":"a1","turn":1,"step":1,"blocks":[{"type":"reasoning","text":"想想"},{"type":"tool","id":"call_flow_1","name":"workflow","args":"{\"meta\":{\"name\":\"mock-flow\",\"description\":\"测试\"},\"script\":\"phase('执行')\"}"}]},
        {"k":"tool_call","seq":18,"time":2,"callId":"call_flow_1","name":"workflow"},
        {"k":"workflow","seq":19,"time":2,"op":"run-start","runId":"r1","name":"mock-flow"},
        {"k":"workflow","seq":21,"time":3,"op":"agent-start","runId":"r1","member":1,"label":"甲","phase":"执行","childId":"c1"},
        {"k":"workflow","seq":23,"time":3,"op":"agent-end","runId":"r1","member":1,"outcome":"completed"},
        {"k":"workflow","seq":25,"time":3,"op":"agent-start","runId":"r1","member":2,"label":"乙","phase":"执行","childId":"c2"},
        {"k":"workflow","seq":26,"time":4,"op":"agent-end","runId":"r1","member":2,"outcome":"completed"},
        {"k":"workflow","seq":28,"time":4,"op":"agent-start","runId":"r1","member":3,"label":"复核员","phase":"复核","childId":"c3"},
        {"k":"workflow","seq":29,"time":5,"op":"agent-end","runId":"r1","member":3,"outcome":"completed"},
        {"k":"workflow","seq":30,"time":5,"op":"run-end","runId":"r1","stopReason":"completed"},
        {"k":"tool_result","seq":31,"time":5,"callId":"call_flow_1","isError":false,"text":"done"},
        {"k":"assistant","seq":34,"time":6,"id":"a2","turn":1,"step":2,"blocks":[{"type":"text","text":"三个都完成了"}]},
        {"k":"turn_end","seq":36,"time":6,"turn":1,"reason":"completed"}
    """

    @Test
    fun oneRunBecomesOneNodeAtItsStartWithPhasesInOrder() {
        val messages = DesktopChatProjector.committed(items("[$completedRun]"))
        val ids = messages.map { it.id }
        // 节点就在工具卡后面、最终回答前面，只有一个。
        assertEquals(1, ids.count { it.startsWith("workflow-") })
        assertTrue(ids.indexOf("workflow-r1") > ids.indexOf("t-call_flow_1"))
        assertTrue(ids.indexOf("workflow-r1") < ids.indexOf("a-34-0"))
        val run = workflowOf(messages, "r1")
        assertEquals("mock-flow", run.name)
        assertEquals("completed", run.status)
        assertEquals(listOf("执行", "复核"), run.phases.map { it.phase })
        assertEquals(listOf("甲", "乙"), run.phases[0].members.map { it.label })
        assertEquals(listOf("c1", "c2"), run.phases[0].members.map { it.child })
        assertTrue(run.phases.flatMap { it.members }.all { it.status == "completed" })
        val marker = messages.filterIsInstance<SystemNoticeMessageUi>().single { it.id == "workflow-r1" }
        assertEquals("mock-flow · 3 个成员", JSONObject(marker.detail!!).optString("title"))
        assertTrue(marker.keepVisible)
    }

    @Test
    fun workflowToolCardReadsLikeTheDesktop() {
        val tool = DesktopChatProjector.committed(items("[$completedRun]"))
            .filterIsInstance<ToolActivityMessageUi>().single()
        assertEquals("workflow", tool.toolName)
        assertEquals("运行工作流 · mock-flow", tool.argumentsSummary)
    }

    @Test
    fun runningMembersAndMissingVersusEmptyPhasesStayDistinct() {
        val run = workflowOf(DesktopChatProjector.committed(items("""[
            {"k":"turn_start","seq":1,"time":1,"turn":1},
            {"k":"workflow","seq":2,"time":1,"op":"run-start","runId":"r2","name":"fix"},
            {"k":"workflow","seq":3,"time":1,"op":"agent-start","runId":"r2","member":1,"label":"无阶段"},
            {"k":"workflow","seq":4,"time":1,"op":"agent-start","runId":"r2","member":2,"label":"空阶段","phase":""},
            {"k":"workflow","seq":5,"time":1,"op":"agent-end","runId":"r2","member":2,"outcome":"failed"}
        ]""")), "r2")
        assertEquals("running", run.status)
        assertEquals(listOf(null, ""), run.phases.map { it.phase })
        assertEquals("running", run.phases[0].members.single().status)
        assertEquals("failed", run.phases[1].members.single().status)
    }

    @Test
    fun aTurnEndedByInterruptOrForkLeavesTheRunInterruptedButAPlainEndKeepsItRunning() {
        fun statusAfter(reason: String) = workflowOf(DesktopChatProjector.committed(items("""[
            {"k":"turn_start","seq":1,"time":1,"turn":1},
            {"k":"workflow","seq":2,"time":1,"op":"run-start","runId":"r3","name":"bg"},
            {"k":"workflow","seq":3,"time":1,"op":"agent-start","runId":"r3","member":1,"label":"甲"},
            {"k":"turn_end","seq":4,"time":2,"turn":1,"reason":"$reason"}
        ]""")), "r3").let { it.status to it.phases.single().members.single().status }
        assertEquals("interrupted" to "interrupted", statusAfter("interrupted"))
        assertEquals("interrupted" to "interrupted", statusAfter("forked"))
        // 后台运行的工作流比所在那一轮活得久：普通结束说明不了它停了。
        assertEquals("running" to "running", statusAfter("completed"))
    }

    @Test
    fun stopReasonsMapLikeTheDesktopAndUpdatesWithoutAStartWait() {
        fun status(stop: String) = workflowOf(DesktopChatProjector.committed(items("""[
            {"k":"workflow","seq":1,"time":1,"op":"run-start","runId":"r4","name":"x"},
            {"k":"workflow","seq":2,"time":1,"op":"run-end","runId":"r4","stopReason":"$stop"}
        ]""")), "r4").status
        assertEquals("completed", status("completed"))
        assertEquals("cancelled", status("cancelled"))
        assertEquals("failed", status("error"))
        // 只有成员事件、没有开始：不显示（分页从中间开始时等开始那条到了再画）。
        val orphan = DesktopChatProjector.committed(items("""[
            {"k":"workflow","seq":1,"time":1,"op":"agent-start","runId":"r5","member":1,"label":"甲"}
        ]"""))
        assertTrue(orphan.none { it.id.startsWith("workflow-") })
        // 更新先到、开始后到：开始到了以后更新照样算上。
        val late = workflowOf(DesktopChatProjector.committed(items("""[
            {"k":"workflow","seq":1,"time":1,"op":"agent-start","runId":"r6","member":1,"label":"甲"},
            {"k":"workflow","seq":2,"time":1,"op":"run-start","runId":"r6","name":"late"}
        ]""")), "r6")
        assertEquals(listOf("甲"), late.phases.flatMap { it.members }.map { it.label })
    }

    @Test
    fun aFinishedTurnFoldsItsProcessButKeepsTheWorkflowNodeVisible() {
        val entries = DesktopChatProjector.committed(items("[$completedRun]")).toTimelineEntries()
        val folded = foldFinishedTurns(entries, latestTurnRunning = false, expandedKeys = emptySet())
        val keys = folded.map { it.key }
        assertTrue(folded.any { it is AgentTimelineEntry.TurnProcess })
        assertTrue("workflow-r1" in keys)
        assertTrue(keys.indexOf("workflow-r1") < keys.indexOf("a-34-0"))
        // 工具卡和思考照常收进摘要行。
        assertTrue(folded.none { it is AgentTimelineEntry.WorkProcess })
    }

    @Test
    fun skillCatalogInjectionIsNamedAndDoesNotOpenATurn() {
        // DSH 0.2.3 在用户消息之后注入技能目录：显示为「技能目录」小胶囊，不算新一轮的开头。
        val transcript = items("""[
            {"k":"turn_start","seq":5,"time":1,"turn":1},
            {"k":"user","seq":9,"time":1,"id":"u1","text":"你好","images":0,"files":[],"source":"user"},
            {"k":"trigger","seq":11,"time":1,"id":"s1","kind":"skill-catalog","text":"<system-reminder>skills</system-reminder>"},
            {"k":"assistant","seq":17,"time":2,"id":"a1","turn":1,"step":1,"blocks":[{"type":"text","text":"你好"}]},
            {"k":"turn_end","seq":19,"time":2,"turn":1,"reason":"completed"}
        ]""")
        val marker = DesktopChatProjector.committed(transcript).filterIsInstance<SystemNoticeMessageUi>().single { it.id == "trigger-11" }
        assertEquals("技能目录", JSONObject(marker.detail!!).optString("title"))
        assertTrue(DesktopChatProjector.branchPoints(transcript).turnOpeners.isEmpty())
    }

    @Test
    fun malformedWorkflowDetailFallsBackToThePlainMarker() {
        assertNull(parseWorkflowRun(null))
        assertNull(parseWorkflowRun(JSONObject("""{"name":"x"}""")))
    }
}
