package io.github.mangi.eta.agent.tool

import android.app.Application
import io.github.mangi.eta.agent.overlay.applyEvent
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 17.3 计划清单：解析、结果、摘要来回转换（存会话时摘要截到 256 字，8 步也放得下）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PlanToolTest {
    private fun args(vararg steps: Pair<String, String>) = JSONObject().put("steps",
        JSONArray(steps.map { (text, status) -> JSONObject().put("text", text).put("status", status) }))

    @Test fun executeCountsProgress() {
        val result = JSONObject(PlanTool.execute(args("打开设置" to "done", "找到关于手机" to "doing", "读出型号" to "todo")))
        assertTrue(result.optBoolean("ok"))
        assertEquals(3, result.optInt("total"))
        assertEquals(1, result.optInt("done"))
        assertEquals(2, result.optInt("current"))
        assertFalse(JSONObject(PlanTool.execute(JSONObject())).optBoolean("ok"))
    }

    @Test fun summaryRoundTripsAndFitsStorage() {
        val many = (1..12).map { "第 $it 步：一段比较长的步骤说明文字，超过二十四个字也要能放下" to if (it < 3) "done" else "todo" }.toTypedArray()
        val summary = PlanTool.summarize(args(*many).toString())
        assertTrue("summary too long: ${summary.length}", summary.length <= 256)
        val steps = PlanTool.fromSummary(summary)
        assertEquals(PlanTool.MAX_STEPS, steps.size)
        assertEquals(PlanTool.Status.DONE, steps[0].status)
        assertEquals(PlanTool.Status.TODO, steps[7].status)
        val small = PlanTool.fromSummary(PlanTool.summarize(args("打开微信" to "skipped", "发消息" to "doing").toString()))
        assertEquals(listOf(PlanTool.Step("打开微信", PlanTool.Status.SKIPPED), PlanTool.Step("发消息", PlanTool.Status.DOING)), small)
    }

    @Test fun unknownStatusAndBareStringsAreTodo() {
        val steps = PlanTool.parse(JSONObject().put("steps", JSONArray().put("只给文字").put(JSONObject().put("text", "x").put("status", "weird"))))
        assertEquals(listOf(PlanTool.Status.TODO, PlanTool.Status.TODO), steps.map { it.status })
    }
    @Test fun onlyLatestSuccessfulPlanUpdatesVisibleProgress() {
        fun start(id: String, summary: String) =
            io.github.mangi.eta.agent.runtime.AgentEvent.ToolStarted(1, id, PlanTool.NAME, summary)
        fun finish(id: String, success: Boolean) =
            io.github.mangi.eta.agent.runtime.AgentEvent.ToolFinished(1, id, PlanTool.NAME, "", 0, 0, success)
        val base = io.github.mangi.eta.agent.overlay.AgentOverlayState.Initial
        val running = base.applyEvent(start("one", "▸first")).applyEvent(start("two", "✓first\n▸second"))
        val updated = running.applyEvent(finish("two", true))
        assertEquals(PlanTool.Progress(2, 2, "second"), updated.plan)
        assertEquals(updated.plan, updated.applyEvent(finish("one", true)).plan)
        val refused = updated.applyEvent(start("three", "▸replacement")).applyEvent(finish("three", false))
        assertEquals(updated.plan, refused.plan)
        val settled = refused.applyEvent(start("four", "✓first\n–second")).applyEvent(finish("four", true))
        assertEquals(null, settled.plan)
    }

}
