package io.github.mangi.eta.ui.app

import android.app.Application
import io.github.mangi.eta.data.model.AppearanceThemeMode
import io.github.mangi.eta.data.model.AppearanceThemePreset
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.navigation.NewProviderType
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 苹果规范巡检：换成深色或另外三套主题，57 个页面逐个打开滚到底（只看不点；深色另有一遍边点边量），每屏用 [HigProbe] 量字号、对比度、可点区。
 * 只写报告（build/reports/page-crawl/hig-<主题>.txt），不判失败；浅色经典由 [PageCrawlTest] 边点边量。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HigSweepTest {
    @Before fun setUp() = PageCrawler.initEnvironment()

    private val routes = listOf(AppRoute.Home, AppRoute.Settings, AppRoute.AppearanceSettings, AppRoute.SettingsSearch,
        AppRoute.ModelProviders, AppRoute.ModelProviderNew(NewProviderType.OpenAiCompatible), AppRoute.CommunityCatalog,
        AppRoute.ModelPresets, AppRoute.ConversationTitleSettings, AppRoute.ContextCompactionSettings,
        AppRoute.IslandCalibration, AppRoute.Poker, AppRoute.AssistantOverlaySettings, AppRoute.AssistantSettings, AppRoute.Tools, AppRoute.WebToolsSettings,
        AppRoute.McpServers, AppRoute.Subagents, AppRoute.SystemEnhance, AppRoute.Permissions, AppRoute.ActionSafety,
        AppRoute.ActionTimeline, AppRoute.EvidenceStorage, AppRoute.LocalDiagnostics, AppRoute.Usage,
        AppRoute.DataBackup, AppRoute.SpeechSettings, AppRoute.SpeechRecognition, AppRoute.SpeechSynthesis,
        AppRoute.SpeechOss, AppRoute.DesktopSessions, AppRoute.DesktopSchedules, AppRoute.DesktopBridgeSettings,
        AppRoute.DesktopChat("crawl"), AppRoute.Terminal, AppRoute.CommonTasks, AppRoute.Tasks(), AppRoute.ScheduledTasks,
        AppRoute.ScheduledTaskEditor(), AppRoute.Skills, AppRoute.Memory, AppRoute.Characters, AppRoute.CharacterEditor(),
        AppRoute.CharacterPersona, AppRoute.ImageGenGallery, AppRoute.ImageGenSettings, AppRoute.LinuxEnvironment,
        AppRoute.SharedFolders, AppRoute.Workspace, AppRoute.Onboarding) +
        io.github.mangi.eta.ui.SettingsCategory.entries.filter { it.direct == null }.map { AppRoute.SettingsCategory(it.name) }

    private fun sweep(name: String, mode: AppearanceThemeMode, preset: AppearanceThemePreset, clicks: Boolean = false) {
        fun apply() = kotlinx.coroutines.runBlocking {
            AppearanceSettingsRepository.update { it.copy(themeMode = mode, themePreset = preset) }
        }
        apply()
        val out = StringBuilder()
        val crawlers = routes.map { PageCrawler(it) } +
            PageCrawler(AppRoute.Home, prepare = { it.tapControl("打开侧栏[Button]"); it.tapControl("设置[Button]") }) +
            PageCrawler(AppRoute.Home, prepare = { it.tapControl("打开侧栏[Button]"); it.tapControl("查看全部[Button]") })
        for (crawler in crawlers) {
            apply() // 点开外观页会换主题，每页开始前换回来
            runCatching { crawler.crawl(clicks = clicks) }.onFailure {
                out.appendLine("## ${crawler.name} 打不开：${it.toString().take(200)}"); runCatching { crawler.close() }
            }
            val lines = crawler.hig.report()
            out.appendLine("## ${crawler.name} · ${crawler.title} · ${lines.size} 条")
            lines.forEach { out.appendLine(it) }
        }
        PageCrawler.write("hig-$name", out.toString())
    }

    @Test fun classicLight() = sweep("classic-light", AppearanceThemeMode.LIGHT, AppearanceThemePreset.CLASSIC)
    @Test fun classicDark() = sweep("classic-dark", AppearanceThemeMode.DARK, AppearanceThemePreset.CLASSIC)
    @Test fun celadonLight() = sweep("celadon-light", AppearanceThemeMode.LIGHT, AppearanceThemePreset.CELADON)
    @Test fun tideLight() = sweep("tide-light", AppearanceThemeMode.LIGHT, AppearanceThemePreset.TIDE)
    @Test fun mulberryLight() = sweep("mulberry-light", AppearanceThemeMode.LIGHT, AppearanceThemePreset.MULBERRY)
    @Test fun mulberryDark() = sweep("mulberry-dark", AppearanceThemeMode.DARK, AppearanceThemePreset.MULBERRY)

    /** 深色边点边量：弹窗、菜单、说明面板要点开才量得到，只看页面的几套主题量不到它们。 */
    @Test fun classicDarkPopups() = sweep("classic-dark-popups", AppearanceThemeMode.DARK, AppearanceThemePreset.CLASSIC, clicks = true)
}
