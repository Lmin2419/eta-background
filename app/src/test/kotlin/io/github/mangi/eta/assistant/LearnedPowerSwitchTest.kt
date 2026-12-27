package io.github.mangi.eta.assistant

import org.junit.Assert.*
import org.junit.Test

class LearnedPowerSwitchTest {
    private val item = LearnedPowerSwitch("system.power_wake", "on", "off")
    @Test fun reversibleOnlyAndAmbiguousPairsNeverCollapseToOne() {
        val first = PowerComparison(mapOf(item.name to "on", "global.key_time" to "10", "secure.voice_wake" to "1"))
        val second = PowerComparison(mapOf(item.name to "off", "global.key_time" to "11", "secure.voice_wake" to "0"))
        val third = PowerComparison(first.entries + ("global.key_time" to "12"))
        val pairs = LearnedPowerSwitch.candidates(first, second, third)
        assertEquals(2, pairs.size)
        assertNull(pairs.singleOrNull())
        assertEquals(item, LearnedPowerSwitch.candidates(first, second, PowerComparison(mapOf(item.name to "on"))).single())
        assertTrue(LearnedPowerSwitch.candidates(first, second, PowerComparison(emptyMap())).isEmpty())
    }
    @Test fun unsafeValuesOrUnrelatedKeysAreReadOnly() {
        for (key in listOf("system.key;other", "global.power_button_long_press", "secure.voice_token",
            "other.assistant", "secure.accessibility_shortcut_target_service", "secure.assistant", "system.power_sos")) {
            assertFalse(key, item.copy(name = key).writable)
        }
        for (v in listOf("1234567890", "1;test", "test.app/.Assistant", "null", "", "off"))
            assertFalse(item.copy(original = v).writable)
    }
    @Test fun verifyEveryChangeAndDoNotOverwriteChangedSettings() {
        val channel = object : AssistantChannel {
            override val viaAdb = true
            var value = "on"
            var writes = 0
            var ignore = false
            override fun run(command: String, input: ByteArray, asSystem: Boolean): String {
                assertTrue(command.contains("settings --user 12 get system power_wake"))
                if (" put " in command) {
                    writes++
                    if (!ignore) value = if ("power_wake off " in command) "off" else "on"
                }
                return value
            }
        }
        PowerLearning.change(channel, 12, item, false)
        assertEquals("off", channel.value)
        PowerLearning.change(channel, 12, item, true)
        assertEquals("on", channel.value)
        channel.ignore = true
        assertThrows(IllegalStateException::class.java) { PowerLearning.change(channel, 12, item, false) }
        channel.value = "different"
        assertThrows(IllegalStateException::class.java) { PowerLearning.change(channel, 12, item, true) }
        assertEquals(3, channel.writes)
    }
}
