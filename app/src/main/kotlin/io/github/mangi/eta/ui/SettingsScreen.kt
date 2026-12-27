package io.github.mangi.eta.ui

import io.github.mangi.eta.ui.app.HarmonySettings
import io.github.mangi.eta.ui.components.labelRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import io.github.mangi.eta.ui.app.hub.HomeTouchTargets
import io.github.mangi.eta.ui.app.hub.SettingsModelHeaderKey
import io.github.mangi.eta.ui.app.hub.homeTouchHeight

import io.github.mangi.eta.ui.components.EtaSymbols

import io.github.mangi.eta.ui.components.EtaOverlayDropdownPreference
import io.github.mangi.eta.ui.model.AgentModelPickerProjector
import io.github.mangi.eta.data.model.enabledModel
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.model.StartupConversationMode
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.components.EtaListGroup
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.model.PermissionHealthUiState
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.components.StatusSuccess
import android.os.Build
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.rememberPhoneSystem
import io.github.mangi.eta.ui.components.PhoneSystemPicker
import io.github.mangi.eta.ui.screens.settings.ThemePresetPreference
import io.github.mangi.eta.data.repository.ImageGenSettingsRepository
import io.github.mangi.eta.data.model.ImageGenSettings
import io.github.mangi.eta.agent.accessibility.AccessibilityProtectionClient
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import io.github.mangi.eta.agent.runtime.AgentExecutionService
import io.github.mangi.eta.agent.voice.AssistantControlClient
import io.github.mangi.eta.agent.voice.AssistantRoleHelper
import io.github.mangi.eta.core.ModuleConfig
import io.github.mangi.eta.agent.voice.DefaultAssistantOwner
import io.github.mangi.eta.agent.voice.AssistantRoleStatus
import io.github.mangi.eta.agent.runtime.RuntimeDiagnostics
import io.github.mangi.eta.config.KeepScreenOnMode
import io.github.mangi.eta.config.PowerAssistantTarget
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.data.update.AppLatestRelease
import io.github.mangi.eta.data.update.AppUpdateChecker
import io.github.mangi.eta.ui.app.EnhancementSettingsHistory
import io.github.mangi.eta.ui.app.rememberDeviceCapabilities
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaDropdownPreference
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.EtaSwitchPreference
import io.github.mangi.eta.ui.components.EtaWindowDialog
import io.github.mangi.eta.ui.components.LanguagePreference
import io.github.mangi.eta.ui.components.MiuixDialogActions
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.screens.imagegen.shortName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 模块配置界面。
 *
 * 开关默认值由 [Prefs.Keys.BOOLEAN_DEFAULTS] 统一定义。Eta Runtime 自己消费的开关写入
 * App 本地配置；仅 Hook 消费的开关通过 RemotePreferences 提交到 LSPosed。
 */
@Composable
internal fun SettingsScreen(
    context: Context,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
    permissionHealthState: PermissionHealthUiState = PermissionHealthUiState(emptyList()),
    /** 30 号：「我」页取消后搬来的默认模型卡，放在搜索框下面；搜索时不显示。 */
    home: Map<String, @Composable () -> Unit> = emptyMap(),
    /** 分类下面的几行入口（用量、底部导航、上手引导）；搜索时不显示。 */
    footer: Map<String, @Composable () -> Unit> = emptyMap(),
) {
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val field = mapOf<String, @Composable () -> Unit>("settings-search" to {
        io.github.mangi.eta.ui.components.EtaSearchField(query, { query = it }, stringResource(R.string.hig_settings_search),
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp).heightIn(min = homeTouchHeight(44.dp)))
    }) + (if (query.isBlank()) home else emptyMap())
    androidx.activity.compose.BackHandler(query.isNotBlank()) { query = "" }
    HomeTouchTargets {
        SettingsPageContent(context, onNavigate, onBack, permissionHealthState,
            searchQuery = query.takeIf { it.isNotBlank() }, onClearSearch = { query = "" }, header = field, footer = footer)
    }
}

/** 设置的二级页（32 号方案第 2 节）：一个分类里的所有设置行，分成几个小组。 */
@Composable
internal fun SettingsCategoryScreen(context: Context, category: SettingsCategory, onNavigate: (AppRoute) -> Unit, onBack: () -> Unit) {
    SettingsPageContent(context, onNavigate, onBack, category = category)
}

@Composable
internal fun AssistantSettingsScreen(context: Context, onNavigate: (AppRoute) -> Unit, onBack: () -> Unit) {
    SettingsPageContent(context, onNavigate, onBack, assistantDetails = true)
}

