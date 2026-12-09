package io.github.mangi.eta.ui.app

import io.github.mangi.eta.ui.theme.colors
import androidx.compose.ui.graphics.toArgb
import io.github.mangi.eta.ui.components.assertSystemText
import android.app.Application
import androidx.compose.runtime.Composable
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
import io.github.mangi.eta.ui.app.hub.MeHubActions
import io.github.mangi.eta.ui.app.hub.MeHubState
import io.github.mangi.eta.ui.app.hub.MeHubTab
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
 * 16 号方案：主页（对话、我两个标签）的截图（浅色、深色、200% 字体），存到 build/reports/device-mode/hub-*.png；
 * 以及打开 App 进哪、返回去哪的规则。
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
    private val meActions = MeHubActions({}, {}, {}, {}, {}, {}, {}, {}, {})

    @Composable
    private fun Hub(tab: HubTab, tabs: List<HubTab> = HubBar.tabs(HubBar.defaults(desktopPaired = true))) {
        CompositionLocalProvider(LocalPaneWorkspace provides workspace) {
            MainHub(tab, {}, HubBadges(tasks = 2, desktop = 1), tabs = tabs) { current ->
                when (current) {
                    HubTab.Chat -> ChatHubTab(pane, "示例模型 · 深度思考", chatActions)
                    else -> DeviceModeScreens.SettingsProviders(LocalAppearanceSettings.current) { MeHubTab(MeHubState("示例模型 · 深度思考", conversationsToday = 3, tasksRunning = 2, desktopToday = 5,
                        permissions = permissionSample), meActions) }
                }
            }
        }
    }

    private fun Stage3TestPanel.texts(): List<String> = nodes().flatMap { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    }

    private fun shoot(name: String, tab: HubTab, expect: List<String>, absent: List<String> = emptyList(),
        content: @Composable () -> Unit = { Hub(tab) }) {
        listOf(Triple("light", false, 1f), Triple("dark", true, 1f), Triple("font200", false, 2f)).forEach { (suffix, dark, scale) ->
            var seen = emptyList<String>()
            val shot = DeviceModeScreens.capture("hub-$name-$suffix", dark = dark, fontScale = scale, deviceMode = false,
                act = { it.advance(30); seen = it.texts() }, content = content)
            assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
            assertTrue("hub-$name-$suffix must not be blank", shot.ink > 300)
            expect.forEach { e -> assertTrue("hub-$name-$suffix 缺少「$e」：$seen", seen.any { e in it }) }
            absent.forEach { a -> assertTrue("hub-$name-$suffix 不该有「$a」：$seen", seen.none { it == a }) }
        }
    }

    /** 第二轮 7.2-6：200% 字号时底栏标签最多放大到 1.3 倍，右端搜索钮保持 44dp。 */
    @Test fun barLabelsStopGrowingAtLargeFonts() {
        fun measure(scale: Float): Pair<Float, Float> {
            var label = 0f
            var search = 0f
            DeviceModeScreens.capture("hub-bar-scale-$scale", fontScale = scale, deviceMode = false, act = { panel ->
                panel.advance(30)
                val nodes = panel.nodes()
                val density = nodes.first().layoutInfo.density.density
                // 底栏在最下面：同名节点取最靠下的那个。
                label = nodes.filter { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Computer" } }
                    .maxBy { it.boundsInRoot.top }.boundsInRoot.height / density
                search = nodes.filter { node -> node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == "Search" } }
                    .maxBy { it.boundsInRoot.top }.touchBoundsInRoot.width / density
            }) { Hub(HubTab.Chat) }
            return label to search
        }
        val (normal, _) = measure(1f)
        val (large, search) = measure(2f)
        assertTrue("底栏标签在 200% 下放大了 ${large / normal} 倍", large / normal <= io.github.mangi.eta.ui.app.hub.HubBarMaxFontScale + 0.1f)
        assertTrue("搜索钮只有 $search dp", search >= 43.5f)
    }

    // 2026120401：任务挪到「我」里，没配对电脑时默认只有两格（对话 · 我）。
    @Test fun threeTabsWithoutDesktop() = shoot("chat-2tabs", HubTab.Chat, listOf("Chats", "Me"), absent = listOf("Computer", "Tasks")) {
        Hub(HubTab.Chat, HubBar.tabs(HubBar.defaults(desktopPaired = false)))
    }

    // 17.0：换成「任务 · 终端」，并打开「底部导航」设置小框。
    @Test fun barEditor() = shoot("bar-editor", HubTab.Me, listOf("Bottom Bar", "Slot 2", "Slot 3", "Reset", "Done")) {
        val slots = listOf(HubTab.Tasks, HubTab.Terminal)
        Hub(HubTab.Me, HubBar.tabs(slots))
        HubBarEditorDialog(show = true, slots = slots, onSave = {}, onDismiss = {})
    }

    @Test fun barRules() {
        // 默认（2026120401 起）：任务不占底栏；配对过电脑放「电脑」，没配对中间两格都空。
        assertEquals(listOf(HubTab.Desktop, null), HubBar.defaults(desktopPaired = true))
        assertEquals(listOf(null, null), HubBar.defaults(desktopPaired = false))
        assertEquals(listOf(HubTab.Chat, HubTab.Me), HubBar.tabs(HubBar.defaults(desktopPaired = false)))
        // 老用户存过的底栏：一次性把「任务」拿掉，别的格不动；两格都空时回到默认（按配对与否）。
        assertEquals("-,Desktop", HubBar.dropTasksOnce("Tasks,Desktop"))
        assertEquals("Terminal,-", HubBar.dropTasksOnce("Terminal,Tasks"))
        assertEquals("Skills,Memory", HubBar.dropTasksOnce("Skills,Memory"))
        assertEquals(null, HubBar.dropTasksOnce("Tasks,-"))
        assertEquals(null, HubBar.dropTasksOnce(null))
        assertEquals("garbage", HubBar.dropTasksOnce("garbage"))
        // 用户自己选了两格都不显示的，不动。
        assertEquals("-,-", HubBar.dropTasksOnce("-,-"))
        // 改过就按存的来，不再看有没有配对；两格都不显示时只剩「对话」「我」。
        assertEquals(listOf(HubTab.Terminal, null), HubBar.decode("Terminal,-", desktopPaired = true))
        assertEquals(listOf(HubTab.Chat, HubTab.Me), HubBar.tabs(HubBar.decode("-,-", desktopPaired = true)))
        // 坏数据回到默认；同一项只留一格；「对话」「我」不能放进中间。
        assertEquals(HubBar.defaults(false), HubBar.decode("garbage", desktopPaired = false))
        assertEquals(listOf(HubTab.Skills, null), HubBar.decode("Skills,Skills", desktopPaired = false))
        assertEquals(listOf(null, HubTab.Memory), HubBar.decode("Chat,Memory", desktopPaired = false))
        // 选另一格已有的项：两格互换；选「不显示」只清这一格。
        assertEquals(listOf(HubTab.Desktop, HubTab.Tasks), HubBar.pick(listOf(HubTab.Tasks, HubTab.Desktop), 0, HubTab.Desktop))
        assertEquals(listOf(HubTab.Tasks, null), HubBar.pick(listOf(HubTab.Tasks, HubTab.Desktop), 1, null))
        val slots = listOf(HubTab.Images, null)
        assertEquals(slots, HubBar.decode(HubBar.encode(slots), desktopPaired = true))
    }

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun selectableThemeLayoutsKeepNavigationReachable() {
        val presets = io.github.mangi.eta.data.model.AppearanceThemePreset.entries
        for (preset in presets) {
            for ((suffix, dark, scale) in listOf(Triple("light", false, 1f), Triple("dark", true, 1f), Triple("font200", false, 2f))) {
                val name = "layout-" + preset.key + "-" + suffix
                val appearance = io.github.mangi.eta.data.model.AppearanceSettings(themePreset = preset, blurEnabled = false,
                    themeMode = if (dark) io.github.mangi.eta.data.model.AppearanceThemeMode.DARK else io.github.mangi.eta.data.model.AppearanceThemeMode.LIGHT)
                val shot = DeviceModeScreens.capture(name, dark = dark, fontScale = scale, deviceMode = false, act = { panel ->
                    if (preset != io.github.mangi.eta.data.model.AppearanceThemePreset.CLASSIC) {
                        fun tab(tag: String) = panel.nodes().single { it.config.getOrNull(SemanticsProperties.TestTag) == "theme-tab-" + tag }.boundsInRoot
                        val chat = tab("Chat")
                        val me = tab("Me")
                        assertTrue("tabs must have a visible area", chat.width > 0 && me.width > 0)
                        // 19 号方案：手机上导航一律在底部、横排，字号变大也不换位置。
                        assertTrue("horizontal tabs remain in order", me.left >= chat.right)
                        assertTrue("navigation sits at the bottom", chat.top > 1200f)
                        if (preset == io.github.mangi.eta.data.model.AppearanceThemePreset.TIDE && scale == 1f) {
                            fun titleY(label: String) = panel.nodes().first { node ->
                                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
                            }.boundsInRoot.center.y
                            assertEquals("first task titles align across lanes",
                                titleY("查一下明天的天气"), titleY("整理会议纪要"), 1f)
                        }
                    }
                }) {
                    AgentAppTheme(appearance, applyInterfaceScale = false, couiOverlayHost = false) { Hub(HubTab.Chat) }
                }
                assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
                assertTrue(name, shot.ink > 300)
                if (suffix == "light") shot.assertPageGutter(name)
            }
        }
    }

    @Test
    fun eachNewLayoutOpensComposeVoiceAndTheMeTab() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val picks = io.github.mangi.eta.data.model.AppearanceThemePreset.entries.drop(1)
        for (preset in picks) {
            var composed = 0
            var spoken = 0
            val chosen = mutableStateOf(HubTab.Chat)
            val actions = ChatHubActions({ composed++ }, { spoken++ }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
            DeviceModeScreens.capture("theme-actions-" + preset.key, deviceMode = false, act = { panel ->
                fun tap(label: String) {
                    panel.click(panel.nodes().first { node ->
                        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } ||
                            node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains(label)
                    })
                    panel.advance(6)
                }
                tap(context.getString(io.github.mangi.eta.R.string.eta_new_session))
                tap(context.getString(io.github.mangi.eta.R.string.hub_compose_voice))
                panel.click(panel.nodes().single { it.config.getOrNull(SemanticsProperties.TestTag) == "theme-tab-Me" })
                panel.advance(15)
            }) {
                AgentAppTheme(io.github.mangi.eta.data.model.AppearanceSettings(themePreset = preset, blurEnabled = false),
                    applyInterfaceScale = false, couiOverlayHost = false) {
                    MainHub(chosen.value, { chosen.value = it }, HubBadges()) { tab ->
                        if (tab == HubTab.Chat) ChatHubTab(pane, null, actions)
                        else MeHubTab(MeHubState(null, 0, 0, 0, permissions = PermissionHealthUiState(emptyList())), meActions)
                    }
                }
            }
            assertEquals(preset.name, 1, composed)
            assertEquals(preset.name, 1, spoken)
            assertEquals(preset.name, HubTab.Me, chosen.value)
        }
    }

    @Test
    fun themedNavigationRemainsAccessibleWhileTyping() {
        val tabs = listOf(HubTab.Chat, HubTab.Tasks, HubTab.Me)
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val me = context.getString(io.github.mangi.eta.R.string.hub_tab_me)
        for (preset in io.github.mangi.eta.data.model.AppearanceThemePreset.entries.drop(1)) {
            var selected = HubTab.Chat
            DeviceModeScreens.capture("theme-keyboard-" + preset.key, deviceMode = false, act = { panel ->
                // 键盘弹出时三套主题都收起导航，读屏用自定义操作切换。
                assertTrue(panel.nodes().none { it.config.getOrNull(SemanticsProperties.TestTag) == "theme-tab-Me" })
                val action = panel.nodes().flatMap { node ->
                    node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.CustomActions).orEmpty()
                }.single { it.label == me }
                assertTrue(action.action())
            }) {
                AgentAppTheme(io.github.mangi.eta.data.model.AppearanceSettings(themePreset = preset), false) {
                    MainHub(HubTab.Chat, { selected = it }, HubBadges(), tabs = tabs, keyboardVisible = true) { }
                }
            }
            assertEquals(preset.name, HubTab.Me, selected)
        }
    }

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun homeLayoutsUseTheirOwnPrimaryAction() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val prompts = mutableListOf<String>()
        val opened = mutableListOf<String>()
        val launched = mutableListOf<String>()
        val actions = ChatHubActions({}, {}, {}, {}, { opened += it }, {}, {}, {}, {}, {}, {}, {}, {}, {},
            onSendPrompt = { prompts += it }, commonTasks = listOf(saved), onRunCommonTask = { launched += it.id })
        for (preset in io.github.mangi.eta.data.model.AppearanceThemePreset.entries.drop(1)) {
            val shot = DeviceModeScreens.capture("layout-action-" + preset.key, deviceMode = false, act = { panel ->
                fun tap(label: String) {
                    val node = panel.nodes().first { node ->
                        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } ||
                            label in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                    }
                    panel.click(node)
                    panel.advance(8)
                }
                when (preset) {
                    io.github.mangi.eta.data.model.AppearanceThemePreset.CELADON -> {
                        val edit = panel.nodes().single { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.SetText) != null }
                        assertTrue(edit.config[androidx.compose.ui.semantics.SemanticsActions.SetText].action!!
                            .invoke(androidx.compose.ui.text.AnnotatedString("帮我整理日程")))
                        panel.advance(6)
                        tap(context.getString(io.github.mangi.eta.R.string.theme_all_conversations))
                        tap(context.getString(io.github.mangi.eta.R.string.action_back))
                        tap(context.getString(io.github.mangi.eta.R.string.focus_send))
                        assertEquals(listOf("帮我整理日程"), prompts)
                    }
                    io.github.mangi.eta.data.model.AppearanceThemePreset.TIDE -> {
                        tap("整理会议纪要")
                        tap("查一下明天的天气")
                        assertEquals(listOf(saved.id), launched)
                        assertEquals(listOf("b"), opened)
                    }
                    io.github.mangi.eta.data.model.AppearanceThemePreset.MULBERRY -> {
                        val past = java.time.LocalDate.now(zone).minusDays(1)
                        val label = java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.FULL)
                            .withLocale(context.resources.configuration.locales[0]).format(past)
                        val cell = context.getString(io.github.mangi.eta.R.string.journal_day_with_entries, label)
                        // 默认只显示这一周；昨天在上一周时先往前翻一周。
                        if (panel.nodes().none { cell in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() })
                            tap(context.getString(io.github.mangi.eta.R.string.journal_prev_week))
                        tap(cell)
                        assertFalse("整理本周工作进展" in panel.texts())
                        tap("把会议纪要改成待办清单")
                        assertEquals("c", opened.last())
                    }
                    else -> error("unexpected preset")
                }
                // 三套主题的搜索按钮都在首页右上角，进的是同一个「全部对话」。
                tap(context.getString(io.github.mangi.eta.R.string.theme_all_conversations))
                assertTrue("整理本周工作进展" in panel.texts())
                tap(context.getString(io.github.mangi.eta.R.string.action_back))
            }) {
                AgentAppTheme(io.github.mangi.eta.data.model.AppearanceSettings(themePreset = preset), applyInterfaceScale = false, couiOverlayHost = false) {
                    ChatHubTab(pane, "示例模型", actions)
                }
            }
            assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
        }
    }

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun themeSettingsPages() {
        for (preset in io.github.mangi.eta.data.model.AppearanceThemePreset.entries) {
            val shot = DeviceModeScreens.capture("layout-me-" + preset.key, deviceMode = false, act = { panel ->
                val expected = when (preset) {
                    // 19 号方案：留白也直接显示默认模型和能力格（不再折叠在「工具与快捷入口」后面）。
                    io.github.mangi.eta.data.model.AppearanceThemePreset.CELADON -> "默认模型"
                    io.github.mangi.eta.data.model.AppearanceThemePreset.TIDE -> "1/2"
                    io.github.mangi.eta.data.model.AppearanceThemePreset.MULBERRY -> "设置目录"
                    else -> "默认模型"
                }
                assertTrue(preset.name + panel.texts(), expected in panel.texts())
                panel.assertSystemText(expected)
                if (preset == io.github.mangi.eta.data.model.AppearanceThemePreset.MULBERRY) {
                    panel.assertSystemText(org.robolectric.RuntimeEnvironment.getApplication().getString(io.github.mangi.eta.R.string.eta_settings_models))
                }
            }) {
                AgentAppTheme(io.github.mangi.eta.data.model.AppearanceSettings(themePreset = preset), applyInterfaceScale = false, couiOverlayHost = false) {
                    Hub(HubTab.Me)
                }
            }
            assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
            assertTrue(shot.ink > 300)
            shot.assertPageGutter("settings-" + preset.key, preset.colors(false).groupedCanvas.toArgb())
        }
    }

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun journalIndexOpensTheSettingsDirectory() {
        var target: io.github.mangi.eta.ui.navigation.AppRoute? = null
        val appearance = io.github.mangi.eta.data.model.AppearanceSettings(
            themePreset = io.github.mangi.eta.data.model.AppearanceThemePreset.MULBERRY)
        val actions = MeHubActions({}, {}, {}, {}, {}, {}, {}, {}, onNavigate = { target = it })
        DeviceModeScreens.capture("journal-settings-index-jump", deviceMode = false, act = { panel ->
            fun tap(label: String) {
                fun row() = panel.nodes().firstOrNull { node -> node.boundsInRoot.height > 0 &&
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
                }
                repeat(10) { if (row() == null) panel.dragFinger(fromX = 411f, fromY = 1300f, toY = 700f, settleFrames = 60) }
                panel.click(checkNotNull(row()) { "Settings row missing: " + panel.texts() })
                panel.advance(12)
            }
            val app = org.robolectric.RuntimeEnvironment.getApplication()
            tap(app.getString(io.github.mangi.eta.R.string.route_settings))
        }) {
            AgentAppTheme(appearance, applyInterfaceScale = false, couiOverlayHost = false) {
                DeviceModeScreens.SettingsProviders(appearance) {
                    MeHubTab(MeHubState(null, 0, 0, 0, permissionSample), actions)
                }
            }
        }
        assertEquals(io.github.mangi.eta.ui.navigation.AppRoute.Settings, target)
    }

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun focusedComposerExpandsAndKeepsTheSendTarget() {
        for ((suffix, dark, scale) in listOf(Triple("light", false, 1f), Triple("dark", true, 1f),
            Triple("font130", false, 1.3f), Triple("font200", false, 2f))) {
            val appearance = io.github.mangi.eta.data.model.AppearanceSettings(
                themePreset = io.github.mangi.eta.data.model.AppearanceThemePreset.CELADON,
                themeMode = if (dark) io.github.mangi.eta.data.model.AppearanceThemeMode.DARK else io.github.mangi.eta.data.model.AppearanceThemeMode.LIGHT)
            val shot = DeviceModeScreens.capture("focus-edit-" + suffix, dark = dark, fontScale = scale, deviceMode = false, act = { panel ->
                fun bounds(tag: String) = panel.nodes().single { it.config.getOrNull(SemanticsProperties.TestTag) == tag }.boundsInRoot
                val collapsed = bounds("focus-composer")
                val editor = panel.nodes().single { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.SetText) != null }
                editor.config[androidx.compose.ui.semantics.SemanticsActions.RequestFocus].action!!.invoke()
                panel.advance(8)
                assertTrue("Tapping the empty field should expand it", bounds("focus-composer").height > collapsed.height)
                editor.config[androidx.compose.ui.semantics.SemanticsActions.SetText].action!!
                    .invoke(androidx.compose.ui.text.AnnotatedString("把今天的会议整理成待办"))
                panel.advance(8)
                val target = bounds("focus-send-target")
                val disc = bounds("focus-send-disc")
                val density = org.robolectric.RuntimeEnvironment.getApplication().resources.displayMetrics.density
                assertTrue(target.width >= 48 * density - 1 && target.height >= 48 * density - 1)
                assertEquals(36 * density, disc.width, 1f)
                assertEquals(target.center.x, disc.center.x, 1f)
                assertEquals(target.center.y, disc.center.y, 1f)
            }) {
                AgentAppTheme(appearance, applyInterfaceScale = false, couiOverlayHost = false) { Hub(HubTab.Chat) }
            }
            assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
        }
    }

    @Test fun chatTab() = shoot("chat", HubTab.Chat, listOf("整理本周工作进展", "Ask anything", "Chats", "Computer", "Me"))

    @Test fun meTab() = shoot("me", HubTab.Me, listOf("Default Model", "示例模型", "Skills"))

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
    fun meHandsLegacyFocusToTheSettingsDirectoryOnce() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val title = context.getString(io.github.mangi.eta.R.string.route_settings)
        listOf(Triple("light", false, 1f), Triple("dark", true, 1f), Triple("font200", false, 2f)).forEach { (name, dark, scale) ->
            var opened: io.github.mangi.eta.ui.navigation.AppRoute? = null
            val focus = mutableStateOf<String?>("section_personalization")
            val tab = mutableStateOf(HubTab.Me)
            val shot = DeviceModeScreens.capture("hub-me-settings-$name", dark = dark, fontScale = scale, deviceMode = false, act = { panel ->
                panel.advance(120)
                assertEquals(io.github.mangi.eta.ui.navigation.AppRoute.Settings, opened)
                opened = null
                // Returning to Me must not fire the consumed deep link again.
                tab.value = HubTab.Chat
                panel.advance(25)
                tab.value = HubTab.Me
                panel.advance(35)
                assertNull(opened)
                repeat(10) {
                    if (panel.nodes().none { node -> node.boundsInRoot.height > 0 &&
                        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == title } }) panel.dragFinger(fromX = 411f, fromY = 1300f, toY = 700f, settleFrames = 60)
                }
                panel.click(panel.nodes().first { node -> node.boundsInRoot.height > 0 &&
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == title } })
            }) {
                DeviceModeScreens.SettingsProviders {
                    MainHub(tab.value, { tab.value = it }, HubBadges()) { current ->
                        if (current == HubTab.Me) {
                            MeHubTab(MeHubState(null, 0, 0, 0, PermissionHealthUiState(emptyList())),
                                MeHubActions({}, {}, {}, {}, {}, {}, {}, {}, { opened = it }),
                                focusSection = focus.value, onFocused = { focus.value = null })
                        }
                    }
                }
            }
            assertNull(focus.value)
            assertEquals(io.github.mangi.eta.ui.navigation.AppRoute.Settings, opened)
            assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
            assertTrue(shot.ink > 300)
        }
    }

    // 「我」页点默认模型卡片：弹出「选择默认模型」，列出可选模型，选一个回调出来。
    @Test fun defaultModelCardOpensChooser() {
        fun option(id: String, name: String) = io.github.mangi.eta.ui.model.AgentModelOptionUi(id, "p", "示例服务商", "custom", id, name, null)
        val models = io.github.mangi.eta.ui.model.AgentModelPickerUiState(
            providerGroups = listOf(io.github.mangi.eta.ui.model.AgentModelProviderGroupUi("p", "示例服务商", "custom",
                listOf(option("m1", "示例模型"), option("m2", "备用模型")))),
            selectedModel = option("m1", "示例模型"),
        )
        var picked: String? = null
        var seen = emptyList<String>()
        val shot = DeviceModeScreens.capture("hub-me-model-chooser", deviceMode = false, act = { panel ->
            panel.click(panel.nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Default Model" } })
            panel.advance(40)
            seen = panel.texts()
            panel.click(panel.nodes().last { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "备用模型" } })
            panel.advance(10)
        }) {
            CompositionLocalProvider(LocalPaneWorkspace provides workspace) {
                DeviceModeScreens.SettingsProviders { MeHubTab(MeHubState("示例模型", conversationsToday = 3, tasksRunning = 0, desktopToday = 0, permissions = PermissionHealthUiState(emptyList()),
                    models = models), MeHubActions({}, {}, {}, {}, {}, {}, {}, {}, {}, onPickDefaultModel = { picked = it })) }
            }
        }
        assertEquals(android.view.PixelCopy.SUCCESS, shot.result)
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
        assertEquals(HubTab.Chat, HubLaunch.backTarget(HubTab.Me))
        assertNull(HubLaunch.backTarget(HubTab.Chat))
        mutableStateOf(0)
    }
}
