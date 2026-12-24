package io.github.mangi.eta.ui.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.browser.AgentBrowserSession
import io.github.mangi.eta.agent.remote.DesktopBridgeClient
import io.github.mangi.eta.agent.remote.DesktopSessionsState
import io.github.mangi.eta.ui.screens.desktop.DesktopSessionsContent
import io.github.mangi.eta.data.provider.BuiltinProviders
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.ui.components.*
import io.github.mangi.eta.ui.pages.providers.*
import io.github.mangi.eta.ui.screens.browser.AgentBrowserScreen
import io.github.mangi.eta.ui.screens.subagent.SubagentSettingsScreen
import io.github.mangi.eta.ui.screens.terminal.UserTerminalScreen
import io.github.mangi.eta.ui.screens.tools.AgentToolsScreen
import io.github.mangi.eta.ui.screens.mcp.McpServersScreen
import io.github.mangi.eta.ui.screens.enhance.SystemEnhanceScreen
import io.github.mangi.eta.ui.screens.permissions.PermissionHealthScreen
import io.github.mangi.eta.ui.preview.FakeAgentUiStates
import io.github.mangi.eta.ui.voice.SpeechSettingsScreen
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.*

/** Run the same fixtures against the merged parent and the candidate to produce paired images. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "b+zh+Hans-w398dp-h880dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsPages36Test {
    @get:Rule val database = io.github.mangi.eta.data.db.TestDatabaseRule()

    private val fixtureServer = "本地天气示例"

    @Before fun setup() {
        PageCrawler.initEnvironment()
        runBlocking {
            ProviderRepository.ensureBuiltInsMerged()
            check(io.github.mangi.eta.data.repository.McpServerRepository.servers().isEmpty())
            io.github.mangi.eta.data.repository.McpServerRepository.add(
                io.github.mangi.eta.data.model.McpServerSetting(
                    "settings36", fixtureServer, "https://weather.invalid", enabled = false,
                ),
            )
        }
    }

    @After fun tearDown() = flushMainLooperAfterTest()

    @Test fun regularAndDark() { render("light"); render("dark") }
    @Test fun largeText() = render("large")
    @Test @Config(qualifiers = "b+zh+Hans-w780dp-h880dp-mdpi")
    fun unfolded() = render("unfolded")
    @Test @Config(qualifiers = "b+zh+Hans-w320dp-h740dp-mdpi")
    fun narrow() = render("narrow")

    private fun render(mode: String) {
        val app = RuntimeEnvironment.getApplication() as Application
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var page by mutableStateOf("")
        val panel = Stage3TestPanel(host.get(), dark = mode == "dark", fontScale = if (mode == "large") 2f else 1f, blur = false) {
            DeviceModeScreens.SettingsProviders {
                key(page) {
                    when (page) {
                        "providers" -> ModelProviderListScreen(onNavigate = {}, onBack = {})
                        "endpoint" -> ModelProviderDetailScreen(providerId = BuiltinProviders.BAILIAN_ID, onBack = {})
                        "tools" -> AgentToolsScreen(remember { buildToolsState(app) }, {})
                        "terminal" -> {
                            val scope = rememberCoroutineScope()
                            val store = remember { UserTerminalStore(app, scope) }
                            DisposableEffect(store) { onDispose { store.close() } }
                            UserTerminalScreen(store, {})
                        }
                        "browser" -> AgentBrowserScreen(remember { AgentBrowserSession() }, {})
                        "subagent" -> SubagentSettingsScreen(onBack = {})
                        "mcp" -> McpServersScreen({}, {})
                        "voice" -> SpeechSettingsScreen({}, {})
                        "permissions" -> PermissionHealthScreen(FakeAgentUiStates.permissionHealth, {})
                        "enhance" -> SystemEnhanceScreen({})
                        "desktop" -> DesktopSessionsContent(false, DesktopBridgeClient.State.Idle, DesktopSessionsState(),
                            emptyList(), false, {}, {}, {}, {}, {})
                    }
                }
            }
        }
        try {
            val dir = File("build/reports/eta-stage3/pages5").apply { mkdirs() }
            val phase = if (System.getenv("ETA_COMPARE_BASE") == "true") "before" else "after"
            for (name in listOf("providers", "endpoint", "tools", "terminal", "browser", "subagent",
                "mcp", "voice", "permissions", "enhance", "desktop")) {
                page = name
                panel.advance(30)
                val domain = "dashscope.aliyuncs.com"
                fun endpointLoaded() = panel.nodes().any {
                    it.config.getOrNull(SemanticsProperties.EditableText)?.text?.contains(domain) == true
                }
                // The action only appears once at least two providers loaded. It remains in
                // the header even when double-sized text pushes the first card below the fold.
                fun providersLoaded() = panel.nodes().any {
                    app.getString(R.string.provider_i18n_reorder) in
                        it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                }
                fun hasText(label: String) = panel.nodes().any {
                    it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == label }
                }
                val ready: (() -> Boolean)? = when (name) {
                    "providers" -> ::providersLoaded
                    "endpoint" -> ::endpointLoaded
                    "subagent" -> ({ hasText(app.getString(R.string.subagent_default_reasoning)) })
                    "mcp" -> ({ hasText(fixtureServer) })
                    else -> null
                }
                if (ready != null) {
                    val deadline = System.nanoTime() + 8_000_000_000L
                    while (!ready() && System.nanoTime() < deadline) {
                        Thread.sleep(25)
                        panel.advance(4)
                    }
                    check(ready()) { "$name data not loaded on $mode" }
                    panel.advance(4)
                }
                if (name == "browser") check(panel.nodes().any {
                    app.getString(R.string.browser_search_or_address) in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                }) { "Browser address bar missing on $mode" }
                val image = panel.bitmap()
                panel.drawWithWindows(image)
                fun Bitmap.write(tag: String) = File(dir, "$name-$mode-$tag.png").outputStream().use {
                    check(compress(Bitmap.CompressFormat.PNG, 100, it))
                }
                image.write(phase)
                val baseline = File(dir, "$name-$mode-before.png")
                if (phase == "after" && baseline.exists()) {
                    val before = BitmapFactory.decodeFile(baseline.path)
                    require(before.width == image.width && before.height == image.height)
                    val pair = Bitmap.createBitmap(image.width * 2, image.height, Bitmap.Config.ARGB_8888)
                    Canvas(pair).apply {
                        drawBitmap(before, 0f, 0f, null)
                        drawBitmap(image, image.width.toFloat(), 0f, null)
                    }
                    pair.write("pair")
                    before.recycle()
                    pair.recycle()
                }
                image.recycle()
            }
        } finally { panel.close(); host.pause().stop().destroy() }
    }
}