@Composable
internal fun SettingsPageContent(
    context: Context,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
    permissionHealthState: PermissionHealthUiState = PermissionHealthUiState(emptyList()),
    assistantDetails: Boolean = false,
    focusSection: String? = null,
    onFocused: () -> Unit = {},
    searchQuery: String? = null,
    onClearSearch: () -> Unit = onBack,
    settingsList: LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    header: Map<String, @Composable () -> Unit> = emptyMap(),
    hubList: (@Composable (LazyListState, LazyListScope.() -> Unit, Boolean) -> Unit)? = null,
    /** Global search only shows the old settings-empty view after all sources are known empty. */
    allowSearchEmptyState: Boolean = true,
    /** 列在所有分类后面的行。 */
    footer: Map<String, @Composable () -> Unit> = emptyMap(),
    /** 不为空时只显示这一类（二级页）；为空是设置首页，只列分类。 */
    category: SettingsCategory? = null,
) {
    val coroutineScope = rememberCoroutineScope()
    var taskNotificationsEnabled by remember { mutableStateOf(AgentExecutionService.taskNotificationsEnabled(context)) }
    val capabilities = rememberDeviceCapabilities()
    val harmony = capabilities.tools.harmonyContainer
    val permissions = HarmonySettings.permissions(permissionHealthState, harmony)
    val enhancementHistory = remember(context.applicationContext) { EnhancementSettingsHistory(context) }
    var hasConnectedFramework by remember { mutableStateOf(enhancementHistory.hasConnected) }

    // 悬浮窗权限状态：授权后从系统设置返回时（ON_RESUME）刷新。
    var overlayGranted by remember {
        mutableStateOf(android.provider.Settings.canDrawOverlays(context))
    }
    var accessibilityGranted by remember {
        mutableStateOf(isAgentAccessibilityEnabled(context))
    }
    var accessibilityProtectionEnabled by remember {
        mutableStateOf(AccessibilityProtectionClient.isEnabled(context))
    }
    var accessibilityProtectionPending by remember { mutableStateOf(false) }
    // 关于组：版本信息与更新检查。结果对话框在列表外渲染，状态需要页面级 owner。
    val appVersionSummary = "${io.github.mangi.eta.BuildConfig.VERSION_NAME} (${io.github.mangi.eta.BuildConfig.VERSION_CODE})"
    val openUrl: (String) -> Unit = { url ->
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
    var checkingUpdate by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<AppLatestRelease?>(null) }
    val checkForUpdate: () -> Unit = {
        if (!checkingUpdate) {
            checkingUpdate = true
            coroutineScope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) { AppUpdateChecker.fetchLatest() }
                }
                checkingUpdate = false
                val release = result.getOrNull()
                when {
                    result.isFailure -> io.github.mangi.eta.ui.components.EtaToastCenter.show(
                        context.applicationContext,
                        context.getString(R.string.ui_update_check_failed),
                        Toast.LENGTH_SHORT,
                    )
                    release != null && release.versionCode > io.github.mangi.eta.BuildConfig.VERSION_CODE -> availableUpdate = release
                    else -> io.github.mangi.eta.ui.components.EtaToastCenter.show(
                        context.applicationContext,
                        context.getString(R.string.ui_update_already_latest),
                        Toast.LENGTH_SHORT,
                    )
                }
            }
        }
    }

    // Provider / Model 选中状态展示
    // 首帧用进程内缓存，避免设置页打开时先闪「未配置」再跳到真实模型。
    val initialProviders = remember { ProviderRepository.cachedProviders() }
    val initialProviderId = remember { RuntimeConfigRepository.cachedSelectedProviderId() }
    val initialModelId = remember { RuntimeConfigRepository.cachedSelectedModelId() }
    val providers by remember { ProviderRepository.providersFlow() }.collectAsState(initial = initialProviders)
    val selectedProviderId by remember { RuntimeConfigRepository.selectedProviderIdFlow() }
        .collectAsState(initial = initialProviderId)
    val selectedModelId by remember { RuntimeConfigRepository.selectedModelIdFlow() }
        .collectAsState(initial = initialModelId)
    val selectedProvider = remember(providers, selectedProviderId) {
        providers.find { it.id == selectedProviderId }
    }
    val selectedModel = remember(selectedProvider, selectedModelId) {
        selectedProvider?.models?.find { it.id == selectedModelId }
    }
    val providerSummary = selectedProvider?.let { provider ->
        "${provider.name} / ${selectedModel?.displayName ?: stringResource(R.string.settings_model_not_selected)}"
    } ?: stringResource(R.string.settings_not_configured)

    // prefs 绑定到 XposedService：service 到达时切换到 RemotePreferences（跨进程提交到
    // LSPosed 数据库）；未就绪时保持 null，UI 禁止修改。
    var prefs by remember { mutableStateOf(Prefs.remotePreferencesForUi(EtaApp.serviceInstance)) }
    val agentPrefs = remember { Prefs.localAgentPreferences() }
    val pickerState = remember(providers, selectedProviderId, selectedModelId) {
        AgentModelPickerProjector.project(providers, selectedProviderId, selectedModelId)
    }
    val effectivePrimary = remember(providers, pickerState.selectedModel?.id) {
        providers.enabledModel(pickerState.selectedModel?.id)
    }
    val effectiveCapabilities = remember(effectivePrimary) {
        effectivePrimary?.let { (provider, model) ->
            RuntimeConfigRepository.reasoningCapabilities(provider, model)
        }
    }
    val effortOptions = remember(effectiveCapabilities) {
        // 28.3：「默认启用思考」开关并进来了，所以这里直接列出「关」。
        effectiveCapabilities?.selectableEfforts.orEmpty()
    }
    val providerDefaultLabel = stringResource(R.string.conversation_title_settings_reasoning_provider_default)
    val effortOffLabel = stringResource(R.string.eta_effort_off)
    val effortLabels = effortOptions.map { effort ->
        when (effort) {
            ReasoningEffort.OFF -> effortOffLabel
            ReasoningEffort.DEFAULT -> providerDefaultLabel
            else -> stringResource(effort.labelRes())
        }
    }
    var savedDefaultEffort by remember(agentPrefs) {
        mutableStateOf(Prefs.defaultReasoningEffort(agentPrefs))
    }
    DisposableEffect(agentPrefs) {
        val targetPrefs = agentPrefs ?: return@DisposableEffect onDispose {}
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changedPrefs, key ->
            if (key == Prefs.Keys.AGENT_DEFAULT_REASONING_EFFORT) {
                savedDefaultEffort = Prefs.defaultReasoningEffort(changedPrefs)
            }
        }
        targetPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { targetPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val effectiveSelectedEffort = remember(effectiveCapabilities, savedDefaultEffort) {
        effectiveCapabilities?.normalize(savedDefaultEffort) ?: ReasoningEffort.DEFAULT
    }
    val selectedEffortIndex = remember(effortOptions, effectiveSelectedEffort) {
        effortOptions.indexOf(effectiveSelectedEffort).takeIf { it >= 0 } ?: 0
    }
    val onDefaultEffortSelect: (Int) -> Unit = { index ->
        val chosen = effortOptions.getOrNull(index)
        val targetPrefs = agentPrefs
        if (chosen != null && targetPrefs != null) {
            if (putStringSync(targetPrefs, Prefs.Keys.AGENT_DEFAULT_REASONING_EFFORT, chosen.wireValue)) {
                savedDefaultEffort = chosen
                Prefs.reconcileAgentPreferences(EtaApp.serviceInstance)
            } else {
                io.github.mangi.eta.ui.components.EtaToastCenter.show(
                    context.applicationContext,
                    context.getString(R.string.settings_write_failed),
                    Toast.LENGTH_SHORT,
                )
            }
        }
    }
    // 28.3：冷启动进入新对话还是上次对话（跟上游 c2c3a306，我们默认上次对话）。
    val initialStartupMode = remember {
        RuntimeConfigRepository.cachedStartupConversationMode() ?: StartupConversationMode.DEFAULT
    }
    val startupConversationMode by remember { RuntimeConfigRepository.startupConversationModeFlow() }
        .collectAsState(initial = initialStartupMode)
    val startupConversationModes = StartupConversationMode.entries
    val startupConversationItems = listOf(
        stringResource(R.string.settings_startup_conversation_new),
        stringResource(R.string.settings_startup_conversation_resume),
    )
    val defaultEffortUnsupported = stringResource(R.string.conversation_title_settings_reasoning_unsupported)
    val defaultEffortEnabled = agentPrefs != null && effortOptions.size > 1
    var powerAssistantTarget by remember(prefs) {
        mutableStateOf(prefs?.let(Prefs::powerAssistantTarget) ?: enhancementHistory.powerTarget())
    }
    var assistantRoleStatus by remember(context) {
        mutableStateOf(AssistantRoleHelper.queryStatus(context))
    }
    var assistantRefreshJob by remember { mutableStateOf<Job?>(null) }
    val scheduleAssistantRoleRefresh: () -> Unit = {
        assistantRoleStatus = AssistantRoleHelper.queryStatus(context)
        assistantRefreshJob?.cancel()
        assistantRefreshJob = coroutineScope.launch {
            delay(450L)
            assistantRoleStatus = AssistantRoleHelper.queryStatus(context)
        }
    }
    DisposableEffect(context) {
        val resolver = context.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                scheduleAssistantRoleRefresh()
            }
        }
        runCatching {
            resolver.registerContentObserver(
                Settings.Secure.getUriFor(ModuleConfig.SECURE_ASSISTANT),
                false,
                observer,
            )
            resolver.registerContentObserver(
                Settings.Secure.getUriFor(ModuleConfig.SECURE_VOICE_INTERACTION_SERVICE),
                false,
                observer,
            )
        }
        onDispose {
            assistantRefreshJob?.cancel()
            runCatching { resolver.unregisterContentObserver(observer) }
        }
    }
    // 只在设置页用户明确提交电源键选项时推送。系统助理由用户在系统中选择，刷新时只读。
    val openAssistantSettings: () -> Unit = {
        if (!AssistantRoleHelper.openSystemSettings(context)) {
            io.github.mangi.eta.ui.components.EtaToastCenter.show(context, context.getString(R.string.settings_open_assistant_failed), Toast.LENGTH_SHORT)
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                taskNotificationsEnabled = AgentExecutionService.taskNotificationsEnabled(context)
                overlayGranted = android.provider.Settings.canDrawOverlays(context)
                accessibilityGranted = isAgentAccessibilityEnabled(context)
                accessibilityProtectionEnabled =
                    AccessibilityProtectionClient.isEnabled(context)
                scheduleAssistantRoleRefresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(prefs) {
        val targetPrefs = prefs ?: return@DisposableEffect onDispose {}
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changedPrefs, key ->
            when (key) {
                Prefs.Keys.POWER_KEY_ASSISTANT_TARGET,
                Prefs.Keys.POWER_KEY_TAKEOVER -> {
                    powerAssistantTarget = Prefs.powerAssistantTarget(changedPrefs)
                    scheduleAssistantRoleRefresh()
                }
                Prefs.Keys.ASSISTANT_AUTO_CONFIG -> {
                    scheduleAssistantRoleRefresh()
                }
            }
        }
        targetPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { targetPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    DisposableEffect(Unit) {
        val listener = object : EtaApp.ServiceStateListener {
            override fun onServiceStateChanged(service: io.github.libxposed.service.XposedService?) {
                prefs = Prefs.remotePreferencesForUi(service)
                prefs?.let { connected ->
                    enhancementHistory.captureConnected(connected)
                    hasConnectedFramework = true
                }
                Prefs.reconcileAgentPreferences(service)
                coroutineScope.launch {
                    RuntimeConfigRepository.ensureDefaults(service)
                }
            }
        }
        EtaApp.addServiceStateListener(listener, notifyImmediately = true)
        onDispose { EtaApp.removeServiceStateListener(listener) }
    }
    val powerAssistantTargets = PowerAssistantTarget.entries
    val powerAssistantItems = powerAssistantTargets.map { target ->
        DropdownItem(text = target.displayName(context))
    }

    val appearance = LocalAppearanceSettings.current
    val originalGroups = buildList {
        if (!assistantDetails) {
            settingGroup("section_models", R.string.eta_settings_models) {
                put(R.string.ui_model_provider_e8c7f5) { title ->
                    EtaArrowPreference(
                        title = title,
                        summary = providerSummary,
                        startAction = {
                            EtaPreferenceIcon(
                                icon = EtaSymbols.Cloud,
                                tint = EtaPreferenceColors.Blue,
                            )
                        },
                        onClick = { onNavigate(AppRoute.ModelProviders) },
                    )
                }
                put(R.string.settings_default_reasoning_effort) { title ->
                    // 上游：新对话默认用的思考深度（只列当前默认模型支持的档位，含「关」）。
                    if (effortOptions.size > 1) {
                        EtaOverlayDropdownPreference(
                            title = title,
                            items = effortLabels,
                            selectedIndex = selectedEffortIndex,
                            enabled = defaultEffortEnabled,
                            onSelectedIndexChange = onDefaultEffortSelect,
                            startAction = { EtaPreferenceIcon(EtaSymbols.Tune, tint = EtaPreferenceColors.Blue) },
                        )
                    } else {
                        EtaPreference(
                            title = title,
                            summary = defaultEffortUnsupported,
                            enabled = false,
                            startAction = { EtaPreferenceIcon(EtaSymbols.Tune, tint = EtaPreferenceColors.Blue) },
                        )
                    }
                }
                put(R.string.model_presets_title) { title ->
                    // 09 第三期 3.1：存好的「模型 + 思考强度」组合，标题胶囊菜单里一键切换。
                    EtaArrowPreference(
                        title = title,
                        summary = stringResource(R.string.layout_model_presets_summary),
                        startAction = { EtaPreferenceIcon(EtaSymbols.Bookmark, tint = EtaPreferenceColors.Blue) },
                        onClick = { onNavigate(AppRoute.ModelPresets) },
                    )
                }
            }
            settingGroup("section_conversation_memory", R.string.settings_conversation_memory) {
                put(R.string.settings_startup_conversation) { title ->
                    EtaOverlayDropdownPreference(
                        title = title,
                        items = startupConversationItems,
                        selectedIndex = startupConversationModes.indexOf(startupConversationMode).coerceAtLeast(0),
                        onSelectedIndexChange = { index ->
                            startupConversationModes.getOrNull(index)?.let { mode ->
                                coroutineScope.launch { RuntimeConfigRepository.setStartupConversationMode(mode) }
                            }
                        },
                        startAction = { EtaPreferenceIcon(EtaSymbols.History, tint = EtaPreferenceColors.Blue) },
                    )
                }
                put(R.string.appearance_turn_stats) { label ->
                    EtaSwitchPreference(title = label, summary = stringResource(R.string.layout_appearance_turn_stats_summary),
                        startAction = { EtaPreferenceIcon(EtaSymbols.QueryStats, tint = EtaPreferenceColors.Blue) },
                        checked = appearance.showTurnStats, onCheckedChange = { enabled -> coroutineScope.launch {
                            AppearanceSettingsRepository.update { it.copy(showTurnStats = enabled) }
                        } })
                }
                put(R.string.appearance_fold_process) { label ->
                    EtaSwitchPreference(title = label, summary = stringResource(R.string.layout_appearance_fold_process_summary),
                        startAction = { EtaPreferenceIcon(EtaSymbols.Compress, tint = EtaPreferenceColors.Blue) },
                        checked = appearance.foldFinishedProcess, onCheckedChange = { enabled -> coroutineScope.launch {
                            AppearanceSettingsRepository.update { it.copy(foldFinishedProcess = enabled) }
                        } })
                }
                put(R.string.compaction_settings_title) { title ->
                    // 自动压缩开关挪进「上下文压缩」页（与后台压缩、压缩模型放在一起）。
                    EtaArrowPreference(
                        title = title,
                        startAction = { EtaPreferenceIcon(EtaSymbols.Layers, tint = EtaPreferenceColors.Blue) },
                        onClick = { onNavigate(AppRoute.ContextCompactionSettings) },
                    )
                }
                put(R.string.conversation_title_settings_title) { title ->
                    EtaArrowPreference(
                        title = title,
                        startAction = { EtaPreferenceIcon(EtaSymbols.AutoAwesome, tint = EtaPreferenceColors.Blue) },
                        onClick = { onNavigate(AppRoute.ConversationTitleSettings) },
                    )
                }
                put(R.string.ui_memory_b55ff5) { title ->
                    EtaArrowPreference(
                        title = title,
                        startAction = {
                            EtaPreferenceIcon(
                                icon = EtaSymbols.MenuBook,
                                tint = EtaPreferenceColors.Violet,
                            )
                        },
                        onClick = { onNavigate(AppRoute.Memory) },
                    )
                }
            }
            settingGroup("section_extensions", R.string.settings_extensions) {
                put(R.string.route_skills) { title ->
                    EtaArrowPreference(
                        title = title,
                        startAction = {
                            EtaPreferenceIcon(
                                icon = EtaSymbols.School,
                                tint = EtaPreferenceColors.Violet,
                            )
                        },
                        onClick = { onNavigate(AppRoute.Skills) },
                    )
                }
                put(R.string.route_mcp_servers) { title ->
                    EtaArrowPreference(
                        title = title,
                        startAction = {
                            EtaPreferenceIcon(
                                icon = EtaSymbols.AccountTree,
                                tint = EtaPreferenceColors.Teal,
                            )
                        },
                        onClick = { onNavigate(AppRoute.McpServers) },
                    )
                }
                put(R.string.ui_misc_route_subagents) { title ->
                    EtaArrowPreference(
                        title = title,
                        startAction = {
                            EtaPreferenceIcon(
                                icon = EtaSymbols.Hub,
                                tint = EtaPreferenceColors.Violet,
                            )
                        },
                        onClick = { onNavigate(AppRoute.Subagents) },
                    )
                }
                put(R.string.eta_characters) { title ->
                    EtaArrowPreference(
                        title = title,
                        startAction = {
                            EtaPreferenceIcon(
                                icon = EtaSymbols.SportsBar,
                                tint = EtaPreferenceColors.Pink,
                            )
                        },
                        onClick = { onNavigate(AppRoute.Characters) },
                    )
                }
                put(R.string.route_scheduled_tasks) { title ->
                    EtaArrowPreference(
                        title = title,
                        startAction = {
                            EtaPreferenceIcon(
                                icon = EtaSymbols.Schedule,
                                tint = EtaPreferenceColors.Blue,
                            )
                        },
                        onClick = { onNavigate(AppRoute.ScheduledTasks) },
                    )
                }
                put(R.string.desktop_title) { title ->
                    EtaArrowPreference(
                        title = title,
                        summary = stringResource(R.string.layout_desktop_settings_entry_summary),
                        startAction = {
                            EtaPreferenceIcon(
                                icon = EtaSymbols.Computer,
                                tint = EtaPreferenceColors.Blue,
                            )
                        },
                        onClick = { onNavigate(AppRoute.DesktopSessions) },
                    )
                }
            }
            settingGroup("section_capabilities", R.string.eta_settings_capabilities) {
                put(R.string.settings_tools_list) { title ->
                    EtaArrowPreference(
                        title = title,
                        startAction = { EtaPreferenceIcon(EtaSymbols.Dashboard, tint = EtaPreferenceColors.Teal) },
                        onClick = { onNavigate(AppRoute.Tools) },
                    )
                }
                put(R.string.ui_enable_web_browsing_tools_8b6b03) { title ->
                    SwitchPref(
                        context = context,
                        prefs = agentPrefs,
                        title = title,
                        key = Prefs.Keys.AGENT_BROWSER_TOOLS,
                        icon = EtaSymbols.Language,
                        iconTint = EtaPreferenceColors.Teal,
                    )
                }
                put(R.string.web_tools_settings_title) { title ->
                    EtaArrowPreference(
                        title = title,
                        startAction = {
                            EtaPreferenceIcon(
                                icon = EtaSymbols.TravelExplore,
                                tint = EtaPreferenceColors.Teal,
                            )
                        },
                        onClick = { onNavigate(AppRoute.WebToolsSettings) },
                    )
                }
                put(R.string.image_gen_settings_title) { title ->
                    val imageGenSettings by remember { ImageGenSettingsRepository.settingsFlow() }
                        .collectAsState(initial = ImageGenSettings())
                    EtaArrowPreference(
                        title = title,
                        summary = if (imageGenSettings.enabled) {
                            stringResource(R.string.image_gen_enabled_with_backend, imageGenSettings.backend.shortName())
                        } else {
                            stringResource(R.string.ui_misc_not_enabled)
                        },
                        startAction = { EtaPreferenceIcon(icon = EtaSymbols.Image, tint = EtaPreferenceColors.Orange) },
                        onClick = { onNavigate(AppRoute.ImageGenSettings) },
                    )
                }
                put(R.string.phone_system_title) {
                    PhoneSystemPicker(rememberPhoneSystem())
                }
                put(R.string.ui_enable_device_direct_tools_e2d595) { title ->
                    SwitchPref(
                        context = context,
                        prefs = agentPrefs,
                        title = title,
                        key = Prefs.Keys.AGENT_DEVICE_DIRECT_TOOLS,
                        icon = EtaSymbols.Smartphone,
                        iconTint = EtaPreferenceColors.Teal,
                    )
                }
                put(R.string.ui_allow_reading_of_sensitive_device_information_feaec0) { title ->
                    SwitchPref(
                        context = context,
                        prefs = agentPrefs,
                        title = title,
                        summary = stringResource(R.string.eta_sensitive_read_summary),
                        key = Prefs.Keys.AGENT_DEVICE_SENSITIVE_READ_TOOLS,
                        icon = EtaSymbols.Visibility,
                        iconTint = EtaPreferenceColors.Teal,
                    )
                }
                put(R.string.ui_allow_sensitive_device_operation_3d42ea) { title ->
                    SwitchPref(
                        context = context,
                        prefs = agentPrefs,
                        title = title,
                        summary = stringResource(R.string.eta_sensitive_action_summary),
                        key = Prefs.Keys.AGENT_DEVICE_SENSITIVE_ACTION_TOOLS,
                        icon = EtaSymbols.GppMaybe,
                        iconTint = EtaPreferenceColors.Teal,
                    )
                }
                put(R.string.ui_enable_terminal_file_tools_18bb43) { title ->
                    SwitchPref(
                        context = context,
                        prefs = agentPrefs,
                        title = title,
                        summary = stringResource(R.string.eta_terminal_tools_summary),
                        key = Prefs.Keys.AGENT_TERMINAL_TOOLS,
                        icon = EtaSymbols.FolderCode,
                        iconTint = EtaPreferenceColors.Slate,
                    )
                }
                put(R.string.ui_linux_tool_environment_314d22) { title ->
                    EtaArrowPreference(
                        title = title,
                        startAction = {
                            EtaPreferenceIcon(
                                icon = EtaSymbols.Inventory2,
                                tint = EtaPreferenceColors.Slate,
                            )
                        },
                        onClick = { onNavigate(AppRoute.LinuxEnvironment) },
                    )
                }
                put(R.string.route_terminal) { title ->
                    // 终端入口从侧栏移到这里（阶段 12）。
                    EtaArrowPreference(
                        title = title,
                        startAction = {
                            EtaPreferenceIcon(
                                icon = EtaSymbols.Terminal,
                                tint = EtaPreferenceColors.Slate,
                            )
                        },
                        onClick = { onNavigate(AppRoute.Terminal) },
                    )
                }
            }
            settingGroup("section_background", R.string.eta_settings_background) {
                put(R.string.background_notifications_title) { title ->
                    EtaArrowPreference(
                        title = title,
                        summary = stringResource(if (harmony) R.string.harmony_notifications
                            else if (taskNotificationsEnabled) R.string.background_notifications_enabled
                            else R.string.background_notifications_disabled),
                        startAction = { EtaPreferenceIcon(icon = EtaSymbols.Notifications, tint = EtaPreferenceColors.Indigo) },
                        onClick = {
                            HarmonySettings.explain(context, "notifications")
                            runCatching { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }
                                .onFailure { onNavigate(AppRoute.Permissions) }
                        },
                    )
                }
                put(R.string.appearance_task_completion_alerts) { title ->
                    EtaSwitchPreference(title = title,
                        summary = stringResource(R.string.appearance_task_completion_alerts_summary),
                        checked = appearance.taskCompletionAlertsEnabled,
                        startAction = { EtaPreferenceIcon(EtaSymbols.NotificationsActive, tint = EtaPreferenceColors.Indigo) },
                        onCheckedChange = { enabled -> coroutineScope.launch {
                            AppearanceSettingsRepository.update { it.copy(taskCompletionAlertsEnabled = enabled) }
                        } })
                    io.github.mangi.eta.ui.notifications.TaskLockScreenPreference()
                }
                put(R.string.settings_keep_screen_on) {
                    // 14.1：上游的常亮开关拆成三档，默认「前台操作和对话时」。
                    KeepScreenOnModePreference(context = context, prefs = agentPrefs)
                }
                put(R.string.run_indicators_title) { title ->
                    // 31.1 的「运行进度显示在」2026122105 搬进外观页的「运行提示」，和流光、电脑任务的胶囊放在一起选。
                    EtaArrowPreference(title = title,
                        summary = stringResource(if (harmony) R.string.harmony_indicators else R.string.layout_run_indicators_entry_summary),
                        startAction = { EtaPreferenceIcon(EtaSymbols.Timelapse, tint = EtaPreferenceColors.Indigo) },
                        onClick = { onNavigate(AppRoute.AppearanceSettings) })
                }
                put(R.string.bg_screen_main_wake_title) {
                    // e52：息屏时后台屏醒不过来，能不能点亮主屏（默认只对定时任务）。
                    BgScreenMainWakePreference(context = context, prefs = agentPrefs)
                }
                put(R.string.completion_review_setting) { title ->
                    // 10 号方案第一期：回答前还有没解决的失败时，先让 Agent 复核一次再交卷。
                    EtaSwitchPreference(title = title,
                        summary = stringResource(R.string.completion_review_setting_summary),
                        checked = appearance.completionReviewEnabled,
                        startAction = { EtaPreferenceIcon(EtaSymbols.FactCheck, tint = EtaPreferenceColors.Indigo) },
                        onCheckedChange = { enabled -> coroutineScope.launch {
                            AppearanceSettingsRepository.update { it.copy(completionReviewEnabled = enabled) }
                        } })
                }
                put(R.string.light_gui_round_effort_setting) { title ->
                    // 11 号方案：点完、等完而且做成了，看结果那一轮少想一点；2026122202 起默认开。
                    EtaSwitchPreference(title = title,
                        summary = stringResource(R.string.layout_light_gui_round_effort_setting_summary),
                        checked = appearance.lightGuiRoundEffort,
                        startAction = { EtaPreferenceIcon(EtaSymbols.Speed, tint = EtaPreferenceColors.Indigo) },
                        onCheckedChange = { enabled -> coroutineScope.launch {
                            AppearanceSettingsRepository.update { it.copy(lightGuiRoundEffort = enabled) }
                        } })
                }
                put(R.string.background_diagnostics_title) {
                    ExportDiagnosticsPreference()
                }
            }
            settingGroup("section_personalization", R.string.eta_settings_personalization) {
                put(R.string.appearance_title) { title ->
                    EtaArrowPreference(
                        title = title,
                        startAction = {
                            EtaPreferenceIcon(
                                icon = EtaSymbols.Palette,
                                tint = EtaPreferenceColors.Pink,
                            )
                        },
                        onClick = { onNavigate(AppRoute.AppearanceSettings) },
                    )
                }
                put(R.string.speech_settings_title) { title ->
                    EtaArrowPreference(
                        title = title,
                        summary = if (harmony) stringResource(R.string.harmony_assistant) else null,
                        startAction = { EtaPreferenceIcon(icon = EtaSymbols.Mic, tint = EtaPreferenceColors.Pink) },
                        onClick = { onNavigate(AppRoute.SpeechSettings) },
                    )
                }
                put(R.string.settings_language) {
                    LanguagePreference(iconTint = EtaPreferenceColors.Pink)
                }
                put(R.string.settings_haptics_title) { title ->
                    val hapticsContext = androidx.compose.ui.platform.LocalContext.current
                    val hapticsOn by remember(hapticsContext) {
                        io.github.mangi.eta.ui.components.EtaHaptics.init(hapticsContext)
                        io.github.mangi.eta.ui.components.EtaHaptics.enabled
                    }.collectAsState()
                    EtaSwitchPreference(title = title,
                        summary = stringResource(R.string.layout_settings_haptics_summary),
                        checked = hapticsOn,
                        startAction = { EtaPreferenceIcon(EtaSymbols.Vibration, tint = EtaPreferenceColors.Pink) },
                        onCheckedChange = { io.github.mangi.eta.ui.components.EtaHaptics.setEnabled(hapticsContext, it) })
                }
                put(R.string.data_backup_title) { title ->
                    EtaArrowPreference(
                        title = title,
                        startAction = {
                            EtaPreferenceIcon(
                                icon = EtaSymbols.Description,
                                tint = EtaPreferenceColors.Slate,
                            )
                        },
                        onClick = { onNavigate(AppRoute.DataBackup) },
                    )
                }
            }
            settingGroup("section_assistant", R.string.eta_settings_assistant) {
                put(R.string.ui_eta_system_assistant_003e9b) { title ->
                    EtaArrowPreference(
                        title = title,
                        startAction = {
                            EtaPreferenceIcon(
                                icon = EtaSymbols.SupportAgent,
                                tint = EtaPreferenceColors.Orange,
                            )
                        },
                        endActions = {
                            Text(
                                text = assistantRoleStatus.displayValue(),
                                fontSize = MiuixTheme.textStyles.body2.fontSize,
                                color = if (assistantRoleStatus.isDefaultAssistant) {
                                    StatusSuccess
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceVariantActions
                                },
                            )
                        },
                        onClick = openAssistantSettings,
                    )
                }
                if (Build.MANUFACTURER.equals("OPPO", ignoreCase = true)) {
                    put(R.string.assistant_test_open) { title ->
                        EtaArrowPreference(
                            title = title,
                            summary = stringResource(R.string.assistant_oppo_test_hint),
                            startAction = { EtaPreferenceIcon(EtaSymbols.PlayArrow, tint = EtaPreferenceColors.Orange) },
                            onClick = {
                                val intent = Intent(context, io.github.mangi.eta.agent.voice.EtaVoiceAssistActivity::class.java)
                                    .setAction(Intent.ACTION_ASSIST)
                                if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(intent)
                            },
                        )
                    }
                }
                put(R.string.native_assistant_title) {
                    NativeAssistantPreference(context, onOpenPermissions = { onNavigate(AppRoute.Permissions) })
                }
                put(R.string.assistant_overlay_settings_title) { title ->
                    EtaArrowPreference(
                        title = title,
                        startAction = { EtaPreferenceIcon(EtaSymbols.ChatBubble, tint = EtaPreferenceColors.Blue) },
                        onClick = { onNavigate(AppRoute.AssistantOverlaySettings) },
                    )
                }
                if (prefs != null || hasConnectedFramework) {
                    put(R.string.ui_long_press_the_power_button_1958d0) { title ->
                        EtaDropdownPreference(
                            title = title,
                            items = powerAssistantItems,
                            selectedIndex = powerAssistantTargets.indexOf(powerAssistantTarget),
                            onSelectedIndexChange = { index ->
                                val target = powerAssistantTargets.getOrNull(index)
                                    ?: return@EtaDropdownPreference
                                val targetPrefs = prefs ?: return@EtaDropdownPreference
                                if (putStringSync(
                                        prefs = targetPrefs,
                                        key = Prefs.Keys.POWER_KEY_ASSISTANT_TARGET,
                                        value = target.persistedValue,
                                    )
                                ) {
                                    powerAssistantTarget = target
                                    enhancementHistory.recordCommittedTarget(target)
                                    val autoKey = Prefs.Keys.ASSISTANT_AUTO_CONFIG
                                    AssistantControlClient.syncSelection(
                                        context, target, targetPrefs.getBoolean(autoKey, Prefs.Keys.BOOLEAN_DEFAULTS.getValue(autoKey)),
                                    )
                                } else {
                                    io.github.mangi.eta.ui.components.EtaToastCenter.show(
                                        context.applicationContext,
                                        context.getString(R.string.settings_write_failed),
                                        Toast.LENGTH_SHORT,
                                    )
                                }
                            },
                            startAction = {
                                EtaPreferenceIcon(
                                    icon = EtaSymbols.PowerSettingsNew,
                                    tint = EtaPreferenceColors.Orange,
                                    enabled = prefs != null,
                                )
                            },
                            enabled = prefs != null,
                        )
                    }
                }
                if (prefs != null || hasConnectedFramework) {
                    put(R.string.ui_automatically_set_default_assistant_f86963) { title ->
                        SwitchPref(
                            context = context,
                            prefs = prefs,
                            title = title,
                            summary = stringResource(R.string.eta_auto_assistant_summary),
                            key = Prefs.Keys.ASSISTANT_AUTO_CONFIG,
                            onCommitted = { enabled ->
                                AssistantControlClient.syncSelection(context, powerAssistantTarget, enabled)
                            },
                            icon = EtaSymbols.Settings,
                            iconTint = EtaPreferenceColors.Orange,
                        )
                    }
                }
                put(R.string.eta_more_assistant_settings) { title ->
                    EtaArrowPreference(title = title,
                        startAction = { EtaPreferenceIcon(EtaSymbols.Tune, tint = EtaPreferenceColors.Orange) },
                        onClick = { onNavigate(AppRoute.AssistantSettings) })
                }
            }
            settingGroup("section_permissions", R.string.eta_settings_permissions) {
                put(R.string.ui_permission_health_3048bb) { title ->
                    EtaArrowPreference(title = title,
                        startAction = { EtaPreferenceIcon(EtaSymbols.VerifiedUser, tint = EtaPreferenceColors.Green) },
                        onClick = { onNavigate(AppRoute.Permissions) })
                }
                put(R.string.safety_title) { title ->
                    // 17.2：付款、发送、删除先问；AI 不碰的应用。
                    EtaArrowPreference(title = title, summary = stringResource(R.string.safety_summary),
                        startAction = { EtaPreferenceIcon(EtaSymbols.Shield, tint = EtaPreferenceColors.Green) },
                        onClick = { onNavigate(AppRoute.ActionSafety) })
                }
                put(R.string.ui_floating_window_permissions_076b77) { title ->
                    EtaArrowPreference(
                        title = title,
                        summary = if (harmony) stringResource(R.string.overlay_settings_harmony) else null,
                        startAction = {
                            EtaPreferenceIcon(
                                icon = EtaSymbols.Layers,
                                tint = EtaPreferenceColors.Green,
                            )
                        },
                        endActions = {
                            Text(
                                text = stringResource(
                                    if (overlayGranted) R.string.status_authorized else R.string.status_unauthorized,
                                ),
                                fontSize = MiuixTheme.textStyles.body2.fontSize,
                                color = if (overlayGranted) {
                                    MiuixTheme.colorScheme.onSurfaceVariantActions
                                } else {
                                    EtaTheme.colors.attentionText
                                },
                            )
                        },
                        onClick = {
                            io.github.mangi.eta.ui.app.OverlayPermissionSettings.open(context)
                        },
                    )
                }
                put(R.string.ui_accessibility_enhancement_tools_8fd257) { title ->
                    EtaArrowPreference(
                        title = title,
                        startAction = {
                            EtaPreferenceIcon(
                                icon = EtaSymbols.AccessibilityNew,
                                tint = EtaPreferenceColors.Green,
                            )
                        },
                        endActions = {
                            val enabled = accessibilityGranted || AgentAccessibilityService.isAvailable()
                            Text(
                                text = stringResource(
                                    if (enabled) R.string.status_enabled else R.string.status_disabled,
                                ),
                                fontSize = MiuixTheme.textStyles.body2.fontSize,
                                color = if (enabled) {
                                    MiuixTheme.colorScheme.onSurfaceVariantActions
                                } else {
                                    EtaTheme.colors.attentionText
                                },
                            )
                        },
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS),
                                )
                            }
                        },
                    )
                }
                if (AccessibilityProtectionClient.isSupported() && (prefs != null || hasConnectedFramework)) {
                    put(R.string.ui_enforce_accessibility_55e838) { title ->
                        EtaSwitchPreference(
                            title = title,
                            checked = accessibilityProtectionEnabled,
                            onCheckedChange = { enabled ->
                                if (accessibilityProtectionPending) {
                                    return@EtaSwitchPreference
                                }
                                accessibilityProtectionPending = true
                                AccessibilityProtectionClient.setEnabled(
                                    context = context,
                                    enabled = enabled,
                                ) { result ->
                                    accessibilityProtectionPending = false
                                    accessibilityProtectionEnabled = result.enabled
                                    accessibilityGranted = isAgentAccessibilityEnabled(context)
                                    val failureMessage = when (result.status) {
                                        AccessibilityProtectionClient.ControlStatus.APPLIED -> null
                                        AccessibilityProtectionClient.ControlStatus.UNAVAILABLE ->
                                            context.getString(R.string.accessibility_protection_unavailable)
                                        AccessibilityProtectionClient.ControlStatus.REJECTED ->
                                            context.getString(R.string.accessibility_protection_rejected)
                                    }
                                    if (failureMessage != null) {
                                        io.github.mangi.eta.ui.components.EtaToastCenter.show(
                                            context.applicationContext,
                                            failureMessage,
                                            Toast.LENGTH_SHORT,
                                        )
                                    }
                                }
                            },
                            startAction = {
                                EtaPreferenceIcon(
                                    icon = EtaSymbols.VerifiedUser,
                                    tint = EtaPreferenceColors.Green,
                                    enabled = prefs != null && !accessibilityProtectionPending,
                                )
                            },
                            enabled = prefs != null && !accessibilityProtectionPending,
                        )
                    }
                }
                put(R.string.capability_enhancements) { title ->
                    EtaArrowPreference(
                        title = title,
                        startAction = { EtaPreferenceIcon(EtaSymbols.Security, tint = EtaPreferenceColors.Green) },
                        onClick = { onNavigate(AppRoute.SystemEnhance) },
                    )
                }
            }
            settingGroup("section_about", R.string.ui_about_bed172) {
                put(R.string.appearance_render_diagnostics) { label ->
                    EtaSwitchPreference(title = label, summary = stringResource(R.string.layout_appearance_render_diagnostics_summary),
                        startAction = { EtaPreferenceIcon(EtaSymbols.MonitorHeart, tint = EtaPreferenceColors.Indigo) },
                        checked = appearance.renderDiagnosticsEnabled, onCheckedChange = { enabled -> coroutineScope.launch {
                            AppearanceSettingsRepository.update { it.copy(renderDiagnosticsEnabled = enabled) }
                        } })
                }
                put(R.string.local_crashes_title) { title ->
                    EtaArrowPreference(
                        title = title,
                        startAction = { EtaPreferenceIcon(EtaSymbols.BugReport, tint = EtaPreferenceColors.Indigo) },
                        onClick = { onNavigate(AppRoute.LocalDiagnostics) },
                    )
                }
                put(R.string.task_evidence_storage) { title ->
                    EtaPreference(
                        title = title,
                        startAction = { EtaPreferenceIcon(EtaSymbols.FolderOpen, tint = EtaPreferenceColors.Indigo) },
                        onClick = { onNavigate(AppRoute.EvidenceStorage) },
                    )
                }
                put(R.string.ui_about_version_title) { title ->
                    EtaPreference(
                        title = title,
                        summary = appVersionSummary,
                        startAction = {
                            EtaPreferenceIcon(
                                icon = EtaSymbols.Info,
                                tint = EtaPreferenceColors.Slate,
                            )
                        },
                    )
                }
                put(R.string.ui_about_update_title) { title ->
                    EtaArrowPreference(
                        title = title,
                        summary = if (checkingUpdate) {
                            stringResource(R.string.ui_about_update_checking)
                        } else {
                            null
                        },
                        startAction = {
                            EtaPreferenceIcon(
                                icon = EtaSymbols.SystemUpdate,
                                tint = EtaPreferenceColors.Slate,
                                enabled = !checkingUpdate,
                            )
                        },
                        enabled = !checkingUpdate,
                        onClick = checkForUpdate,
                    )
                }
                put(R.string.ui_about_github_star_title) { title ->
                    EtaArrowPreference(
                        title = title,
                        summary = stringResource(R.string.ui_about_github_star_hint),
                        startAction = {
                            EtaPreferenceIcon(
                                icon = EtaSymbols.Code,
                                tint = EtaPreferenceColors.Slate,
                            )
                        },
                        onClick = { openUrl(AppUpdateChecker.SOURCE_URL) },
                    )
                }
            }
        }
    }
    val resources = androidx.compose.ui.platform.LocalResources.current
    val categories = originalGroups.byCategory(harmony)
    val searchHits = if (searchQuery == null) emptyList() else categories.searchGroups().matchingSettings(searchQuery, resources::getString)
    val rows = buildMap<String, @Composable () -> Unit> {
        putAll(header)
        if (!assistantDetails) {
            when {
                searchQuery != null -> searchHits.forEach { putSearchResults(it) }
                category != null -> {
                    // 第一组没有组标题时，和大标题之间留一点空。
                    if (category.sections.first().title == null) put("top") { androidx.compose.foundation.layout.Spacer(Modifier.height(8.dp)) }
                    categories[category].orEmpty().forEach { group -> put(group.key) { group.Content() } }
                }
                else -> {
                    for ((index, card) in SettingsCategory.homeCards.withIndex()) {
                        val shown = card.filter(categories::containsKey)
                        if (shown.isNotEmpty()) put("categories-$index") {
                            val values = shown.associateWith { entry ->
                                when (entry) {
                                    SettingsCategory.Models -> if (SettingsModelHeaderKey in header) {
                                        // 页首已经展示模型名。这里标明服务商，方便分辨同名模型。
                                        selectedProvider?.name?.takeIf { it.isNotBlank() && it != selectedModel?.displayName }
                                            ?: stringResource(entry.summary)
                                    } else selectedModel?.displayName ?: stringResource(R.string.settings_model_not_selected)
                                    SettingsCategory.Conversation -> startupConversationItems[startupConversationModes.indexOf(startupConversationMode)]
                                    SettingsCategory.Tools -> featureValue(agentPrefs, Prefs.Keys.AGENT_BROWSER_TOOLS,
                                        R.string.layout_web_on, R.string.layout_web_off)
                                    SettingsCategory.PhoneTasks -> if (harmony) stringResource(R.string.phone_system_harmony) else featureValue(agentPrefs, Prefs.Keys.AGENT_DEVICE_DIRECT_TOOLS,
                                        R.string.layout_phone_on, R.string.layout_phone_off)
                                    SettingsCategory.Computer -> {
                                        val link by io.github.mangi.eta.agent.remote.DesktopBridge.client.state.collectAsState()
                                        stringResource(if (link is io.github.mangi.eta.agent.remote.DesktopBridgeClient.State.Connected)
                                            R.string.desktop_link_connected else R.string.layout_pc_disconnected)
                                    }
                                    SettingsCategory.Assistant -> if (harmony) stringResource(R.string.speech_settings_title) else assistantRoleStatus.displayValue()
                                    SettingsCategory.Permissions -> {
                                        val missing = permissions.missingCount()
                                        if (missing > 0) stringResource(R.string.layout_missing, missing)
                                        else stringResource(R.string.eta_permissions_ready)
                                    }
                                    SettingsCategory.General -> resources.configuration.locales[0].let { it.getDisplayLanguage(it) }
                                    SettingsCategory.About -> io.github.mangi.eta.BuildConfig.VERSION_CODE.toString()
                                }
                            }
                            SettingsCategoryCard(shown, permissions, values, onNavigate)
                        }
                    }
                    putAll(footer)
                }
            }
            if (allowSearchEmptyState && !searchQuery.isNullOrBlank() && searchHits.isEmpty()) put("empty") {
                io.github.mangi.eta.ui.components.ListEmptyState(stringResource(R.string.hub_settings_search_empty), action = { EtaButton(stringResource(R.string.eta_clear_search), onClearSearch) })
            }
        } else if (harmony) {
            put("assistant_unavailable") {
                Text(stringResource(R.string.harmony_assistant), Modifier.padding(16.dp),
                    style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary)
            }
        } else {
            put("assistant_details_description") {
                Text(stringResource(R.string.eta_assistant_details_summary), Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    style = EtaTheme.type.subhead, color = EtaTheme.colors.textSecondary)
            }
            if (prefs != null || hasConnectedFramework) {
                put("assistant_circle") {
                    EtaListGroup(title = stringResource(R.string.ui_search_in_one_turn_179584)) {
                        SwitchPref(
                            context = context,
                            prefs = prefs,
                            title = stringResource(R.string.ui_long_press_on_the_gesture_bar_triggers_a_circle_to_s_b80117),
                            key = Prefs.Keys.GESTURE_BAR_CIRCLE_TO_SEARCH,
                            icon = EtaSymbols.SwipeUp,
                            iconTint = EtaPreferenceColors.Orange,
                        )
                        EtaPreferenceDivider()
                        SwitchPref(
                            context = context,
                            prefs = prefs,
                            title = stringResource(R.string.ui_long_press_with_two_fingers_to_trigger_a_circle_sear_ab597a),
                            key = Prefs.Keys.DOUBLE_FINGER_CIRCLE_TO_SEARCH,
                            icon = EtaSymbols.TouchApp,
                            iconTint = EtaPreferenceColors.Orange,
                        )
                    }
                }
            }
            if (!(prefs != null || hasConnectedFramework)) {
                put("assistant_details_empty") {
                    ListEmptyState(title = stringResource(R.string.eta_assistant_details_unavailable),
                        icon = EtaSymbols.SettingsVoice,
                        action = { EtaButton(stringResource(R.string.capability_enhancements), { onNavigate(AppRoute.SystemEnhance) }) })
                }
            }
        }
        if (searchQuery == null) put("settings_bottom_space") { Spacer(Modifier.height(8.dp)) }
    }

    val sections: LazyListScope.() -> Unit = {
        rows.forEach { (key, content) -> item(key = key) { content() } }
    }
    androidx.compose.runtime.LaunchedEffect(focusSection) {
        val key = focusSection ?: return@LaunchedEffect
        val index = rows.keys.indexOf(key)
        if (index >= 0) settingsList.requestScrollToItem(index)
        onFocused()
    }
    if (hubList != null) {
        hubList(settingsList, sections, searchHits.isNotEmpty())
    } else {
        MiuixScaffoldPage(
            title = stringResource(category?.title ?: if (assistantDetails) R.string.eta_more_assistant_settings else R.string.route_settings),
            onBack = onBack,
            containerColor = EtaTheme.colors.groupedPageBackground,
            listState = settingsList,
            content = sections,
        )
    }

        availableUpdate?.let { update ->
            EtaWindowDialog(
                show = true,
                title = stringResource(R.string.ui_update_available_title),
                summary = stringResource(R.string.ui_update_available_message,
                    update.versionCode.toString(), io.github.mangi.eta.BuildConfig.VERSION_CODE.toString()),
                onDismissRequest = { availableUpdate = null },
            ) {
                MiuixDialogActions(
                    confirmText = stringResource(R.string.ui_update_go_download),
                    onCancel = { availableUpdate = null },
                    onConfirm = {
                        availableUpdate = null
                        openUrl(update.url)
                    },
                )
            }
        }
}

