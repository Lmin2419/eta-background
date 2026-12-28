package io.github.mangi.eta.ui.app

import android.app.Application
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.ui.components.flushMainLooperAfterTest
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.navigation.NewProviderType
import java.io.File
import java.util.UUID
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 小折叠外屏巡检。小米 MIX Flip / MIX Flip 2 外屏 1208×1392 像素，左边一条（398 像素宽）是摄像头和系统小部件，
 * 第三方 App 默认只拿到右侧 809×1392 像素（小米开发者文档「竖折手机（Flip）适配说明」）。按内屏同一密度换算约
 * 250×428dp，去掉状态栏和手势条能用的约 250×380dp。这里取 w250dp-h436dp（测试窗口比限定高度少 56dp，正好 380dp）。
 * 每个页面滚到底，每屏存一张图到 build/reports/cover-screen/，弹出面板也存一张；量具报告写到 build/reports/page-crawl/cover-*.txt。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w250dp-h436dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CoverScreenSweepTest {
    @Before fun setUp() = PageCrawler.initEnvironment()

    private val dir = File("build/reports/cover-screen")

    private fun sweep(name: String, crawlers: List<PageCrawler>, clicks: Boolean = false) {
        val out = StringBuilder()
        for (crawler in crawlers) {
            crawler.shotDir = dir
            runCatching { crawler.crawl(clicks = clicks) }.onFailure {
                out.appendLine("## ${crawler.name} 打不开：${it.toString().take(200)}"); runCatching { crawler.close() }
            }
            out.appendLine("## ${crawler.shotPrefix ?: crawler.name} · ${crawler.title} · 滚动 ${crawler.totalSteps} 次")
            (crawler.seen - crawler.reachable).forEach { out.appendLine("  !! 滚不到屏幕里：$it") }
            crawler.hig.report().forEach { out.appendLine(it) }
        }
        PageCrawler.write("cover-$name", out.toString())
    }

    private fun pages(vararg routes: AppRoute) = routes.map { PageCrawler(it) }

    // 两个用例都会保存示例会话。只把本用例的 Application 映射到独立库，避免沿用进程里的 eta.db。
    private fun withConversationDatabase(block: () -> Unit) {
        val app = RuntimeEnvironment.getApplication()
        val name = "cover-conversations-${UUID.randomUUID()}.db"
        EtaDatabase.openForTests(app, name)
        try {
            checkConversations(emptySet())
            block()
        } finally {
            try {
                flushMainLooperAfterTest()
            } finally {
                EtaDatabase.closeForTests(app)
                app.deleteDatabase(name)
            }
        }
    }

    private fun checkConversations(expected: Set<String>) {
        val ids = kotlinx.coroutines.runBlocking {
            AgentConversationStore.loadAsync(RuntimeEnvironment.getApplication(), AgentConversationStore.InitialSelection.Blank)
                .conversationsById.keys
        }
        check(ids == expected) { "外屏巡检会话不符，预期 $expected，实得 $ids" }
    }

    private fun seedConversations() {
        val app = RuntimeEnvironment.getApplication()
        val a = io.github.mangi.eta.ui.model.AgentChatHomeUiState(messages = listOf(
            io.github.mangi.eta.ui.model.UserMessageUi("u1", "帮我查一下明天的天气"),
            io.github.mangi.eta.ui.model.AgentMessageUi("a1", "明天多云转晴，最高 18 度。\n\n- 早上带件外套\n- 下午适合出门\n\n| 时段 | 天气 | 温度 |\n|---|---|---|\n| 上午 | 多云 | 12° |\n| 下午 | 晴 | 18° |"),
            io.github.mangi.eta.ui.model.UserMessageUi("u2", "再写一段 Kotlin 示例"),
            io.github.mangi.eta.ui.model.AgentMessageUi("a2", "```kotlin\nfun main() = println(\"hello from the cover screen of a flip phone\")\n```"),
        ), input = "", isStreaming = false, thinkingEnabled = false)
        val b = a.copy(messages = listOf(io.github.mangi.eta.ui.model.UserMessageUi("b1", "旅行行程规划")))
        kotlinx.coroutines.runBlocking {
            AgentConversationStore.save(app, "crawl-a", mapOf("crawl-a" to a, "crawl-b" to b),
                mapOf("crawl-a" to "明天的天气", "crawl-b" to "旅行行程"), mapOf("crawl-a" to 2L, "crawl-b" to 1L))
        }
        checkConversations(setOf("crawl-a", "crawl-b"))
    }

    /** 有消息的对话，边点边拍：消息长按菜单、顶栏菜单、模型选择面板。 */
    @Test fun chat() = withConversationDatabase {
        seedConversations()
        sweep("chat", listOf(PageCrawler(AppRoute.Home, conversationId = "crawl-a").also { it.shotPrefix = "Chat" }), clicks = true)
    }

    @Test fun home() = withConversationDatabase {
        fun fromDrawer(prefix: String, item: String) = PageCrawler(AppRoute.Home, prepare = {
            it.tapControl("打开侧栏[Button]")
            it.tapControl(item)
        }).also { it.shotPrefix = prefix }

        val settings = fromDrawer("HomeMe", "设置[Button]")
        val emptyHistory = fromDrawer("HomePane", "查看全部[Button]")
        sweep("home", listOf(PageCrawler(AppRoute.Home).also { it.shotPrefix = "Home" }, settings, emptyHistory))
        seedConversations()
        val history = fromDrawer("HomePaneSeeded", "查看全部[Button]")
        sweep("home-seeded", listOf(PageCrawler(AppRoute.Home).also { it.shotPrefix = "HomeSeeded" }, history))

        // 先保留两份完整报告。页面没打开、少测了示例对话，也不能算作热区合格。
        check(emptyHistory.hig.texts.none { it.text == "明天的天气" || it.text == "旅行行程" }) {
            "HomePane 空列表混入示例会话"
        }
        for ((page, expected) in listOf(
            settings to listOf("默认模型"),
            emptyHistory to listOf("新建会话", "最近删除"),
            history to listOf("明天的天气", "旅行行程", "最近删除"),
        )) {
            val hits = page.hig.texts
            for (label in expected) {
                check(hits.any { it.text == label && !it.ellipsized }) { "${page.shotPrefix} 未完整显示 $label" }
            }
            check(page.hig.targets.isEmpty()) { "${page.shotPrefix} 热区小于 44dp ${page.hig.targets}" }
        }
    }

    /** 弹窗多的几页边点边拍：备份的导出导入、新建提供商。 */
    @Test fun popups() = sweep("popups", pages(AppRoute.DataBackup, AppRoute.ModelProviderNew(NewProviderType.OpenAiCompatible)), clicks = true)

    @Test fun settingsCategories() = sweep("settings-categories", pages(*io.github.mangi.eta.ui.SettingsCategory.entries.filter { it.direct == null }.map { AppRoute.SettingsCategory(it.name) }.toTypedArray()))

    @Test fun settings() = sweep("settings", pages(AppRoute.Settings, AppRoute.AppearanceSettings, AppRoute.SettingsSearch,
        AppRoute.ModelProviders, AppRoute.ModelProviderNew(NewProviderType.OpenAiCompatible), AppRoute.CommunityCatalog,
        AppRoute.ModelPresets, AppRoute.ConversationTitleSettings, AppRoute.ContextCompactionSettings,
        AppRoute.IslandCalibration, AppRoute.Poker, AppRoute.AssistantOverlaySettings, AppRoute.AssistantSettings))

    @Test fun capabilities() = sweep("capabilities", pages(AppRoute.Tools, AppRoute.WebToolsSettings, AppRoute.McpServers,
        AppRoute.McpServerHost, AppRoute.Subagents, AppRoute.SystemEnhance, AppRoute.Permissions, AppRoute.ActionSafety,
        AppRoute.ActionTimeline, AppRoute.EvidenceStorage, AppRoute.LocalDiagnostics, AppRoute.Usage,
        AppRoute.DataBackup))

    @Test fun voiceDesktopWorkspaces() = sweep("voice-desktop", pages(AppRoute.SpeechSettings, AppRoute.SpeechRecognition,
        AppRoute.SpeechSynthesis, AppRoute.DesktopSessions, AppRoute.DesktopBridgeSettings, AppRoute.DesktopChat("crawl"),
        AppRoute.Terminal, AppRoute.CommonTasks, AppRoute.Browser()))

    @Test fun personal() = sweep("personal", pages(AppRoute.Tasks(), AppRoute.ScheduledTasks, AppRoute.ScheduledTaskEditor(),
        AppRoute.Skills, AppRoute.Memory, AppRoute.Characters, AppRoute.CharacterEditor(), AppRoute.CharacterPersona,
        AppRoute.ImageGenGallery, AppRoute.ImageGenSettings, AppRoute.LinuxEnvironment, AppRoute.SharedFolders,
        AppRoute.Workspace, AppRoute.Onboarding))
}
