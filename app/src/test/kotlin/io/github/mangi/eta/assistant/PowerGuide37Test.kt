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

    @Test fun hyperReclaimsOnlyConfirmedStockResetWithMatchingJournals() {
        val tick = AssistantTick(1, 1)
        val base = AssistantBackup(AssistantSnapshot(0, listOf(), mapOf()), profile = AssistantProfile.hyper(null),
            device = "here", appliedAt = tick, confirmedAt = tick)
        val stock = "launch_voice_assistant"
        val shortcut = HyperPowerBackup(HyperPowerSnapshot(0, stock), true, tick, "here")
        fun plan(original: AssistantBackup = base, old: HyperPowerBackup = shortcut, action: String = stock,
            held: Boolean = true) = bootPlan(original, old, 0, "here", held, action, true)
        assertEquals(BootPlan.Repair, plan())
        assertEquals(BootPlan.RepairedOrIntact, plan(action = HyperPowerContract.ASSISTANT_ACTION))
        assertEquals(BootPlan.Skip, plan(old = shortcut.copy(device = "other")))
        assertEquals(BootPlan.Skip, plan(base.copy(appliedAt = null)))
        assertEquals(BootPlan.Review, plan(action = "camera"))
        assertEquals(BootPlan.Review, plan(held = false))
        assertEquals(BootPlan.Review, plan(base.copy(confirmedAt = null)))
    }

    @Test fun oplusDelayedRestoreCannotUndoANewerConfiguration() {
        val old = AssistantTick(2, 900)
        val newer = AssistantTick(2, 901)
        assertTrue(trialNeedsRestore(old, old, null))
        assertFalse(trialNeedsRestore(old, old, newer))
        assertFalse(trialNeedsRestore(old, newer, null))
        assertFalse(trialNeedsRestore(old, null, null))
        assertTrue(OplusPowerContract.isTrial("Other", 37))
        assertTrue(OplusPowerContract.isTrial("PMA110", 38))
        assertFalse(OplusPowerContract.isTrial("PMX110", 37))
    }

    @Test fun vivoAndIqooOnlyUseGuidedGenericSetup() {
        for ((maker, brand, version) in listOf(Triple("vivo", "X", ""), Triple("X", "iQOO", ""), Triple("X", "X", "5"))) {
            val read = { key: String -> if (key == "ro.vivo.os.version") version else "" }
            assertTrue(PowerKeyVendor.isVivo(maker, brand, read))
            assertEquals(PowerKeyAdapter.GENERIC, PowerKeyVendor.detect(maker, brand, read))
        }
        assertFalse(PowerKeyVendor.isVivo("Other", "Unknown") { "" })
    }

    @Test fun comparisonNeverSharesRawComponentsOrUnreadableNamespaces() {
        val before = PowerComparison(mapOf("system.power_wake" to "0", "secure.assistant" to "test.private",
            "global.key_value" to "1", "system.api_key" to "1", "global.name" to "2"))
        val after = PowerComparison(mapOf("system.power_wake" to "1", "secure.assistant" to "another.private"), setOf("global"))
        assertEquals(listOf("secure.assistant", "system.power_wake   0 → 1"), before.changes(after))
        assertFalse(PowerComparison.isRelevant("key_12345678"))
        assertFalse(PowerComparison.isRelevant("voice_account"))
        assertTrue(PowerComparison.isRelevant("Assistant"))
    }
}