@Composable
private fun featureValue(prefs: android.content.SharedPreferences?, key: String,
    @androidx.annotation.StringRes enabled: Int, @androidx.annotation.StringRes disabled: Int): String {
    val default = Prefs.Keys.BOOLEAN_DEFAULTS[key] ?: true
    var checked by remember(prefs, key) { mutableStateOf(prefs?.getBoolean(key, default) ?: default) }
    DisposableEffect(prefs, key) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { source, changed ->
            if (changed == key || changed == null) checked = source.getBoolean(key, default)
        }
        prefs?.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs?.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return stringResource(if (checked) enabled else disabled)
}

@Composable
private fun AssistantRoleStatus.displayValue(): String = when (owner) {
    DefaultAssistantOwner.ETA -> stringResource(R.string.app_name)
    DefaultAssistantOwner.GEMINI -> "Gemini"
    DefaultAssistantOwner.OTHER -> ownerLabel ?: stringResource(R.string.assistant_role_status_other)
    DefaultAssistantOwner.NONE -> stringResource(R.string.assistant_role_status_unset)
}

// ── 运行期间保持屏幕常亮（三档） ─────────────────────────────────────────────

/** 14.1：关 / 前台操作和对话时 / 所有任务。写入失败时回滚并提示，和 [SwitchPref] 一致。 */
@Composable
private fun KeepScreenOnModePreference(context: Context, prefs: SharedPreferences?) {
    val modes = KeepScreenOnMode.entries
    var mode by remember(prefs) { mutableStateOf(Prefs.keepScreenOnMode(prefs)) }
    DisposableEffect(prefs) {
        val target = prefs ?: return@DisposableEffect onDispose {}
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changed, key ->
            if (key == Prefs.Keys.AGENT_KEEP_SCREEN_ON_MODE || key == Prefs.Keys.AGENT_KEEP_SCREEN_ON_ENABLED) {
                mode = Prefs.keepScreenOnMode(changed)
            }
        }
        target.registerOnSharedPreferenceChangeListener(listener)
        onDispose { target.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    EtaOverlayDropdownPreference(
        title = stringResource(R.string.settings_keep_screen_on),
        summary = stringResource(mode.summaryRes()),
        items = modes.map { stringResource(it.labelRes()) },
        selectedIndex = modes.indexOf(mode),
        enabled = prefs != null,
        startAction = { EtaPreferenceIcon(EtaSymbols.LightMode, enabled = prefs != null, tint = EtaPreferenceColors.Indigo) },
        onSelectedIndexChange = { index ->
            val selected = modes.getOrNull(index) ?: return@EtaOverlayDropdownPreference
            if (Prefs.setKeepScreenOnMode(selected, prefs)) {
                mode = selected
            } else {
                io.github.mangi.eta.ui.components.EtaToastCenter.show(
                    context.applicationContext,
                    R.string.settings_write_failed,
                    Toast.LENGTH_SHORT,
                )
            }
        },
    )
}

/** 31.1：自动 / 悬浮胶囊 / 系统实况通知。写入失败时回滚并提示，和 [KeepScreenOnModePreference] 一致。 */
@Composable
private fun BgScreenMainWakePreference(context: Context, prefs: SharedPreferences?) {
    val modes = io.github.mangi.eta.config.BgScreenMainWake.entries
    var mode by remember(prefs) { mutableStateOf(Prefs.bgScreenMainWake(prefs)) }
    EtaOverlayDropdownPreference(
        title = stringResource(R.string.bg_screen_main_wake_title),
        summary = stringResource(when (mode) {
            io.github.mangi.eta.config.BgScreenMainWake.NEVER -> R.string.bg_screen_main_wake_never_summary
            io.github.mangi.eta.config.BgScreenMainWake.SCHEDULED -> R.string.bg_screen_main_wake_scheduled_summary
            io.github.mangi.eta.config.BgScreenMainWake.ALWAYS -> R.string.bg_screen_main_wake_always_summary
        }),
        items = listOf(
            stringResource(R.string.bg_screen_main_wake_never),
            stringResource(R.string.bg_screen_main_wake_scheduled),
            stringResource(R.string.bg_screen_main_wake_always),
        ),
        selectedIndex = modes.indexOf(mode),
        enabled = prefs != null,
        startAction = { EtaPreferenceIcon(EtaSymbols.Bedtime, enabled = prefs != null, tint = EtaPreferenceColors.Indigo) },
        onSelectedIndexChange = { index ->
            val selected = modes.getOrNull(index) ?: return@EtaOverlayDropdownPreference
            if (Prefs.setBgScreenMainWake(selected, prefs)) {
                mode = selected
            } else {
                io.github.mangi.eta.ui.components.EtaToastCenter.show(
                    context.applicationContext,
                    R.string.settings_write_failed,
                    Toast.LENGTH_SHORT,
                )
            }
        },
    )
}

private fun KeepScreenOnMode.labelRes(): Int = when (this) {
    KeepScreenOnMode.OFF -> R.string.keep_screen_on_mode_off
    KeepScreenOnMode.FOREGROUND -> R.string.keep_screen_on_mode_foreground
    KeepScreenOnMode.ALL -> R.string.keep_screen_on_mode_all
}

private fun KeepScreenOnMode.summaryRes(): Int = when (this) {
    KeepScreenOnMode.OFF -> R.string.keep_screen_on_mode_off_summary
    KeepScreenOnMode.FOREGROUND -> R.string.layout_keep_screen_on_mode_foreground_summary
    KeepScreenOnMode.ALL -> R.string.layout_keep_screen_on_mode_all_summary
}

// ── 带图标的布尔开关 ─────────────────────────────────────────────────────────

/**
 * 单个布尔开关：状态随 [prefs]/[key] 变化重读，切换时同步写入。
 *
 * 配置来源由调用方按能力边界传入。Hook 开关仍可能因 LSPosed 未连接而禁用；Agent
 * Runtime 开关始终使用 App 本地配置。
 */
@Composable
internal fun SwitchPref(
    context: Context,
    prefs: SharedPreferences?,
    title: String,
    summary: String? = null,
    key: String,
    icon: ImageVector?,
    iconTint: Color = EtaPreferenceColors.Slate,
    onCommitted: ((Boolean) -> Unit)? = null,
) {
    val enabled = prefs != null
    val history = remember(context.applicationContext) { EnhancementSettingsHistory(context) }
    val default = Prefs.Keys.BOOLEAN_DEFAULTS[key] ?: true
    var checked by remember(prefs, key) {
        mutableStateOf(prefs?.getBoolean(key, default) ?: history.checked(key, default))
    }
    DisposableEffect(prefs, key) {
        val targetPrefs = prefs ?: return@DisposableEffect onDispose {}
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changedPrefs, changedKey ->
            if (changedKey == key) {
                checked = changedPrefs.getBoolean(key, default)
            }
        }
        targetPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { targetPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    EtaSwitchPreference(
        title = title,
        summary = summary,
        checked = checked,
        onCheckedChange = { value ->
            // 同步提交；RemotePreferences.commit() 失败（binder 提交失败）时回滚 UI 状态，
            // 避免 UI 显示已切换而 hook 进程实际未收到。
            val targetPrefs = prefs ?: return@EtaSwitchPreference
            if (putBooleanSync(targetPrefs, key, value)) {
                checked = value
                history.recordCommittedBoolean(key, value)
                onCommitted?.invoke(value)
                if (key in Prefs.Keys.LOCAL_AGENT_KEYS) {
                    Prefs.reconcileAgentPreferences(EtaApp.serviceInstance)
                }
            } else {
                io.github.mangi.eta.ui.components.EtaToastCenter.show(
                    context.applicationContext,
                    context.getString(R.string.settings_write_failed),
                    Toast.LENGTH_SHORT,
                )
            }
        },
        startAction = icon?.let { glyph -> { EtaPreferenceIcon(icon = glyph, enabled = enabled, tint = iconTint) } },
        enabled = enabled,
    )
}

/**
 * 同步写入布尔值。RemotePreferences 的 [commit] 先更新本进程 map 再同步等待 binder 提交，
 * 失败（binder RemoteException）返回 false 但本进程 map 已被改写——此时 hook 进程收不到新值。
 * 返回是否提交成功，供调用方决定是否更新 UI。
 */
private fun putBooleanSync(
    prefs: SharedPreferences,
    key: String,
    value: Boolean
): Boolean =
    runCatching { prefs.edit().putBoolean(key, value).commit() }.getOrDefault(false)

private fun putStringSync(
    prefs: SharedPreferences,
    key: String,
    value: String
): Boolean =
    runCatching { prefs.edit().putString(key, value).commit() }.getOrDefault(false)

private fun PowerAssistantTarget.displayName(context: Context): String =
    when (this) {
        PowerAssistantTarget.OEM -> context.getString(R.string.power_assistant_system_default)
        PowerAssistantTarget.GEMINI -> "Gemini"
        PowerAssistantTarget.ETA -> "PANG"
    }

private fun isAgentAccessibilityEnabled(context: Context): Boolean {
    val expected = ComponentName(
        context,
        AgentAccessibilityService::class.java
    ).flattenToString()
    val enabledServices = android.provider.Settings.Secure.getString(
        context.contentResolver,
        android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ).orEmpty()
    return enabledServices.split(':').any { it.equals(expected, ignoreCase = true) }
}

@Composable
internal fun ExportDiagnosticsPreference() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var exportingDiagnostics by remember { mutableStateOf(false) }
    val savedText = stringResource(R.string.background_diagnostics_saved)
    val failedText = stringResource(R.string.background_diagnostics_failed)
    val exportDiagnostics = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) coroutineScope.launch {
            exportingDiagnostics = true
            val saved = runCatching { withContext(Dispatchers.IO) {
                val report = RuntimeDiagnostics.snapshot(context.applicationContext)
                requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(report) }
            } }.isSuccess
            exportingDiagnostics = false
            io.github.mangi.eta.ui.components.EtaToastCenter.show(context, if (saved) savedText else failedText, Toast.LENGTH_SHORT)
        }
    }

    EtaArrowPreference(
        title = stringResource(R.string.background_diagnostics_title),
        summary = stringResource(R.string.layout_background_diagnostics_summary),
        startAction = { EtaPreferenceIcon(icon = EtaSymbols.IosShare, tint = EtaPreferenceColors.Indigo) },
        enabled = !exportingDiagnostics,
        onClick = { exportDiagnostics.launch("Etax-diagnostics-${System.currentTimeMillis()}.json") },
    )
}
