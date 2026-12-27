package io.github.mangi.eta.ui.components

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.EnginePreparation
import io.github.mangi.eta.ui.model.*
import io.github.mangi.eta.ui.screens.permissions.PermissionHealthScreen
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = [30, 36], application = android.app.Application::class, qualifiers = "w411dp-h896dp-xhdpi")
class Stage5PermissionHealthTest {
    private lateinit var activity: ComponentActivity
    private lateinit var controller: org.robolectric.android.controller.ActivityController<ComponentActivity>
    private var panel: Stage3TestPanel? = null
    private val actions = mutableListOf<PermissionHealthAction>()

    @Before
    fun setUp() {
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        activity = controller.get()
    }

    @After
    fun tearDown() {
        panel?.close()
        panel = null
        controller.pause().stop().destroy()
    }

    @Test
    fun readinessItems_unknownNotAllGreen_fiveCoreReadyOrEngineMissing() {
        val unknown = readinessItems(PermissionHealthUiState(emptyList()), null)
        assertEquals(5, unknown.size)
        assertTrue(unknown.all { it.status != PermissionStatusUi.Available })
        assertTrue(unknown.first { it.id == "engine" }.checking)

        val core = listOf("root", "accessibility", "overlay", "notifications")
        val items = core.map { PermissionHealthItemUi(it, it, "", PermissionStatusUi.Available, null) }
        val ready = readinessItems(PermissionHealthUiState(items), true)
        assertTrue(ready.all { it.status == PermissionStatusUi.Available })
        assertTrue(ready.none { it.checking })

        val missingEngine = readinessItems(PermissionHealthUiState(items), false)
        assertEquals(PermissionStatusUi.Missing, missingEngine.first { it.id == "engine" }.status)
        assertFalse(missingEngine.first { it.id == "engine" }.checking)
    }

    @Test
    fun rememberEngineReadiness_lifecycle() {
        val probe = ControllableProbe()
        val owner = activity
        var ready: Boolean? = null
        var state by mutableStateOf(PermissionHealthUiState(emptyList()))
        var refresh by mutableIntStateOf(0)
        panel = Stage3TestPanel(activity) {
            CompositionLocalProvider(LocalLifecycleOwner provides owner, LocalEngineReadinessProbe provides probe) {
                ready = rememberEngineReadiness(state, refresh)
            }
        }
        val p = panel!!
        p.advance(3)
        assertEquals(0, probe.calls)

        state = PermissionHealthUiState(listOf(PermissionHealthItemUi("root", "root", "", PermissionStatusUi.Disabled, null)))
        p.advance(3)
        assertEquals(0, probe.calls)

        state = PermissionHealthUiState(listOf(PermissionHealthItemUi("root", "root", "", PermissionStatusUi.Available, null)))
        p.advance(3)
        assertEquals(1, probe.calls)

        controller.pause()
        p.advance(3)
        probe.pending[0].complete(true)
        p.advance(3)
        assertNull(ready)

        controller.resume()
        p.advance(3)
        assertEquals(2, probe.calls)

        p.advance(30)
        assertEquals(2, probe.calls)

        refresh++
        p.advance(3)
        assertEquals(3, probe.calls)

        probe.pending[1].complete(true)
        p.advance(3)
        assertNull(ready)

        probe.pending[2].complete(false)
        p.advance(3)
        assertEquals(false, ready)
    }

