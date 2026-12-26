package io.github.mangi.eta.assistant

import org.junit.Assert.*
import org.junit.Test

class VolumeShortcutTest {
    private val service = "test.app/io.github.mangi.eta.agent.accessibility.AgentAccessibilityService"
    private val activity = "test.app/io.github.mangi.eta.agent.voice.WakeShortcutActivity"
    private val channel = object : AssistantChannel {
        override val viaAdb = true
        var saved = "other/.Service:$service:another/.Target"
        var writes = 0
        override fun run(command: String, input: ByteArray, asSystem: Boolean): String {
            assertFalse(asSystem)
            assertTrue(command.contains("--user 19 get secure accessibility_shortcut_target_service"))
            assertFalse(command.contains("enabled_accessibility_services"))
            if (" put " in command) {
                saved = command.substringAfter("put secure accessibility_shortcut_target_service '").substringBefore("'")
                writes++
            }
            return saved
        }
    }
    private fun install(replace: Boolean) = VolumeShortcut.addTo(channel, "test.app", 19, replace)
    @Test fun alwaysAskBeforeReplacingOurs() {
        assertEquals(VolumeResult.ASK, install(false))
        assertEquals(0, channel.writes)
        assertEquals(VolumeResult.SET, install(true))
        assertEquals("other/.Service:another/.Target:$activity", channel.saved)
        assertEquals(VolumeResult.SET, install(false))
        assertEquals(1, channel.writes)
    }
    @Test fun appendOnlyOrRejectMalformedData() {
        channel.saved = "other/.Service"
        assertEquals(VolumeResult.SET, install(false))
        assertEquals("other/.Service:$activity", channel.saved)
        channel.saved = "not.valid/Entity bad"
        assertEquals(VolumeResult.FAILED, install(false))
        assertEquals(1, channel.writes)
    }
}
