package io.github.mangi.eta.ui.screens.desktop

import io.github.mangi.eta.agent.remote.DesktopAgentPreset
import org.junit.Assert.*
import org.junit.Test

class DesktopFailure37Test {
    @Test fun hintsKeepUnknownServerErrorsDistinctFromMissingKeys() {
        assertEquals(DesktopFailureHint.Key, desktopFailureHint("internal", "no API key for provider route"))
        assertEquals(DesktopFailureHint.Model, desktopFailureHint("error", "Default model is not available"))
        assertEquals(DesktopFailureHint.Workspace, desktopFailureHint("", "workspace not found"))
        assertEquals(DesktopFailureHint.Preset, desktopFailureHint("", "agent preset unavailable"))
        assertEquals(DesktopFailureHint.Plugin, desktopFailureHint("unknown-op", null))
        assertNull(desktopFailureHint("", "model took longer than expected"))
    }

    @Test fun aBrokenDefaultNeverSilentlySwitchesPresets() {
        val broken = DesktopAgentPreset("base", "Base", null, true, "missing component")
        val other = DesktopAgentPreset("other", "Other", null, false, null)
        assertEquals(DesktopPresetAction.Repair, desktopPresetAction(listOf(broken)))
        assertEquals(DesktopPresetAction.Ask, desktopPresetAction(listOf(broken, other)))
        assertEquals(DesktopPresetAction.Default, desktopPresetAction(emptyList()))
    }
}
