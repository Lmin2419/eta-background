package io.github.mangi.eta.ui.layout

import org.junit.Assert.*
import org.junit.Test

class WorkspaceSizes37Test {
    @Test fun compact() = assertEquals(PaneSizes(0,0), PaneSizes.at(411,312))
    @Test fun minimumFold() = assertEquals(PaneSizes(280,0), PaneSizes.at(600,360))
    @Test fun innerDisplay() = assertEquals(PaneSizes(312,0), PaneSizes.at(750,312))
    @Test fun rail() = assertEquals(PaneSizes(280,80), PaneSizes.at(840,260))
    @Test fun desktop() = assertEquals(PaneSizes(360,80), PaneSizes.at(1100,480))
    @Test fun collapsingAListSelectionKeepsItsOrigin() {
        val selected = io.github.mangi.eta.ui.navigation.PaneReturn.Conversations
        assertTrue(selected.showHistory(compact = true, taskTab = false, forgetReturn = false))
        assertFalse(selected.showHistory(compact = false, taskTab = false, forgetReturn = false))
        assertFalse(selected.showHistory(compact = true, taskTab = true, forgetReturn = false))
        assertFalse(selected.showHistory(compact = true, taskTab = false, forgetReturn = true))
    }
    @Test fun tabletopReservesTheGapButSkipsSmallAndInvalidCreases() {
        assertEquals(415, lowerReserve(810, 395, 415, 152))
        assertEquals(0, lowerReserve(810, 395, 390, 152))
        assertEquals(0, lowerReserve(490, 395, 415, 152))
        assertEquals(0, lowerReserve(810, 0, 10, 152))
    }
    @Test fun hardwareEnterRespectsModifiersAndImeComposition() {
        val enter = android.view.KeyEvent.KEYCODE_ENTER
        assertTrue(io.github.mangi.eta.ui.app.hub.submitOnEnter(enter, true, 0, false))
        assertFalse(io.github.mangi.eta.ui.app.hub.submitOnEnter(enter, false, 0, false))
        assertFalse(io.github.mangi.eta.ui.app.hub.submitOnEnter(enter, true, 0, true))
        assertFalse(io.github.mangi.eta.ui.app.hub.submitOnEnter(enter, true, android.view.KeyEvent.FLAG_SOFT_KEYBOARD, false))
    }
}