    @Test
    fun permissionHealthScreen_keepsIds_prioritizesMissing_routesOriginalIds_byFinger() {
        val missing = "location"
        val state = allIdsState(setOf(missing))
        val probe = EngineReadinessProbe { false }
        val owner = activity
        panel = Stage3TestPanel(activity) {
            CompositionLocalProvider(LocalLifecycleOwner provides owner, LocalEngineReadinessProbe provides probe) {
                PermissionHealthScreen(state, onAction = { actions.add(it) })
            }
        }
        val p = panel!!
        p.advance(30)

        // 33 号方案第 5 节：最上面是「一键全部开启」，没开的紧跟在后面。
        val oneTap = findNode(activity.getString(R.string.one_tap_title), p) ?: error("no one-tap card")
        assertNotNull("有 Root 就能直接开", findNode(activity.getString(R.string.one_tap_action), p))
        val expected = expectedTitles(activity)
        val visibleRows = p.nodes().mapNotNull { node ->
            val texts = node.config.getOrNull(SemanticsProperties.Text) ?: return@mapNotNull null
            val title = texts.map { it.text }.firstOrNull { it in expected && it.startsWith("uid_") } ?: return@mapNotNull null
            if (node.boundsInRoot.height <= 0f || node.boundsInRoot.center.y !in 150f..1700f) return@mapNotNull null
            if (node.boundsInRoot.center.y <= oneTap.boundsInRoot.center.y) return@mapNotNull null
            title to node.boundsInRoot.center.y
        }.sortedBy { it.second }
        assertEquals("uid_location", visibleRows.first().first)

        actions.clear()
        val button = scrollToText(p, "enable_location") ?: error("no location button")
        p.tapFinger(button.boundsInRoot.center.x, button.boundsInRoot.center.y)
        p.advance(3)
        assertEquals(listOf("location"), actions.filterIsInstance<PermissionHealthAction.OpenItemAction>().map { it.itemId })

        p.capture("permissions-stage5-light")
        // 开好的收成一行，点一下才展开。
        assertNull(findNode("uid_overlay", p))
        val group = scrollToText(p, activity.getString(R.string.permission_group_granted, 14)) ?: error("no granted group")
        p.tapFinger(group.boundsInRoot.center.x, group.boundsInRoot.center.y)
        p.advance(10)
        scrollToTop(p)
        val found = collectTitles(p, expected)
        assertTrue(found.containsAll(expected))

        actions.clear()
        val rootNode = scrollToText(p, "uid_root") ?: error("no root")
        assertNull(findNode("enable_root", p))
        p.tapFinger(rootNode.boundsInRoot.center.x, rootNode.boundsInRoot.center.y)
        p.advance(3)
        assertEquals(listOf("root"), actions.filterIsInstance<PermissionHealthAction.OpenItemAction>().map { it.itemId })
    }

    @Test
    fun dark200_scrollToEndAndCapture() {
        val state = allIdsState(setOf("location", "calendar", "notification_policy"))
        val probe = EngineReadinessProbe { false }
        val owner = activity
        panel = Stage3TestPanel(activity, dark = true, fontScale = 2f) {
            CompositionLocalProvider(LocalLifecycleOwner provides owner, LocalEngineReadinessProbe provides probe) {
                PermissionHealthScreen(state, onAction = {})
            }
        }
        val p = panel!!
        p.advance(30)
        p.capture("permissions-stage5-dark-200-top")
        val group = scrollToText(p, activity.getString(R.string.permission_group_granted, 12)) ?: error("no granted group")
        p.tapFinger(group.boundsInRoot.center.x, group.boundsInRoot.center.y)
        p.advance(10)
        assertNotNull(scrollToText(p, "uid_root"))
        p.capture("stage5_permission_dark_200")
    }

    @Test
    fun engineButton_startsTheEngineWithRoot_orOpensRootFirst() {
        val probe = EngineReadinessProbe { false }
        var starts = 0
        val starter = EngineStarter { starts++; EngineStartResult.Failed to "NO_ROOT" }
        val owner = activity
        var state by mutableStateOf(allIdsState(setOf("root")))
        panel = Stage3TestPanel(activity) {
            CompositionLocalProvider(LocalLifecycleOwner provides owner, LocalEngineReadinessProbe provides probe,
                LocalEngineStarter provides starter) {
                PermissionHealthScreen(state, onAction = { actions.add(it) })
            }
        }
        val p = panel!!
        p.advance(30)
        // 没有 Root：引擎按钮先带你去开 Root，不去启动。
        val openRoot = scrollToText(p, activity.getString(R.string.eta_engine_open_root)) ?: error("no open-root button")
        p.tapFinger(openRoot.boundsInRoot.center.x, openRoot.boundsInRoot.center.y)
        p.advance(3)
        assertEquals(listOf("root"), actions.filterIsInstance<PermissionHealthAction.OpenItemAction>().map { it.itemId })
        assertEquals(0, starts)

        // 有 Root：点「启动引擎」真的去启动，并重新检查。
        actions.clear()
        state = allIdsState(emptySet())
        p.advance(30)
        // 有 Root 时免 Root 卡片收起，列表变短；先回到顶部再往下找。
        scrollToTop(p)
        val start = scrollToText(p, activity.getString(R.string.eta_engine_start)) ?: error("no start button")
        assertNotNull(findNode(activity.getString(R.string.eta_engine_stopped_summary), p))
        p.tapFinger(start.boundsInRoot.center.x, start.boundsInRoot.center.y)
        p.advance(30)
        assertEquals(1, starts)
        assertTrue(actions.isEmpty())
    }

