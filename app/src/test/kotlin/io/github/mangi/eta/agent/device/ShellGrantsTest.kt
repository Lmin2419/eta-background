package io.github.mangi.eta.agent.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 31.1 Shizuku 降级通道：拼出来的命令、一步失败不拖累别的步骤、不碰隐私权限。 */
class ShellGrantsTest {
    private val a11y = "io.github.mangi.etax/io.github.mangi.eta.agent.accessibility.AgentAccessibilityService"
    private val listener = "io.github.mangi.etax/io.github.mangi.eta.agent.device.AgentNotificationHistoryService"

    private fun steps(enabled: String? = null) = ShellGrants.steps("io.github.mangi.etax", a11y, listener, enabled)

    @Test
    fun unsupportedStepsNeverReachTheShell() {
        for (sdk in 30..37) {
            val commands = mutableListOf<String>()
            val steps = ShellGrants.steps("example.app", a11y, listener, null, sdk = sdk)
            ShellGrants.run(steps) {
                commands += it
                ShellGrants.ShellOutput(0)
            }
            assertEquals(sdk >= 31, commands.any { "SCHEDULE_EXACT_ALARM" in it })
            assertEquals(sdk >= 33, commands.any { "ACCESS_RESTRICTED_SETTINGS" in it })
            assertEquals(sdk >= 33, commands.any { "POST_NOTIFICATIONS" in it })
            assertTrue(commands.any { "WRITE_SECURE_SETTINGS" in it })
        }
    }

    @Test
    fun accessibilityIsAppendedNotOverwritten() {
        val other = "com.other/.Service"
        val command = steps(other).single { it.id == "accessibility" }.commands.first()
        assertEquals("settings put secure enabled_accessibility_services '$other:$a11y'", command)
        assertEquals("$other:$a11y", ShellGrants.appendService("$other:$a11y", a11y))
        assertEquals(a11y, ShellGrants.appendService(null, a11y))
        assertEquals(a11y, ShellGrants.appendService("null", a11y))
        assertEquals(a11y, ShellGrants.appendService("", a11y))
    }

    @Test
    fun commandsOnlyTouchThisAppAndOnlyDeclaredPermissions() {
        val all = ShellGrants.steps("io.github.mangi.etax", a11y, listener, null, localNetwork = true, xiaomi = true).flatMap { it.commands }
        // 除了无障碍总开关，每条命令都只针对这个 App。
        assertEquals(listOf("settings put secure accessibility_enabled 1"), all.filterNot { "io.github.mangi.etax" in it })
        // 「全部开启」只开清单里声明过的；相机、通讯录、短信没声明，也不去要。
        val manifest = java.io.File("src/main/AndroidManifest.xml").readText()
        val granted = all.filter { it.startsWith("pm grant") }.map { it.substringAfterLast(' ') }
        granted.forEach { assertTrue(it, "\"$it\"" in manifest) }
        assertTrue(granted.containsAll(listOf("RECORD_AUDIO", "ACCESS_FINE_LOCATION", "ACCESS_BACKGROUND_LOCATION", "READ_CALENDAR",
            "WRITE_CALENDAR", "ACCESS_LOCAL_NETWORK", "POST_NOTIFICATIONS", "WRITE_SECURE_SETTINGS").map { "android.permission.$it" }))
        assertTrue("后台位置在前台位置之后", granted.indexOf("android.permission.ACCESS_BACKGROUND_LOCATION") >
            granted.indexOf("android.permission.ACCESS_FINE_LOCATION"))
        assertTrue(all.contains("appops set 'io.github.mangi.etax' SYSTEM_ALERT_WINDOW allow"))
        assertTrue(all.contains("cmd notification allow_listener '$listener'"))
    }

    @Test
    fun vendorAndSystemVersionStepsOnlyWhereTheyApply() {
        assertFalse(steps().any { it.id == "local_network" || it.id == "xiaomi" })
        assertTrue(ShellGrants.isXiaomi("Xiaomi") && ShellGrants.isXiaomi("Redmi") && !ShellGrants.isXiaomi("samsung"))
        assertTrue(ShellGrants.isOplus("OnePlus") && !ShellGrants.isOplus(null))
        // 小米那几项是锦上添花：一条不认接着试下一条，也不算没成功。
        val ran = mutableListOf<String>()
        val results = ShellGrants.run(ShellGrants.steps("p", a11y, listener, null, xiaomi = true)) { command ->
            ran += command
            if ("10008" in command) ShellGrants.ShellOutput(255, stderr = "java.lang.SecurityException: op") else ShellGrants.ShellOutput(0)
        }
        assertTrue(ran.any { "10022" in it })
        assertTrue(results.single { it.id == "xiaomi" }.run { !ok && optional })
        assertFalse(ShellGrants.refusedBySystem(results))
        assertTrue(ShellGrants.refusedBySystem(listOf(ShellGrants.Result("microphone", false,
            "java.lang.SecurityException: Neither user 2000 nor current process has android.permission.GRANT_RUNTIME_PERMISSIONS."))))
    }

    /** 有 Root 就用 Root，没有就用配对过的无线调试，再没有才是 Shizuku。 */
    @Test
    fun channelPrefersRootThenWirelessDebuggingThenShizuku() {
        assertEquals(OneTapGrants.Channel.ROOT, OneTapGrants.channel(root = true, adbPaired = true, shizukuReady = true))
        assertEquals(OneTapGrants.Channel.WIRELESS_ADB, OneTapGrants.channel(root = false, adbPaired = true, shizukuReady = true))
        assertEquals(OneTapGrants.Channel.SHIZUKU, OneTapGrants.channel(root = false, adbPaired = false, shizukuReady = true))
        assertEquals(null, OneTapGrants.channel(root = false, adbPaired = false, shizukuReady = false))
    }

    @Test
    fun oneFailedStepDoesNotStopTheOthers() {
        val ran = mutableListOf<String>()
        val results = ShellGrants.run(steps()) { command ->
            ran += command
            when {
                "allow_dnd" in command -> ShellGrants.ShellOutput(255, stderr = "java.lang.SecurityException: nope\n at x")
                "MANAGE_EXTERNAL_STORAGE" in command -> ShellGrants.ShellOutput(0, stdout = "Error: Unknown operation")
                "RUN_ANY_IN_BACKGROUND" in command -> throw IllegalStateException("binder died")
                else -> ShellGrants.ShellOutput(0)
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
        assertEquals("'a'\\''b'", ShellGrants.quote("a'b"))
    }
}
