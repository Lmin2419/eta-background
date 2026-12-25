package io.github.mangi.eta.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DataHeadline38Test {
    @Test fun noMeasurementDoesNotInventBars() {
        assertTrue(chartFractions(emptyList(), true).isEmpty())
        assertTrue(chartFractions(listOf(0L, 0L), false).isEmpty())
    }

    @Test fun storageAndPermissionsShareTheWholeTrack() {
        assertEquals(listOf(.25f, 0f, .75f), chartFractions(listOf(1L, 0L, 3L), false))
        assertEquals(listOf(.5f, .5f), chartFractions(listOf(Long.MAX_VALUE, Long.MAX_VALUE), false))
    }

    @Test fun startupUsesOneScaleAndKeepsEmptyPositions() {
        assertEquals(listOf(.5f, 1f, 0f), chartFractions(listOf(400L, 800L, 0L), true))
    }
}
