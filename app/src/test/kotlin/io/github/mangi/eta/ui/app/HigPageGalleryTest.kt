package io.github.mangi.eta.ui.app

import android.app.Application
import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import android.view.PixelCopy
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.AgentRuntimeWire
import io.github.mangi.eta.ui.app.hub.Onboarding
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.navigation.NewProviderType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

/** Render the registered destinations through their production navigation shell, using local fixture data. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HigPageGalleryTest {
    private fun capture(vararg routes: AppRoute) {
        val app = RuntimeEnvironment.getApplication()
        DeviceModeScreens.initEnvironment()
        io.github.mangi.eta.data.repository.McpServerRepository.init(app)
        io.github.mangi.eta.data.repository.AgentMemoryRepository.init(app)
        io.github.mangi.eta.data.repository.ScheduledTaskRepository.init(app)
        Shadows.shadowOf(app).declareActionUnbindable(AgentRuntimeWire.ACTION_BIND)
        app.getSharedPreferences("eta_hub", Context.MODE_PRIVATE).edit().putBoolean(Onboarding.PREF_SEEN, true).commit()
        for (route in routes) {
            val name = "page-" + route.javaClass.simpleName
            val loading = app.getString(R.string.conversation_loading)
            // 详情页先显示「正在读取…」再填内容：等它读完再截，否则截到的是空页。
            val stillLoading = setOf(loading, app.getString(R.string.character_detail_loading))
            // 标题和加载页可以同时出现，等当前路由独有的正文进入布局。
            val marker = when (route) {
                is AppRoute.CommunityCatalogProvider -> app.getString(R.string.catalog_i18n_provider_section)
                is AppRoute.McpServerDetail -> "本地天气示例"
                AppRoute.Settings -> app.getString(R.string.hub_me_default_model)
                AppRoute.SpeechRecognition -> app.getString(R.string.speech_recognition_enabled)
                AppRoute.SpeechSynthesis -> app.getString(R.string.speech_tts_service)
                AppRoute.WebToolsSettings -> app.getString(R.string.web_tools_search_service)
                else -> null
            }
            val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(20)
            val shot = DeviceModeScreens.capture(name, deviceMode = false, act = { panel ->
                fun destinationVisible(): Boolean {
                    val nodes = panel.nodes()
                    if (marker != null && nodes.none { node ->
                            node.boundsInRoot.width > 0f && node.boundsInRoot.height > 0f &&
                                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == marker }
                        }) return false
                    return nodes.any { node ->
                        node.boundsInRoot.width > 0f && node.config.getOrNull(SemanticsProperties.Heading) != null
                    } && nodes.none { node ->
                        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text in stillLoading }
                    }
                }
                while (!destinationVisible() && System.nanoTime() < deadline) {
                    panel.advance(3)
                    Thread.sleep(5)
                }
                assertTrue("$name remained on its launch placeholder", destinationVisible())
            }) { AgentAppRoot(initialRoute = route) }
            assertEquals(name, PixelCopy.SUCCESS, shot.result)
            // 空的搜索页只有标题（截图检查区上面）和浅灰提示字，墨迹算不到；标题已在上面按「有标题」查过。
            // 终端的空状态只有一行深色标签和灰色说明（2026121802 的新配色灰字更浅），门槛放低；它的标题已在上面查过。
            val minInk = if (route == AppRoute.Terminal) 20 else 40
            if (route !is AppRoute.SettingsSearch) assertTrue("$name did not render content (ink=${shot.ink})", shot.ink > minInk)
            shot.bitmap.recycle()
        }
    }
    @Test fun settingsCategories() = capture(*io.github.mangi.eta.ui.SettingsCategory.entries.filter { it.direct == null }.map { AppRoute.SettingsCategory(it.name) }.toTypedArray())
    @Test fun settingsAndModels() = capture(AppRoute.Settings, AppRoute.AppearanceSettings, AppRoute.SettingsSearch,
        AppRoute.ModelProviders, AppRoute.ModelProviderNew(NewProviderType.OpenAiCompatible),
        AppRoute.CommunityCatalog, AppRoute.ModelPresets, AppRoute.ConversationTitleSettings,
        AppRoute.ContextCompactionSettings, AppRoute.IslandCalibration, AppRoute.AssistantOverlaySettings, AppRoute.AssistantSettings)
    @Test fun detailsWithLocalContent() {
        val app = RuntimeEnvironment.getApplication()
        DeviceModeScreens.initEnvironment()
        io.github.mangi.eta.data.repository.CharacterRepository.initialize(app)
        io.github.mangi.eta.data.repository.McpServerRepository.init(app)
        io.github.mangi.eta.data.repository.ScheduledTaskRepository.init(app)
        io.github.mangi.eta.data.repository.ProviderRepository.init(app)
        val routes = kotlinx.coroutines.runBlocking {
            val role = io.github.mangi.eta.data.repository.CharacterRepository.create(
                io.github.mangi.eta.agent.roleplay.CharacterCardCodec.create("观测员"))
            val server = io.github.mangi.eta.data.repository.McpServerRepository.add(
                io.github.mangi.eta.data.model.McpServerSetting("gallery", "本地天气示例", "https://weather.invalid", enabled = false), "")
            val task = io.github.mangi.eta.data.model.ScheduledTask("gallery", "整理每周笔记", "汇总本周的记录", enabled = false)
            io.github.mangi.eta.data.repository.ScheduledTaskRepository.saveTask(task)
            io.github.mangi.eta.data.repository.ProviderRepository.ensureBuiltInsMerged()
            val provider = io.github.mangi.eta.data.repository.ProviderRepository.allProviders().first()
            val catalog = io.github.mangi.eta.data.repository.CommunityCatalogRepository.loadLocal(app).providers.first()
            arrayOf(AppRoute.CharacterDetail(role.id), AppRoute.CharacterMemory(role.id), AppRoute.ScheduledTaskDetail(task.id),
                AppRoute.McpServerDetail(server.id), AppRoute.ModelProviderDetail(provider.id), AppRoute.CommunityCatalogProvider(catalog.id))
        }
        capture(*routes)
    }

    @Test fun capabilities() = capture(AppRoute.Tools, AppRoute.WebToolsSettings, AppRoute.McpServers, AppRoute.Subagents,
        AppRoute.SystemEnhance, AppRoute.Permissions, AppRoute.ActionSafety, AppRoute.ActionTimeline,
        AppRoute.EvidenceStorage, AppRoute.LocalDiagnostics, AppRoute.Usage, AppRoute.DataBackup)
    @Test fun voiceAndDesktop() = capture(AppRoute.SpeechSettings, AppRoute.SpeechRecognition, AppRoute.SpeechSynthesis,
        AppRoute.SpeechOss, AppRoute.DesktopSessions, AppRoute.DesktopSchedules, AppRoute.DesktopBridgeSettings)
    @Test fun localWorkspacesAndBrowser() = capture(AppRoute.Terminal, AppRoute.LinuxFiles("debian"),
        AppRoute.CommonTasks, AppRoute.Browser())
    @Test fun filesAndPersonalization() = capture(AppRoute.Tasks(), AppRoute.ScheduledTasks, AppRoute.ScheduledTaskEditor(),
        AppRoute.Skills, AppRoute.Memory, AppRoute.Characters, AppRoute.CharacterEditor(), AppRoute.CharacterPersona,
        AppRoute.ImageGenGallery, AppRoute.ImageGenSettings, AppRoute.LinuxEnvironment, AppRoute.SharedFolders,
        AppRoute.Workspace, AppRoute.Onboarding)
}
