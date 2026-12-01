package io.github.mangi.eta.agent.runtime

import android.app.Application
import io.github.mangi.eta.agent.mcp.McpRunSnapshot
import io.github.mangi.eta.agent.mcp.McpToolExecutor
import io.github.mangi.eta.agent.mcp.RoutingToolExecutor
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.safety.ActionSafetyGate
import io.github.mangi.eta.agent.safety.ActionSafetySnapshot
import io.github.mangi.eta.agent.safety.ProtectedApp
import io.github.mangi.eta.agent.tool.PlanTool
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Replays only a local plan and a refused observation, with no model or device executor. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class OfflinePolicyReplayTest {
    @Test fun planAndProtectionFollowTheRecordedOutcomes() {
        val file = requireNotNull(javaClass.getResource("/replay/local-plan-protected.json"))
        replay(JSONObject(file.readText()))
    }

    @Test fun liveModelPlanCallsKeepTheirRecordedResultsWhenReplayed() {
        val recorded = requireNotNull(javaClass.getResource("/replay/controlled-live-plan.json"))
        replay(JSONObject(recorded.readText()))
    }

    @Test fun fixtureCannotIntroduceFreeTextOrAnotherTool() {
        fun document(step: JSONObject) = JSONObject().put("version", 1).put("steps", JSONArray().put(step))
        assertThrows(IllegalArgumentException::class.java) {
            replay(document(JSONObject().put("operation", "protected_read").put("code", "APP_PROTECTED").put("payload", "sample")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            replay(document(JSONObject().put("operation", "unexpected")))
        }
    }

    private fun replay(fixture: JSONObject) {
        require(fixture.keys().asSequence().toSet() == setOf("version", "steps") && fixture.getInt("version") == 1)
        val steps = fixture.getJSONArray("steps")
        require(steps.length() in 1..32)
        val protected = ProtectedApp("example.replay.protected", "Fixture")
        val gate = ActionSafetyGate("fixture", "fixture-run", { ActionSafetySnapshot(listOf(protected), emptySet()) },
            { null }, { protected.packageName }, { 1_000L })
        var dispatches = 0
        val executor = AgentModelClient.ToolExecutor { call ->
            check(call.name == PlanTool.NAME) { "The protected operation reached the local executor" }
            dispatches++
            AgentModelClient.ToolResult(PlanTool.execute(JSONObject(call.argumentsJson)))
        }
        RoutingToolExecutor(local = executor, mcp = McpToolExecutor(McpRunSnapshot.EMPTY), safety = gate).use { router ->
            for (index in 0 until steps.length()) {
                val step = steps.getJSONObject(index)
                val fields = step.keys().asSequence().toSet()
                val before = dispatches
                when (step.getString("operation")) {
                    "protected_read" -> {
                        require(fields == setOf("operation", "code") && step.getString("code") == "APP_PROTECTED")
                        val result = router.execute(AgentModelClient.ToolCall(index.toString(), "observe_screen", "{}"))
                        val actual = JSONObject(result.content)
                        assertEquals(step.getString("code"), actual.getString("code"))
                        assertFalse(actual.getBoolean("operationMayHaveRun"))
                        assertEquals(before, dispatches)
                    }
                    "plan" -> {
                        val ok = step.getBoolean("ok")
                        val expected = if (ok) setOf("operation", "states", "ok", "total", "done", "current") else setOf("operation", "states", "ok", "code")
                        require(fields == expected)
                        val states = step.getJSONArray("states")
                        require(states.length() <= PlanTool.MAX_STEPS)
                        val synthetic = JSONArray()
                        for (i in 0 until states.length()) {
                            val status = states.getString(i)
                            require(PlanTool.Status.entries.any { it.wire == status })
                            synthetic.put(JSONObject().put("text", "Step ${i + 1}").put("status", status))
                        }
                        val call = AgentModelClient.ToolCall(index.toString(), PlanTool.NAME, JSONObject().put("steps", synthetic).toString())
                        val actual = JSONObject(router.execute(call).content)
                        assertEquals(before + 1, dispatches)
                        assertEquals(ok, actual.getBoolean("ok"))
                        if (ok) {
                            for (key in listOf("total", "done", "current")) assertEquals(step.get(key), actual.get(key))
                        } else {
                            require(step.getString("code") == "INVALID_ARGUMENT")
                            assertEquals(step.getString("code"), actual.getString("code"))
                        }
                    }
                    else -> throw IllegalArgumentException("Unknown replay operation")
                }
            }
        }
    }
}