    @Test
    fun pendingEngineShowsPreparationWithoutPollingOrRequestingRoot() {
        var probes = 0
        val state = allIdsState(emptySet())
        val probe = EngineReadinessProbe { probes++; false }
        try {
            EnginePreparation.publish(true)
            panel = Stage3TestPanel(activity) {
                CompositionLocalProvider(LocalLifecycleOwner provides activity, LocalEngineReadinessProbe provides probe) {
                    PermissionHealthScreen(state, onAction = { actions.add(it) })
                }
            }
            val p = panel!!
            p.advance(30)
            assertNotNull(scrollToText(p, activity.getString(R.string.engine_preparing)))
            assertNull(findNode(activity.getString(R.string.eta_engine_start), p))
            assertEquals(0, probes)
            EnginePreparation.publish(false)
            p.advance(30)
            scrollToTop(p)
            assertNotNull(scrollToText(p, activity.getString(R.string.eta_engine_start)))
            assertEquals(1, probes)
            assertTrue(actions.isEmpty())
        } finally {
            EnginePreparation.publish(false)
        }
    }

    private fun allIdsState(missing: Set<String>): PermissionHealthUiState {
        val ids = listOf("background", "overlay", "app_list", "local_network", "calendar", "notification_policy", "location", "notification_history", "usage_access", "accessibility", "notifications", "exact_alarm", "all_files", "microphone", "root")
        return PermissionHealthUiState(ids.map { id ->
            PermissionHealthItemUi(id, "uid_$id", "summary", if (id in missing) PermissionStatusUi.Missing else PermissionStatusUi.Available, "enable_$id")
        })
    }

    private fun expectedTitles(context: Context): Set<String> {
        val ids = listOf("background", "overlay", "app_list", "local_network", "calendar", "notification_policy", "location", "notification_history", "usage_access", "accessibility", "notifications", "exact_alarm", "all_files", "microphone", "root")
        return ids.map { id ->
            when (id) {
                "calendar" -> context.getString(R.string.eta_permission_calendar)
                "notification_policy" -> context.getString(R.string.eta_permission_dnd)
                else -> "uid_$id"
            }
        }.toSet() + context.getString(R.string.eta_ready_engine)
    }

    private fun findNode(text: String, panel: Stage3TestPanel): SemanticsNode? =
        panel.nodes().firstOrNull { node ->
            val texts = node.config.getOrNull(SemanticsProperties.Text)
            texts?.any { it.text == text } == true && node.boundsInRoot.height > 0f && node.boundsInRoot.center.y in 150f..1700f
        }

    private fun scrollToTop(panel: Stage3TestPanel) {
        repeat(8) {
            panel.dragFinger(810f, 700f, 810f, 1500f, 30)
            panel.advance(1)
        }
        panel.advance(180)
    }

    private fun scrollToText(panel: Stage3TestPanel, text: String): SemanticsNode? =
        scrollTo(panel) { findNode(text, panel) }

    private fun scrollTo(panel: Stage3TestPanel, find: () -> SemanticsNode?): SemanticsNode? {
        repeat(20) {
            if (find() != null) {
                // COUI 2.1.0 的惯性滚动停稳后再取位置，否则点下去只会让列表停住。
                panel.advance(180)
                find()?.let { return it }
            }
            panel.dragFinger(810f, 1300f, 810f, 700f, 30)
            panel.advance(1)
        }
        panel.advance(180)
        return find()
    }

