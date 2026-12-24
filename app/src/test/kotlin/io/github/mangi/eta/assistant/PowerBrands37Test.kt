package io.github.mangi.eta.assistant

import org.junit.Assert.*
import org.junit.Test

class PowerBrands37Test {
    private class Phone : AssistantSetupDevice, AssistantBackupStore {
        var snapshot = AssistantSnapshot(0, listOf("stock"), AssistantSetting.entries.associateWith { null })
        var fault = false
        var journal: AssistantBackup? = null
        override fun read() = snapshot
        override fun load() = journal
        override fun save(backup: AssistantBackup) { journal = backup }
        override fun clear() { journal = null }
        override fun changeRole(expected: List<String>, target: List<String>) {
            check(expected == snapshot.holders)
            snapshot = snapshot.copy(holders = target)
        }
        override fun changeSetting(setting: AssistantSetting, expected: String?, target: String?) {
            check(expected == snapshot.settings[setting])
            if (fault && setting == AssistantSetting.VOICE) {
                fault = false
                throw AssistantSetupFailure("WRITE_FAILED")
            }
            snapshot = snapshot.copy(settings = snapshot.settings + (setting to target))
        }
    }

    private fun exercise(brand: String) {
        val phone = Phone()
        val snapshot = phone.read()
        val adapter = PowerKeyVendor.detect(brand, brand) { "" }
        val profile = if (adapter == PowerKeyAdapter.HYPEROS) AssistantProfile.hyper(HyperPowerContract.XIAOMI_RECOGNIZER)
            else AssistantProfile.STANDARD
        fun forDevice(device: String) = NativeAssistantSetup("pang", 0, phone, phone, profile, device) { AssistantTick(3, 42) }
        val setup = forDevice(brand)
        phone.fault = true
        assertThrows(AssistantSetupFailure::class.java) { setup.enable() }
        assertEquals(snapshot, phone.read())
        assertNull(phone.load())
        setup.enable()
        val configured = phone.read()
        assertTrue(setup.configured(configured))
        assertThrows(AssistantSetupFailure::class.java) { forDevice("another").restore() }
        assertEquals(configured, phone.read())
        phone.snapshot = configured.copy(settings = configured.settings + (AssistantSetting.LONG_PRESS to "2"))
        assertFalse(setup.configured(phone.read()))
        phone.snapshot = configured.copy(holders = listOf("another"))
        assertThrows(AssistantSetupFailure::class.java) { setup.restore() }
        assertEquals(listOf("another"), phone.read().holders)
        phone.snapshot = configured
        setup.restore()
        assertEquals(snapshot, phone.read())
    }
    @Test fun samsung() = exercise("Samsung")
    @Test fun xiaomi() = exercise("Xiaomi")
    @Test fun oneplus() = exercise("OnePlus")
    @Test fun vivo() = exercise("vivo")
}
