package io.github.mangi.eta.ui.app

import android.app.Application
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.navigation.NewProviderType
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 第三轮功能巡检：57 个页面逐个打开、滚到底、每个控件点一遍（见 [PageCrawler]）。
 * 报告写到 build/reports/page-crawl 目录。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
open class PageCrawlTest {
    protected open val container = false
    @Before fun setUp() = PageCrawler.initEnvironment()

    /** 会下载大文件、换掉整个 App 语言的控件不点（语言切换另有 LocaleResourcesTest）。 */
    private val skip: (String) -> Boolean = { key ->
        Regex("安装|下载|Install|Download").containsMatchIn(key) || key.startsWith("语言 /") || key.startsWith("Language /")
    }

    /**
     * 查过、确实不算坏的结果。
     * - Root 唤起：测试环境没有 Root，申请失败后开关留在关是对的。
     * - 使用我的人设：只对当前这个角色对话生效，不落盘（11 月 16 日起的设计）。
     * - 生图「常用模型预设」里的「自定义模型 ID」：只是提示去下面的「模型 ID」里填，选它不改值（生图功能上线时的设计）。
     * - 语音识别 / 播报选「已绑定的模型和 API」：要先选一个绑定的模型才保存（保存前校验），测试环境没有带语音能力的模型。
     */
    private val allowed: (PageCrawler.Hit) -> Boolean = { hit ->
        hit.label.startsWith("长按电源键唤起（Root）") || hit.label.startsWith("使用我的人设") ||
            (hit.label.startsWith("常用模型预设") && hit.detail.contains("自定义模型 ID")) ||
            (hit.effect == PageCrawler.Effect.NOT_SAVED && hit.detail.contains("「已绑定的模型和 API」"))
    }

    protected fun run(name: String, vararg routes: AppRoute) = crawlAll(name, routes.map { PageCrawler(it, skip) })

