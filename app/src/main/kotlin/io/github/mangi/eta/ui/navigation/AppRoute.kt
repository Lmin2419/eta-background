package io.github.mangi.eta.ui.navigation

import kotlinx.serialization.Serializable
import io.github.mangi.eta.agent.browser.BrowserSessionRegistry
import top.yukonga.miuix.kmp.nav.core.NavKey

@Serializable
sealed interface AppRoute : NavKey {
    @Serializable
    data object Home : AppRoute

    @Serializable
    data class Browser(val sessionKey: String = BrowserSessionRegistry.MANUAL_SESSION_KEY) : AppRoute

    @Serializable
    data object Terminal : AppRoute

    @Serializable
    data object Tools : AppRoute

    @Serializable
    data object WebToolsSettings : AppRoute

    @Serializable
    data object ImageGenSettings : AppRoute

    @Serializable
    data object ImageGenGallery : AppRoute

    @Serializable
    data class ArtifactLibrary(val initialQuery: String = "", val initialEntryId: String? = null) : AppRoute

    @Serializable
    data object Skills : AppRoute

    @Serializable
    data object CommonTasks : AppRoute

    @Serializable
    data class Tasks(val tab: Int = -1) : AppRoute

    @Serializable
    data object ScheduledTasks : AppRoute

    @Serializable
    data class ScheduledTaskDetail(val taskId: String) : AppRoute

    @Serializable
    data class ScheduledTaskEditor(
        val taskId: String? = null,
        val presetId: String? = null,
        /** 17.3「每天再做」：新建时预填的任务内容。 */
        val prompt: String? = null,
    ) : AppRoute

    @Serializable
    data object Subagents : AppRoute

    @Serializable
    data object ConversationTitleSettings : AppRoute
    @Serializable
    data object ModelPresets : AppRoute

    @Serializable
    data object ContextCompactionSettings : AppRoute

    @Serializable
    data object AssistantOverlaySettings : AppRoute

    @Serializable
    data object Characters : AppRoute

    @Serializable
    data class CharacterDetail(val characterId: String) : AppRoute

    @Serializable
    data class CharacterEditor(val characterId: String? = null) : AppRoute

    @Serializable
    data object CharacterPersona : AppRoute

    @Serializable
    data class CharacterMemory(val characterId: String) : AppRoute

    @Serializable
    data object Permissions : AppRoute

    @Serializable
    data object SystemEnhance : AppRoute

    @Serializable
    data object Settings : AppRoute

    /** 32 号：设置的二级页；[key] 是 `SettingsCategory` 的名字。 */
    @Serializable
    data class SettingsCategory(val key: String) : AppRoute

    /** 16.4：设置搜索（主页「我」里进入）。 */
    @Serializable
    data object SettingsSearch : AppRoute

    /** 17.2 放心交给 AI：关键动作先问、AI 不碰的应用。 */
    @Serializable
    data object ActionSafety : AppRoute

    /** 17.3 用量（按天、按模型、提醒线）。 */
    @Serializable
    data object Usage : AppRoute

    /** 17.2 AI 操作记录。 */
    @Serializable
    data object ActionTimeline : AppRoute

    /** 17.1 上手引导（四步）。 */
    @Serializable
    data object Onboarding : AppRoute

    @Serializable
    data object AssistantSettings : AppRoute

    @Serializable
    data object AppearanceSettings : AppRoute

    /** 校正摄像头位置（灵动岛，2026122206）。 */
    @Serializable
    data object IslandCalibration : AppRoute

    @Serializable
    data object Poker : AppRoute

    @Serializable
    data object EvidenceStorage : AppRoute

    @Serializable
    data object LocalDiagnostics : AppRoute

    @Serializable
    data object SpeechSettings : AppRoute

    @Serializable
    data object SpeechRecognition : AppRoute

    @Serializable
    data object SpeechSynthesis : AppRoute

    @Serializable
    data object SpeechOss : AppRoute

    @Serializable
    data object DataBackup : AppRoute

    @Serializable
    data object Memory : AppRoute

    @Serializable
    data object LinuxEnvironment : AppRoute

    @Serializable
    data object SharedFolders : AppRoute

    @Serializable
    data object Workspace : AppRoute

    @Serializable
    data class LinuxFiles(val distribution: String) : AppRoute

    @Serializable
    data object ModelProviders : AppRoute

    @Serializable
    data object CommunityCatalog : AppRoute

    @Serializable
    data class CommunityCatalogProvider(val catalogId: String) : AppRoute

    @Serializable
    data object McpServers : AppRoute

    @Serializable
    data class McpServerDetail(val serverId: String) : AppRoute

    @Serializable
    data object McpServerHost : AppRoute

    @Serializable
    data object McpServerCalls : AppRoute

    @Serializable
    data class ModelProviderDetail(val providerId: String) : AppRoute

    @Serializable
    data class ModelProviderNew(val providerType: NewProviderType = NewProviderType.Custom) : AppRoute

    /** 电脑端 DeepSeek Harness 会话列表（经 dsh-bridge 同步）。 */
    @Serializable
    data object DesktopSessions : AppRoute

    /** [parentId] 非空时打开的是该主会话下的子代理对话，[mode] 为 one-shot / continuable。 */
    @Serializable
    data class DesktopChat(val sessionId: String, val parentId: String? = null, val mode: String? = null) : AppRoute

    @Serializable
    data object DesktopBridgeSettings : AppRoute

    /** 电脑上的定时任务（插件 1.0.0）。 */
    @Serializable
    data object DesktopSchedules : AppRoute
}

@Serializable
enum class NewProviderType { Custom, OpenAiCompatible, Anthropic, Gemini }

/** 呈现方式（etax/design/05 §4）：沉浸内容整页，设置类在对话上方的玻璃窗口里打开。 */
enum class AppRoutePresentation { Page, Window }

val AppRoute.presentation: AppRoutePresentation
    get() = when (this) {
        is AppRoute.Home, is AppRoute.Browser, is AppRoute.Terminal, is AppRoute.Workspace,
        is AppRoute.LinuxFiles, is AppRoute.CharacterDetail, is AppRoute.CharacterEditor,
        is AppRoute.DesktopChat, is AppRoute.ArtifactLibrary -> AppRoutePresentation.Page
        else -> AppRoutePresentation.Window
    }
