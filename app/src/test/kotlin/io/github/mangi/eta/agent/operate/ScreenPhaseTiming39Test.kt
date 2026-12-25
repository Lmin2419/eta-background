package io.github.mangi.eta.agent.operate

import io.github.mangi.eta.agent.model.AgentModelClient
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ScreenPhaseTiming39Test {
    @Test fun recordsFiveDurationsWithoutChangingDecisionOrExportingExtraFields() {
        var clock = 0L
        val review = ScreenReview { clock }
        fun spend(phase: ScreenPhase, millis: Long) = review.measure(phase) { clock += millis * 1_000_000L }
        spend(ScreenPhase.OBSERVE, 25)
        spend(ScreenPhase.MODEL, 40)
        review.decide(ScreenAct.Wait, null, JSONArray())
        spend(ScreenPhase.ACTION, 13)
        spend(ScreenPhase.WAIT, 300)
        spend(ScreenPhase.RECHECK, 7)
        review.result("RETURNED", 320)
        spend(ScreenPhase.MODEL, 5) // final response after the last action
        val task = review.finish("DONE", null, 390)
        val step = task.getJSONArray("steps").getJSONObject(0)
        assertEquals("wait", step.getString("decision"))
        assertEquals("RETURNED", step.getString("result"))
        assertEquals(320L, step.getLong("ms"))
        val phase = step.getJSONObject("phase_ms")
        assertEquals(25L, phase.getLong("observe"))
        assertEquals(40L, phase.getLong("model"))
        assertEquals(13L, phase.getLong("action"))
        assertEquals(300L, phase.getLong("wait"))
        assertEquals(7L, phase.getLong("recheck"))
        assertEquals(45L, task.getJSONObject("phase_ms").getLong("model"))
        assertEquals(1, task.getJSONArray("steps").length())
        phase.put("unknown", "private-not-exported")
        task.getJSONObject("phase_ms").put("private", "never-export")
        val exported = JSONObject(ReviewArchive.export(task, false))
        assertFalse("private-not-exported" in exported.toString())
        assertFalse("never-export" in exported.toString())
        assertEquals(300L, exported.getJSONArray("steps").getJSONObject(0).getJSONObject("phase_ms").getLong("wait"))
        assertEquals(45L, exported.getJSONObject("phase_ms").getLong("model"))
    }

    @Test fun recordsThrownOperationButDoesNotSwallowTheException() {
        var clock = 0L
        val timing = ScreenPhaseTiming { clock }
        val problem = IllegalStateException("synthetic failure")
        val got = assertThrows(IllegalStateException::class.java) {
            timing.measure(ScreenPhase.ACTION) {
                clock += 12_000_000L
                throw problem
            }
        }
        assertSame(problem, got)
        assertEquals(12L, timing.takeStep()!!.getLong("action"))
        assertNull(timing.takeStep())
        assertEquals(12L, timing.total()!!.getLong("action"))
    }

    @Test fun oldArchiveStillExportsWithoutInventingZeroMeasurements() {
        val review = ScreenReview()
        review.decide(ScreenAct.Wait, null, JSONArray())
        review.result("RETURNED", 5)
        val task = JSONObject(ReviewArchive.export(review.finish("DONE", null, 5), false))
        assertFalse(task.has("phase_ms"))
        assertFalse(task.getJSONArray("steps").getJSONObject(0).has("phase_ms"))
    }

    @Test fun syntheticReadOnlyLoopKeepsTheOriginalWaitAndToolSequence() {
        var clockMs = 0L
        var calls = 0
        var asks = 0
        val sleeps = mutableListOf<Long>()
        val dir = java.nio.file.Files.createTempDirectory("review-phase39").toFile()
        val old = ReviewArchive.directory
        try {
            ReviewArchive.directory = dir
            val nodes = JSONArray().apply {
                repeat(6) { i ->
                    put(JSONObject().put("index", i).put("text", "fixture label $i")
                        .put("bounds", "[0,${i * 20}][100,${i * 20 + 19}]"))
                }
            }
            val loop = ScreenLoop(
                tools = AgentModelClient.ToolExecutor {
                    assertEquals("observe_screen", it.name)
                    clockMs += 20
                    AgentModelClient.ToolResult(JSONObject().put("ok", true)
                        .put("package", "test.eta.fixture")
                        .put("observation_id", "obs-${++calls}")
                        .put("ui_nodes", nodes).toString())
                },
                ask = { _, _, _ ->
                    clockMs += 30
                    if (++asks == 1) """{"wait":true}""" else """{"done":"synthetic answer"}"""
                },
                now = { clockMs },
                phaseClock = { clockMs * 1_000_000L },
                sleep = { sleeps += it; clockMs += it },
            )
            val result = JSONObject(loop.execute(AgentModelClient.ToolCall("measure", ScreenOperator.NAME,
                """{"goal":"read fixture"}""")).content)
            assertTrue(result.getBoolean("completed"))
            assertEquals(2, calls)
            assertEquals(2, asks)
            assertEquals(listOf(1000L), sleeps)
            val task = JSONObject(ReviewArchive.recent().single().readText())
            val total = task.getJSONObject("phase_ms")
            assertEquals(20L, total.getLong("observe"))
            assertEquals(60L, total.getLong("model"))
            assertEquals(0L, total.getLong("action"))
            assertEquals(1000L, total.getLong("wait"))
            assertEquals(20L, total.getLong("recheck"))
            assertEquals(1100L, task.getLong("elapsed"))
        } finally {
            ReviewArchive.directory = old
            dir.deleteRecursively()
        }
    }
}
