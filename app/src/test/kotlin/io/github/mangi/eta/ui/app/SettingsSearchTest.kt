package io.github.mangi.eta.ui.app

import android.app.Application
import android.view.PixelCopy
import androidx.compose.foundation.clickable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.AppearanceThemePreset
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.ui.SettingsGroup
import io.github.mangi.eta.ui.app.hub.SettingsSearchScreen
import io.github.mangi.eta.ui.components.EtaHaptics
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.matchingSettings
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.settingGroup
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import io.github.mangi.eta.ui.app.hub.GlobalSearchSources
import io.github.mangi.eta.data.repository.ConversationSearchRepository.Title
import io.github.mangi.eta.ui.components.ChatCommandKind
import io.github.mangi.eta.ui.components.ChatCommand
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.basic.Text

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsSearchTest {
    @Before fun setup() = DeviceModeScreens.initEnvironment()

    @Test fun searchesVisibleRowsAndOrdersTitleHitsBeforeGroupHits() {
        val labels = listOf("Tools", "General", "Keep screen on", "Screen tools", "Notices", "Tooltips")
        val groups = buildList<SettingsGroup> {
            settingGroup("tools", 0) { put(4) {} }
            settingGroup("general", 1) {
                put(2) {}
                put(3) {}
            }
            settingGroup("hidden", 5) {}
        }
        fun search(text: String) = groups.matchingSettings(text, labels::get)
        assertEquals(listOf(2), search("SCREEN ON").single().rows.keys.toList())
        assertEquals(listOf("general", "tools"), search("tool").map { it.key })
        assertEquals(listOf(2, 3), search(" general ").single().rows.keys.toList())
        assertTrue(search("  ").isEmpty())
        assertTrue(search("tooltips").isEmpty())
    }

    private fun Stage3TestPanel.texts() = nodes().flatMap { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    }

    private fun Stage3TestPanel.tap(text: String) {
        val node = nodes().firstOrNull { n ->
            n.config.getOrNull(SemanticsProperties.Text)?.any { s -> s.text == text } == true &&
                generateSequence(n) { it.parent }.any { it.config.contains(SemanticsActions.OnClick) }
        }
        click(checkNotNull(node) { "Missing $text in " + texts() })
        advance(15)
    }

    private fun Stage3TestPanel.type(text: String) {
        val field = nodes().single { it.config.contains(SemanticsActions.SetText) }
        assertTrue(field.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(text)))
        advance(12)
    }

    @Test fun aSettingFromEveryMeGroupOpensItsOwnDestination() {
        val app = RuntimeEnvironment.getApplication()
        val rows = listOf(
            Triple(R.string.ui_model_provider_e8c7f5, R.string.ui_model_provider_e8c7f5, AppRoute.ModelProviders),
            Triple(R.string.hig_frequent, R.string.compaction_settings_title, AppRoute.ContextCompactionSettings),
            Triple(R.string.eta_settings_capabilities, R.string.route_skills, AppRoute.Skills),
            Triple(R.string.eta_settings_capabilities, R.string.settings_tools_list, AppRoute.Tools),
            Triple(R.string.eta_settings_background, R.string.background_notifications_title, null),
            Triple(R.string.hig_frequent, R.string.appearance_title, AppRoute.AppearanceSettings),
            Triple(R.string.eta_settings_capabilities, R.string.eta_more_assistant_settings, AppRoute.AssistantSettings),
            Triple(R.string.eta_settings_background, R.string.ui_permission_health_3048bb, AppRoute.Permissions),
            Triple(R.string.hig_general, R.string.data_backup_title, AppRoute.DataBackup),
            Triple(R.string.ui_about_bed172, R.string.local_crashes_title, AppRoute.LocalDiagnostics),
        )
        val opened = mutableStateOf<AppRoute?>(null)
        DeviceModeScreens.capture("maintenance-settings-destinations", deviceMode = false, act = { panel ->
            for ((group, row, expected) in rows) {
                val title = app.getString(row)
                panel.type(title)
                assertTrue("Missing group for $title", app.getString(group) in panel.texts())
                panel.tap(title)
                if (expected == null) {
                    val intent = org.robolectric.Shadows.shadowOf(app).nextStartedActivity
                    assertEquals(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS, intent?.action)
                } else {
                    assertEquals(title, expected, opened.value)
                    panel.tap("返回结果")
                    assertTrue(title in panel.texts())
                }
            }
        }) {
            DeviceModeScreens.SettingsProviders {
                val holder = rememberSaveableStateHolder()
                if (opened.value == null) holder.SaveableStateProvider("search") {
                    SettingsSearchScreen({ opened.value = it }, {})
                } else Text("返回结果", Modifier.clickable { opened.value = null })
            }
        }
    }

    @Test fun globalResultsOpenTheMatchingConversationAndDraftAndKeepSettingsInteractive() {
        val opened = mutableListOf<String>()
        val picked = mutableListOf<String>()
        val chats = listOf("触感体验", "触感设置讨论", "触感记录", "触感测试笔记")
        val sources = GlobalSearchSources(
            refresh = {},
            conversations = { query -> chats.mapIndexedNotNull { index, title ->
                if (title.contains(query)) Title("chat$index", title) else null
            } },
            commands = { listOf(
                ChatCommand(ChatCommandKind.Task, "t", "触感检查", "draft"),
                ChatCommand(ChatCommandKind.Skill, "s", "触感笔记"),
            ) },
            openChat = opened::add, draft = { picked += it.key },
        )
        for ((name, dark, scale) in listOf(Triple("light", false, 1f), Triple("dark", true, 1f), Triple("large", false, 2f))) {
            val shot = DeviceModeScreens.capture("global-search-$name", dark, scale, deviceMode = false, act = { panel ->
                panel.type("触感")
                val firstMatch = panel.nodes().first { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "触感体验" } == true }
                val inputBottom = panel.nodes().first { it.config.contains(SemanticsActions.SetText) }.boundsInRoot.bottom
                assertTrue("First match hidden at font scale $scale", firstMatch.boundsInRoot.top >= inputBottom && firstMatch.boundsInRoot.height > 0)
                if (name == "light") {
                    panel.tap("显示全部（4）")
                    panel.tap("触感测试笔记")
                    assertEquals(listOf("chat3"), opened)
                    panel.tap("触感检查")
                    panel.tap("触感笔记")
                    assertEquals(listOf("Task/t", "Skill/s"), picked)
                    assertTrue("触感反馈" in panel.texts())
                }
            }) {
                DeviceModeScreens.SettingsProviders { SettingsSearchScreen({}, {}, sources) }
            }
            assertEquals(0, shot.result)
            shot.bitmap.recycle()
        }
    }

    @Test fun detailReturnsToResultsAndSwitchUsesTheOriginalPreference() {
        val app = RuntimeEnvironment.getApplication()
        EtaHaptics.init(app)
        val before = EtaHaptics.enabled.value
        val opened = mutableStateOf<AppRoute?>(null)
        try {
            DeviceModeScreens.capture("settings-search-return", deviceMode = false, act = { panel ->
                panel.type("触感")
                panel.tap("触感反馈")
                assertEquals(!before, EtaHaptics.enabled.value)
                assertNull(opened.value)
                panel.type("主题")
                panel.tap("外观与主题")
                assertEquals(AppRoute.AppearanceSettings, opened.value)
                panel.tap("返回搜索")
                val field = panel.nodes().single { it.config.contains(SemanticsActions.SetText) }
                assertEquals("主题", field.config[SemanticsProperties.EditableText].text)
                assertTrue("界面主题" in panel.texts())
                // This row is only available with a connected or previously connected framework.
                panel.type(app.getString(R.string.ui_long_press_the_power_button_1958d0))
                assertTrue(app.getString(R.string.hub_settings_search_empty) in panel.texts())
                panel.type("")
                assertFalse(app.getString(R.string.hub_settings_search_empty) in panel.texts())
                assertFalse("界面主题" in panel.texts())
            }) {
                DeviceModeScreens.SettingsProviders {
                    val holder = rememberSaveableStateHolder()
                    if (opened.value == null) holder.SaveableStateProvider("results") {
                        SettingsSearchScreen({ opened.value = it }, {})
                    } else Text("返回搜索", Modifier.clickable { opened.value = null })
                }
            }
        } finally {
            EtaHaptics.setEnabled(app, before)
        }
    }

    @Test
    @Config(qualifiers = "zh-rCN-w320dp-h480dp-xhdpi")
    fun smallScreenKeepsTheSelectedResultInViewWhenReturning() {
        val page = mutableStateOf<AppRoute?>(null)
        DeviceModeScreens.capture("settings-search-position", fontScale = 2f, deviceMode = false, act = { panel ->
            panel.type("通用")
            val scroll = panel.nodes().single { it.config.contains(SemanticsActions.ScrollToIndex) }
            // General contains language, layout, haptics and backup.
            assertTrue(scroll.config[SemanticsActions.ScrollToIndex].action!!.invoke(4))
            panel.advance(24)
            fun backupTop() = panel.nodes().first { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "数据备份" } == true
            }.boundsInRoot.top
            fun listNode() = panel.nodes().single { it.config.contains(SemanticsActions.ScrollToIndex) }
            val before = backupTop()
            val listBefore = listNode().boundsInRoot
            val position = listNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            panel.tap("数据备份")
            assertEquals(AppRoute.DataBackup, page.value)
            panel.tap("返回搜索")
            assertEquals("Restored scroll position",
                position, listNode().config[SemanticsProperties.VerticalScrollAxisRange].value(), 0.0001f)
            assertEquals("Selected result within viewport",
                before - listBefore.top, backupTop() - listNode().boundsInRoot.top, 2f)
            panel.type("主题")
            assertTrue("界面主题" in panel.texts())
        }) {
            DeviceModeScreens.SettingsProviders {
                val holder = rememberSaveableStateHolder()
                if (page.value == null) holder.SaveableStateProvider("search") {
                    SettingsSearchScreen({ page.value = it }, {})
                } else Text("返回搜索", Modifier.clickable { page.value = null })
            }
        }
    }

    @Test fun searchOpensTheThemePickerAndAppliesTheChoice() {
        val before = runBlocking { AppearanceSettingsRepository.settings() }
        try {
            DeviceModeScreens.capture("settings-search-picker", deviceMode = false, act = { panel ->
                panel.type("留白")
                panel.tap("界面主题")
                panel.tap("看板")
                // 等页面显示已保存的「看板」（选择框外的那一行）再结束：截图结束会关掉页面和它的协程，
                // 写入还没落盘就被取消，CI 上偶发读不到。
                fun savedBoard() = panel.nodes().any { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "看板" } == true &&
                        generateSequence(node) { it.parent }.none { ancestor ->
                            ancestor.config.getOrNull(SemanticsProperties.Role) == androidx.compose.ui.semantics.Role.RadioButton
                        }
                }
                // 等到就退出；时限按墙钟算，全量测试并行时机器忙，10 秒不够（2026120402 CI、0403 本机全量各一次）。
                val deadline = System.nanoTime() + 30_000_000_000L
                while (!savedBoard() && System.nanoTime() < deadline) {
                    panel.advance(2)
                    Thread.sleep(15)
                }
                assertTrue("The search page should show the saved board layout", savedBoard())
            }) {
                DeviceModeScreens.SettingsProviders { SettingsSearchScreen({ error("Unexpected route: $it") }, {}) }
            }
            assertEquals(AppearanceThemePreset.TIDE, awaitOffMain { AppearanceSettingsRepository.settings() }.themePreset)
        } finally {
            // 还原给后面的测试用。CI 机器忙时这次写入偶尔 30 秒内排不上（2026120302、03 两次），超时只记一行，
            // 不让清理步骤的超时盖住上面真正的检查结果。
            runCatching { awaitOffMain { AppearanceSettingsRepository.update(before) } }
                .onFailure { System.err.println("SettingsSearchTest: restoring appearance did not settle: ${it.message}") }
        }
    }

    /**
     * 界面里点选后 DataStore 的写入要回主线程跑；主线程上直接 runBlocking 读设置会和它互相等，CI 上偶发卡到超时
     * （a2338d9 那次就是卡在这里）。改成后台线程等结果、主线程继续处理消息。
     */
    private fun <T> awaitOffMain(block: suspend () -> T): T {
        // 用自己的线程：CI 机器核少，ForkJoin 公共线程池可能被别的工作占着，任务一直排不上。
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        try {
            val future = executor.submit<T> { runBlocking { block() } }
            val end = System.nanoTime() + 30_000_000_000L
            while (!future.isDone) {
                check(System.nanoTime() < end) { "DataStore did not settle" }
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                Thread.sleep(5)
            }
            return future.get()
        } finally {
            executor.shutdownNow()
        }
    }

    @Test fun resultsAtNormalAndLargeTypeInBothColorModes() {
        for ((name, dark, scale) in listOf(Triple("light", false, 1f), Triple("dark", true, 1f),
            Triple("font200", false, 2f))) {
            val shot = DeviceModeScreens.capture("settings-search-controls-$name", dark, scale, deviceMode = false,
                act = { panel ->
                    panel.type("通用")
                    assertTrue("通用" in panel.texts())
                    assertTrue("触感反馈" in panel.texts())
                }) {
                DeviceModeScreens.SettingsProviders { SettingsSearchScreen({}, {}) }
            }
            assertEquals(PixelCopy.SUCCESS, shot.result)
            assertTrue("Blank $name", shot.ink > 300)
        }
    }
    @Test fun fourthExpandedResultRemainsVisibleAfterReturning() {
        val detail = mutableStateOf(false)
        val sources = GlobalSearchSources(refresh = {}, conversations = { (1..4).map { Title("id$it", "查找$it") } },
            commands = { emptyList() }, openChat = { detail.value = true }, draft = {})
        DeviceModeScreens.capture("audit-fourth-result", deviceMode = false, act = { panel ->
            panel.type("查找")
            panel.tap("显示全部（4）")
            panel.tap("查找4")
            panel.tap("返回结果")
            assertEquals("查找", panel.nodes().single { it.config.contains(SemanticsActions.SetText) }.config[SemanticsProperties.EditableText].text)
            assertFalse("显示全部（4）" in panel.texts())
            assertTrue("查找4" in panel.texts())
        }) { DeviceModeScreens.SettingsProviders {
            val holder = rememberSaveableStateHolder()
            if (detail.value) Text("返回结果", Modifier.clickable { detail.value = false })
            else holder.SaveableStateProvider("search") { SettingsSearchScreen({}, {}, sources) }
        } }
    }
}
