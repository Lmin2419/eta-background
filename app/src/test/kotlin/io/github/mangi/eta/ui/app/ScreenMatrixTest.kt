package io.github.mangi.eta.ui.app

import android.app.Application
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Insets
import android.graphics.Paint
import android.view.DisplayCutout
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.browser.AgentBrowserSession
import io.github.mangi.eta.agent.roleplay.CharacterCardCodec
import io.github.mangi.eta.data.db.TestDatabaseRule
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.AppearanceThemeMode
import io.github.mangi.eta.data.model.McpServerSetting
import io.github.mangi.eta.data.model.ScheduledTask
import io.github.mangi.eta.data.repository.CharacterRepository
import io.github.mangi.eta.data.repository.CommunityCatalogRepository
import io.github.mangi.eta.data.repository.McpServerRepository
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.ScheduledTaskRepository
import io.github.mangi.eta.ui.SettingsCategory
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.flushMainLooperAfterTest
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.navigation.NewProviderType
import io.github.mangi.eta.ui.screens.browser.AgentBrowserScreen
import java.io.File
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * PANG_SCREEN_MATRIX=all for the full traversal, or a comma-separated set of route names.
 * PANG_SCREEN_SHARD=1/4 selects the first of four disjoint route sets for parallel runners.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w860dp-h1420dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenMatrixTest {
    @get:Rule val database = TestDatabaseRule()

    private data class Case(val width: Int, val height: Int, val dark: Boolean, val scale: Int, val locale: String) {
        val name = "${width}x$height-${if (dark) "dark" else "light"}-$scale-$locale"
        val landscape = width > height
        val hole = if (landscape) android.graphics.Rect(0, height / 2 - 12, 32, height / 2 + 12)
            else android.graphics.Rect(width / 2 - 12, 0, width / 2 + 12, 32)
        val areas = listOf(Rect(0f, 0f, width.toFloat(), 24f),
            Rect(0f, height - 20f, width.toFloat(), height.toFloat()),
            Rect(hole.left.toFloat(), hole.top.toFloat(), hole.right.toFloat(), hole.bottom.toFloat()))
        fun insets(): WindowInsets {
            val cutout = if (landscape) DisplayCutout(Insets.of(32, 0, 0, 0), hole, null, null, null)
                else DisplayCutout(Insets.of(0, 32, 0, 0), null, hole, null, null)
            return WindowInsets.Builder().setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 24, 0, 0))
                .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 20))
                .setVisible(WindowInsets.Type.systemBars(), true).setDisplayCutout(cutout).build()
        }
    }

    private val cases = buildList {
        for (dark in listOf(false, true)) for (locale in listOf("zh-CN", "zh-TW", "en-US")) {
            for ((width, portrait, landscape) in listOf(
                Triple(250, 428, 220), Triple(360, 780, 300), Triple(411, 896, 360),
                Triple(600, 960, 411), Triple(840, 1280, 600),
            )) for (height in listOf(portrait, landscape)) for (scale in listOf(100, 130, 200)) {
                add(Case(width, height, dark, scale, locale))
            }
        }
    }

    @Test fun shortWindowsKeepUnpairedSettingsAndEditActionsOutsideTheSystemBars() {
        PageCrawler.initEnvironment()
        val folder = File("build/reports/short-windows").apply { mkdirs() }
        val samples = listOf(Case(360, 300, false, 200, "zh-CN"), Case(250, 428, true, 200, "zh-TW"),
            Case(411, 360, true, 130, "en-US"))
        for (route in listOf(AppRoute.DesktopChat("inspect"), AppRoute.Memory)) {
            inspect(route, samples, File(folder, "${route.javaClass.simpleName}.tsv")) { _, sample, audit ->
                check(audit.readingOrder.isNotEmpty()) { "${sample.name} not loaded" }
                val unsafe = audit.issues.filter { it.fault == ScreenFault.SystemArea }
                check(unsafe.isEmpty()) { "$route ${sample.name} $unsafe" }
            }
        }
    }

    @Test fun largeTaskTabLabelsKeepTheirLastCharacter() {
        PageCrawler.initEnvironment()
        val folder = File("build/reports/short-windows").apply { mkdirs() }
        val samples = listOf(Case(250, 428, false, 200, "zh-CN"), Case(360, 300, true, 200, "zh-TW"),
            Case(600, 960, false, 200, "zh-CN"))
        inspect(AppRoute.Tasks(), samples, File(folder, "Tasks.tsv")) { _, sample, audit ->
            val labels = if (sample.locale == "zh-TW") listOf("進行中", "常用", "已完成") else listOf("进行中", "常用", "已完成")
            check(audit.readingOrder.containsAll(labels)) { "${sample.name} ${audit.readingOrder}" }
            val broken = audit.issues.filter { it.label in labels && it.fault in setOf(
                ScreenFault.Orphan, ScreenFault.Clipped, ScreenFault.TextOverlap, ScreenFault.SystemArea) }
            check(broken.isEmpty()) { "${sample.name} $broken" }
        }
    }

    @Test fun screens() {
        check(cases.distinct().size == 180)
        val selection = System.getenv("PANG_SCREEN_MATRIX")?.split(",")
        PageCrawler.initEnvironment()
        val requested = if (selection == null) mapOf(
            "Home" to AppRoute.Home, "Settings" to AppRoute.Settings, "Appearance" to AppRoute.AppearanceSettings)
            else pages().filterKeys { "all" in selection || it in selection }
        val pages = if (selection == null) requested else {
            val shard = System.getenv("PANG_SCREEN_SHARD")?.split("/")?.map(String::toInt) ?: listOf(1, 1)
            require(shard.size == 2 && shard[0] in 1..shard[1])
            requested.entries.filterIndexed { index, _ -> index % shard[1] == shard[0] - 1 }.associate { it.toPair() }
        }
        check(pages.isNotEmpty())
        val samples = if (selection == null) listOf(Case(360, 300, false, 100, "zh-CN"),
            Case(600, 960, false, 100, "zh-CN"), Case(411, 896, false, 100, "zh-CN"),
            Case(250, 428, false, 100, "zh-CN"), Case(600, 411, false, 100, "zh-CN"),
            Case(840, 600, false, 100, "zh-CN"), Case(250, 428, false, 200, "zh-CN")) else cases
        val dir = File("build/reports/screen-matrix").apply { mkdirs() }
        val failed = mutableListOf<String>()
        for ((name, route) in pages) {
            val start = System.nanoTime()
            try {
                inspect(route, samples, File(dir, "$name.tsv")) { panel, sample, audit ->
                    if (selection == null) {
                        for (issue in audit.issues) failed += "$name ${sample.name}: $issue"
                        if (route == AppRoute.Home) {
                            saveWithCutout(panel, sample, File(dir, "$name-${sample.name}.png"))
                        } else {
                            if (audit.readingOrder.isEmpty() || panel.nodes().any {
                                    it.config.getOrNull(SemanticsProperties.TestTag) == "home-composer"
                                }) failed += "Missing page or exposed Home on $name"
                        }
                    }
                }
                println("$name ${samples.size} screens in ${(System.nanoTime() - start) / 1_000_000} ms")
            } catch (failure: Exception) {
                failure.printStackTrace()
                failed += "$name $failure"
            }
        }
        check(failed.isEmpty()) { failed.joinToString("\n") }
    }

    private fun saveWithCutout(panel: Stage3TestPanel, sample: Case, file: File) {
        val bitmap = Bitmap.createBitmap(sample.width, sample.height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            panel.root().view.draw(canvas)
            canvas.drawRect(sample.hole, Paint())
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bitmap.recycle()
        }
    }

    private fun inspect(route: AppRoute, samples: List<Case>, report: File,
        checkScreen: (Stage3TestPanel, Case, ScreenAudit) -> Unit) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val state = mutableStateOf(samples.first())
        val panel = Stage3TestPanel(activity, blur = false) {
            val sample = state.value
            val window = LocalWindowInfo.current
            val info = remember(window, sample.width, sample.height) {
                object : WindowInfo by window {
                    override val containerSize = IntSize(sample.width, sample.height)
                    override val containerDpSize = DpSize(sample.width.dp, sample.height.dp)
                }
            }
            val config = remember(sample) {
                Configuration(activity.resources.configuration).apply {
                    setLocale(Locale.forLanguageTag(sample.locale))
                    screenWidthDp = sample.width
                    screenHeightDp = sample.height
                    smallestScreenWidthDp = minOf(screenWidthDp, screenHeightDp)
                    fontScale = sample.scale / 100f
                    orientation = if (sample.landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
                    uiMode = uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or
                        (if (sample.dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
                }
            }
            val resources = remember(config) { activity.createConfigurationContext(config).resources }
            Box(Modifier.requiredSize(sample.width.dp, sample.height.dp).clipToBounds()) {
                CompositionLocalProvider(LocalConfiguration provides config, LocalResources provides resources,
                    LocalDensity provides Density(1f, config.fontScale), LocalWindowInfo provides info) {
                    key(sample.dark) {
                        val theme = if (sample.dark) AppearanceThemeMode.DARK else AppearanceThemeMode.LIGHT
                        AgentAppTheme(AppearanceSettings(themeMode = theme, blurEnabled = false), true) {
                            // The Browser route immediately launches a separate Activity. Measure that
                            // Activity's actual page instead of the underlying home after the redirect.
                            if (route is AppRoute.Browser) AgentBrowserScreen(remember { AgentBrowserSession() }, {})
                            else AgentAppRoot(initialRoute = route)
                        }
                    }
                }
            }
        }
        try {
            panel.advance(6)
            check(panel.root().view.width >= samples.maxOf { it.width } && panel.root().view.height >= samples.maxOf { it.height })
            report.bufferedWriter().use { out ->
                var previous: Case? = null
                for (sample in samples) {
                    state.value = sample
                    if (previous?.hole != sample.hole) panel.root().view.dispatchApplyWindowInsets(sample.insets())
                    val themeChange = previous?.dark != sample.dark
                    panel.advance(if (themeChange || samples.size < cases.size) 35 else 3)
                    if (themeChange) {
                        val localized = activity.createConfigurationContext(Configuration(activity.resources.configuration).apply {
                            setLocale(Locale.forLanguageTag(sample.locale))
                        })
                        val loading = setOf(localized.getString(R.string.conversation_loading),
                            localized.getString(R.string.character_detail_loading))
                        val deadline = System.nanoTime() + 20_000_000_000L
                        while (true) {
                            val nodes = panel.nodes()
                            val editor = nodes.any { it.config.getOrNull(SemanticsProperties.TestTag) == "home-composer" }
                            val pending = nodes.any { node ->
                                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text in loading } ||
                                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it in loading }
                            }
                            if (!pending && (route != AppRoute.Home || editor)) break
                            check(System.nanoTime() < deadline) { "Page remained in the loading state" }
                            panel.advance(4)
                        }
                        panel.advance(6)
                    }
                    val audit = auditScreen(panel.root(), sample.dark, sample.areas, sample.width, sample.height)
                    checkScreen(panel, sample, audit)
                    out.appendLine("${sample.name}\tReading\t${audit.readingOrder.joinToString(" / ").singleLine()}")
                    for (issue in audit.issues) out.appendLine(
                        "${sample.name}\t${issue.fault}\t${issue.label.singleLine()}\t${issue.details.singleLine()}")
                    previous = sample
                }
            }
        } finally {
            panel.close()
            controller.pause().stop().destroy()
            flushMainLooperAfterTest()
        }
    }

    private fun String.singleLine() = replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

    private fun pages() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val character = CharacterRepository.create(CharacterCardCodec.create("观测员"))
        val server = McpServerRepository.add(McpServerSetting("inspect", "天气示例", "https://weather.invalid", enabled = false), "")
        val task = ScheduledTask("inspect", "整理每周笔记".repeat(12), "汇总本周的记录", enabled = false)
        ScheduledTaskRepository.saveTask(task)
        ProviderRepository.ensureBuiltInsMerged()
        val provider = ProviderRepository.allProviders().first()
        val catalog = CommunityCatalogRepository.loadLocal(app).providers.first()
        val routes = listOf(AppRoute.Home, AppRoute.Settings, AppRoute.AppearanceSettings, AppRoute.SettingsSearch,
            AppRoute.ModelProviders, AppRoute.CommunityCatalog, AppRoute.ModelPresets, AppRoute.ConversationTitleSettings,
            AppRoute.ContextCompactionSettings, AppRoute.IslandCalibration, AppRoute.Poker, AppRoute.AssistantOverlaySettings, AppRoute.AssistantSettings,
            AppRoute.Tools, AppRoute.WebToolsSettings, AppRoute.McpServers, AppRoute.Subagents, AppRoute.SystemEnhance,
            AppRoute.Permissions, AppRoute.ActionSafety, AppRoute.ActionTimeline, AppRoute.EvidenceStorage, AppRoute.LocalDiagnostics,
            AppRoute.Usage, AppRoute.DataBackup, AppRoute.SpeechSettings, AppRoute.SpeechRecognition, AppRoute.SpeechSynthesis,
            AppRoute.SpeechOss, AppRoute.DesktopSessions, AppRoute.DesktopSchedules, AppRoute.DesktopBridgeSettings,
            AppRoute.DesktopChat("inspect"), AppRoute.Terminal, AppRoute.CommonTasks, AppRoute.Tasks(), AppRoute.ScheduledTasks,
            AppRoute.ScheduledTaskEditor(), AppRoute.Skills, AppRoute.Memory, AppRoute.Characters, AppRoute.CharacterEditor(),
            AppRoute.CharacterPersona, AppRoute.ImageGenGallery, AppRoute.ImageGenSettings, AppRoute.LinuxEnvironment,
            AppRoute.SharedFolders, AppRoute.Workspace, AppRoute.Onboarding, AppRoute.Browser(), AppRoute.LinuxFiles("debian"),
            AppRoute.McpServerCalls, AppRoute.McpServerHost, AppRoute.ArtifactLibrary(), AppRoute.CharacterDetail(character.id),
            AppRoute.CharacterMemory(character.id), AppRoute.ScheduledTaskDetail(task.id), AppRoute.McpServerDetail(server.id),
            AppRoute.ModelProviderDetail(provider.id), AppRoute.CommunityCatalogProvider(catalog.id))
        routes.associateBy { it.javaClass.simpleName } +
            SettingsCategory.entries.filter { it.direct == null }.associate { "Settings-${it.name}" to AppRoute.SettingsCategory(it.name) } +
            NewProviderType.entries.associate { "ModelProvider-${it.name}" to AppRoute.ModelProviderNew(it) }
    }
}
