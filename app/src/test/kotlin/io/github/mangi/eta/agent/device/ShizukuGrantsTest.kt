package io.github.mangi.eta.agent.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 31.1 Shizuku 降级通道：拼出来的命令、一步失败不拖累别的步骤、不碰隐私权限。 */
class ShizukuGrantsTest {
    private val a11y = "io.github.mangi.etax/io.github.mangi.eta.agent.accessibility.AgentAccessibilityService"
    private val listener = "io.github.mangi.etax/io.github.mangi.eta.agent.device.AgentNotificationHistoryService"

    private fun steps(enabled: String? = null) = ShizukuGrants.steps("io.github.mangi.etax", a11y, listener, enabled)

    @Test
    fun accessibilityIsAppendedNotOverwritten() {
        val other = "com.other/.Service"
        val command = steps(other).single { it.id == "accessibility" }.commands.first()
        assertEquals("settings put secure enabled_accessibility_services '$other:$a11y'", command)
        assertEquals("$other:$a11y", ShizukuGrants.appendService("$other:$a11y", a11y))
        assertEquals(a11y, ShizukuGrants.appendService(null, a11y))
        assertEquals(a11y, ShizukuGrants.appendService("null", a11y))
        assertEquals(a11y, ShizukuGrants.appendService("", a11y))
    }

    @Test
    fun commandsOnlyTouchThisAppAndNeverPrivacyPrompts() {
        val all = steps().flatMap { it.commands }
        // 除了无障碍总开关，每条命令都只针对这个 App。
        assertEquals(listOf("settings put secure accessibility_enabled 1"), all.filterNot { "io.github.mangi.etax" in it })
        listOf("RECORD_AUDIO", "LOCATION", "CALENDAR", "CAMERA", "CONTACTS", "READ_SMS").forEach { forbidden ->
            assertFalse(forbidden, all.any { forbidden in it })
        }
        assertTrue(all.contains("pm grant 'io.github.mangi.etax' android.permission.WRITE_SECURE_SETTINGS"))
        assertTrue(all.contains("appops set 'io.github.mangi.etax' SYSTEM_ALERT_WINDOW allow"))
        assertTrue(all.contains("cmd notification allow_listener '$listener'"))
    }

    @Test
    fun oneFailedStepDoesNotStopTheOthers() {
        val ran = mutableListOf<String>()
        val results = ShizukuGrants.run(steps()) { command ->
            ran += command
            when {
                "allow_dnd" in command -> ShizukuGrants.ShellOutput(255, stderr = "java.lang.SecurityException: nope\n at x")
                "MANAGE_EXTERNAL_STORAGE" in command -> ShizukuGrants.ShellOutput(0, stdout = "Error: Unknown operation")
                "RUN_ANY_IN_BACKGROUND" in command -> throw IllegalStateException("binder died")
                else -> ShizukuGrants.ShellOutput(0)
            }
        }
        assertEquals(steps().size, results.size)
        assertEquals(setOf("notification_policy", "all_files", "background"), results.filterNot { it.ok }.map { it.id }.toSet())
        assertEquals("java.lang.SecurityException: nope", results.single { it.id == "notification_policy" }.detail)
        // 失败的那一步后面的命令不再跑，别的步骤照常跑。
        assertFalse(ran.any { "RUN_IN_BACKGROUND allow" in it })
        assertTrue(ran.any { "SCHEDULE_EXACT_ALARM" in it })
    }

    @Test
    fun quotingSurvivesSingleQuotes() {
        assertEquals("'a'\\''b'", ShizukuGrants.quote("a'b"))
    }
}
