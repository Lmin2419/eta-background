package io.github.mangi.eta.ui.screens.safety

import io.github.mangi.eta.agent.operate.ReviewArchive
import io.github.mangi.eta.agent.operate.ScreenAct
import io.github.mangi.eta.agent.operate.ScreenReview
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bridges the real in-memory recorder, exported format and overview without any live tools. */
class ReviewArchiveOverviewBoundary38Test {
    private fun syntheticTrace(count: Int): ScreenReview = ScreenReview().apply {
        repeat(count) { i ->
            decide(ScreenAct.Wait, null, JSONArray())
            result("RETURNED", (i + 1).toLong())
        }
    }

    @Test fun laterTerminalStatusSurvivesAFullRecording() {
        val trace = syntheticTrace(49)
        val archived = JSONObject(ReviewArchive.export(
            trace.finish("ACTION_FAILED", null, 100L),
            includeDetail = false,
        ))
        val steps = archived.getJSONArray("steps")
        val overview = ReviewOverview38.from(archived)
        assertEquals(48, steps.length())
        assertEquals(48, overview.recordedCount)
        assertTrue(overview.reachedRecordingLimit)
        assertEquals("RETURNED", steps.getJSONObject(47).getString("result"))
        assertEquals(48L, steps.getJSONObject(47).getLong("ms"))
        assertEquals("ACTION_FAILED", archived.getString("stop"))
        assertEquals(ReviewFinalStatus.ACTION_FAILED, overview.finalStatus)
    }

    @Test fun exactlyFullRecordingCanAlsoContainItsTerminalStep() {
        val trace = syntheticTrace(47)
        val archived = JSONObject(ReviewArchive.export(
            trace.finish("LIMIT", null, 100L),
            includeDetail = false,
        ))
        val steps = archived.getJSONArray("steps")
        val overview = ReviewOverview38.from(archived)
        assertEquals(48, steps.length())
        assertEquals(48, overview.recordedCount)
        assertTrue(overview.reachedRecordingLimit)
        assertEquals("RETURNED", steps.getJSONObject(46).getString("result"))
        assertEquals("LIMIT", steps.getJSONObject(47).getString("result"))
        assertEquals("LIMIT", archived.getString("stop"))
        assertEquals(ReviewFinalStatus.LIMIT, overview.finalStatus)
    }
}