    private fun collectTitles(panel: Stage3TestPanel, expected: Set<String>): Set<String> {
        val found = mutableSetOf<String>()
        repeat(20) {
            panel.nodes().forEach { node ->
                val texts = node.config.getOrNull(SemanticsProperties.Text) ?: return@forEach
                val y = node.boundsInRoot.center.y
                if (node.boundsInRoot.height <= 0f || y < 150f || y > 1700f) return@forEach
                texts.forEach { if (it.text in expected) found.add(it.text) }
            }
            if (found.containsAll(expected)) return found
            panel.dragFinger(810f, 1300f, 810f, 700f, 30)
            panel.advance(1)
        }
        return found
    }

    /**
     * 31.1c：没有 Root 时有「一键全部开启」卡片。主路是内置无线调试：没配对时给步骤；开发者选项没开时先教怎么开；
     * 配对过就给「一键补齐」。下面收着 Shizuku 备选，打开开关后按 Shizuku 的状态给下一步。有 Root 时整张卡不出现。
     */
    @Test
    fun noRootCard_onlyWithoutRoot_guidesPairingAndKeepsShizukuAsFallback() {
        io.github.mangi.eta.config.Prefs.initLocal(activity)
        io.github.mangi.eta.config.Prefs.setShizukuChannelEnabled(false)
        io.github.mangi.eta.config.Prefs.setBuiltinAdbPaired(false)
        io.github.mangi.eta.agent.device.adb.WirelessAdb.refresh(activity)
        android.provider.Settings.Global.putInt(activity.contentResolver, android.provider.Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0)
        val probe = EngineReadinessProbe { false }
        val owner = activity
        var state by mutableStateOf(allIdsState(setOf("root")))
        panel = Stage3TestPanel(activity) {
            CompositionLocalProvider(LocalLifecycleOwner provides owner, LocalEngineReadinessProbe provides probe) {
                PermissionHealthScreen(state, onAction = { actions.add(it) })
            }
        }
        val p = panel!!
        try {
            p.advance(30)
            val title = activity.getString(R.string.one_tap_title)
            assertNotNull(scrollToText(p, title))
            assertNotNull(findNode(activity.getString(R.string.wireless_adb_status_unpaired), p))
            val returnToPair = activity.getString(R.string.device_pairing_return_legacy, activity.getString(R.string.wireless_adb_action_pair))
            val expectedSummary = if (android.os.Build.VERSION.SDK_INT in 30..32) returnToPair else activity.getString(R.string.layout_one_tap_summary_pair)
            assertNotNull(findNode(expectedSummary, p))
            // 有 Root 的人在同一张卡里直接去开 Root。
            val haveRoot = findNode(activity.getString(R.string.one_tap_have_root), p) ?: error("no root button")
            p.tapFinger(haveRoot.boundsInRoot.center.x, haveRoot.boundsInRoot.center.y)
            p.advance(3)
            assertEquals(listOf("root"), actions.filterIsInstance<PermissionHealthAction.OpenItemAction>().map { it.itemId })
            // 开发者选项没开：先教怎么开，不给「开始配对」。
            assertNotNull(scrollToText(p, activity.getString(R.string.wireless_adb_action_fix_dev)))
            assertNull(findNode(activity.getString(R.string.wireless_adb_action_pair), p))
            p.capture("permissions-developer-options-${android.os.Build.VERSION.SDK_INT}")
            p.capture("permissions-no-root-card")

            // 配对过：给「全部开启」和「重新配对」。
            io.github.mangi.eta.config.Prefs.setBuiltinAdbPaired(true)
            io.github.mangi.eta.agent.device.adb.WirelessAdb.refresh(activity)
            android.provider.Settings.Global.putInt(activity.contentResolver, android.provider.Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 1)
            p.advance(10)
            assertNotNull(findNode(activity.getString(R.string.one_tap_channel_adb), p))
            assertNull(findNode(returnToPair, p))

            // 从下拉栏打开 Wi-Fi 不会让页面重新 resume：按钮也要跟着亮起来。
            fun ready() = p.nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == activity.getString(R.string.wireless_adb_action_repair) } == true }
                .let { generateSequence(it) { n -> n.parent }.none { n -> n.config.contains(SemanticsProperties.Disabled) } }
            val connectivity = activity.getSystemService(android.net.ConnectivityManager::class.java)
            val shadow = org.robolectric.Shadows.shadowOf(connectivity)
            fun wifi(on: Boolean) {
                val caps = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance()
                if (on) org.robolectric.Shadows.shadowOf(caps).addTransportType(android.net.NetworkCapabilities.TRANSPORT_WIFI)
                (connectivity.allNetworks.toList() + connectivity.activeNetwork!!).forEach { shadow.setNetworkCapabilities(it, caps) }
                shadow.networkCallbacks.toList().forEach { it.onCapabilitiesChanged(connectivity.activeNetwork!!, caps) }
                p.advance(10)
            }
            wifi(false); assertFalse("没连 Wi-Fi 时灰着", ready())
            wifi(true); assertTrue("连上就能点", ready())

