package io.github.mangi.eta.ui.screens.permissions

import io.github.mangi.eta.ui.screens.permissions.EngineSmokeReport.State.*
import org.junit.Assert.*
import org.junit.Test

class EngineSmokeReportTest {
    @Test fun android16ReportRetainsTheTwoFailedStages() {
        val report = """
            STEP 01-install
            AVD API 36
            STEP 02-display
            STEP 03-launch
            STEP 04-input
            FAIL 04-input: fixture stayed visible but observer refused input before dispatch
            STEP 05-handoff
            PASS 05-handoff: test task returned
            STEP 06-recents
            STEP FAIL 06-recents timed out waiting for takeover
            PASS CONTROL main: original task restored
        """.trimIndent()
        assertEquals(listOf(Passed, Passed, Passed, Failed, Passed, Failed), EngineSmokeReport.parse(report))
        assertEquals(listOf(Started, NotRun, NotRun, NotRun, NotRun, NotRun),
            EngineSmokeReport.parse(report + "\nSTEP 01-install"))
    }

    @Test fun missingOrOutOfOrderMarkersCannotReportSuccess() {
        assertNull(EngineSmokeReport.parse("PASS all six stages"))
        assertNull(EngineSmokeReport.parse("STEP 01-install\nSTEP 04-input"))
    }
}
