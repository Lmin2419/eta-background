package io.github.mangi.eta.agent.runtime

import io.github.mangi.eta.testing.awaitFor
import io.github.mangi.eta.testing.awaitUntil
import android.app.Application
import android.os.Looper
import androidx.compose.ui.platform.ComposeView
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.overlay.AgentOverlayPhase
import io.github.mangi.eta.agent.overlay.AgentOverlayState
import io.github.mangi.eta.agent.overlay.AgentOverlayStatus
import androidx.compose.runtime.MutableState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AgentRuntimeScreenOnTest {
    /** 操作权协调器是进程级的：正常结束的运行不会被服务销毁时取消，需在此关闭，否则后续测试会一直排队等待。 */
    private val guiRuns = mutableListOf<GuiControlCoordinator.RunControl>()

    @After
    fun closeGuiRuns() = guiRuns.forEach { it.close() }

    @org.junit.Before
    fun initializeSettings() {
        io.github.mangi.eta.data.datastore.SettingsDataStore.init(org.robolectric.RuntimeEnvironment.getApplication())
    }

    @Test
    @Config(sdk = [37])
    fun glowOffCreatesNoBackgroundWindowButPreservesForegroundScreenOn() {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
        val previous = kotlinx.coroutines.runBlocking {
            io.github.mangi.eta.data.repository.AppearanceSettingsRepository.settings().also {
                io.github.mangi.eta.data.repository.AppearanceSettingsRepository.update(it.copy(runtimeGlowEnabled = false))
            }
        }
        val controller = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = controller.get()
            service.registerRun("glow-off-background", ownsGui = false)
            awaitFor(1_000, { !service.field<Boolean>("runtimeGlowEnabled") }) {
                shadowOf(Looper.getMainLooper()).idle()
            }
            assertFalse(service.field<Boolean>("runtimeGlowEnabled"))
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
            service.invoke("publishExecutionState")
            assertNull(service.field<ComposeView?>("glowView"))
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
            service.registerRun("glow-off-foreground", ownsGui = true)
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
            service.invoke("publishExecutionState")
            val view = service.field<ComposeView>("glowView")
            val params = service.field<android.view.WindowManager.LayoutParams>("glowParams")
            assertTrue(view.keepScreenOn)
            assertEquals(1, params.width)
            assertEquals(1, params.height)
        } finally {
            controller.destroy()
            kotlinx.coroutines.runBlocking {
                io.github.mangi.eta.data.repository.AppearanceSettingsRepository.update(previous)
            }
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
        }
    }

    @Test
    @Config(sdk = [33, 37])
    fun completionSwitchAlsoSuppressesTheLegacyResultFallback() {
        val before = kotlinx.coroutines.runBlocking {
            io.github.mangi.eta.data.repository.AppearanceSettingsRepository.settings().also {
                io.github.mangi.eta.data.repository.AppearanceSettingsRepository.update(it.copy(taskCompletionAlertsEnabled = true))
            }
        }
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
        val controller = Robolectric.buildService(AgentRuntimeService::class.java).create()
        val service = controller.get()
        val notifications = shadowOf(service.getSystemService(android.app.NotificationManager::class.java))
        fun awaitSetting(value: Boolean) {
            val deadline = System.nanoTime() + 3_000_000_000L
            awaitUntil(deadline, { service.field<Boolean>("taskCompletionAlertsEnabled") == value }) { shadowOf(Looper.getMainLooper()).idle() }
            assertEquals(value, service.field<Boolean>("taskCompletionAlertsEnabled"))
        }
        try {
            awaitSetting(true)
            val run = service.registerRun("no-completion-overlay", ownsGui = false).apply { hasExecutedForegroundTool = true }
            service.setField("displayedRun", run)
            kotlinx.coroutines.runBlocking {
                io.github.mangi.eta.data.repository.AppearanceSettingsRepository.update { it.copy(taskCompletionAlertsEnabled = false) }
            }
            awaitSetting(false)
            notifications.setNotificationsEnabled(false)
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
            AgentRuntimeService::class.java.getDeclaredMethod("enterFinalState", AgentOverlayState::class.java)
                .apply { isAccessible = true }.invoke(service,
                    AgentOverlayState(phase = AgentOverlayPhase.FINISHED, status = AgentOverlayStatus.ResultReady))
            assertNull(service.field<ComposeView?>("resultCardView"))
            assertNull(service.field<ComposeView?>("capsuleView"))
        } finally {
            notifications.setNotificationsEnabled(true)
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
            controller.destroy()
            kotlinx.coroutines.runBlocking {
                io.github.mangi.eta.data.repository.AppearanceSettingsRepository.update(before)
            }
        }
    }

    @Test
    fun returningToEtaSuppressesAmbientWindowsButRetainsBackgroundTaskCard() {
        val controller = Robolectric.buildService(AgentRuntimeService::class.java).create()
        val service = controller.get()
        val foreground = org.robolectric.util.ReflectionHelpers.getStaticField<kotlinx.coroutines.flow.MutableStateFlow<Boolean>>(
            io.github.mangi.eta.ui.MainActivity::class.java, "foregroundState")
        val previous = foreground.value
        try {
            service.registerRun("eta-ui-background", ownsGui = false, handoffSource = AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE)
            service.invoke("publishExecutionState")
            service.setField("capsuleView", ComposeView(service))
            service.setField("glowView", ComposeView(service))
            foreground.value = true
            AgentRuntimeService.onEtaUiVisibilityChanged()
            shadowOf(Looper.getMainLooper()).idle()
            assertNull(service.field<ComposeView?>("capsuleView"))
            assertNull(service.field<ComposeView?>("glowView"))
            assertEquals(listOf("eta-ui-background"), AgentRuntimeService.tasks.value.map { it.runId })
            // 14.1「前台」档：你正看着 PANG、对话还在跑时常亮（App 窗口只在对话流式输出时套用）。
            assertTrue(AgentRuntimeService.keepScreenOn.value)
        } finally {
            foreground.value = previous
            controller.destroy()
        }
    }

    @Test
    @Config(sdk = [33, 36, 37])
    fun screenOnRestoresTheManuallyPausedCapsuleWithoutResumingOrGlowing() {
        val host = Robolectric.buildService(AgentRuntimeService::class.java).create()
        val service = host.get()
        val display = service.getSystemService(android.hardware.display.DisplayManager::class.java).getDisplay(0)
        try {
            shadowOf(display).setState(android.view.Display.STATE_ON)
            val run = service.registerRun("paused-capsule", ownsGui = false)
            shadowOf(service.getSystemService(android.app.NotificationManager::class.java)).setNotificationsEnabled(false)
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
            service.invoke("publishExecutionState")
            org.junit.Assert.assertNotNull(service.field<ComposeView?>("capsuleView"))
            service.invokeForRun("requestPause", run.runId)
            assertTrue(run.session.controller.isPaused)
            shadowOf(display).setState(android.view.Display.STATE_OFF)
            val receiver = service.field<android.content.BroadcastReceiver>("screenReceiver")
            receiver.onReceive(service, android.content.Intent(android.content.Intent.ACTION_SCREEN_OFF))
            assertNull(service.field<ComposeView?>("capsuleView"))
            shadowOf(display).setState(android.view.Display.STATE_ON)
            receiver.onReceive(service, android.content.Intent(android.content.Intent.ACTION_SCREEN_ON))
            assertTrue("screen-on must never resume a manual pause", run.session.controller.isPaused)
            org.junit.Assert.assertNotNull("paused task needs its Resume control", service.field<ComposeView?>("capsuleView"))
            assertEquals(AgentOverlayPhase.PAUSED, service.field<MutableState<AgentOverlayState>>("ambientState").value.phase)
            assertNull(service.field<ComposeView?>("glowView"))
            assertFalse(AgentRuntimeService.keepScreenOn.value)
            val guard = service.getSystemService(android.app.KeyguardManager::class.java)
            val lockedBefore = guard.isKeyguardLocked
            try {
                shadowOf(display).setState(android.view.Display.STATE_OFF)
                receiver.onReceive(service, android.content.Intent(android.content.Intent.ACTION_SCREEN_OFF))
                shadowOf(guard).setKeyguardLocked(true)
                shadowOf(display).setState(android.view.Display.STATE_ON)
                receiver.onReceive(service, android.content.Intent(android.content.Intent.ACTION_SCREEN_ON))
                assertNull(service.field<ComposeView?>("capsuleView"))
                assertTrue(run.session.controller.isPaused)
            } finally {
                shadowOf(guard).setKeyguardLocked(lockedBefore)
            }
            receiver.onReceive(service, android.content.Intent(android.content.Intent.ACTION_USER_PRESENT))
            org.junit.Assert.assertNotNull(service.field<ComposeView?>("capsuleView"))
            assertTrue(run.session.controller.isPaused)
        } finally {
            shadowOf(display).setState(android.view.Display.STATE_ON)
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
            host.destroy()
        }
    }

    @Test fun screenOffKeepsBackgroundWorkButNeverResumesManualPause() {
        val host = Robolectric.buildService(AgentRuntimeService::class.java).create()
        val service = host.get()
        val display = service.getSystemService(android.hardware.display.DisplayManager::class.java).getDisplay(0)
        val run = service.registerRun("background-off", ownsGui = false)
        val other = service.registerRun("manual-off", ownsGui = false)
        val takeover = service.registerRun("takeover-off", ownsGui = false)
        assertTrue(takeover.session.controller.acquireManual("power-test"))
        val backgroundCalls = mutableListOf<String>()
        val opening = service.registerRun("opening-off", ownsGui = false)
        opening.hasExecutedForegroundTool = true
        opening.backgroundScreenPhase = BackgroundScreenPhase.OpeningApp
        val screen = TaskScreenSession(run.runId, run.session.controller,
            object : ScreenToolBackend { override fun execute(name: String, arguments: String): String { backgroundCalls += name; return """{"ok":true,"mode":"hidden","displayId":7}""" } },
            { io.github.mangi.eta.agent.model.AgentModelClient.ToolResult("{}") })
        screen.execute(io.github.mangi.eta.agent.model.AgentModelClient.ToolCall(id = "open", name = "launch_app", argumentsJson = """{"package_name":"app.one","execution_location":"background"}"""))
        TaskPreviewRegistry.register(run.runId, run.session.controller, screen)
        run.hasExecutedForegroundTool = true // A prior foreground step must not pause the new background stage.
        other.session.controller.pause()
        try {
            shadowOf(display).setState(android.view.Display.STATE_OFF)
            service.field<android.content.BroadcastReceiver>("screenReceiver").onReceive(service,
                android.content.Intent(android.content.Intent.ACTION_SCREEN_OFF))
            assertFalse(run.session.controller.isPaused)
            assertFalse(opening.session.controller.isPaused)
            assertTrue(other.session.controller.isPaused)
            assertTrue(takeover.session.controller.isPaused)
            assertFalse(TaskPreviewRegistry.mainDisplayAvailable(service))
            screen.execute(AgentModelClient.ToolCall("observe-off", "observe_screen", "{}"))
            assertTrue("background observation still reaches its own backend", "screen_dump" in backgroundCalls)
            assertFalse(run.session.controller.isPaused)
            shadowOf(display).setState(android.view.Display.STATE_ON)
            service.field<android.content.BroadcastReceiver>("screenReceiver").onReceive(service,
                android.content.Intent(android.content.Intent.ACTION_SCREEN_ON))
            assertTrue(other.session.controller.isPaused)
            assertTrue(takeover.session.controller.isPaused)
        } finally {
            takeover.session.controller.releaseManual("power-test")
            TaskPreviewRegistry.unregister(run.runId)
            shadowOf(display).setState(android.view.Display.STATE_ON)
            host.destroy()
        }
    }

    @Test
    fun physicalScreenOffKeepsRunActiveAndScreenOnShowsCurrentState() {
        val controller = Robolectric.buildService(AgentRuntimeService::class.java).create()
        val service = controller.get()
        val display = service.getSystemService(android.hardware.display.DisplayManager::class.java).getDisplay(0)
        try {
            val run = service.registerRun("screen-off", ownsGui = false)
            run.hasExecutedForegroundTool = true
            val wakeLockBefore = org.robolectric.shadows.ShadowPowerManager.getLatestWakeLock()
            // Another display may keep global power interactive while the phone's screen is off.
            shadowOf(service.getSystemService(android.os.PowerManager::class.java)).setIsInteractive(true)
            shadowOf(display).setState(android.view.Display.STATE_OFF)
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
            service.field<android.content.BroadcastReceiver>("screenReceiver").onReceive(service, android.content.Intent(android.content.Intent.ACTION_SCREEN_OFF))
            org.junit.Assert.assertSame(wakeLockBefore, org.robolectric.shadows.ShadowPowerManager.getLatestWakeLock())
            assertFalse(run.session.controller.isCancelled)
            assertFalse("Power key must not pause the task", run.session.controller.isPaused)
            org.junit.Assert.assertNull(service.field<ComposeView?>("glowView"))
            org.junit.Assert.assertNull(service.field<ComposeView?>("capsuleView"))
            shadowOf(display).setState(android.view.Display.STATE_ON)
            service.field<android.content.BroadcastReceiver>("screenReceiver").onReceive(service, android.content.Intent(android.content.Intent.ACTION_SCREEN_ON))
            assertFalse("Power key must not pause the task", run.session.controller.isPaused)
            assertEquals(AgentOverlayPhase.RUNNING, service.field<MutableState<AgentOverlayState>>("ambientState").value.phase)
            assertFalse(run.session.controller.isPaused)
        } finally {
            shadowOf(display).setState(android.view.Display.STATE_ON)
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
            controller.destroy()
        }
    }

    /**
     * 2026121102：四周流光只表示「AI 正在动你眼前的屏幕」。后台干活不亮；拿到屏幕操作权时亮（画流光的窗口，
     * 不是保持亮屏的 1×1 空窗口）；交还屏幕而任务还在后台继续时撤掉流光，亮一下交还提示。
     */
    @Test
    @Config(sdk = [37])
    fun edgeGlowLightsOnlyWhileTheAgentOperatesTheRealScreen() {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
        val controller = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = controller.get()
            val run = service.registerRun("glow-handover", ownsGui = false)
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
            service.invoke("publishExecutionState")
            fun visualGlow() = service.field<ComposeView?>("glowView") != null && service.field<Boolean>("glowWindowVisual")
            assertFalse("后台屏幕、查网页、思考时不亮四周流光", visualGlow())

            val control = service.field<GuiControlCoordinator>("guiControl").openRun(run.runId, run.session.controller).also(guiRuns::add)
            control.withAction { }
            service.invoke("publishExecutionState")
            assertTrue("AI 开始点按你的屏幕时亮流光", visualGlow())
            val glowParams = service.field<android.view.WindowManager.LayoutParams>("glowParams")
            assertEquals(android.view.WindowManager.LayoutParams.MATCH_PARENT, glowParams.width)
            assertNull("还在操作时不放交还提示", service.field<ComposeView?>("endPulseView"))

            control.release()
            service.invoke("publishExecutionState")
            assertFalse("交还屏幕后任务在后台继续，不再亮流光", visualGlow())
            assertTrue("任务还没结束", AgentRuntimeService.tasks.value.any { it.runId == run.runId && !it.completed })
            org.junit.Assert.assertNotNull("交还屏幕时亮一下再暗下去", service.field<ComposeView?>("endPulseView"))
        } finally {
            controller.destroy()
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
        }
    }

    /** 你按了暂停：流光撤掉，但这不是交还屏幕，不放交还提示。 */
    @Test
    @Config(sdk = [37])
    fun userPauseRemovesTheGlowWithoutTheHandBackPulse() {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
        val controller = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = controller.get()
            val run = service.registerRun("glow-pause", ownsGui = true)
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
            service.invoke("publishExecutionState")
            assertTrue(service.field<Boolean>("glowWindowVisual"))
            assertTrue(service.field<GuiControlCoordinator>("guiControl").pauseForUser(run.runId))
            service.invoke("publishExecutionState")
            assertNull(service.field<ComposeView?>("glowView").takeIf { service.field<Boolean>("glowWindowVisual") })
            assertNull(service.field<ComposeView?>("endPulseView"))
        } finally {
            controller.destroy()
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
        }
    }

    @Test
    @Config(sdk = [37])
    fun systemTaskSurfaceKeepsOnlyTheGlowAndNotificationControlsTargetTheirOriginalRun() {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
        AgentExecutionService.promotionAllowedForTest = true
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val first = service.registerRun("native-one", ownsGui = false)
            val second = service.registerRun("native-two", ownsGui = false)
            service.invoke("publishExecutionState")
            // Existing windows are represented without starting an infinite Compose animation
            // on Robolectric's virtual frame clock. Verify the runtime removes only the capsule.
            val glow = ComposeView(service)
            service.setField("glowView", glow)
            service.setField("capsuleView", ComposeView(service))
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
            service.invoke("publishExecutionState")
            org.junit.Assert.assertNull(service.field<ComposeView?>("capsuleView"))
            service.invoke("publishExecutionState")
            org.junit.Assert.assertSame(glow, service.field<ComposeView?>("glowView"))
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
            AgentRuntimeService.dispatchNotificationAction(AgentExecutionService.ACTION_PAUSE_RUN, first.runId)
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(first.session.controller.isPaused)
            assertFalse(second.session.controller.isPaused)
            AgentRuntimeService.dispatchNotificationAction(AgentExecutionService.ACTION_NEXT_TASK, first.runId)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(second.runId, service.field<RuntimeRunRegistry.Run>("displayedRun").runId)
            first.session.complete(AgentRuntimeWire.RunResult(first.runId, true, "完成"))
            AgentRuntimeService.dispatchNotificationAction(AgentExecutionService.ACTION_STOP_RUN, first.runId)
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(second.session.controller.isCancelled)
        } finally {
            AgentExecutionService.promotionAllowedForTest = null
            serviceController.destroy()
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
        }
    }

    /** 2026121102：Android 16 上关了这个 App 的实况通知时，流体云不会出现，后台任务由状态栏下的小胶囊兜底。 */
    @Test
    @Config(sdk = [37])
    fun withoutLiveUpdatesTheCapsuleShowsBackgroundWork() {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
        AgentExecutionService.promotionAllowedForTest = false
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            service.registerRun("no-live-update", ownsGui = false)
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
            service.invoke("publishExecutionState")
            org.junit.Assert.assertNotNull(service.field<ComposeView?>("capsuleView"))
            assertFalse("后台干活仍不亮四周流光", service.field<ComposeView?>("glowView") != null && service.field<Boolean>("glowWindowVisual"))
            AgentExecutionService.promotionAllowedForTest = true
            service.invoke("publishExecutionState")
            org.junit.Assert.assertNull("有流体云时胶囊让给系统", service.field<ComposeView?>("capsuleView"))
        } finally {
            AgentExecutionService.promotionAllowedForTest = null
            serviceController.destroy()
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
        }
    }

    /**
     * 2026-12-26 用户反馈（华为纯血鸿蒙 + 卓易通）：容器自报安卓 16、也说允许实况，可鸿蒙不显示，
     * 「自动」把进度交给系统，结果哪儿都没有。这里一律用悬浮胶囊；屏幕状态报「未知」也不当成熄屏。
     */
    @Test
    @Config(sdk = [37])
    fun insideTheHarmonyContainerTheCapsuleShowsEvenIfTheSystemClaimsLiveUpdates() {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        AgentExecutionService.promotionAllowedForTest = true
        io.github.mangi.eta.agent.device.HarmonyContainer.forTest = true
        val display = shadowOf(org.robolectric.shadows.ShadowDisplay.getDefaultDisplay())
        display.setState(android.view.Display.STATE_UNKNOWN)
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            service.registerRun("harmony", ownsGui = false)
            service.invoke("publishExecutionState")
            org.junit.Assert.assertNotNull(service.field<ComposeView?>("capsuleView"))
            assertEquals("added type=" + android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, RuntimeDiagnostics.lastCapsule)
        } finally {
            display.setState(android.view.Display.STATE_ON)
            io.github.mangi.eta.agent.device.HarmonyContainer.forTest = null
            AgentExecutionService.promotionAllowedForTest = null
            serviceController.destroy()
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
        }
    }

    /** 2026-12-22 真机：卡片开着时回到 PANG 或息屏，窗口拆掉再建，曾经剩一个白方框。拆窗口要连「已展开」一起清掉。 */
    @Test
    @Config(sdk = [37])
    fun rebuildingTheCapsuleStartsCollapsedSoNoWhiteBoxIsLeft() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        AgentExecutionService.promotionAllowedForTest = false
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            service.registerRun("rebuild", ownsGui = false)
            service.invoke("publishExecutionState")
            val collapsed = service.field<android.view.WindowManager.LayoutParams>("capsuleParams").let { it.width to it.height }
            service.invoke("toggleCapsule")
            assertTrue(service.field<MutableState<Boolean>>("capsuleExpanded").value)
            assertTrue("展开的窗口更大", service.field<android.view.WindowManager.LayoutParams>("capsuleParams").height > collapsed.second * 3)
            AgentExecutionService.promotionAllowedForTest = true
            service.invoke("publishExecutionState")
            org.junit.Assert.assertNull(service.field<ComposeView?>("capsuleView"))
            AgentExecutionService.promotionAllowedForTest = false
            service.invoke("publishExecutionState")
            assertFalse(service.field<MutableState<Boolean>>("capsuleExpanded").value)
            assertEquals("窗口和界面都是收起的样子", collapsed, service.field<android.view.WindowManager.LayoutParams>("capsuleParams").let { it.width to it.height })
        } finally {
            AgentExecutionService.promotionAllowedForTest = null
            serviceController.destroy()
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
        }
    }

    /**
     * 2026-12-26 华为真机：点开和收起都闪过一个大框。卓易通里手机任务的胶囊也拆成两个窗口：
     * 小的从头到尾不改大小；让路、打字、换任务都要落在当下开着的那个窗口上。
     */
    @Test
    @Config(sdk = [37])
    fun insideTheHarmonyContainerThePhoneCapsuleOpensInItsOwnWindow() {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        io.github.mangi.eta.agent.device.HarmonyContainer.forTest = true
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            fun params() = service.field<android.view.WindowManager.LayoutParams>("capsuleParams")
            val card = service.field<io.github.mangi.eta.agent.overlay.CapsuleCardWindow>("capsuleCard")
            val expanded = service.field<MutableState<Boolean>>("capsuleExpanded")
            fun settle() = shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
            val first = service.registerRun("harmony-one", ownsGui = false)
            service.registerRun("harmony-two", ownsGui = false)
            service.invoke("publishExecutionState")
            val small = service.field<ComposeView?>("capsuleView")
            org.junit.Assert.assertNotNull(small)
            val size = params().let { it.width to it.height }
            assertFalse(card.showing)

            service.invoke("toggleCapsule"); settle()
            assertTrue(expanded.value && card.showing && card.ready)
            assertTrue("卡片的窗口更大", card.params!!.height > size.second * 2)
            assertTrue("小的那个还是原来那个", service.field<ComposeView?>("capsuleView") === small)
            assertEquals("小的没改过大小", size, params().let { it.width to it.height })

            val through = android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            val noFocus = android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            service.invokeFlag("setCapsuleYielded", true)
            assertTrue("让路时两个窗口都不接触摸", card.params!!.flags and through != 0 && params().flags and through != 0)
            service.invokeFlag("setCapsuleYielded", false)
            assertTrue("让完路都接回来", card.params!!.flags and through == 0 && params().flags and through == 0)
            service.invokeFlag("setCapsuleInputMode", true)
            assertTrue("打字的焦点给卡片，不给小的", card.params!!.flags and noFocus == 0 && params().flags and noFocus != 0)
            service.invoke("collapseFromOutside")
            assertTrue("正在打字时点外面不收", expanded.value)
            service.invokeFlag("setCapsuleInputMode", false)

            service.invokeForRun("selectOverlayTask", first.runId)
            assertTrue("换任务以后卡片还开着", expanded.value && card.showing && card.ready)
            assertEquals(size, params().let { it.width to it.height })

            service.invoke("collapseFromOutside"); settle()
            assertFalse(expanded.value)
            assertFalse("收完就拿走，不留透明的窗口挡着点击", card.showing)
            assertEquals(size, params().let { it.width to it.height })

            service.invoke("toggleCapsule"); settle()
            service.invoke("removeCapsuleWindow")
            assertFalse("拆小的要连卡片一起拆", card.showing || expanded.value)
        } finally {
            io.github.mangi.eta.agent.device.HarmonyContainer.forTest = null
            serviceController.destroy()
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
        }
    }

    @Test
    fun rotatingWithAnOpenCardDetachesBothWindowsAndKeepsTheRun() {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        io.github.mangi.eta.agent.device.HarmonyContainer.forTest = true
        val original = org.robolectric.RuntimeEnvironment.getQualifiers()
        val controller = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = controller.get()
            val run = service.registerRun("rotate", ownsGui = false)
            service.invoke("publishExecutionState")
            service.invoke("toggleCapsule")
            val card = service.field<io.github.mangi.eta.agent.overlay.CapsuleCardWindow>("capsuleCard")
            val expanded = service.field<MutableState<Boolean>>("capsuleExpanded")
            assertTrue(card.showing && expanded.value)
            fun turn(direction: String) {
                org.robolectric.RuntimeEnvironment.setQualifiers(direction)
                service.onConfigurationChanged(service.resources.configuration)
            }
            turn("+land")
            assertFalse(card.showing || expanded.value)
            assertNull(service.field<ComposeView?>("capsuleView"))
            service.invoke("publishExecutionState")
            assertNull(service.field<ComposeView?>("capsuleView"))
            turn("+port")
            assertNull(service.field<ComposeView?>("capsuleView"))
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(750))
            org.junit.Assert.assertNotNull(service.field<ComposeView?>("capsuleView"))
            assertFalse(card.showing || expanded.value)
            assertTrue(service.field<RuntimeRunRegistry.Run?>("displayedRun") === run && !run.session.isTerminal)
        } finally {
            controller.destroy()
            org.robolectric.RuntimeEnvironment.setQualifiers(original)
            io.github.mangi.eta.agent.device.HarmonyContainer.forTest = null
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
        }
    }

    /** 31.1：选「悬浮胶囊」时有实况也画胶囊；选「系统实况通知」时没有实况也不画。 */
    @Test
    @Config(sdk = [37])
    fun progressSurfaceChoiceDecidesTheCapsule() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        // 胶囊里的圆环一直在转，虚拟时钟下 idle() 等不到头：这条只看窗口在不在，关掉动画。
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        io.github.mangi.eta.config.Prefs.initLocal(app)
        val prefs = io.github.mangi.eta.config.Prefs.localAgentPreferences()
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        AgentExecutionService.promotionAllowedForTest = true
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            service.registerRun("surface-choice", ownsGui = false)
            service.invoke("publishExecutionState")
            org.junit.Assert.assertNull("自动档、有实况：交给系统", service.field<ComposeView?>("capsuleView"))
            assertTrue(io.github.mangi.eta.config.Prefs.setTaskProgressSurface(io.github.mangi.eta.config.TaskProgressSurface.CAPSULE, prefs))
            shadowOf(Looper.getMainLooper()).idle()
            org.junit.Assert.assertNotNull("选了胶囊：有实况也画", service.field<ComposeView?>("capsuleView"))
            assertTrue(AgentExecutionService.capsuleOwnsTaskSurface(service))
            assertTrue(io.github.mangi.eta.config.Prefs.setTaskProgressSurface(io.github.mangi.eta.config.TaskProgressSurface.SYSTEM, prefs))
            AgentExecutionService.promotionAllowedForTest = false
            shadowOf(Looper.getMainLooper()).idle()
            org.junit.Assert.assertNull("只用系统：没有实况也不画", service.field<ComposeView?>("capsuleView"))
            assertFalse(AgentExecutionService.capsuleOwnsTaskSurface(service))
        } finally {
            io.github.mangi.eta.config.Prefs.setTaskProgressSurface(io.github.mangi.eta.config.TaskProgressSurface.AUTO, prefs)
            AgentExecutionService.promotionAllowedForTest = null
            serviceController.destroy()
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
        }
    }

    @Test
    fun backgroundCapsuleSwitchesAndControlsOnlySelectedTaskWithoutKeepingScreenOn() {
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val first = service.registerRun("background-one", ownsGui = false)
            val second = service.registerRun("background-two", ownsGui = false)
            service.invoke("publishExecutionState")
            assertEquals(2, service.field<MutableState<List<io.github.mangi.eta.agent.overlay.OverlayTaskItem>>>("taskItems").value.size)
            service.invokeForRun("selectOverlayTask", first.runId)
            service.invokeForRun("requestPause", first.runId)
            assertTrue(first.session.controller.isPaused)
            assertFalse(second.session.controller.isPaused)
            assertEquals(AgentOverlayPhase.PAUSED, service.field<MutableState<AgentOverlayState>>("state").value.phase)
            assertEquals(AgentOverlayPhase.RUNNING, service.field<MutableState<AgentOverlayState>>("ambientState").value.phase)
            service.invoke("requestResume")
            assertFalse(first.session.controller.isPaused)
            service.invoke("updateKeepScreenOn")
            // 上游 95b4060a 起：开着「运行期间保持屏幕常亮」时，任何未暂停的任务（含后台任务）都常亮。
            assertTrue(AgentRuntimeService.keepScreenOn.value)
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun capsuleKeepsOnlyThePhoneOwnerUntilReleaseAndIgnoresLateGestures() {
        val host = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = host.get()
            val background = service.registerRun("background", ownsGui = false)
            val phone = service.registerRun("phone")
            val coordinator = service.field<GuiControlCoordinator>("guiControl")
            val items = service.field<MutableState<List<io.github.mangi.eta.agent.overlay.OverlayTaskItem>>>("taskItems")
            val expanded = service.field<MutableState<Boolean>>("capsuleExpanded")
            val resume = AgentRuntimeService::class.java.getDeclaredMethod("resumeFromCapsule", RuntimeRunRegistry.Run::class.java)
                .apply { isAccessible = true }
            service.invoke("publishExecutionState")
            assertEquals(listOf(phone.runId), items.value.map { it.id })
            assertEquals(setOf(phone.runId, background.runId), AgentRuntimeService.tasks.value.map { it.runId }.toSet())

            service.invokeForRun("requestPause", phone.runId)
            shadowOf(Looper.getMainLooper()).idle()
            expanded.value = true
            service.invokeForRun("selectOverlayTask", background.runId)
            resume.invoke(service, background)
            assertTrue(expanded.value)
            assertEquals(phone, service.field<RuntimeRunRegistry.Run>("displayedRun"))
            assertEquals(listOf(phone.runId), items.value.map { it.id })
            assertEquals(phone.runId, coordinator.state.value.ownerRunId)
            assertTrue(coordinator.state.value.userPaused)
            assertTrue(phone.session.controller.isPaused)
            assertFalse(background.session.controller.isPaused)

            expanded.value = false
            resume.invoke(service, phone)
            assertFalse(phone.session.controller.isPaused)
            assertFalse(coordinator.state.value.userPaused)
            assertEquals(phone.runId, coordinator.state.value.ownerRunId)
            guiRuns.single().release()
            shadowOf(Looper.getMainLooper()).idle()
            assertNull(coordinator.state.value.ownerRunId)
            assertEquals(setOf(phone.runId, background.runId), items.value.map { it.id }.toSet())
            service.invokeForRun("selectOverlayTask", background.runId)
            assertEquals(background, service.field<RuntimeRunRegistry.Run>("displayedRun"))
            service.invokeForRun("requestPause", background.runId)
            resume.invoke(service, phone)
            assertTrue(background.session.controller.isPaused)
            assertFalse(phone.session.controller.isPaused)
            resume.invoke(service, background)
            assertFalse(background.session.controller.isPaused)
            assertNull(coordinator.state.value.ownerRunId)
        } finally {
            host.destroy()
        }
    }

    @Test
    fun pauseResumeAndCancellationUpdateBothAppAndGuiWindowState() {
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val session = service.registerRun("active-run").session
            val capsule = ComposeView(service)
            service.setField("capsuleView", capsule)

            service.invoke("updateKeepScreenOn")
            assertTrue(AgentRuntimeService.keepScreenOn.value)
            assertTrue(capsule.keepScreenOn)

            service.invokeForRun("requestPause", session.runId)
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(AgentRuntimeService.keepScreenOn.value)
            assertFalse(capsule.keepScreenOn)

            service.invoke("requestResume")
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(AgentRuntimeService.keepScreenOn.value)
            assertTrue(capsule.keepScreenOn)

            session.controller.cancel()
            service.invoke("updateKeepScreenOn")
            assertFalse(AgentRuntimeService.keepScreenOn.value)
            assertFalse(capsule.keepScreenOn)

            service.invoke("requestResume")
            assertFalse(AgentRuntimeService.keepScreenOn.value)
            assertFalse(capsule.keepScreenOn)
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun previewResumeWithRetainedGuiOwnershipWorksOnEveryCycle() {
        val host = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = host.get()
            val run = service.registerRun("preview-retained-gui")
            val other = service.registerRun("preview-unrelated", ownsGui = false)
            service.invokeForRun("selectOverlayTask", run.runId)
            repeat(3) {
                assertTrue(run.session.controller.acquireManual("preview-owner"))
                // The preview owns the pause, not GuiControlCoordinator.pauseForUser.
                assertFalse(service.field<GuiControlCoordinator>("guiControl").state.value.userPaused)
                run.session.controller.releaseManual("preview-owner")
                AgentRuntimeService.dispatchNotificationAction(AgentExecutionService.ACTION_RESUME_RUN, run.runId)
                shadowOf(Looper.getMainLooper()).idle()
                assertFalse("Resume must unblock the task even while it still owns GUI", run.session.controller.isPaused)
                assertEquals(it + 1L, run.session.controller.resumeGeneration)
                assertFalse(other.session.controller.isPaused)
            }
        } finally { host.destroy() }
    }

    @Test
    fun resumeCannotClearTheGuiPauseOrClaimContinuingWhileManualInputStillOwnsIt() {
        val host = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = host.get()
            val run = service.registerRun("preview-held-gui")
            service.invokeForRun("selectOverlayTask", run.runId)
            service.invokeForRun("requestPause", run.runId)
            assertTrue(run.session.controller.acquireManual("preview-owner"))
            service.invoke("requestResume")
            assertTrue(run.session.controller.isPaused)
            assertTrue(service.field<GuiControlCoordinator>("guiControl").state.value.userPaused)
            assertFalse(run.overlayState.status == AgentOverlayStatus.Continuing)
            assertEquals(service.getString(io.github.mangi.eta.R.string.preview_return_ai_reminder), org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
            run.session.controller.releaseManual("preview-owner")
            service.invoke("requestResume")
            assertFalse(run.session.controller.isPaused)
            assertFalse(service.field<GuiControlCoordinator>("guiControl").state.value.userPaused)
        } finally { host.destroy() }
    }

    @org.robolectric.annotation.Implements(value = com.eta.shadow.ShadowTools::class, isInAndroidSdk = false)
    class UnavailablePreview {
        companion object {
            @JvmStatic @org.robolectric.annotation.Implementation
            fun preview(runId: String, pkg: String, owner: String, command: String, arguments: String): String =
                """{"ok":false,"code":"PREVIEW_UNAVAILABLE"}"""
        }
    }

    @Test @Config(shadows = [UnavailablePreview::class])
    fun readonlyPreviewResumeAfterAppMovedToMainUsesTheSameRuntimeActionAsNotification() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        shadowOf(app.getSystemService(android.app.KeyguardManager::class.java)).setKeyguardLocked(false)
        shadowOf(app.getSystemService(android.hardware.display.DisplayManager::class.java).getDisplay(0))
            .setState(android.view.Display.STATE_ON)
        val host = Robolectric.buildService(AgentRuntimeService::class.java).create()
        val run = host.get().registerRun("moved-to-main", ownsGui = false)
        val c = run.session.controller
        c.pause(forAppTakeover = true)
        TaskPreviewRegistry.register(run.runId, c, TaskScreenSession(run.runId, c,
            object : ScreenToolBackend { override fun execute(name: String, arguments: String): String? = error("No model input expected") },
            { AgentModelClient.ToolResult("{}") }))
        val panel = Robolectric.buildActivity(TaskPreviewActivity::class.java,
            android.content.Intent(app, TaskPreviewActivity::class.java).putExtra("run_id", run.runId).putExtra("package", "app.moved")).create()
        try {
            val preview = panel.get()
            assertEquals(PreviewAction.Resume, preview.previewUi.controls.primary)
            assertTrue(preview.previewUi.controls.primaryEnabled)
            preview.performPreviewAction(PreviewAction.Resume)
            val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(2)
            awaitUntil(deadline, { !c.isPaused }) { shadowOf(Looper.getMainLooper()).idle() }
            assertFalse("Missing old preview must not prevent resuming the run", c.isPaused)
            // A read-only viewer still cannot release another viewer's manual lease.
            assertTrue(c.acquireManual("another-viewer"))
            TaskPreviewActivity::class.java.getDeclaredMethod("updateControls").apply { isAccessible = true }.invoke(panel.get())
            preview.performPreviewAction(PreviewAction.Resume); shadowOf(Looper.getMainLooper()).idle()
            assertTrue(c.isPaused)
            c.releaseManual("another-viewer")
        } finally { TaskPreviewRegistry.unregister(run.runId); panel.destroy(); host.destroy() }
    }

    @Test
    fun completedRunStopsKeepingScreenOnBeforeServiceDestruction() {
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val session = service.registerRun("completed-run").session
            service.invoke("updateKeepScreenOn")
            assertTrue(AgentRuntimeService.keepScreenOn.value)

            session.complete(AgentRuntimeWire.RunResult(session.runId, true, "完成"))
            service.invoke("updateKeepScreenOn")
            assertFalse(AgentRuntimeService.keepScreenOn.value)

            service.invoke("requestResume")
            assertFalse(AgentRuntimeService.keepScreenOn.value)
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun realTerminalCallbacksRemoveGlowAfterTheLastRunDespiteOldForegroundHistory() {
        val host = Robolectric.buildService(AgentRuntimeService::class.java).create()
        val service = host.get()
        fun admit(id: String): RuntimeRunRegistry.Run {
            val request = AgentRuntimeWire.RunRequest(id, "测试",
                AgentModelClient.ModelConfig(baseUrl = "https://example.invalid", apiKey = "test-key", model = "test-model", systemPrompt = ""), emptyList())
            val run = AgentRuntimeService::class.java.getDeclaredMethod("admitRun", AgentRuntimeWire.RunRequest::class.java,
                android.os.Messenger::class.java, AgentRuntimeWire.IncomingRunRequest::class.java)
                .apply { isAccessible = true }.invoke(service, request, null, null) as RuntimeRunRegistry.Run
            service.field<RuntimeRunRegistry>("runs").claimNext(setOf(id))
            run.prepared(request)
            run.hasExecutedForegroundTool = true // A past foreground step is not live work.
            run.lastBackgroundApp = "app.$id"
            return run
        }
        try {
            val first = admit("terminal-first")
            val last = admit("terminal-last")
            service.setField("displayedRun", last)
            val control = last.session.controller
            assertTrue(control.acquireManual("viewer"))
            control.releaseManual("viewer"); control.resume()
            service.invoke("publishExecutionState")
            val glow = ComposeView(service)
            service.setField("glowView", glow)
            first.session.complete(AgentRuntimeWire.RunResult(first.runId, true, "完成一"))
            shadowOf(Looper.getMainLooper()).idle()
            org.junit.Assert.assertSame("The other running task still needs its glow", glow, service.field<ComposeView?>("glowView"))
            last.session.complete(AgentRuntimeWire.RunResult(last.runId, true, "完成二"))
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(AgentRuntimeService.tasks.value.isEmpty())
            assertTrue(AgentExecutionService.task(last.runId)!!.completed)
            assertEquals(AgentOverlayStatus.ResultReady, AgentExecutionService.task(last.runId)!!.status)
            assertNull("Terminal work must not retain the old running glow", service.field<ComposeView?>("glowView"))
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
            service.invoke("showOverlay")
            assertNull("A delayed overlay callback cannot relight a completed task", service.field<ComposeView?>("glowView"))
        } finally {
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
            host.destroy()
        }
    }

    @Test
    fun destroyingServiceClearsActiveRunScreenRequest() {
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            service.registerRun("destroyed-run")
            service.invoke("updateKeepScreenOn")
            assertTrue(AgentRuntimeService.keepScreenOn.value)
        } finally {
            serviceController.destroy()
        }
        assertFalse(AgentRuntimeService.keepScreenOn.value)
    }

    @Test
    fun backgroundCompletionDoesNotClearGuiOwnersScreenRequest() {
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            service.registerRun("gui-run")
            val background = service.registerRun("background-run", ownsGui = false)
            background.session.complete(AgentRuntimeWire.RunResult(background.runId, true, "完成"))
            service.invoke("updateKeepScreenOn")
            assertTrue(AgentRuntimeService.keepScreenOn.value)
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun cancelledPausedOwnerKeepsTheResumeControlAvailable() {
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val run = service.registerRun("paused-run")
            service.invokeForRun("requestPause", run.runId)
            run.session.controller.cancel()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(service.field<GuiControlCoordinator>("guiControl").state.value.userPaused)
            assertEquals(AgentOverlayPhase.PAUSED, service.field<MutableState<AgentOverlayState>>("state").value.phase)
            service.invoke("requestResume")
            assertFalse(service.field<GuiControlCoordinator>("guiControl").state.value.userPaused)
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun executionStatusFollowsGuiOwnershipWithoutGivingBackgroundRunsScreenControl() {
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val background = service.registerRun("background-run", ownsGui = false).apply {
                overlayState = overlayState.copy(status = AgentOverlayStatus.RunningTool("terminal_job"))
            }
            val guiCoordinator = service.field<GuiControlCoordinator>("guiControl")
            service.assertTaskStatuses(mapOf(background.runId to background.overlayState.status))
            assertNull(guiCoordinator.state.value.ownerRunId)
            assertFalse(AgentRuntimeService.keepScreenOn.value)

            val guiRun = service.registerRun("gui-run", ownsGui = false).apply {
                overlayState = overlayState.copy(status = AgentOverlayStatus.GeneratingAnswer)
            }
            val guiControl = guiCoordinator.openRun(guiRun.runId, guiRun.session.controller).also(guiRuns::add)
            guiControl.withAction { }
            service.assertTaskStatuses(mapOf(background.runId to background.overlayState.status, guiRun.runId to AgentOverlayStatus.GeneratingAnswer))
            assertEquals(guiRun.runId, guiCoordinator.state.value.ownerRunId)
            assertTrue(AgentRuntimeService.keepScreenOn.value)

            guiControl.release()
            service.assertTaskStatuses(mapOf(background.runId to background.overlayState.status, guiRun.runId to guiRun.overlayState.status))
            assertNull(guiCoordinator.state.value.ownerRunId)
            // 上游 95b4060a 起：开着「运行期间保持屏幕常亮」时，任何未暂停的任务（含后台任务）都常亮。
            assertTrue(AgentRuntimeService.keepScreenOn.value)
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun retainedGuiPauseDoesNotPauseBackgroundNotificationOrKeepFinishedRunsPromoted() {
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val guiRun = service.registerRun("paused-run")
            service.invokeForRun("requestPause", guiRun.runId)
            val background = service.registerRun("background-run", ownsGui = false).apply {
                overlayState = overlayState.copy(status = AgentOverlayStatus.RunningTool("terminal_job"))
            }
            service.assertTaskStatuses(mapOf(guiRun.runId to AgentOverlayStatus.Paused, background.runId to background.overlayState.status))

            guiRun.session.controller.cancel()
            guiRun.session.complete(AgentRuntimeWire.RunResult(guiRun.runId, true, "完成"))
            service.assertTaskStatuses(mapOf(background.runId to background.overlayState.status))
            val guiCoordinator = service.field<GuiControlCoordinator>("guiControl")
            assertTrue(guiCoordinator.state.value.userPaused)
            assertNull(guiCoordinator.state.value.ownerRunId)
            assertFalse(background.session.controller.isPaused)
            // 上游 95b4060a 起：开着「运行期间保持屏幕常亮」时，任何未暂停的任务（含后台任务）都常亮。
            assertTrue(AgentRuntimeService.keepScreenOn.value)

            background.session.complete(AgentRuntimeWire.RunResult(background.runId, true, "完成"))
            service.assertTaskStatuses(emptyMap())
            assertTrue(guiCoordinator.state.value.userPaused)
        } finally {
            serviceController.destroy()
        }
    }

    @Test fun pausingFromTheTaskStripRetainsTheBackgroundPackageWhenAnotherRunIsPublished() {
        val host = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = host.get()
            val background = service.registerRun("strip-paused", ownsGui = false)
            background.lastBackgroundApp = "fixture.background"
            service.invoke("publishExecutionState")
            AgentRuntimeService.dispatchNotificationAction(AgentExecutionService.ACTION_PAUSE_RUN, background.runId)
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(background.session.controller.isPaused)
            service.registerRun("another-instruction", ownsGui = false)
            service.invoke("publishExecutionState")
            shadowOf(Looper.getMainLooper()).idle()
            val card = AgentExecutionService.taskSnapshots.value.single { it.runId == background.runId }
            assertTrue(card.paused)
            assertFalse(card.completed)
            assertEquals("fixture.background", card.targetPackage)
            assertTrue("A later publication must not resume a manual pause", background.session.controller.isPaused)
        } finally { host.destroy() }
    }

    @Test
    fun defaultForegroundModeLetsBackgroundScreenAndScheduledRunsSleep() {
        val host = Robolectric.buildService(AgentRuntimeService::class.java).create()
        val foreground = org.robolectric.util.ReflectionHelpers.getStaticField<kotlinx.coroutines.flow.MutableStateFlow<Boolean>>(
            io.github.mangi.eta.ui.MainActivity::class.java, "foregroundState")
        val previous = foreground.value
        try {
            val service = host.get()
            foreground.value = false
            val background = service.registerRun("bg-screen", ownsGui = false).apply { lastBackgroundApp = "fixture.app" }
            service.registerRun("scheduled", ownsGui = false, handoffSource = AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE)
            service.invoke("updateKeepScreenOn")
            assertFalse("background screen and scheduled work run fine with the screen off", AgentRuntimeService.keepScreenOn.value)

            foreground.value = true
            AgentRuntimeService.onEtaUiVisibilityChanged()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue("watching the conversation keeps it awake", AgentRuntimeService.keepScreenOn.value)

            foreground.value = false
            AgentRuntimeService.onEtaUiVisibilityChanged()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(AgentRuntimeService.keepScreenOn.value)

            background.lastBackgroundApp = null
            service.registerRun("gui-owner")
            assertTrue("a foreground phone operation keeps the screen on", AgentRuntimeService.keepScreenOn.value)
        } finally {
            foreground.value = previous
            host.destroy()
        }
    }

    /** 2026-12-23 用户反馈：悬浮窗里暂停，又输入一句话，发不出去——话其实收下了，任务却一直停着，卡片也不变。 */
    @Test
    fun aNoteSentWhilePausedResumesTheTaskAndSaysSo() {
        val controller = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = controller.get()
            for (ownsGui in listOf(true, false)) {
                val run = service.registerRun("paused-$ownsGui", ownsGui)
                service.setField("displayedRun", run)
                service.invokeForRun("requestPause", run.runId)
                assertTrue(run.session.controller.isPaused)
                service.supplement(run.runId, " 改成热的 ")
                assertFalse("接着做", run.session.controller.isPaused)
                assertEquals(AgentOverlayPhase.RUNNING, run.overlayState.phase)
                assertEquals(AgentOverlayStatus.SupplementReceived, run.overlayState.status)
                assertEquals(AgentOverlayStatus.SupplementReceived, service.field<MutableState<AgentOverlayState>>("state").value.status)
                assertEquals("改成热的", run.session.controller.pollSteeringMessage())
                guiRuns.forEach { it.close() }
                run.session.controller.cancel()
                service.field<RuntimeRunRegistry>("runs").finish(run.runId, run.session)
            }
        } finally { controller.destroy() }
    }

    /** 正在收尾、这一轮已经收不下的话要留着，做完接着用它跑，不能丢。 */
    @Test
    fun aNoteThatComesTooLateIsKeptForTheNextTurn() {
        val controller = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = controller.get()
            val run = service.registerRun("late-note", ownsGui = false)
            service.setField("displayedRun", run)
            assertNull(run.session.controller.pollSteeringOrSeal())
            service.supplement(run.runId, "再加一份")
            service.supplement(run.runId, "少糖")
            assertEquals("再加一份\n少糖", run.takeNextTurn())
            assertNull(run.takeNextTurn())
        } finally { controller.destroy() }
    }

    @Test
    fun phoneSystemChangeMovesOpenCapsuleThenReturnsProgressToTheSystem() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val prefs = io.github.mangi.eta.config.Prefs
        prefs.initLocal(app)
        val saved = prefs.phoneSystem()
        val originalMode = prefs.taskProgressSurface()
        prefs.setPhoneSystem("android")
        prefs.setTaskProgressSurface(io.github.mangi.eta.config.TaskProgressSurface.CAPSULE)
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        AgentExecutionService.promotionAllowedForTest = true
        val controller = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = controller.get()
            val run = service.registerRun("keep-running", ownsGui = false)
            val open = service.field<MutableState<Boolean>>("capsuleExpanded")
            fun place() = service.field<io.github.mangi.eta.agent.overlay.CapsulePlacement>("capsulePlace")
            fun idle() = shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(800))
            service.invoke("publishExecutionState")
            assertNull(place().island)
            service.invoke("toggleCapsule")
            idle()
            assertTrue(open.value)
            io.github.mangi.eta.agent.device.HarmonyContainer.choose(true)
            idle()
            assertFalse(open.value)
            assertTrue(place().island?.covered == true)
            prefs.setTaskProgressSurface(io.github.mangi.eta.config.TaskProgressSurface.AUTO)
            idle()
            service.invoke("toggleCapsule")
            idle()
            assertTrue(open.value && service.field<io.github.mangi.eta.agent.overlay.CapsuleCardWindow>("capsuleCard").showing)
            io.github.mangi.eta.agent.device.HarmonyContainer.choose(false)
            idle()
            assertFalse(open.value)
            assertNull(service.field<ComposeView?>("capsuleView"))
            assertFalse(service.field<io.github.mangi.eta.agent.overlay.CapsuleCardWindow>("capsuleCard").showing)
            assertTrue(service.field<RuntimeRunRegistry>("runs").get(run.runId) === run)
            assertFalse(run.session.isTerminal)
        } finally {
            controller.destroy()
            prefs.setPhoneSystem(saved)
            prefs.setTaskProgressSurface(originalMode)
            AgentExecutionService.promotionAllowedForTest = null
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
        }
    }

    private fun AgentRuntimeService.supplement(runId: String, text: String) {
        AgentRuntimeService::class.java.getDeclaredMethod("requestSupplement", String::class.java, String::class.java)
            .apply { isAccessible = true }.invoke(this, runId, text)
    }

    private fun AgentRuntimeService.assertTaskStatuses(expected: Map<String, AgentOverlayStatus>) {
        invoke("publishExecutionState")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(expected, AgentRuntimeService.tasks.value.associate { it.runId to it.status })
    }

    private fun AgentRuntimeService.registerRun(runId: String, ownsGui: Boolean = true, handoffSource: String? = null): RuntimeRunRegistry.Run {
        val registry = field<RuntimeRunRegistry>("runs")
        lateinit var session: AgentRuntimeSession
        session = AgentRuntimeSession(runId, beforeTerminalPublish = { registry.finish(runId, session) })
        val request = AgentRuntimeWire.RunRequest(
            runId, "测试", AgentModelClient.ModelConfig(baseUrl = "https://example.invalid", apiKey = "test-key", model = "test-model", systemPrompt = ""),
            emptyList(),
            handoff = handoffSource?.let { AgentRuntimeWire.EntryHandoff(runId, it, "{}") },
        )
        val run = (registry.admit(request) { RuntimeRunRegistry.Run(request, session) } as RuntimeRunRegistry.Admission.Accepted).run
        registry.claimNext(setOf(runId))
        run.prepared(request)
        if (ownsGui) field<GuiControlCoordinator>("guiControl").openRun(runId, session.controller).also(guiRuns::add).withAction { }
        shadowOf(Looper.getMainLooper()).idle()
        return run
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> AgentRuntimeService.field(name: String): T = AgentRuntimeService::class.java.getDeclaredField(name).apply {
        isAccessible = true
    }.get(this) as T

    private fun AgentRuntimeService.invokeForRun(name: String, runId: String) {
        AgentRuntimeService::class.java.getDeclaredMethod(name, String::class.java).apply {
            isAccessible = true
        }.invoke(this, runId)
    }

    private fun AgentRuntimeService.setField(name: String, value: Any) {
        AgentRuntimeService::class.java.getDeclaredField(name).apply {
            isAccessible = true
        }.set(this, value)
    }

    private fun AgentRuntimeService.invokeFlag(name: String, on: Boolean) {
        AgentRuntimeService::class.java.getDeclaredMethod(name, Boolean::class.javaPrimitiveType).apply {
            isAccessible = true
        }.invoke(this, on)
    }

    private fun AgentRuntimeService.invoke(name: String) {
        AgentRuntimeService::class.java.getDeclaredMethod(name).apply {
            isAccessible = true
        }.invoke(this)
    }
}
