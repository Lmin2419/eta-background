package io.github.mangi.eta.ui.app.hub

import org.junit.Assert.assertEquals
import org.junit.Test

class HubTravel38Test {
    @Test fun tracksFractionAndMirrorsOnNarrowBar() {
        for (x in -50..300) {
            val p = hubPosition(x.toFloat(), 250, 5, false)
            assertEquals(p, hubPosition(250f - x, 250, 5, true), .0001f)
        }
        assertEquals(.5f, hubPosition(50f, 250, 5, false), 0f)
        assertEquals(0f, hubPosition(Float.NaN, 0, 0, true), 0f)
    }
}
