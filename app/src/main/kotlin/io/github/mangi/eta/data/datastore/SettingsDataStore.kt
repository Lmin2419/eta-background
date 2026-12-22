package io.github.mangi.eta.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.mangi.eta.data.model.AppearanceAccentColor
import io.github.mangi.eta.data.model.AppearancePaletteStyle
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.AppearanceThemeMode
import io.github.mangi.eta.data.model.AppearanceTopBarBlurStyle
import io.github.mangi.eta.data.model.AssistantOverlaySettings
import io.github.mangi.eta.data.model.ConversationTitleSettings
import io.github.mangi.eta.data.model.ImageGenSettings
import io.github.mangi.eta.data.model.SpeechSettings
import io.github.mangi.eta.data.model.SubagentSettings
import io.github.mangi.eta.data.model.WebToolsSettings
import kotlinx.serialization.json.Json
import io.github.mangi.eta.data.model.Settings
import io.github.mangi.eta.data.model.StartupConversationMode
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

internal object SettingsDataStore {
    private val SPEECH_SETTINGS = stringPreferencesKey("speech_settings_v1")
    private val WEB_TOOLS_SETTINGS = stringPreferencesKey("web_tools_settings_v1")
    private val IMAGE_GEN_SETTINGS = stringPreferencesKey("image_gen_settings_v1")
    private val SUBAGENT_SETTINGS = stringPreferencesKey("subagent_settings_v1")
    private val CONVERSATION_TITLE_SETTINGS = stringPreferencesKey("conversation_title_settings_v1")
    private val CONTEXT_COMPACTION_SETTINGS = stringPreferencesKey("context_compaction_settings_v1")
    private val ASSISTANT_OVERLAY_SETTINGS = stringPreferencesKey("assistant_overlay_settings_v1")
    private val MODEL_PRESETS = stringPreferencesKey("model_presets_v1")
    private val speechJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    fun speechSettingsFlow(): Flow<SpeechSettings> {
        ensureInitialized()
        return dataStore.data.map { prefs ->
            prefs[SPEECH_SETTINGS]?.let { speechJson.decodeFromString<SpeechSettings>(it) }
                ?: SpeechSettings()
        }
    }

    suspend fun speechSettings() = speechSettingsFlow().first()

    suspend fun setSpeechSettings(settings: SpeechSettings) {
        ensureInitialized()
        write { it[SPEECH_SETTINGS] = speechJson.encodeToString(settings) }
    }

    fun webToolsSettingsFlow(): Flow<WebToolsSettings> {
        ensureInitialized()
        return dataStore.data
            .catch { cause ->
                if (cause is IOException) emit(emptyPreferences()) else throw cause
            }
            .map { prefs ->
                prefs[WEB_TOOLS_SETTINGS]?.let { raw ->
                    runCatching { speechJson.decodeFromString<WebToolsSettings>(raw) }.getOrNull()
                } ?: WebToolsSettings()
            }
    }

    suspend fun webToolsSettings(): WebToolsSettings = webToolsSettingsFlow().first()

    suspend fun setWebToolsSettings(settings: WebToolsSettings) {
        ensureInitialized()
        write { it[WEB_TOOLS_SETTINGS] = speechJson.encodeToString(settings) }
    }

    fun imageGenSettingsFlow(): Flow<ImageGenSettings> {
        ensureInitialized()
        return dataStore.data
            .catch { cause ->
                if (cause is IOException) emit(emptyPreferences()) else throw cause
            }
            .map { prefs ->
                prefs[IMAGE_GEN_SETTINGS]?.let { raw ->
                    runCatching { speechJson.decodeFromString<ImageGenSettings>(raw) }.getOrNull()
                } ?: ImageGenSettings()
            }
    }

    suspend fun imageGenSettings(): ImageGenSettings = imageGenSettingsFlow().first()

    suspend fun setImageGenSettings(settings: ImageGenSettings) {
        ensureInitialized()
        write { it[IMAGE_GEN_SETTINGS] = speechJson.encodeToString(settings) }
    }

