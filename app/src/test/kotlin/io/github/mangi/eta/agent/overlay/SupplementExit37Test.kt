package io.github.mangi.eta.agent.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SupplementExit37Test {
    @Test fun keyboardButtonAndOutsideDismissShareOneExitBeforeTheDelay() {
        for (first in listOf("ime", "button", "dismiss")) {
            val exit = SupplementExit()
            val accepted = listOf(first, "ime", "button", "dismiss").filter { exit.claim() }
            assertEquals(listOf(first), accepted)
            assertTrue(SupplementExit().claim()) // Reopening the editor starts a fresh gesture.
        }
    }
}