            // Shizuku 备选：开关关着时不给下一步，打开后没装 → 下载。
            val fallback = activity.getString(R.string.wireless_adb_fallback_title)
            assertNotNull(scrollToText(p, fallback))
            // Android 11 上标题刚露出来时，96px 高的开关可能只露出 12px。要让开关完整进入视口再点中心。
            val switch = scrollTo(p) {
                p.nodes().singleOrNull { node ->
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(fallback) == true &&
                        node.config.getOrNull(SemanticsProperties.Role) == Role.Switch &&
                        node.size.height > 0 && node.boundsInRoot.height == node.size.height.toFloat()
                }
            } ?: error("Shizuku switch never fully visible")
            assertEquals(androidx.compose.ui.state.ToggleableState.Off, switch.config[SemanticsProperties.ToggleableState])
            assertNull("开关关着时不给下一步", findNode(activity.getString(R.string.shizuku_action_download), p))
            p.tapFinger(switch.boundsInRoot.center.x, switch.boundsInRoot.center.y)
            p.advance(10)
            assertTrue(io.github.mangi.eta.config.Prefs.shizukuChannelEnabled())
            io.github.mangi.eta.agent.device.ShizukuAccess.refresh(activity)
            p.advance(10)
            assertEquals(io.github.mangi.eta.agent.device.ShizukuStatus.NOT_INSTALLED, io.github.mangi.eta.agent.device.ShizukuAccess.status.value)
            assertNotNull(scrollToText(p, activity.getString(R.string.shizuku_action_download)))
            p.capture("permissions-no-root-card-shizuku-${android.os.Build.VERSION.SDK_INT}")