    fun subagentSettingsFlow(): Flow<SubagentSettings> {
        ensureInitialized()
        return dataStore.data
            .catch { cause ->
                if (cause is IOException) emit(emptyPreferences()) else throw cause
            }
            .map { prefs ->
                prefs[SUBAGENT_SETTINGS]?.let { raw ->
                    runCatching { speechJson.decodeFromString<SubagentSettings>(raw) }.getOrNull()
                } ?: SubagentSettings()
            }
    }

    suspend fun subagentSettings(): SubagentSettings = subagentSettingsFlow().first()

    suspend fun setSubagentSettings(settings: SubagentSettings) {
        ensureInitialized()
        write { it[SUBAGENT_SETTINGS] = speechJson.encodeToString(settings) }
    }

    suspend fun updateSubagentSettings(transform: (SubagentSettings) -> SubagentSettings) {
        ensureInitialized()
        write { preferences ->
            val current = preferences[SUBAGENT_SETTINGS]?.let { raw ->
                speechJson.decodeFromString<SubagentSettings>(raw)
            } ?: SubagentSettings()
            preferences[SUBAGENT_SETTINGS] = speechJson.encodeToString(transform(current))
        }
    }

    /** 模型预设的原始 JSON（解析在 ModelPresetRepository，09 第三期 3.1）。 */
    fun modelPresetsRawFlow(): Flow<String?> {
        ensureInitialized()
        return dataStore.data
            .catch { cause -> if (cause is IOException) emit(emptyPreferences()) else throw cause }
            .map { prefs -> prefs[MODEL_PRESETS] }
    }

    suspend fun setModelPresetsRaw(raw: String) {
        ensureInitialized()
        write { it[MODEL_PRESETS] = raw }
    }

    fun conversationTitleSettingsFlow(): Flow<ConversationTitleSettings> {
        ensureInitialized()
        return dataStore.data
            .catch { cause ->
                if (cause is IOException) emit(emptyPreferences()) else throw cause
            }
            .map { prefs ->
                prefs[CONVERSATION_TITLE_SETTINGS]?.let { raw ->
                    runCatching { speechJson.decodeFromString<ConversationTitleSettings>(raw) }.getOrNull()
                } ?: ConversationTitleSettings()
            }
    }

    suspend fun conversationTitleSettings(): ConversationTitleSettings = conversationTitleSettingsFlow().first()

    suspend fun setConversationTitleSettings(settings: ConversationTitleSettings) {
        ensureInitialized()
        write { it[CONVERSATION_TITLE_SETTINGS] = speechJson.encodeToString(settings) }
    }

    fun contextCompactionSettingsFlow(): Flow<io.github.mangi.eta.data.model.ContextCompactionSettings> {
        ensureInitialized()
        return dataStore.data
            .catch { cause ->
                if (cause is IOException) emit(emptyPreferences()) else throw cause
            }
            .map { prefs ->
                prefs[CONTEXT_COMPACTION_SETTINGS]?.let { raw ->
                    runCatching { speechJson.decodeFromString<io.github.mangi.eta.data.model.ContextCompactionSettings>(raw) }.getOrNull()
                }?.normalized() ?: io.github.mangi.eta.data.model.ContextCompactionSettings()
            }
    }

    suspend fun contextCompactionSettings(): io.github.mangi.eta.data.model.ContextCompactionSettings =
        contextCompactionSettingsFlow().first()

    suspend fun setContextCompactionSettings(settings: io.github.mangi.eta.data.model.ContextCompactionSettings) {
        ensureInitialized()
        write { it[CONTEXT_COMPACTION_SETTINGS] = speechJson.encodeToString(settings.normalized()) }
    }

    fun assistantOverlaySettingsFlow(): Flow<AssistantOverlaySettings> {
        ensureInitialized()
        return dataStore.data
            .catch { cause ->
                if (cause is IOException) emit(emptyPreferences()) else throw cause
            }
            .map { prefs ->
                prefs[ASSISTANT_OVERLAY_SETTINGS]?.let { raw ->
                    runCatching { speechJson.decodeFromString<AssistantOverlaySettings>(raw) }.getOrNull()
                } ?: AssistantOverlaySettings()
            }
    }

    suspend fun assistantOverlaySettings(): AssistantOverlaySettings = assistantOverlaySettingsFlow().first()

