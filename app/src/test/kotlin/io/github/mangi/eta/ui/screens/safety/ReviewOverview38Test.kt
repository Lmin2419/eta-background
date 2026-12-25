package io.github.mangi.eta.ui.screens.safety

import io.github.mangi.eta.R
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ReviewOverview38Test {
    private fun archive(count: Int, stop: String?, last: String = "RETURNED"): JSONObject {
        val steps = JSONArray()
        repeat(count) { steps.put(JSONObject().put("result", last)) }
        return JSONObject().put("steps", steps).apply {
            if (stop != null) put("stop", stop)
        }
    }

    @Test fun belowLimitShowsFinalStatusWithoutLimitWarning() {
        val overview = ReviewOverview38.from(archive(47, "LOOPING"))
        assertEquals(47, overview.recordedCount)
        assertFalse(overview.reachedRecordingLimit)
        assertEquals(R.string.review_final_loop, overview.finalStatus.label)
        assertEquals("LOOPING", overview.finalStatus.knownCode)
    }

    @Test fun recordingLimitDoesNotHideFinalStatusFromDifferentLastStep() {
        val overview = ReviewOverview38.from(archive(48, "ACTION_FAILED", "RETURNED"))
        assertEquals(48, overview.recordedCount)
        assertTrue(overview.reachedRecordingLimit)
        assertEquals(R.string.review_final_action_failed, overview.finalStatus.label)
        assertEquals("ACTION_FAILED", overview.finalStatus.knownCode)
    }

    @Test fun completedAtLimitIsNotAFailure() {
        val overview = ReviewOverview38.from(archive(48, "DONE"))
        assertTrue(overview.reachedRecordingLimit)
        assertEquals(ReviewFinalStatus.DONE, overview.finalStatus)
        assertEquals(R.string.review_final_completed, overview.finalStatus.label)
    }

    @Test fun missingOrUnknownFinalCodeNeverEchoesUntrustedText() {
        listOf(null, "", "unexpected sample text", "UNKNOWN").forEach { stop ->
            val overview = ReviewOverview38.from(archive(0, stop))
            assertFalse(overview.reachedRecordingLimit)
            assertEquals(0, overview.recordedCount)
            assertEquals(ReviewFinalStatus.UNKNOWN, overview.finalStatus)
            assertEquals(R.string.review_final_unknown, overview.finalStatus.label)
            assertNull(overview.finalStatus.knownCode)
        }
    }
}
