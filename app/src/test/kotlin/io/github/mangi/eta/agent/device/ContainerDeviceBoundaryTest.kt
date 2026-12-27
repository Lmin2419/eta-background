package io.github.mangi.eta.agent.device

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityKeeper
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.model.AgentUnifiedOperationCatalog
import io.github.mangi.eta.agent.mcp.server.McpServerToolBridge
import io.github.mangi.eta.agent.runtime.RuntimeDiagnostics
import io.github.mangi.eta.agent.tool.AgentLocalTools
import io.github.mangi.eta.agent.tool.AgentToolCapabilities
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.testing.awaitFor
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 旧调试连接不再能给任何工具增加权限，已存过的地址也不能用来恢复连接。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ContainerDeviceBoundaryTest {
    private val context = RuntimeEnvironment.getApplication()
    private val controller = RootShellDeviceController(AndroidAgentLogger, rootAvailable = { false })

    @Before fun setUp() {
        HarmonyContainer.forTest = true
        Prefs.initLocal(context)
    }

    @After fun tearDown() {
        controller.close()
        HarmonyContainer.forTest = null
        Prefs.setPhoneSystem("")
    }

    private fun denied(result: String, expected: String = "ACCESSIBILITY_UNAVAILABLE") {
        val error = JSONObject(result)
        assertFalse(result, error.getBoolean("ok"))
        assertEquals(expected, error.getString("code"))
        assertFalse(error.has("executor"))
    }

    @Test fun selectingTheContainerDoesNotPromptForTrustOrTryToRecoverAccessibility() {
        repeat(2) {
            val check = AgentAccessibilityKeeper.ensureEnabledForGuiOperation(context)
            assertFalse(check.available)
            assertFalse(check.recoveryRequested)
            assertEquals("ACCESSIBILITY_UNAVAILABLE", check.code)
        }
    }

    @Test fun containerNeverAsksForRootEvenOnAForcedRefresh() {
        kotlinx.coroutines.runBlocking { RootAccess.request(context).join() }
        assertEquals(RootAccessStatus.UNAVAILABLE, RootAccess.state.value.status)
        assertFalse(RootAccess.isGranted)
        assertFalse(RootAccess.state.value.isChecking)
    }

    @Test fun choosingTheContainerWhileACheckRunsStillEndsWithoutRoot() {
        // 应用启动时已经在查 Root，查完之前用户选了鸿蒙：旧的结果不能盖掉新的选择。
        val prefs = context.getSharedPreferences("eta_root_access", android.content.Context.MODE_PRIVATE)
        kotlinx.coroutines.runBlocking { RootAccess.request(context).join() }
        // 单例会留着上一个用例的存储，换成当前这份才看得到标记。
        org.robolectric.util.ReflectionHelpers.setField(RootAccess, "preferences", prefs)
        repeat(5) { attempt ->
            HarmonyContainer.forTest = false
            prefs.edit().putBoolean("automatic_request_attempted", false).commit()
            val running = RootAccess.request(context)
            // 写下这个标记之后才真正去执行 su，这时切换最容易被旧结果盖掉。
            assertTrue(awaitFor(10_000, { prefs.getBoolean("automatic_request_attempted", false) }))
            HarmonyContainer.forTest = true
            kotlinx.coroutines.runBlocking { running.join() }
            assertEquals("attempt $attempt", RootAccessState(RootAccessStatus.UNAVAILABLE), RootAccess.state.value)
        }
    }

    @Test fun anAndroidPairingDoesNotTurnIntoScreenAccess() {
        Prefs.setBuiltinAdbPaired(true)
        try {
            val capabilities = AgentToolCapabilities.capture(context)
            assertFalse(capabilities.accessibilityAvailable)
            assertFalse(capabilities.accessibilityRecoveryAvailable)
            for (name in listOf("observe_screen", "tap", "type_text", "open_system_panel")) {
                assertEquals(name, "ACCESSIBILITY_UNAVAILABLE", capabilities.unavailableCode(name))
            }
        } finally {
            Prefs.setBuiltinAdbPaired(false)
        }
    }

    @Test fun mcpDoesNotRepublishPhoneControlWhenForcingAccessibilityForAndroidClients() {
        val names = McpServerToolBridge.availableFunctions(context, allowRoot = true).map { it.getString("name") }
        assertTrue(names.toString(), names.none { it in AgentUnifiedOperationCatalog.names })
        assertFalse("device_control" in names)
        assertFalse("alarm" in names)
        assertTrue("get_current_context" in names)
    }

    @Test fun missingAndStaleConnectionsNeverReturnAnActionableLayout() {
        val seen = controller.observe(includeScreenshot = false, includeUiTree = true, maxNodes = 60)
        denied(seen.content)
        assertNull(seen.elementObservation)
        assertNull(seen.inputLayout)
        assertThrows(DeviceControlUnavailableException::class.java) { controller.screenDimensions() }
    }

    @Test fun aStoredLocalPortCannotReconnectToThePhoneOrToTheComputer() {
        java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1")).use { server ->
            val prefs = context.getSharedPreferences("eta_agent_preferences", Context.MODE_PRIVATE)
            for (viaComputer in listOf(false, true)) {
                prefs.edit().putString("harmony_link_endpoint", "127.0.0.1:" + server.localPort)
                    .putBoolean("harmony_link_via_desktop", viaComputer).apply()
                assertFalse(AgentAccessibilityKeeper.ensureEnabledForGuiOperation(context).available)
                denied(controller.tap(10, 10))
            }
            server.soTimeout = 200
            assertThrows(java.net.SocketTimeoutException::class.java) { server.accept().close() }
        }
    }

    @Test fun staleNodesNeverDispatchInputOrTriggerFeedback() {
        val stale = RootShellDeviceController.ElementObservation(
            "old", RootShellDeviceController.ElementSource.UIAUTOMATOR, "com.example.notes", null,
            emptyList(), 60, false,
        )
        denied(controller.tapElement(stale, 0) { error("unexpected tap") }, "ROOT_REQUIRED")
        denied(controller.longPressElement(stale, 0, 400) { _, _ -> error("unexpected press") }, "ROOT_REQUIRED")
        denied(controller.replaceText("示例", 0, stale))
    }

    @Test fun gesturesAndKeysCannotExecuteThroughAnotherTransport() {
        denied(controller.tap(600, 1050))
        denied(controller.longPress(600, 1050, 500))
        denied(controller.swipe(600, 2000, 600, 1000, 500))
        denied(controller.scroll("down"))
        for (button in listOf("ENTER", "RECENTS", "HOME", "BACK")) denied(controller.pressKey(button))
        denied(controller.pressKey("PASTE"), "ROOT_REQUIRED")
        denied(controller.openSystemPanel("notifications"))
        denied(controller.openSystemPanel("quick_settings"))
    }

    @Test fun appSearchCannotPublishContainerHostBundlesOrInstructions() {
        AgentLocalTools(context, AndroidAgentLogger, rootAvailable = { false }).use { tools ->
            val result = JSONObject(tools.execute(AgentModelClient.ToolCall("apps", "search_apps", """{"query":"notes"}""")).content)
            assertTrue(result.toString(), result.getBoolean("ok"))
            assertTrue(result.has("apps"))
            assertFalse(result.has("harmony_apps"))
            assertFalse(result.has("note"))
        }
    }

    @Test fun localScreenToolsStopBeforeObservationLaunchAndInputEvenWithStaleRootAccess() {
        AgentLocalTools(
            context, AndroidAgentLogger, rootAvailable = { true },
            beforeToolExecution = { error("unexpected foreground preparation") },
        ).use { tools ->
            for (name in listOf("observe_screen", "launch_app", "open_uri", "open_system_panel", "press_key",
                "tap", "tap_area", "tap_element", "long_press", "long_press_element", "swipe", "scroll",
                "scroll_element", "type_text", "wait_for_text", "wait_for_package")) {
                val result = tools.execute(AgentModelClient.ToolCall(name, name, "{}"))
                denied(result.content, "DEVICE_UNSUPPORTED")
                assertEquals("这里是鸿蒙上的卓易通，PANG 不能操作手机屏幕。聊天、看图、做文件、操作电脑都可以。",
                    JSONObject(result.content).getString("message"))
                assertTrue(result.images.isEmpty())
            }
        }
    }

    @Test fun screenshotCannotLeakAnImageOrAReusableCoordinateSpace() {
        val shot = controller.observe(includeScreenshot = true, includeUiTree = false, maxNodes = 60)
        denied(shot.content)
        assertNull(shot.image)
        assertNull(shot.coordinateSpace)
        assertNull(controller.captureFeedbackFrame("com.example.notes", 1))
    }

    @Test fun diagnosticsReportTheContainerWithoutEndpointOrConnectionFailures() {
        val diagnostics = JSONObject(RuntimeDiagnostics.snapshot(context) { JSONObject() })
        assertTrue(diagnostics.getBoolean("harmonyContainer"))
        assertFalse(diagnostics.has("harmonyLink"))
        assertTrue(diagnostics.has("overlayAllowed"))
    }

    @Test fun typingCannotFallBackToTheClipboardOrAnUnverifiedInputTarget() {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("", "保留"))
        denied(controller.inputText("追加"))
        denied(controller.replaceText("it's 好", null, null))
        denied(controller.pasteText("内容"))
        assertEquals("保留", clipboard.primaryClip!!.getItemAt(0).text.toString())
    }

    @Test fun waitToolsDoNotTreatAnUnreachableDeviceAsACompletedAction() {
        denied(controller.waitForPackage("com.example.notes", 2_000))
        denied(controller.waitForText("标题", 2_000, true, "exact"))
    }

    @Test fun thePhoneSystemCanBeChosenByHand() {
        HarmonyContainer.forTest = null
        assertFalse(HarmonyContainer.active(context))
        HarmonyContainer.choose(harmony = true)
        assertTrue(HarmonyContainer.active(context) && HarmonyContainer.known)
        HarmonyContainer.choose(harmony = false)
        assertFalse(HarmonyContainer.active(context) || HarmonyContainer.known)
    }
}