    suspend fun setAssistantOverlaySettings(settings: AssistantOverlaySettings) {
        ensureInitialized()
        write { it[ASSISTANT_OVERLAY_SETTINGS] = speechJson.encodeToString(settings) }
    }

    private const val STORE_NAME = "eta_settings"

    private val SELECTED_PROVIDER_ID = stringPreferencesKey("selected_provider_id")
    private val SELECTED_MODEL_ID = stringPreferencesKey("selected_model_id")
    private val OFFICIAL_MODEL_CATALOG_REVISION = intPreferencesKey("official_model_catalog_revision")
    private val MEMORY_ENABLED = booleanPreferencesKey("memory_enabled")
    private val STARTUP_CONVERSATION_MODE = stringPreferencesKey("startup_conversation_mode")
    private val LINUX_DISTRIBUTION = stringPreferencesKey("linux_distribution")
    private val APPEARANCE_THEME_MODE = stringPreferencesKey("appearance_theme_mode")
    private val APPEARANCE_MONET_ENABLED = booleanPreferencesKey("appearance_monet_enabled")
    private val APPEARANCE_PALETTE_STYLE = stringPreferencesKey("appearance_palette_style")
    private val APPEARANCE_THEME_PRESET = stringPreferencesKey("appearance_theme_preset")
    private val APPEARANCE_ACCENT_COLOR = stringPreferencesKey("appearance_accent_color")
    private val APPEARANCE_CUSTOM_ACCENT = longPreferencesKey("appearance_custom_accent_argb")
    private val APPEARANCE_GLOW_PALETTE = stringPreferencesKey("appearance_glow_palette")
    private val APPEARANCE_PURE_BLACK_ENABLED = booleanPreferencesKey("appearance_pure_black_enabled")
    private val APPEARANCE_BLUR_ENABLED = booleanPreferencesKey("appearance_blur_enabled")
    private val APPEARANCE_RUNTIME_GLOW_ENABLED = booleanPreferencesKey("appearance_runtime_glow_enabled")
    private val APPEARANCE_RUNTIME_GLOW_INTENSITY = stringPreferencesKey("appearance_runtime_glow_intensity")
    private val APPEARANCE_RUNTIME_GLOW_STYLE = stringPreferencesKey("appearance_runtime_glow_style")
    private val APPEARANCE_RUNTIME_GLOW_MARK = stringPreferencesKey("appearance_runtime_glow_mark")
    private val APPEARANCE_RUNTIME_GLOW_SHAPE = stringPreferencesKey("appearance_runtime_glow_shape")
    private val APPEARANCE_CAMERA_RING_X = floatPreferencesKey("appearance_camera_ring_offset_x_dp")
    private val APPEARANCE_CAMERA_RING_Y = floatPreferencesKey("appearance_camera_ring_offset_y_dp")
    private val APPEARANCE_CAMERA_RING_WIDTH = floatPreferencesKey("appearance_camera_ring_width_dp")
    private val APPEARANCE_CAMERA_RING_HEIGHT = floatPreferencesKey("appearance_camera_ring_height_dp")
    private val APPEARANCE_TASK_COMPLETION_ALERTS_ENABLED = booleanPreferencesKey("appearance_task_completion_alerts_enabled")
    private val AGENT_COMPLETION_REVIEW_ENABLED = booleanPreferencesKey("agent_completion_review_enabled")
    // 2026122202 起默认开。外观设置每次整份写回，旧键里的 false 多半不是用户关的，换一个键重新算默认。
    private val AGENT_LIGHT_GUI_ROUND_EFFORT = booleanPreferencesKey("agent_light_gui_round_effort_v2")
    private val AGENT_FAST_STEP_RECORDING = booleanPreferencesKey("agent_fast_step_recording")
    private val AGENT_FAST_ROUTE_LANE = booleanPreferencesKey("agent_fast_route_lane")
    private val AGENT_FAST_LAYER_MODEL = stringPreferencesKey("agent_fast_layer_model")
    private val APPEARANCE_RENDER_DIAGNOSTICS = booleanPreferencesKey("appearance_render_diagnostics")
    private val APPEARANCE_TOP_BAR_BLUR_STYLE = stringPreferencesKey("appearance_top_bar_blur_style")
    private val APPEARANCE_CONTROL_MATERIAL = stringPreferencesKey("appearance_control_material")
    private val APPEARANCE_HIGH_REFRESH_RATE = stringPreferencesKey("appearance_high_refresh_rate")
    private val APPEARANCE_SWIPE_DISMISS_ENABLED =
        booleanPreferencesKey("appearance_swipe_dismiss_enabled")
    private val APPEARANCE_PREDICTIVE_BACK_ENABLED =
        booleanPreferencesKey("appearance_predictive_back_enabled")
    private val APPEARANCE_INTERFACE_SCALE = floatPreferencesKey("appearance_interface_scale")
    private val APPEARANCE_GLASS_STRENGTH = stringPreferencesKey("appearance_glass_strength")
    private val APPEARANCE_SHOW_TURN_STATS = booleanPreferencesKey("appearance_show_turn_stats")
    private val APPEARANCE_FOLD_PROCESS = booleanPreferencesKey("appearance_fold_finished_process")
    private const val SELECTED_MODEL_BY_PROVIDER_PREFIX = "selected_model_id_by_provider."