            state = allIdsState(emptySet())
            p.advance(10)
            scrollToTop(p)
            assertNull("有 Root、又都开好了就不用这张卡", findNode(title, p))
        } finally {
            io.github.mangi.eta.agent.device.ShizukuAccess.setEnabled(activity, false)
            io.github.mangi.eta.config.Prefs.setBuiltinAdbPaired(false)
            io.github.mangi.eta.agent.device.adb.WirelessAdb.refresh(activity)
        }
    }

    /** 31.1d：免 Root 后台屏（实验）。没配对时开关灰着；配对后打开就启动一次引擎，引擎那一行不再让你去开 Root。 */
    @Test
    fun shellEngineSwitch_needsPairing_thenStartsTheEngineWithoutRoot() {
        io.github.mangi.eta.config.Prefs.initLocal(activity)
        io.github.mangi.eta.config.Prefs.setShellEngineEnabled(false)
        io.github.mangi.eta.config.Prefs.setBuiltinAdbPaired(false)
        io.github.mangi.eta.agent.device.adb.WirelessAdb.refresh(activity)
        android.provider.Settings.Global.putInt(activity.contentResolver, android.provider.Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 1)
        var probes = 0
        val probe = EngineReadinessProbe { probes++; false }
        var starts = 0
        val starter = EngineStarter { starts++; EngineStartResult.Starting to null }
        val owner = activity
        val state by mutableStateOf(allIdsState(setOf("root")))
        panel = Stage3TestPanel(activity) {
            CompositionLocalProvider(LocalLifecycleOwner provides owner, LocalEngineReadinessProbe provides probe,
                LocalEngineStarter provides starter) {
                PermissionHealthScreen(state, onAction = { actions.add(it) })
            }
        }
        val p = panel!!
        try {
            p.advance(30)
            val title = activity.getString(R.string.shell_engine_title)
            // 选择手机系统后，上方内容的高度会变。标题刚到屏底时说明可能仍在下一屏。
            val needPair = activity.getString(R.string.shell_engine_need_pair)
            assertNotNull(scrollTo(p) { findNode(title, p)?.takeIf { findNode(needPair, p) != null } })
            assertNotNull(findNode(title, p))
            assertNotNull(findNode(activity.getString(R.string.shell_engine_need_pair), p))
            fun shellSwitch() = p.nodes().firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.ToggleableState) != null &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.contains(title) } == true
            } ?: error("no shell engine switch")
            p.tapFinger(shellSwitch().boundsInRoot.center.x, shellSwitch().boundsInRoot.center.y)
            p.advance(10)
            assertFalse("没配对时打不开", io.github.mangi.eta.config.Prefs.shellEngineEnabled())
            assertEquals(0, starts)

            io.github.mangi.eta.config.Prefs.setBuiltinAdbPaired(true)
            io.github.mangi.eta.agent.device.adb.WirelessAdb.refresh(activity)
            p.advance(10)
            assertNotNull(findNode(activity.getString(R.string.shell_engine_fallback), p))
            p.tapFinger(shellSwitch().boundsInRoot.center.x, shellSwitch().boundsInRoot.center.y)
            p.advance(30)
            assertTrue(io.github.mangi.eta.config.Prefs.shellEngineEnabled())
            assertEquals("打开就启动一次", 1, starts)
            assertTrue("没有 Root 也去看引擎", probes > 0)
            p.capture("permissions-shell-engine")

            // 引擎那一行：给「启动引擎」，说明走无线调试，不再带你去开 Root。
            assertNotNull(scrollToText(p, activity.getString(R.string.eta_engine_shell_stopped_summary)))
            assertNull(findNode(activity.getString(R.string.eta_engine_open_root), p))
            val start = scrollToText(p, activity.getString(R.string.eta_engine_start)) ?: error("no start button")
            p.tapFinger(start.boundsInRoot.center.x, start.boundsInRoot.center.y)
            p.advance(30)
            assertEquals(2, starts)
            assertTrue(actions.filterIsInstance<PermissionHealthAction.OpenItemAction>().none { it.itemId == "root" })
        } finally {
            io.github.mangi.eta.config.Prefs.setShellEngineEnabled(false)
            io.github.mangi.eta.config.Prefs.setBuiltinAdbPaired(false)
            io.github.mangi.eta.agent.device.adb.WirelessAdb.refresh(activity)
        }
    }

    @Test
    fun wirelessAdbProblems_allHaveText() {
        val r = activity.resources
        io.github.mangi.eta.agent.device.adb.WirelessAdb.Problem.entries.forEach { problem ->
            assertTrue(problem.name, io.github.mangi.eta.ui.screens.permissions.wirelessAdbProblemText(r, problem).isNotBlank())
        }
    }

    @Test
    fun shizukuGrantSummary_namesWhatFailed() {
        val r = activity.resources
        val results = listOf(
            io.github.mangi.eta.agent.device.ShellGrants.Result("overlay", true),
            io.github.mangi.eta.agent.device.ShellGrants.Result("notification_policy", false, "SecurityException"),
            io.github.mangi.eta.agent.device.ShellGrants.Result("exact_alarm", false),
        )
        val text = io.github.mangi.eta.ui.screens.permissions.grantSummary(r, results)
        assertTrue(text, text.startsWith(r.getString(R.string.shizuku_grant_done, 1)))
        assertTrue(text, text.contains(r.getString(R.string.shizuku_step_notification_policy)))
        assertTrue(text, text.contains(r.getString(R.string.shizuku_step_exact_alarm)))
        assertEquals(r.getString(R.string.shizuku_grant_not_ready), io.github.mangi.eta.ui.screens.permissions.grantSummary(r, emptyList()))
    }

    private class ControllableProbe : EngineReadinessProbe {
        var calls = 0
        val pending = mutableListOf<CompletableDeferred<Boolean>>()
        override suspend fun read(context: Context): Boolean {
            calls++
            val d = CompletableDeferred<Boolean>()
            pending.add(d)
            return d.await()
        }
    }

}
