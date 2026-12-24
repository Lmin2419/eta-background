package io.github.mangi.eta.ui.screens.desktop

import io.github.mangi.eta.agent.remote.DesktopAgentPreset
import org.junit.Assert.*
import org.junit.Test

class DesktopFailure37Test {
    @Test fun outputWindowsKeepEveryCharacterAcrossFiftyThousandLines() {
        val log = "x".repeat(4095) + "🌳" + "开始\n".repeat(50_000)
        val blocks = desktopOutputBlocks(log)
        assertEquals(log, blocks.joinToString(""))
        assertTrue(blocks.all { it.length <= 4097 && !it.last().isHighSurrogate() })
    }

    @Test fun missingHostServicesDoNotImplyAnOutdatedPlugin() {
        assertTrue(desktopNeedsDeskUpgrade("0.9.0"))
        assertFalse(desktopNeedsDeskUpgrade("1.1.1"))
        assertFalse(desktopNeedsDeskUpgrade(null))
    }

    @Test fun serverSearchAndSanitizedErrorAreActionable() {
        assertEquals(DesktopFailureHint.Search, desktopFailureHint("gateway/internal", "session search is unavailable: missing plugin"))
        val scrub = io.github.mangi.eta.agent.remote.safeDesktopError(
            """Problem at /home/example/log C:\Users\Example Name\Desktop\temp sk-test
                |Authorization: Bearer dummy
                |{"access_token":"private-value"}
                |https://me:pass@localhost/?api_key=hidden""".trimMargin())
        for (secret in listOf("example", "sk-test", "dummy", "private-value", "me:pass", "hidden")) {
            assertFalse(secret, scrub.contains(secret, ignoreCase = true))
        }
        assertTrue(scrub.contains("Problem"))
    }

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
