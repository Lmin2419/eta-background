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

    /** 二级页里的设置、平常的叫法也搜得到（2026122210 复核）。 */
    @Test fun everydayWordsFindTheRowThatHoldsThem() {
        val app = RuntimeEnvironment.getApplication()
        val groups = io.github.mangi.eta.ui.SettingsCategory.entries.map { category ->
            SettingsGroup(category.name, category.title, category.sections.flatMap { it.rows.toList() }.associateWith { {} })
        }
        fun hits(word: String) = groups.matchingSettings(word, app::getString).flatMap { it.rows.keys }
        mapOf(
            "卓易通" to R.string.phone_system_title, "安卓手机" to R.string.phone_system_title,
            "灵动岛" to R.string.appearance_title, "胶囊" to R.string.run_indicators_title, "流光" to R.string.appearance_title,
            "无线调试" to R.string.ui_permission_health_3048bb, "一键" to R.string.ui_permission_health_3048bb, "shizuku" to R.string.ui_permission_health_3048bb,
            "侧键" to R.string.native_assistant_title, "听写" to R.string.speech_settings_title, "密钥" to R.string.ui_model_provider_e8c7f5,
            "支付" to R.string.safety_title, "换手机" to R.string.data_backup_title, "闪退" to R.string.local_crashes_title, "深色" to R.string.appearance_title,
        ).forEach { (word, row) -> assertTrue("$word -> ${hits(word).map(app::getString)}", row in hits(word)) }
        val rows = groups.flatMap { it.rows.keys }
        assertTrue("登记的行都还在", io.github.mangi.eta.ui.SettingsWords.keys.all { it in rows })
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
            Triple(R.string.settings_cat_models, R.string.ui_model_provider_e8c7f5, AppRoute.ModelProviders),
            Triple(R.string.settings_conversation_memory, R.string.compaction_settings_title, AppRoute.ContextCompactionSettings),
            Triple(R.string.settings_cat_tools, R.string.route_skills, AppRoute.Skills),
            Triple(R.string.settings_cat_tools, R.string.settings_tools_list, AppRoute.Tools),
            Triple(R.string.settings_cat_phone, R.string.background_notifications_title, null),
            Triple(R.string.settings_cat_general, R.string.appearance_title, AppRoute.AppearanceSettings),
            Triple(R.string.settings_cat_assistant, R.string.eta_more_assistant_settings, AppRoute.AssistantSettings),
            Triple(R.string.settings_cat_permissions, R.string.ui_permission_health_3048bb, AppRoute.Permissions),
            Triple(R.string.settings_cat_about, R.string.data_backup_title, AppRoute.DataBackup),
            Triple(R.string.settings_cat_about, R.string.local_crashes_title, AppRoute.LocalDiagnostics),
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
                assertTrue("外观与主题" in panel.texts())
                // This row is only available with a connected or previously connected framework.
                panel.type(app.getString(R.string.ui_long_press_the_power_button_1958d0))
                assertTrue(app.getString(R.string.hub_settings_search_empty) in panel.texts())
                panel.type("")
                assertFalse(app.getString(R.string.hub_settings_search_empty) in panel.texts())
                assertFalse("外观与主题" in panel.texts())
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
            panel.type("数据与关于")
            val scroll = panel.nodes().single { it.config.contains(SemanticsActions.ScrollToIndex) }
            // 「数据与关于」：标题后第一行就是数据备份。
            assertTrue(scroll.config[SemanticsActions.ScrollToIndex].action!!.invoke(1))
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
            assertTrue("外观与主题" in panel.texts())
        }) {
            DeviceModeScreens.SettingsProviders {
                val holder = rememberSaveableStateHolder()
                if (page.value == null) holder.SaveableStateProvider("search") {
                    SettingsSearchScreen({ page.value = it }, {})
                } else Text("返回搜索", Modifier.clickable { page.value = null })
            }
        }
    }

    // 30 号：四套主题收成一套，设置里不再有「界面主题」，搜不到它。
    @Test fun retiredThemePickerIsNotSearchable() {
        DeviceModeScreens.capture("settings-search-no-theme", deviceMode = false, act = { panel ->
            fun rows(label: String) = panel.nodes().filter { node ->
                !node.config.contains(SemanticsActions.SetText) &&
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { label in it.text }
            }
            panel.type("留白")
            assertTrue(rows("界面主题").isEmpty())
            panel.type("玻璃")
            assertTrue(rows("玻璃强度").isEmpty())
        }) {
            DeviceModeScreens.SettingsProviders { SettingsSearchScreen({ error("Unexpected route: $it") }, {}) }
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
                    assertTrue("外观与通用" in panel.texts())
                    assertTrue("触感反馈" in panel.texts())
                }) {
                DeviceModeScreens.SettingsProviders { SettingsSearchScreen({}, {}) }
            }
            assertEquals(PixelCopy.SUCCESS, shot.result)
            // 30 号浅色更浅、「通用」少了一行，墨迹阈值放低。
            assertTrue("Blank $name: ${shot.ink}", shot.ink > 150)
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