    private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = STORE_NAME)

    @Volatile
    private lateinit var dataStore: DataStore<Preferences>

    @Volatile
    private var cachedSettings: Settings? = null

    fun init(context: Context) {
        if (!::dataStore.isInitialized) {
            dataStore = context.applicationContext.dataStore
        }
    }

    fun cachedSettingsOrNull(): Settings? = cachedSettings

    fun settingsFlow(): Flow<Settings> {
        ensureInitialized()
        return dataStore.data
            .catch { cause ->
                if (cause is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw cause
                }
            }
            .map { preferences -> preferences.toSettings().also { cachedSettings = it } }
    }

    suspend fun settings(): Settings = settingsFlow().first()

    suspend fun officialModelCatalogRevision(): Int {
        ensureInitialized()
        return dataStore.data.first()[OFFICIAL_MODEL_CATALOG_REVISION] ?: 0
    }

    suspend fun setOfficialModelCatalogRevision(revision: Int) {
        ensureInitialized()
        write { preferences ->
            preferences[OFFICIAL_MODEL_CATALOG_REVISION] = revision
        }
    }

    suspend fun updateSettings(transform: (Settings) -> Settings) {
        ensureInitialized()
        write { prefs ->
            val current = prefs.toSettings()
            val updated = transform(current)
            prefs.putOrRemove(SELECTED_PROVIDER_ID, updated.selectedProviderId)
            prefs.putOrRemove(SELECTED_MODEL_ID, updated.selectedModelId)
            prefs[MEMORY_ENABLED] = updated.memoryEnabled
            prefs[STARTUP_CONVERSATION_MODE] = updated.startupConversationMode.persistedValue
            prefs.putAppearance(updated.appearance.normalized())
        }
    }

    fun selectedProviderIdFlow(): Flow<String?> =
        settingsFlow().map { it.selectedProviderId }

    fun selectedModelIdFlow(): Flow<String?> =
        settingsFlow().map { it.selectedModelId }

    suspend fun selectedModelIdForProvider(providerId: String): String? {
        ensureInitialized()
        return dataStore.data
            .catch { cause ->
                if (cause is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw cause
                }
            }
            .map { prefs -> prefs[selectedModelByProviderKey(providerId)] }
            .first()
    }

    fun memoryEnabledFlow(): Flow<Boolean> =
        settingsFlow().map { it.memoryEnabled }

    fun startupConversationModeFlow(): Flow<StartupConversationMode> =
        settingsFlow().map { it.startupConversationMode }

    fun linuxDistributionFlow(): Flow<String?> {
        ensureInitialized()
        return dataStore.data
            .catch { cause ->
                if (cause is IOException) emit(emptyPreferences()) else throw cause
            }
            .map { preferences -> preferences[LINUX_DISTRIBUTION] }
    }

    fun linuxBackendFlow(distribution: String): Flow<String?> {
        ensureInitialized()
        return dataStore.data.catch { cause ->
            if (cause is IOException) emit(emptyPreferences()) else throw cause
        }.map { it[stringPreferencesKey("linux_backend.$distribution")] }
    }

    suspend fun setLinuxBackend(distribution: String, backend: String?) {
        ensureInitialized()
        write { preferences ->
            val key = stringPreferencesKey("linux_backend.$distribution")
            if (backend == null) preferences.remove(key) else preferences[key] = backend
        }
    }

    fun appearanceSettingsFlow(): Flow<AppearanceSettings> =
        settingsFlow().map { it.appearance }

    suspend fun setSelectedProviderId(id: String?) {
        updateSettings { it.copy(selectedProviderId = id) }
    }

    suspend fun setSelectedModelId(id: String?) {
        updateSettings { it.copy(selectedModelId = id) }
    }

    suspend fun setSelection(providerId: String?, modelId: String?) {
        ensureInitialized()
        write { prefs ->
            val previousProviderId = prefs[SELECTED_PROVIDER_ID]
            val previousModelId = prefs[SELECTED_MODEL_ID]
            if (previousProviderId != null && previousModelId != null) {
                prefs[selectedModelByProviderKey(previousProviderId)] = previousModelId
            }

            prefs.putOrRemove(SELECTED_PROVIDER_ID, providerId)
            prefs.putOrRemove(SELECTED_MODEL_ID, modelId)
            if (providerId != null && modelId != null) {
                prefs[selectedModelByProviderKey(providerId)] = modelId
            }
        }
    }

    suspend fun clearSelectedModelIdForProvider(providerId: String) {
        ensureInitialized()
        write { prefs ->
            prefs.remove(selectedModelByProviderKey(providerId))
        }
    }

    suspend fun setMemoryEnabled(enabled: Boolean) {
        updateSettings { it.copy(memoryEnabled = enabled) }
    }

    suspend fun setStartupConversationMode(mode: StartupConversationMode) {
        updateSettings { it.copy(startupConversationMode = mode) }
    }

    suspend fun setLinuxDistribution(value: String?) {
        ensureInitialized()
        write { preferences -> preferences.putOrRemove(LINUX_DISTRIBUTION, value) }
    }

    suspend fun setAppearanceSettings(settings: AppearanceSettings) {
        updateSettings { it.copy(appearance = settings.normalized()) }
    }

    suspend fun updateAppearanceSettings(transform: (AppearanceSettings) -> AppearanceSettings) {
        updateSettings { settings ->
            settings.copy(appearance = transform(settings.appearance).normalized())
        }
    }

    /**
     * 写入一律切到 IO 线程再交给 DataStore。DataStore 会回到「调用方的上下文」去跑 edit 的转换函数：界面里在主线程
     * 发起的保存，如果主线程一直排不上（页面已关、测试结束清掉了主线程消息），这次写入就永远完不成，DataStore 的
     * 写队列跟着卡死，之后所有读写都等不到（2026120402–04 CI 上 SettingsSearchTest、HubVoiceEntryTest 轮流超时）。
     * 转换函数都是纯的 copy / JSON 编码，放在 IO 线程上跑也少占主线程。
     */
    private suspend fun write(transform: suspend (MutablePreferences) -> Unit): Preferences =
        withContext(Dispatchers.IO) { dataStore.edit(transform) }

    private fun ensureInitialized() {
        check(::dataStore.isInitialized) {
            "SettingsDataStore.init(context) must be called in Application.onCreate()"
        }
    }

    private fun selectedModelByProviderKey(providerId: String): Preferences.Key<String> =
        stringPreferencesKey("$SELECTED_MODEL_BY_PROVIDER_PREFIX$providerId")

    private fun MutablePreferences.putOrRemove(key: Preferences.Key<String>, value: String?) {
        if (value.isNullOrBlank()) {
            remove(key)
        } else {
            this[key] = value
        }
    }

    private fun Preferences.toSettings(): Settings = Settings(
        selectedProviderId = this[SELECTED_PROVIDER_ID],
        selectedModelId = this[SELECTED_MODEL_ID],
        memoryEnabled = this[MEMORY_ENABLED] ?: true,
        startupConversationMode = StartupConversationMode.fromPersistedValue(this[STARTUP_CONVERSATION_MODE]),
        appearance = AppearanceSettings(
            themeMode = AppearanceThemeMode.fromPersistedValue(this[APPEARANCE_THEME_MODE]),
            monetEnabled = this[APPEARANCE_MONET_ENABLED] ?: false,
            paletteStyle = AppearancePaletteStyle.fromPersistedValue(this[APPEARANCE_PALETTE_STYLE]),
            // 30 号第 1 节：四套主题收成一套（2026121802）。以前选过留白、看板、手记的，一律按经典显示；存的值不动。
            themePreset = io.github.mangi.eta.data.model.AppearanceThemePreset.CLASSIC,
            accentColor = AppearanceAccentColor.fromPersistedValue(this[APPEARANCE_ACCENT_COLOR]),
            customAccentArgb = this[APPEARANCE_CUSTOM_ACCENT] ?: 0xFF3482FF,
            glowPalette = io.github.mangi.eta.data.model.AppearanceGlowPalette.fromPersistedValue(this[APPEARANCE_GLOW_PALETTE]),
            pureBlackEnabled = this[APPEARANCE_PURE_BLACK_ENABLED] ?: false,
            blurEnabled = this[APPEARANCE_BLUR_ENABLED] ?: true,
            runtimeGlowEnabled = this[APPEARANCE_RUNTIME_GLOW_ENABLED] ?: true,
            runtimeGlowIntensity = io.github.mangi.eta.data.model.AppearanceGlowIntensity.fromPersistedValue(this[APPEARANCE_RUNTIME_GLOW_INTENSITY]),
            runtimeGlowStyle = io.github.mangi.eta.data.model.AppearanceGlowStyle.fromPersistedValue(this[APPEARANCE_RUNTIME_GLOW_STYLE]),
            runtimeGlowBackgroundMark = io.github.mangi.eta.data.model.AppearanceGlowMark.fromPersistedValue(this[APPEARANCE_RUNTIME_GLOW_MARK]),
            runtimeGlowShape = io.github.mangi.eta.data.model.AppearanceGlowShape.fromPersistedValue(
                this[APPEARANCE_RUNTIME_GLOW_SHAPE], legacyMark = this[APPEARANCE_RUNTIME_GLOW_MARK],
            ),
            cameraRingOffsetXDp = this[APPEARANCE_CAMERA_RING_X] ?: 0f,
            cameraRingOffsetYDp = this[APPEARANCE_CAMERA_RING_Y] ?: 0f,
            cameraRingWidthDp = this[APPEARANCE_CAMERA_RING_WIDTH] ?: 0f,
            cameraRingHeightDp = this[APPEARANCE_CAMERA_RING_HEIGHT] ?: 0f,
            taskCompletionAlertsEnabled = this[APPEARANCE_TASK_COMPLETION_ALERTS_ENABLED] ?: true,
            completionReviewEnabled = this[AGENT_COMPLETION_REVIEW_ENABLED] ?: true,
            lightGuiRoundEffort = this[AGENT_LIGHT_GUI_ROUND_EFFORT] ?: true,
            fastStepRecording = this[AGENT_FAST_STEP_RECORDING] ?: false,
            fastLayerModel = this[AGENT_FAST_LAYER_MODEL].orEmpty(),
            fastRouteLane = this[AGENT_FAST_ROUTE_LANE] ?: false,
            topBarBlurStyle = AppearanceTopBarBlurStyle.fromPersistedValue(
                this[APPEARANCE_TOP_BAR_BLUR_STYLE],
            ),
            swipeDismissEnabled = this[APPEARANCE_SWIPE_DISMISS_ENABLED] ?: true,
            highRefreshRate = when (this[APPEARANCE_HIGH_REFRESH_RATE]) { "on" -> true; "off" -> false; else -> null },
            predictiveBackEnabled = this[APPEARANCE_PREDICTIVE_BACK_ENABLED] ?: true,
            interfaceScale = this[APPEARANCE_INTERFACE_SCALE] ?: 1f,
            glassStrength = io.github.mangi.eta.data.model.AppearanceGlassStrength.fromPersistedValue(this[APPEARANCE_GLASS_STRENGTH]),
            showTurnStats = this[APPEARANCE_SHOW_TURN_STATS] ?: true,
            foldFinishedProcess = this[APPEARANCE_FOLD_PROCESS] ?: true,
            renderDiagnosticsEnabled = this[APPEARANCE_RENDER_DIAGNOSTICS] ?: false,
        ).normalized(),
    )

    private fun MutablePreferences.putAppearance(settings: AppearanceSettings) {
        this[APPEARANCE_THEME_MODE] = settings.themeMode.persistedValue
        this[APPEARANCE_MONET_ENABLED] = settings.monetEnabled
        this[APPEARANCE_PALETTE_STYLE] = settings.paletteStyle.persistedValue
        this[APPEARANCE_THEME_PRESET] = settings.themePreset.key
        this[APPEARANCE_ACCENT_COLOR] = settings.accentColor.persistedValue
        this[APPEARANCE_CUSTOM_ACCENT] = settings.customAccentArgb
        this[APPEARANCE_GLOW_PALETTE] = settings.glowPalette.persistedValue
        this[APPEARANCE_PURE_BLACK_ENABLED] = settings.pureBlackEnabled
        this[APPEARANCE_BLUR_ENABLED] = settings.blurEnabled
        this[APPEARANCE_RUNTIME_GLOW_ENABLED] = settings.runtimeGlowEnabled
        this[APPEARANCE_RUNTIME_GLOW_INTENSITY] = settings.runtimeGlowIntensity.persistedValue
        this[APPEARANCE_RUNTIME_GLOW_STYLE] = settings.runtimeGlowStyle.persistedValue
        this[APPEARANCE_RUNTIME_GLOW_MARK] = settings.runtimeGlowBackgroundMark.persistedValue
        this[APPEARANCE_RUNTIME_GLOW_SHAPE] = settings.runtimeGlowShape.persistedValue
        this[APPEARANCE_CAMERA_RING_X] = settings.cameraRingOffsetXDp
        this[APPEARANCE_CAMERA_RING_Y] = settings.cameraRingOffsetYDp
        this[APPEARANCE_CAMERA_RING_WIDTH] = settings.cameraRingWidthDp
        this[APPEARANCE_CAMERA_RING_HEIGHT] = settings.cameraRingHeightDp
        this[APPEARANCE_TASK_COMPLETION_ALERTS_ENABLED] = settings.taskCompletionAlertsEnabled
        this[AGENT_COMPLETION_REVIEW_ENABLED] = settings.completionReviewEnabled
        this[AGENT_LIGHT_GUI_ROUND_EFFORT] = settings.lightGuiRoundEffort
        this[AGENT_FAST_STEP_RECORDING] = settings.fastStepRecording
        this[AGENT_FAST_LAYER_MODEL] = settings.fastLayerModel
        this[AGENT_FAST_ROUTE_LANE] = settings.fastRouteLane
        this[APPEARANCE_TOP_BAR_BLUR_STYLE] = settings.topBarBlurStyle.persistedValue
        // 2026111642 去掉了 COUI 17 磨砂：旧版本存下的「控件材质」顺手清掉。
        remove(APPEARANCE_CONTROL_MATERIAL)
        this[APPEARANCE_SWIPE_DISMISS_ENABLED] = settings.swipeDismissEnabled
        when (settings.highRefreshRate) {
            null -> remove(APPEARANCE_HIGH_REFRESH_RATE)
            else -> this[APPEARANCE_HIGH_REFRESH_RATE] = if (settings.highRefreshRate) "on" else "off"
        }
        this[APPEARANCE_PREDICTIVE_BACK_ENABLED] = settings.predictiveBackEnabled
        this[APPEARANCE_INTERFACE_SCALE] = settings.interfaceScale
        this[APPEARANCE_GLASS_STRENGTH] = settings.glassStrength.persistedValue
        this[APPEARANCE_SHOW_TURN_STATS] = settings.showTurnStats
        this[APPEARANCE_FOLD_PROCESS] = settings.foldFinishedProcess
        this[APPEARANCE_RENDER_DIAGNOSTICS] = settings.renderDiagnosticsEnabled
    }
}
