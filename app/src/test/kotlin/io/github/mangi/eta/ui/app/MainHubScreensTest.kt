package io.github.mangi.eta.ui.app

import io.github.mangi.eta.ui.theme.colors
import androidx.compose.ui.graphics.toArgb
import io.github.mangi.eta.ui.components.assertSystemText
import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import io.github.mangi.eta.ui.app.hub.ChatHubActions
import io.github.mangi.eta.ui.app.hub.ChatHubTab
import io.github.mangi.eta.ui.app.hub.HubBadges
import io.github.mangi.eta.ui.app.hub.HubBar
import io.github.mangi.eta.ui.app.hub.HubBarEditorDialog
import io.github.mangi.eta.ui.app.hub.HubLaunch
import io.github.mangi.eta.ui.app.hub.HubTab
import io.github.mangi.eta.ui.app.hub.MainHub
import io.github.mangi.eta.ui.app.hub.PangDrawer
import io.github.mangi.eta.ui.app.hub.PangSidebar
import io.github.mangi.eta.ui.app.hub.PangSidebarActions
import io.github.mangi.eta.ui.app.hub.PangSidebarEntry
import io.github.mangi.eta.ui.app.hub.ProjectsHubTab
import io.github.mangi.eta.ui.app.hub.SettingsHomeActions
import io.github.mangi.eta.ui.app.hub.SettingsHomeState
import io.github.mangi.eta.ui.app.hub.settingsHomeHeader
import io.github.mangi.eta.ui.components.LocalPaneWorkspace
import io.github.mangi.eta.ui.components.PaneDesktopSession
import io.github.mangi.eta.ui.components.PaneWorkspaceActions
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.model.PermissionHealthUiState
import io.github.mangi.eta.ui.model.ConversationGroupUi
import io.github.mangi.eta.ui.model.ConversationModeUi
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.model.TaskVisualStatus
import io.github.mangi.eta.ui.components.dragFinger
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 30 号方案的主页：底栏（对话 + 三格，只有图标）、首页（脚印 + 问候 + 输入卡）、侧栏、项目页、设置首页的默认模型卡。
 * 截图（浅色、深色、200% 字体）存到 build/reports/device-mode/hub-*.png；以及打开 App 进哪、返回去哪的规则。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MainHubScreensTest {
    @Before fun setUp() = DeviceModeScreens.initEnvironment()

    private val zone = java.time.ZoneId.systemDefault()
    private val now = java.time.LocalDate.now(zone).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private val saved = io.github.mangi.eta.data.repository.CommonTask("minutes", "整理会议纪要", "提取会议中的待办事项", "fixture")
    private val permissionSample = PermissionHealthUiState(listOf(
        io.github.mangi.eta.ui.model.PermissionHealthItemUi("mic", "麦克风", "", io.github.mangi.eta.ui.model.PermissionStatusUi.Available, null),
        io.github.mangi.eta.ui.model.PermissionHealthItemUi("notice", "通知", "", io.github.mangi.eta.ui.model.PermissionStatusUi.Missing, null),
    ))
    private fun row(id: String, title: String, preview: String, ago: Long, group: String? = null, pinned: Boolean = false, active: Boolean = false) =
        ConversationSummaryUi(id, title, preview, "", mode = ConversationModeUi.Chat, groupId = group, updatedAtMillis = now - ago,
            isActiveRun = active, isPinned = pinned, pinnedAt = if (pinned) now - ago else null)
    private val pane = ConversationPaneUiState(listOf(
        row("a", "整理本周工作进展", "好的，本周三个项目的进展如下…", 20 * 60_000, pinned = true),
        row("b", "查一下明天的天气", "明天多云转晴，最高 18 度", 3 * 3600_000, active = true),
        row("c", "把会议纪要改成待办清单", "已整理成 7 条待办", 26 * 3600_000),
        row("d", "旅行行程规划", "第三天建议早点出发…", 4 * 86400_000),
        row("w1", "季度复盘提纲", "", 2 * 3600_000, "work"),
    ), null, "", listOf(ConversationGroupUi("work", "工作", 0, conversationCount = 1)))
    private val workspace = PaneWorkspaceActions(onDesktop = {}, desktopName = "my-mac", desktopOnline = true,
        desktopSessions = listOf(PaneDesktopSession("d1", "修长会话往上翻", now - 5 * 60_000, TaskVisualStatus.Running)))

    private val chatActions = ChatHubActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, commonTasks = listOf(saved))
    private val homeActions = SettingsHomeActions({}, {}, {}, {}, {}, {}, {})

    @Composable
    private fun Hub(tab: HubTab, tabs: List<HubTab> = HubBar.tabs(HubBar.defaults()), actions: ChatHubActions = chatActions,
        onTab: (HubTab) -> Unit = {}) {
        CompositionLocalProvider(LocalPaneWorkspace provides workspace) {
            MainHub(tab, onTab, HubBadges(tasks = 2, desktop = 1), tabs = tabs) { current ->
                when (current) {
                    HubTab.Chat -> ChatHubTab(pane, "示例模型 · 深度思考", actions)
                    HubTab.Projects -> ProjectsHubTab(pane) {}
                    else -> Box(Modifier.fillMaxSize())
                }
            }
        }
    }

    private fun Stage3TestPanel.texts(): List<String> = nodes().flatMap { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    }

    private fun Stage3TestPanel.tag(tag: String) = nodes().single { it.config.getOrNull(SemanticsProperties.TestTag) == tag }

    private fun Stage3TestPanel.tap(label: String, within: String? = null) {
        fun inside(node: androidx.compose.ui.semantics.SemanticsNode): Boolean {
            var at: androidx.compose.ui.semantics.SemanticsNode? = node
            while (at != null) { if (at.config.getOrNull(SemanticsProperties.TestTag) == within) return true; at = at.parent }
            return false
        }
        click(nodes().filter { within == null || inside(it) }.first { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } ||
                label in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        })
        advance(8)
    }

    private fun shoot(name: String, tab: HubTab, expect: List<String>, absent: List<String> = emptyList(), minInk: Int = 300,
        content: @Composable () -> Unit = { Hub(tab) }) {
        listOf(Triple("light", false, 1f), Triple("dark", true, 1f), Triple("font200", false, 2f)).forEach { (suffix, dark, scale) ->
            var seen = emptyList<String>()
            val shot = DeviceModeScreens.capture("hub-$name-$suffix", dark = dark, fontScale = scale, deviceMode = false,
                act = { it.advance(30); seen = it.texts() }, content = content)
            assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
            assertTrue("hub-$name-$suffix must not be blank: ${shot.ink}", shot.ink > minInk)
            expect.forEach { e -> assertTrue("hub-$name-$suffix 缺少「$e」：$seen", seen.any { e in it }) }
            absent.forEach { a -> assertTrue("hub-$name-$suffix 不该有「$a」：$seen", seen.none { it == a }) }
        }
    }

    /** 30 号：底栏默认四格（对话 · 项目 · 电脑 · 任务），只有图标、从左到右、在最下面；没有「我」。200% 字号时每格仍有 48dp 触控区。 */
    @Test fun defaultBarIsFourIconTabsAtTheBottom() {
        for (scale in listOf(1f, 2f)) {
            DeviceModeScreens.capture("hub-bar-default-$scale", fontScale = scale, deviceMode = false, act = { panel ->
                panel.advance(30)
                val density = panel.nodes().first().layoutInfo.density.density
                val cells = listOf("Chat", "Projects", "Desktop", "Tasks").map { panel.tag("theme-tab-$it").boundsInRoot }
                cells.zipWithNext().forEach { (a, b) -> assertTrue("tabs stay in order", b.left >= a.right - 1f) }
                cells.forEach { cell ->
                    assertTrue("tab sits at the bottom: $cell", cell.top > 1500f)
                    assertTrue("tab touch target ${cell.height / density}dp", cell.height / density >= 48f && cell.width / density >= 48f)
                }
                assertTrue(panel.nodes().none { it.config.getOrNull(SemanticsProperties.TestTag) == "theme-tab-Me" })
                // 只有图标：底栏里没有文字标签。
                assertTrue(panel.texts().none { it == "Projects" || it == "Computer" })
            }) { Hub(HubTab.Chat) }
        }
    }

    /** 30 号：在底栏上按住左右滑换标签，松手进入手指下那一格；点一下也能换。 */
    @Test fun scrubbingTheBarSwitchesTabs() {
        val chosen = mutableStateOf(HubTab.Chat)
        DeviceModeScreens.capture("hub-bar-scrub", deviceMode = false, act = { panel ->
            panel.advance(20)
            val from = panel.tag("theme-tab-Chat").boundsInRoot.center
            val to = panel.tag("theme-tab-Tasks").boundsInRoot.center
            panel.dragFinger(fromX = from.x, fromY = from.y, toX = to.x, toY = to.y, settleFrames = 30)
            assertEquals(HubTab.Tasks, chosen.value)
            panel.click(panel.tag("theme-tab-Projects"))
            panel.advance(20)
            assertEquals(HubTab.Projects, chosen.value)
        }) { Hub(chosen.value, onTab = { chosen.value = it }) }
    }

    // 底部导航设置：三格，第一格固定「对话」。
    @Test fun barEditor() = shoot("bar-editor", HubTab.Projects, listOf("Bottom Bar", "Slot 2", "Slot 3", "Slot 4", "Reset", "Done")) {
        val slots = listOf(HubTab.Projects, HubTab.Terminal, null)
        Hub(HubTab.Projects, HubBar.tabs(slots))
        HubBarEditorDialog(show = true, slots = slots, onSave = {}, onDismiss = {})
    }

    @Test fun barRules() {
        // 默认：对话 · 项目 · 电脑 · 任务。
        assertEquals(listOf(HubTab.Projects, HubTab.Desktop, HubTab.Tasks), HubBar.defaults())
        assertEquals(listOf(HubTab.Chat, HubTab.Projects, HubTab.Desktop, HubTab.Tasks), HubBar.tabs(HubBar.defaults()))
        // 三格都不显示时只剩「对话」；改过就按存的来。
        assertEquals(listOf(HubTab.Chat), HubBar.tabs(HubBar.decode("-,-,-")))
        assertEquals(listOf(HubTab.Terminal, null, HubTab.Images), HubBar.decode("Terminal,-,Images"))
        // 坏数据、旧版两格的存值回到默认；同一项只留第一格；「对话」不能放进后三格。
        assertEquals(HubBar.defaults(), HubBar.decode("garbage"))
        assertEquals(HubBar.defaults(), HubBar.decode("Desktop,Tasks"))
        assertEquals(listOf(HubTab.Skills, null, null), HubBar.decode("Skills,Skills,-"))
        assertEquals(listOf(null, HubTab.Memory, null), HubBar.decode("Chat,Memory,-"))
        // 选别的格已有的项：两格互换；选「不显示」只清这一格。
        assertEquals(listOf(HubTab.Tasks, HubTab.Desktop, HubTab.Projects),
            HubBar.pick(listOf(HubTab.Projects, HubTab.Desktop, HubTab.Tasks), 0, HubTab.Tasks))
        assertEquals(listOf(HubTab.Projects, null, HubTab.Tasks), HubBar.pick(HubBar.defaults(), 1, null))
        // 侧栏长按「固定到底栏」：放进第一个空格，没有空格换掉最后一格，已经在就不动。
        assertEquals(listOf(HubTab.Projects, HubTab.Skills, HubTab.Tasks), HubBar.pin(listOf(HubTab.Projects, null, HubTab.Tasks), HubTab.Skills))
        assertEquals(listOf(HubTab.Projects, HubTab.Desktop, HubTab.Skills), HubBar.pin(HubBar.defaults(), HubTab.Skills))
        assertEquals(HubBar.defaults(), HubBar.pin(HubBar.defaults(), HubTab.Desktop))
        val slots = listOf(HubTab.Images, null, HubTab.Scheduled)
        assertEquals(slots, HubBar.decode(HubBar.encode(slots)))
    }

    /** 30 号首页：≡ 打开侧栏、搜索、＋、麦克风各走各的回调；底栏点「项目」换页。 */
    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun homeButtonsReachTheirActions() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val calls = mutableListOf<String>()
        val chosen = mutableStateOf(HubTab.Chat)
        val actions = ChatHubActions({ calls += "compose" }, { calls += "voice" }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
            onOpenDrawer = { calls += "drawer" }, onSearch = { calls += "search" })
        DeviceModeScreens.capture("hub-home-actions", deviceMode = false, act = { panel ->
            panel.advance(20)
            panel.tap(context.getString(io.github.mangi.eta.R.string.sidebar_open))
            panel.tap(context.getString(io.github.mangi.eta.R.string.hub_settings_search))
            panel.tap(context.getString(io.github.mangi.eta.R.string.eta_new_session))
            panel.tap(context.getString(io.github.mangi.eta.R.string.hub_compose_voice))
            panel.click(panel.tag("theme-tab-Projects"))
            panel.advance(15)
        }) { Hub(chosen.value, actions = actions, onTab = { chosen.value = it }) }
        assertEquals(listOf("drawer", "search", "compose", "voice"), calls)
        assertEquals(HubTab.Projects, chosen.value)
    }

    /** 打字时底栏让开，读屏仍能用自定义操作换标签。 */
    @Test fun navigationRemainsAccessibleWhileTyping() {
        val tabs = listOf(HubTab.Chat, HubTab.Tasks)
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val label = context.getString(io.github.mangi.eta.R.string.hub_tab_tasks)
        var selected = HubTab.Chat
        DeviceModeScreens.capture("hub-keyboard", deviceMode = false, act = { panel ->
            assertTrue(panel.nodes().none { it.config.getOrNull(SemanticsProperties.TestTag) == "theme-tab-Tasks" })
            val action = panel.nodes().flatMap { node ->
                node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.CustomActions).orEmpty()
            }.single { it.label == label }
            assertTrue(action.action())
        }) {
            MainHub(HubTab.Chat, { selected = it }, HubBadges(), tabs = tabs, keyboardVisible = true) { }
        }
        assertEquals(HubTab.Tasks, selected)
    }

    /** 首页输入卡：打字后出现黑色发送键（触控 48dp、圆 36dp、居中），点了把文字交给 onSendPrompt。 */
    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun homeComposerSendsWhatYouTyped() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        for ((suffix, dark, scale) in listOf(Triple("light", false, 1f), Triple("dark", true, 1f), Triple("font200", false, 2f))) {
            val prompts = mutableListOf<String>()
            val actions = ChatHubActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, onSendPrompt = { prompts += it })
            val shot = DeviceModeScreens.capture("hub-home-compose-$suffix", dark = dark, fontScale = scale, deviceMode = false, act = { panel ->
                panel.advance(20)
                assertTrue(panel.nodes().none { it.config.getOrNull(SemanticsProperties.TestTag) == "home-composer-send" })
                val editor = panel.nodes().single { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.SetText) != null }
                editor.config[androidx.compose.ui.semantics.SemanticsActions.SetText].action!!
                    .invoke(androidx.compose.ui.text.AnnotatedString("帮我整理日程"))
                panel.advance(8)
                val target = panel.tag("home-composer-send").boundsInRoot
                val density = context.resources.displayMetrics.density
                assertTrue(target.width >= 48 * density - 1 && target.height >= 48 * density - 1)
                panel.tap(context.getString(io.github.mangi.eta.R.string.focus_send))
            }) { Hub(HubTab.Chat, actions = actions) }
            assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
            assertEquals(listOf("帮我整理日程"), prompts)
        }
    }

    // 首页留白多（脚印 + 问候 + 输入卡），墨迹阈值放低。
    @Test fun chatTab() = shoot("chat", HubTab.Chat, listOf("Ask anything", "示例模型"), absent = listOf("Me", "Chats"), minInk = 80)

    @Test fun projectsTab() = shoot("projects", HubTab.Projects, listOf("Projects", "工作", "季度复盘提纲"))

    /** 30 号侧栏：宋体 PANG、置顶和最近对话、查看全部、更多；底部齿轮、搜索、新对话。 */
    @Test fun sidebar() {
        val calls = mutableListOf<String>()
        val opened = mutableListOf<String>()
        val actions = ChatHubActions({}, {}, {}, {}, { opened += it }, {}, {}, {}, {}, {}, {}, {}, {}, {})
        val side = PangSidebarActions(onClose = { calls += "close" }, onViewAll = { calls += "all" }, onNewChat = { calls += "new" },
            onSearch = { calls += "search" }, onSettings = { calls += "settings" },
            entries = listOf(PangSidebarEntry(io.github.mangi.eta.ui.components.EtaSymbols.Image, "Images", HubTab.Images) { calls += "images" }))
        listOf(Triple("light", false, 1f), Triple("dark", true, 1f), Triple("font200", false, 2f)).forEach { (suffix, dark, scale) ->
            calls.clear(); opened.clear()
            val shot = DeviceModeScreens.capture("hub-sidebar-$suffix", dark = dark, fontScale = scale, deviceMode = false, act = { panel ->
                panel.advance(20)
                val seen = panel.texts()
                listOf("PANG", "Pinned", "Recent", "View all", "More", "整理本周工作进展", "查一下明天的天气", "Images").forEach {
                    assertTrue("侧栏缺少「$it」：$seen", it in seen)
                }
                panel.tap("View all", within = "pang-sidebar")
                panel.tap("查一下明天的天气", within = "pang-sidebar")
                panel.tap("Images", within = "pang-sidebar")
                panel.tap("Settings", within = "pang-sidebar")
                panel.click(panel.tag("sidebar-search"))
                panel.tap("New chat", within = "pang-sidebar")
            }) {
                PangDrawer(open = true, onOpenChange = { if (!it) calls += "close" }, gestureEnabled = true,
                    drawer = { PangSidebar(pane, actions, side) }) { Hub(HubTab.Chat) }
            }
            assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
            assertEquals(listOf("all", "images", "settings", "search", "new"), calls)
            assertEquals(listOf("b"), opened)
        }
    }

    /** 侧栏打开时点压暗的正文收起。 */
    @Test fun tappingTheScrimClosesTheSidebar() {
        val open = mutableStateOf(true)
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        DeviceModeScreens.capture("hub-sidebar-scrim", deviceMode = false, act = { panel ->
            panel.advance(20)
            panel.tap(context.getString(io.github.mangi.eta.R.string.sidebar_close))
            assertFalse(open.value)
        }) {
            PangDrawer(open = open.value, onOpenChange = { open.value = it }, gestureEnabled = true,
                drawer = { Box(Modifier.fillMaxSize()) }) { Hub(HubTab.Chat) }
        }
    }

    // 设置首页最上面（30 号「我」页取消后搬来）：默认模型卡，点开弹出「选择默认模型」，选一个回调出来；下面是用量、权限、底部导航、上手引导。
    @Test fun defaultModelCardOpensChooser() {
        fun option(id: String, name: String) = io.github.mangi.eta.ui.model.AgentModelOptionUi(id, "p", "示例服务商", "custom", id, name, null)
        val models = io.github.mangi.eta.ui.model.AgentModelPickerUiState(
            providerGroups = listOf(io.github.mangi.eta.ui.model.AgentModelProviderGroupUi("p", "示例服务商", "custom",
                listOf(option("m1", "示例模型"), option("m2", "备用模型")))),
            selectedModel = option("m1", "示例模型"),
        )
        var picked: String? = null
        var seen = emptyList<String>()
        var rows = emptyList<String>()
        val shot = DeviceModeScreens.capture("settings-home-model-chooser", deviceMode = false, act = { panel ->
            rows = panel.texts()
            panel.click(panel.nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Default Model" } })
            panel.advance(40)
            seen = panel.texts()
            panel.click(panel.nodes().last { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "备用模型" } })
            panel.advance(10)
        }) {
            DeviceModeScreens.SettingsProviders {
                androidx.compose.foundation.layout.Column {
                    val home = SettingsHomeState("示例模型", conversationsToday = 3, tasksRunning = 0, desktopToday = 0,
                        permissions = permissionSample, barSummary = "Projects · Computer · Tasks", models = models)
                    val actions = SettingsHomeActions({}, { picked = it }, {}, {}, {}, {}, {})
                    (settingsHomeHeader(home, actions) + io.github.mangi.eta.ui.app.hub.settingsHomeFooter(home, actions)).values.forEach { it() }
                }
            }
        }
        assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
        listOf("Usage", "Bottom Bar", "Projects · Computer · Tasks").forEach { assertTrue("设置首页缺少「$it」：$rows", rows.any { r -> it in r }) }
        assertTrue("没弹出选择默认模型：$seen", seen.any { "Choose the Default Model" in it })
        assertTrue(seen.any { "备用模型" in it })
        assertEquals("m2", picked)
    }

    @Test fun launchAndBackRules() {
        val t0 = 10_000_000L
        // 冷启动：上次在对话页、离开不到半小时 → 回到对话；超过半小时或上次在主页 → 主页。
        assertFalse(HubLaunch.showHubOnColdStart(t0, leftInChat = true, nowMs = t0 + 10 * 60_000))
        assertTrue(HubLaunch.showHubOnColdStart(t0, leftInChat = true, nowMs = t0 + 31 * 60_000))
        assertTrue(HubLaunch.showHubOnColdStart(t0, leftInChat = false, nowMs = t0 + 60_000))
        assertTrue(HubLaunch.showHubOnColdStart(0L, leftInChat = true, nowMs = t0))
        // 从后台回来：超过半小时且停在对话页、不在输出 → 回主页。
        assertTrue(HubLaunch.returnToHubOnResume(t0, t0 + 40 * 60_000, inChat = true, streaming = false))
        assertFalse(HubLaunch.returnToHubOnResume(t0, t0 + 40 * 60_000, inChat = true, streaming = true))
        assertFalse(HubLaunch.returnToHubOnResume(t0, t0 + 5 * 60_000, inChat = true, streaming = false))
        // 主页上返回：先回「对话」标签，再退到后台。
        assertEquals(HubTab.Chat, HubLaunch.backTarget(HubTab.Projects))
        assertNull(HubLaunch.backTarget(HubTab.Chat))
        mutableStateOf(0)
    }
}