    /** 逐页点一遍，报告写到 build/reports/page-crawl/<name>.txt；有崩溃、滚不到、开关下拉没生效就失败。 */
    private fun crawlAll(name: String, crawlers: List<PageCrawler>) {
        val text = StringBuilder()
        val failures = mutableListOf<String>()
        for (crawler in crawlers) {
            val started = System.nanoTime()
            try {
                // 卓易通全量遍历检查滚动可达性，受限能力另有点按测试。安卓仍逐个点击。
                crawler.crawl(clicks = !container)
            } catch (t: Throwable) {
                crawler.hits += PageCrawler.Hit("(整页)", PageCrawler.Effect.CRASH, t.toString().take(300))
                runCatching { crawler.close() }
            }
            text.append(crawler.report())
            text.appendLine("  (${(System.nanoTime() - started) / 1_000_000} ms)")
            crawler.failures(allowed).forEach { failures += "${crawler.name}：$it" }
        }
        val report = if (container) "harmony-$name" else name
        PageCrawler.write(report, text.toString())
        assertTrue("页面巡检发现问题（详见 build/reports/page-crawl/$report.txt）：\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun home() = run("home", AppRoute.Home)

    /** 侧栏（2026121802 起取代「我」页）：置顶、最近、「更多」里的各个入口，底部设置、搜索、新对话。 */
    @Test fun sidebar() {
        seedConversations()
        crawlAll("sidebar", listOf(PageCrawler(AppRoute.Home, skip, prepare = { it.tapControl("打开侧栏[Button]") })))
    }

    /** 有消息的对话：消息长按菜单（复制、选择文字、删除、重新生成…）和顶栏菜单。 */
    @Test fun chatConversation() {
        seedConversations()
        crawlAll("chat", listOf(PageCrawler(AppRoute.Home, skip, conversationId = "crawl-a")))
    }

    /** 全部对话（从侧栏「最近 · 查看全部」进）：每行点开、长按菜单（重命名、置顶、分组、删除…）、最近删除。 */
    @Test fun conversationPane() {
        seedConversations()
        crawlAll("pane", listOf(PageCrawler(AppRoute.Home, skip, prepare = {
            it.tapControl("打开侧栏[Button]")
            it.tapControl("查看全部[Button]")
        })))
    }

    private fun seedConversations() {
        val app = RuntimeEnvironment.getApplication()
        val a = io.github.mangi.eta.ui.model.AgentChatHomeUiState(messages = listOf(
            io.github.mangi.eta.ui.model.UserMessageUi("u1", "帮我查一下明天的天气"),
            io.github.mangi.eta.ui.model.AgentMessageUi("a1", "明天多云转晴，最高 18 度。\n\n- 早上带件外套\n- 下午适合出门"),
            io.github.mangi.eta.ui.model.UserMessageUi("u2", "再写一段 Kotlin 示例"),
            io.github.mangi.eta.ui.model.AgentMessageUi("a2", "```kotlin\nfun main() = println(\"hi\")\n```"),
        ), input = "", isStreaming = false, thinkingEnabled = false)
        val b = a.copy(messages = listOf(io.github.mangi.eta.ui.model.UserMessageUi("b1", "旅行行程规划")))
        kotlinx.coroutines.runBlocking {
            AgentConversationStore.save(app, "crawl-a", mapOf("crawl-a" to a, "crawl-b" to b),
                mapOf("crawl-a" to "明天的天气", "crawl-b" to "旅行行程"), mapOf("crawl-a" to 2L, "crawl-b" to 1L))
        }
    }

    @Test fun settingsCategories() = run("settings-categories", *io.github.mangi.eta.ui.SettingsCategory.entries.filter { it.direct == null }.map { AppRoute.SettingsCategory(it.name) }.toTypedArray())

    @Test fun settingsAndModels() = run("settings", AppRoute.Settings, AppRoute.AppearanceSettings, AppRoute.SettingsSearch,
        AppRoute.ModelProviders, AppRoute.ModelProviderNew(NewProviderType.OpenAiCompatible),
        AppRoute.ModelProviderNew(NewProviderType.Anthropic), AppRoute.ModelProviderNew(NewProviderType.Gemini),
        AppRoute.ModelProviderNew(NewProviderType.Custom),
        AppRoute.CommunityCatalog, AppRoute.ModelPresets, AppRoute.ConversationTitleSettings,
        AppRoute.ContextCompactionSettings, AppRoute.IslandCalibration, AppRoute.Poker, AppRoute.AssistantOverlaySettings, AppRoute.AssistantSettings)

    @Test fun detailsWithLocalContent() {
        val app = RuntimeEnvironment.getApplication()
        io.github.mangi.eta.data.repository.ProviderRepository.init(app)
        val routes = kotlinx.coroutines.runBlocking {
            // 详情页会点到确认删除。后续路由必须有各自独立的存量记录。
            suspend fun role(name: String) = io.github.mangi.eta.data.repository.CharacterRepository.create(
                io.github.mangi.eta.agent.roleplay.CharacterCardCodec.create(name))
            val detailRole = role("观测员")
            val editorRole = role("编辑示例")
            val memoryRole = role("记忆示例")
            val server = io.github.mangi.eta.data.repository.McpServerRepository.add(
                io.github.mangi.eta.data.model.McpServerSetting("crawl", "本地天气示例", "https://weather.invalid", enabled = false), "")
            val task = io.github.mangi.eta.data.model.ScheduledTask("crawl", "整理每周笔记", "汇总本周的记录", enabled = false)
            val editorTask = task.copy(id = "crawl-editor", name = "编辑每周笔记")
            io.github.mangi.eta.data.repository.ScheduledTaskRepository.saveTask(task)
            io.github.mangi.eta.data.repository.ScheduledTaskRepository.saveTask(editorTask)
            io.github.mangi.eta.data.repository.ProviderRepository.ensureBuiltInsMerged()
            val provider = io.github.mangi.eta.data.repository.ProviderRepository.allProviders().first()
            val catalog = io.github.mangi.eta.data.repository.CommunityCatalogRepository.loadLocal(app).providers.first()
            arrayOf(AppRoute.CharacterDetail(detailRole.id), AppRoute.CharacterEditor(editorRole.id), AppRoute.CharacterMemory(memoryRole.id),
                AppRoute.ScheduledTaskDetail(task.id), AppRoute.ScheduledTaskEditor(taskId = editorTask.id),
                AppRoute.McpServerDetail(server.id), AppRoute.ModelProviderDetail(provider.id),
                AppRoute.CommunityCatalogProvider(catalog.id))
        }
        run("details", *routes)
    }

    @Test fun capabilities() = run("capabilities", AppRoute.Tools, AppRoute.WebToolsSettings, AppRoute.McpServers,
        AppRoute.Subagents, AppRoute.SystemEnhance, AppRoute.Permissions, AppRoute.ActionSafety, AppRoute.ActionTimeline,
        AppRoute.EvidenceStorage, AppRoute.LocalDiagnostics, AppRoute.Usage, AppRoute.DataBackup)

    @Test fun voiceAndDesktop() = run("voice-desktop", AppRoute.SpeechSettings, AppRoute.SpeechRecognition,
        AppRoute.SpeechSynthesis, AppRoute.SpeechOss, AppRoute.DesktopSessions, AppRoute.DesktopSchedules,
        AppRoute.DesktopBridgeSettings, AppRoute.DesktopChat("crawl"))

    @Test fun localWorkspacesAndBrowser() = run("workspaces", AppRoute.Terminal, AppRoute.LinuxFiles("debian"),
        AppRoute.CommonTasks, AppRoute.Browser())

    @Test fun filesAndPersonalization() = run("personal", AppRoute.Tasks(), AppRoute.ScheduledTasks,
        AppRoute.ScheduledTaskEditor(), AppRoute.Skills, AppRoute.Memory, AppRoute.Characters, AppRoute.CharacterEditor(),
        AppRoute.CharacterPersona, AppRoute.ImageGenGallery, AppRoute.ImageGenSettings, AppRoute.LinuxEnvironment,
        AppRoute.SharedFolders, AppRoute.Workspace, AppRoute.Onboarding)
}
