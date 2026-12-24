package io.github.mangi.eta.assistant

import org.junit.Assert.*
import org.junit.Test

class PowerGuide37Test {
    @Test fun oneUiReturnRechecksRoleAndMappingIndependently() {
        val configured = GuideChecks(true, true, "5")
        assertTrue(configured.mapped)
        assertFalse(configured.copy(assistant = false).mapped)
        assertFalse(configured.copy(longPress = null).mapped)
        assertFalse(configured.copy(longPress = "1").mapped)
        assertFalse(configured.copy(overlay = false).overlay)
    }
}
