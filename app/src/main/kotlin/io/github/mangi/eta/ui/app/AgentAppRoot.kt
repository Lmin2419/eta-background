package io.github.mangi.eta.ui.app
import io.github.mangi.eta.core.catchUnlessCancelled
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.ui.components.composer.LocalReferenceHost
import io.github.mangi.eta.ui.components.composer.ReferenceHost
import io.github.mangi.eta.ui.layout.*
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.app.hub.HubTab
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import io.github.mangi.eta.ui.screens.desktop.listed
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.agent.device.DeviceLocationProvider
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.agent.runtime.AgentRuntimeService
import io.github.mangi.eta.agent.runtime.StartupGuard
import io.github.mangi.eta.agent.runtime.AgentRuntimeWire
import io.github.mangi.eta.ui.screens.scheduled.ScheduledTaskDetailScreen
import io.github.mangi.eta.ui.screens.scheduled.ScheduledTaskEditorScreen
import io.github.mangi.eta.ui.screens.scheduled.ScheduledTasksScreen
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.data.model.Project
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.ui.AppearanceSettingsScreen
import io.github.mangi.eta.ui.CommonTaskLaunchRequest
import io.github.mangi.eta.ui.IncomingShareRequest
import io.github.mangi.eta.ui.SettingsScreen
import io.github.mangi.eta.ui.components.HomeConversationTopBar
import io.github.mangi.eta.ui.components.EtaAppOverlayHost
import io.github.mangi.eta.ui.screens.tasks.TasksScreen
import io.github.mangi.eta.agent.runtime.AgentExecutionService
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import io.github.mangi.eta.ui.components.chatCommands
import io.github.mangi.eta.ui.app.hub.GlobalSearchSources
import io.github.mangi.eta.ui.components.ChatCommandKind
import io.github.mangi.eta.ui.components.ChatCommandSource
import io.github.mangi.eta.ui.components.ChatHomeShortcuts
import io.github.mangi.eta.ui.model.latestContextUsage
import io.github.mangi.eta.ui.model.PermissionStatusUi
import io.github.mangi.eta.ui.model.ConversationModeUi
import io.github.mangi.eta.data.repository.CommonTask
import io.github.mangi.eta.ui.components.AgentConversationLoadState
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.model.AgentHomeAction
import io.github.mangi.eta.ui.model.AgentMemoryAction
import io.github.mangi.eta.ui.model.AgentSkillsAction
import io.github.mangi.eta.ui.model.AgentSystemEnhanceAction
import io.github.mangi.eta.ui.model.AgentToolsAction
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.model.LOCAL_NETWORK_PERMISSION_ITEM_ID
import io.github.mangi.eta.ui.model.PermissionHealthAction
import io.github.mangi.eta.ui.model.roleplayChatUi
import io.github.mangi.eta.ui.navigation.AgentNavigator
import io.github.mangi.eta.ui.navigation.PaneReturn
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.pages.providers.CommunityCatalogProviderScreen
import io.github.mangi.eta.ui.pages.providers.CommunityCatalogScreen
import io.github.mangi.eta.ui.pages.providers.ModelProviderDetailScreen
import io.github.mangi.eta.ui.pages.providers.ModelProviderListScreen
import io.github.mangi.eta.ui.screens.backup.DataBackupScreen
import io.github.mangi.eta.ui.screens.desktop.DesktopBridgeSettingsScreen
import io.github.mangi.eta.ui.screens.desktop.DesktopChatScreen
import io.github.mangi.eta.ui.screens.desktop.DesktopSessionsScreen
import io.github.mangi.eta.ui.screens.browser.AgentBrowserActivity
import io.github.mangi.eta.agent.browser.BrowserSessionRegistry
import io.github.mangi.eta.ui.screens.characters.CharacterDetailScreen
import io.github.mangi.eta.ui.screens.characters.CharacterEditorScreen
import io.github.mangi.eta.ui.screens.characters.CharacterLibraryScreen
import io.github.mangi.eta.ui.screens.characters.CharacterMemoryScreen
import io.github.mangi.eta.ui.screens.characters.CharacterPersonaScreen
import io.github.mangi.eta.ui.screens.enhance.SystemEnhanceScreen
import io.github.mangi.eta.ui.screens.home.AgentHomeScreen
import io.github.mangi.eta.ui.screens.mcp.McpServerDetailScreen
import io.github.mangi.eta.ui.screens.mcp.McpServerCallsScreen
import io.github.mangi.eta.ui.screens.mcp.McpServerHostScreen
import io.github.mangi.eta.ui.screens.mcp.McpServersScreen
import io.github.mangi.eta.ui.screens.memory.AgentMemoryScreen
import io.github.mangi.eta.ui.screens.permissions.PermissionHealthScreen
import io.github.mangi.eta.ui.screens.projects.ProjectEditorSheet
import io.github.mangi.eta.ui.screens.projects.ProjectEmptyChatState
import io.github.mangi.eta.ui.screens.settings.AssistantOverlaySettingsScreen
import io.github.mangi.eta.ui.screens.settings.ConversationTitleSettingsScreen
import io.github.mangi.eta.ui.screens.skills.AgentSkillsScreen
import io.github.mangi.eta.ui.screens.tasks.CommonTasksScreen
import io.github.mangi.eta.ui.screens.subagent.SubagentSettingsScreen
import io.github.mangi.eta.ui.screens.terminal.LinuxEnvironmentScreen
import io.github.mangi.eta.ui.screens.terminal.LinuxFilesScreen
import io.github.mangi.eta.ui.screens.terminal.SharedFoldersScreen
import io.github.mangi.eta.ui.screens.terminal.TerminalEntryScreen
import io.github.mangi.eta.ui.screens.terminal.WorkspaceScreen
import io.github.mangi.eta.ui.screens.imagegen.ImageGenGalleryScreen
import io.github.mangi.eta.ui.screens.imagegen.ImageGenSettingsScreen
import io.github.mangi.eta.ui.screens.tools.AgentToolsScreen
import io.github.mangi.eta.ui.screens.tools.WebToolsSettingsScreen
import io.github.mangi.eta.ui.voice.SpeechOssScreen
import io.github.mangi.eta.ui.voice.SpeechRecognitionScreen
import io.github.mangi.eta.ui.voice.SpeechSettingsScreen
import io.github.mangi.eta.ui.voice.SpeechSynthesisScreen
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.mangi.eta.ui.components.EtaTextField
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.rememberNavBackStack
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import io.github.mangi.eta.ui.components.EtaWindowDialog as WindowDialog

/**
 * Agent App 根组件：持有本地导航栈，并把 Screen actions 交给 [AgentAppState]。
 */
@Composable
fun AgentAppRoot(
    assistantConversationKey: String? = null,
    requestedConversationId: String? = null,
    composeReply: Boolean = false,
    newChat: Boolean = false,
    onNewChatOpened: () -> Unit = {},
    onRequestedConversationOpened: () -> Unit = {},
    requestedArchivedConversation: ArchivedConversationRequest? = null,
    onArchivedConversationOpened: () -> Unit = {},
    requestedScheduledTaskId: String? = null,
    onScheduledTaskOpened: () -> Unit = {},
    sharedContent: IncomingShareRequest? = null,
    onSharedContentAccepted: () -> Unit = {},
    openSpeechSettings: Boolean = false,
    openTerminal: Boolean = false,
    openMcpServerHost: Boolean = false,
    openIslandCalibration: Boolean = false,
    onIslandCalibrationOpened: () -> Unit = {},
    onTerminalOpened: () -> Unit = {},
    onSpeechSettingsOpened: () -> Unit = {},
    onMcpServerHostOpened: () -> Unit = {},
    onAssistantConversationOpened: (Boolean) -> Unit = {},
    requestedCommonTask: CommonTaskLaunchRequest? = null,
    onCommonTaskConsumed: (String) -> Boolean = { false },
    initialRoute: AppRoute = AppRoute.Home,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val uiScope = rememberCoroutineScope()
    val backStack = if (initialRoute == AppRoute.Home) rememberNavBackStack<AppRoute>(AppRoute.Home)
        else rememberNavBackStack<AppRoute>(AppRoute.Home, initialRoute)
    val appViewModel = viewModel<AgentAppViewModel>(factory = AgentAppViewModel.Factory)
    val agentState = appViewModel.state
    if (agentState == null) {
        AgentConversationLoadState(
            isLoading = !appViewModel.conversationStartupFailed,
            failed = appViewModel.conversationStartupFailed,
            onRetry = appViewModel::loadInitialConversations,
            modifier = Modifier.background(io.github.mangi.eta.ui.theme.EtaTheme.colors.canvas),
        )
        return
    }
    LaunchedEffect(openSpeechSettings) {
        if (openSpeechSettings) {
            if (backStack.lastOrNull() != AppRoute.SpeechSettings) backStack.add(AppRoute.SpeechSettings)
            onSpeechSettingsOpened()
        }
    }
    LaunchedEffect(openTerminal) {
        if (openTerminal) {
            if (backStack.lastOrNull() != AppRoute.Terminal) backStack.add(AppRoute.Terminal)
            onTerminalOpened()
        }
    }
    // 已配对电脑时，主界面侧栏显示「电脑」入口和运行中数量（不会因此连接电脑）。
    val appContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { io.github.mangi.eta.agent.remote.DesktopBridge.prepare(appContext) }
    }
    val desktopConfig by io.github.mangi.eta.agent.remote.DesktopBridge.config.collectAsState()
    val desktopRows by io.github.mangi.eta.agent.remote.DesktopBridge.sessions.collectAsState()
    // 电脑同步的通知：空字符串打开会话列表，否则直接打开那个电脑会话。
    val desktopRequest by io.github.mangi.eta.agent.remote.DesktopLinkNav.requests.collectAsState()
    LaunchedEffect(desktopRequest) {
        val target = desktopRequest ?: return@LaunchedEffect
        io.github.mangi.eta.agent.remote.DesktopLinkNav.consume()
        val chat = target.takeIf { it.isNotEmpty() }?.let { AppRoute.DesktopChat(it) }
        val top = backStack.lastOrNull()
        if (chat != null && top == chat) return@LaunchedEffect
        if (backStack.none { it == AppRoute.DesktopSessions }) backStack.add(AppRoute.DesktopSessions)
        else while (backStack.size > 1 && backStack.last() != AppRoute.DesktopSessions) backStack.removeAt(backStack.lastIndex)
        if (chat != null) backStack.add(chat)
    }
    // 设置类页面与上游一致，整页打开（大标题随滚动收缩）；选择类操作用小窗菜单和半窗。
    LaunchedEffect(openMcpServerHost) {
        if (openMcpServerHost) {
            if (backStack.lastOrNull() != AppRoute.McpServerHost) backStack.add(AppRoute.McpServerHost)
            onMcpServerHostOpened()
        }
    }
    LaunchedEffect(openIslandCalibration) {
        if (openIslandCalibration) {
            if (backStack.lastOrNull() != AppRoute.IslandCalibration) backStack.add(AppRoute.IslandCalibration)
            onIslandCalibrationOpened()
        }
    }
    val navigator = remember(backStack) { AgentNavigator(backStack) }
    var navigationResetKey by rememberSaveable { mutableIntStateOf(0) }
    val runtimeActive by AgentRuntimeService.keepScreenOn.collectAsState()
    val view = LocalView.current
    // runtimeActive 已经按「运行期间保持屏幕常亮」开关算过。
    val keepScreenOn = backStack.lastOrNull() == AppRoute.Home &&
        agentState.homeState.isStreaming && runtimeActive
    DisposableEffect(view, keepScreenOn) {
        view.keepScreenOn = keepScreenOn
        onDispose { view.keepScreenOn = false }
    }
    val skills = appViewModel.skills
    val memory = appViewModel.memory
    val commonTasks = appViewModel.commonTasks
    val shortcutPreferences = remember { context.getSharedPreferences("eta_home_ui", android.content.Context.MODE_PRIVATE) }
    var recentTaskIds by remember { mutableStateOf(shortcutPreferences.getString("recent_tasks", "").orEmpty().split(',').filter(String::isNotBlank)) }
    fun rememberTaskUse(id: String) {
        recentTaskIds = (listOf(id) + recentTaskIds.filterNot { it == id }).take(20)
        shortcutPreferences.edit().putString("recent_tasks", recentTaskIds.joinToString(",")).apply()
    }
    LaunchedEffect(Unit) { commonTasks.refresh() }

    val permissionHealth = appViewModel.permissionHealth
    val toolsState = remember { buildToolsState(context) }
    val characterStore = viewModel<CharacterLibraryViewModel>().store
    val communityCatalogStore = viewModel<CommunityCatalogViewModel>().store
    val requestExecutionNotifications = rememberExecutionNotificationRequest()
    val requestLocalNetworkPermission = rememberLocalNetworkPermissionRequest(permissionHealth::refreshPermissionHealth)
    // 28.3（跟上游 a7586c9f）：运行时权限被「不再询问」挡住时，系统不弹框，直接跳到应用详情页。
    var runtimePermissionAttempt by remember { mutableStateOf<Pair<List<String>, Boolean>?>(null) }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val attempt = runtimePermissionAttempt
        runtimePermissionAttempt = null
        permissionHealth.refreshPermissionHealth()
        if (attempt != null) {
            val (requested, hadRationaleBefore) = attempt
            val stillDenied = requested.any { results[it] != true }
            val activity = context.findHostActivity()
            val hasRationaleAfter = activity != null && requested.any { activity.shouldShowRequestPermissionRationale(it) }
            if (stillDenied && !hadRationaleBefore && !hasRationaleAfter) openAppDetailsSettings(context)
        }
    }
    val requestOrOpenRuntimePermissions: (Array<String>, Boolean) -> Unit = { permissions, alreadyGranted ->
        if (alreadyGranted) {
            openAppDetailsSettings(context)
        } else {
            val activity = context.findHostActivity()
            val hadRationaleBefore = activity != null && permissions.any { activity.shouldShowRequestPermissionRationale(it) }
            runtimePermissionAttempt = permissions.toList() to hadRationaleBefore
            locationPermissionLauncher.launch(permissions)
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                RootAccess.refresh(context)
                permissionHealth.refreshPermissionHealth()
                agentState.refreshRuntimeResults()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 告诉后台服务用户正在看哪个对话：在这个对话里完成的任务不再弹完成横幅。
    val lifecycleState by lifecycleOwner.lifecycle.currentStateFlow.collectAsState()
    val onHomeScreen = lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && backStack.lastOrNull() == AppRoute.Home
    // 首页和电脑会话页顶部都有任务胶囊与「已完成 · 查看」提示条：停在这两处时不再重复弹系统横幅 / 电脑完成通知。
    val onChatScreen = lifecycleState.isAtLeast(Lifecycle.State.RESUMED) &&
        (backStack.lastOrNull() == AppRoute.Home || backStack.lastOrNull() is AppRoute.DesktopChat)
    val foregroundConversation = if (onHomeScreen) agentState.conversationPaneState.selectedConversationId else null
    SideEffect {
        io.github.mangi.eta.agent.runtime.ForegroundConversation.id = foregroundConversation
        // 打开了这个对话就算看过：清掉它的「完成未读」圆点。
        foregroundConversation?.let(io.github.mangi.eta.agent.runtime.FinishedUnseen::clear)
        io.github.mangi.eta.agent.runtime.ForegroundConversation.homeVisible = onChatScreen
    }
    DisposableEffect(Unit) {
        onDispose {
            io.github.mangi.eta.agent.runtime.ForegroundConversation.id = null
            io.github.mangi.eta.agent.runtime.ForegroundConversation.homeVisible = false
        }
    }

    var tasksPanelOpen by rememberSaveable { mutableStateOf(false) }
    val wideHome = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() >= 840.dp }
    val taskCount by remember { AgentExecutionService.taskSnapshots.map { cards -> cards.count { !it.completed } }.distinctUntilChanged() }.collectAsState(0)
    var conversationPaneOpen by rememberSaveable { mutableStateOf(false) }
    // 从哪个对话点「+」来到工作台：工作台上按返回回到这里（WorkbenchBack）。
    val searchState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var returnToSearch by rememberSaveable { mutableStateOf(false) }
    var workbenchReturnId by rememberSaveable { mutableStateOf<String?>(null) }
    // 16 号方案：主页（对话、任务、电脑、我四个标签）。没打开对话时显示；打开对话是全屏对话页，返回回到主页。
    val hubPrefs = remember {
        context.getSharedPreferences("eta_hub", android.content.Context.MODE_PRIVATE).also { prefs ->
            // 30 号（2026121802）：底栏改成「对话」+ 三格，旧版两格的存值作废，一律从新默认（项目 · 电脑 · 任务）开始。
            val bar = io.github.mangi.eta.ui.app.hub.HubBar
            if (prefs.contains(bar.LEGACY_PREF_KEY)) prefs.edit().remove(bar.LEGACY_PREF_KEY).apply()
        }
    }
    var hubTab by rememberSaveable { mutableStateOf(io.github.mangi.eta.ui.app.hub.HubTab.Chat) }
    // 30 号底栏：「对话」固定，后三格可换（默认项目 · 电脑 · 任务）。
    var hubBarStored by remember { mutableStateOf(hubPrefs.getString(io.github.mangi.eta.ui.app.hub.HubBar.PREF_KEY, null)) }
    var hubBarEditing by rememberSaveable { mutableStateOf(false) }
    // 30 号侧栏：主页左上 ≡ 或在「对话」页向右滑拉出；「查看全部」打开「对话」标签的第二层「全部对话」。
    var hubDrawerOpen by rememberSaveable { mutableStateOf(false) }
    val hubManage = rememberSaveable { mutableStateOf(false) }
    var paneReturn by rememberSaveable { mutableStateOf(PaneReturn.Current) }
    val hubBarSlots = io.github.mangi.eta.ui.app.hub.HubBar.decode(hubBarStored)
    val hubBarTabs = io.github.mangi.eta.ui.app.hub.HubBar.tabs(hubBarSlots)
    fun saveHubBar(slots: List<io.github.mangi.eta.ui.app.hub.HubTab?>?) {
        val value = slots?.let(io.github.mangi.eta.ui.app.hub.HubBar::encode)
        hubPrefs.edit().apply {
            if (value == null) remove(io.github.mangi.eta.ui.app.hub.HubBar.PREF_KEY)
            else putString(io.github.mangi.eta.ui.app.hub.HubBar.PREF_KEY, value)
        }.apply()
        hubBarStored = value
        hubBarEditing = false
    }
    var hubDictationPending by remember { mutableStateOf(false) }
    val draftRelay = remember { io.github.mangi.eta.ui.components.HomeDraftRelay() }
    var newDraftGeneration by rememberSaveable { mutableIntStateOf(0) }
    var showHub by rememberSaveable {
        mutableStateOf(io.github.mangi.eta.ui.app.hub.HubLaunch.showHubOnColdStart(
            hubPrefs.getLong("left_at", 0L), hubPrefs.getBoolean("left_in_chat", false), System.currentTimeMillis()))
    }
    LaunchedEffect(showHub) {
        if (showHub) paneReturn = PaneReturn.Current
        if (showHub) {
            hubDictationPending = false
            returnToSearch = false
        }
    }
    // 记下离开的时间；离开超过半小时再回来就回主页（正在输出时不打扰）。
    val hubLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(hubLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            val inChat = !showHub && navigator.current() == AppRoute.Home
            when (event) {
                Lifecycle.Event.ON_STOP -> hubPrefs.edit().putLong("left_at", System.currentTimeMillis())
                    .putBoolean("left_in_chat", inChat).apply()
                Lifecycle.Event.ON_START -> if (io.github.mangi.eta.ui.app.hub.HubLaunch.returnToHubOnResume(
                        hubPrefs.getLong("left_at", 0L), System.currentTimeMillis(), inChat, agentState.homeState.isStreaming)) {
                    hubTab = io.github.mangi.eta.ui.app.hub.HubTab.Chat
                    showHub = true
                }
                else -> Unit
            }
        }
        hubLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { hubLifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var conversationRenameTarget by remember { mutableStateOf<ConversationSummaryUi?>(null) }
    // 09 第五期 5.1：消息多选的状态放在根上，标题胶囊菜单和消息列表共用。
    val findMessages = remember(agentState.conversationPaneState.selectedConversationId) { io.github.mangi.eta.ui.components.ChatFindState() }
    val messageSelection = remember { io.github.mangi.eta.ui.components.MessageSelectionState() }

    var conversationExportTarget by remember { mutableStateOf<ConversationSummaryUi?>(null) }
    var messageDeleteTarget by remember { mutableStateOf<MessageMutationTarget?>(null) }
    /** 28.13：正在编辑的项目（分组）。id 为 null 是新建。 */
    var projectEditor by remember { mutableStateOf<ProjectEditorTarget?>(null) }
    var messageRegenerateTarget by remember { mutableStateOf<MessageMutationTarget?>(null) }
    val conversationExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        val target = conversationExportTarget
        conversationExportTarget = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        uiScope.launch {
            try {
                val markdown = agentState.exportConversationMarkdown(target.id)
                    ?: error(resources.getString(R.string.conversation_export_failed))
                val output = context.contentResolver.openOutputStream(uri)
                    ?: error(resources.getString(R.string.conversation_export_failed))
                withContext(Dispatchers.IO) {
                    output.use { it.write(markdown.toByteArray(Charsets.UTF_8)) }
                }
                io.github.mangi.eta.ui.components.EtaToastCenter.show(
                    context,
                    resources.getString(R.string.conversation_exported),
                    Toast.LENGTH_SHORT,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                io.github.mangi.eta.ui.components.EtaToastCenter.show(
                    context,
                    resources.getString(R.string.conversation_export_failed),
                    Toast.LENGTH_LONG,
                )
            }
        }
    }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(Unit) {
        RuntimeConfigRepository.ensureDefaults(EtaApp.serviceInstance)
    }

    var focusNewDraft by rememberSaveable { mutableStateOf(false) }
    var pendingComposeId by rememberSaveable { mutableStateOf<String?>(null) }
    fun submitSavedTask(task: CommonTask, instruction: String, requestId: String) {
        if (!agentState.startCommonTask(task.id, instruction, requestId)) return
        rememberTaskUse(task.id)
        showHub = false
        tasksPanelOpen = false
        requestExecutionNotifications()
        conversationPaneOpen = false
        navigator.popToHome()
    }

    fun requestSavedTask(task: CommonTask, requestId: String) {
        if (task.parameterized && io.github.mangi.eta.data.repository.TaskParameters.names(task.instruction).isNotEmpty()) {
            commonTasks.requestParameters(task, requestId)
        } else {
            commonTasks.dismissParameters()
            submitSavedTask(task, task.instruction, requestId)
        }
    }

    commonTasks.parameterRequest?.let { request ->
        androidx.compose.runtime.key(request.requestId) {
            io.github.mangi.eta.ui.screens.tasks.TaskParameterDialog(request.task, commonTasks::dismissParameters) { instruction ->
                commonTasks.dismissParameters()
                submitSavedTask(request.task, instruction, request.requestId)
            }
        }
    }

    LaunchedEffect(requestedCommonTask?.requestId) {
        val request = requestedCommonTask ?: return@LaunchedEffect
        val task = try {
            commonTasks.resolveShortcut(request.taskId, request.token)
        } catch (cancelled: CancellationException) { throw cancelled
        } catch (_: Exception) { null }
        // Consume after the cancellable read, before submitting; recreation cannot replay the Intent.
        // A newer navigation request can arrive while the file read is in flight.
        if (!onCommonTaskConsumed(request.requestId)) return@LaunchedEffect
        if (task == null) {
            io.github.mangi.eta.ui.components.EtaToastCenter.show(context, R.string.common_tasks_missing, Toast.LENGTH_LONG)
        } else requestSavedTask(task, request.requestId)
    }
    LaunchedEffect(requestedConversationId, composeReply) {
        val conversationId = requestedConversationId ?: return@LaunchedEffect
        focusNewDraft = false
        if (agentState.openConversationById(conversationId)) {
            showHub = false
            tasksPanelOpen = false
            pendingComposeId = conversationId.takeIf { composeReply }
            conversationPaneOpen = false
            navigator.popToHome()
        } else {
            io.github.mangi.eta.ui.components.EtaToastCenter.show(context, R.string.launcher_conversation_missing)
        }
        onRequestedConversationOpened()
    }

    // Home 包含主页和会话两层。外部交接要展示刚载入的会话或草稿。
    fun revealIncomingConversation() {
        focusManager.clearFocus()
        pendingComposeId = null
        focusNewDraft = false
        hubDictationPending = false
        returnToSearch = false
        workbenchReturnId = null
        paneReturn = PaneReturn.Current
        tasksPanelOpen = false
        conversationPaneOpen = false
        hubDrawerOpen = false
        hubTab = HubTab.Chat
        showHub = false
        navigator.popToHome()
    }

    LaunchedEffect(requestedArchivedConversation) {
        val request = requestedArchivedConversation ?: return@LaunchedEffect
        // 外部入口的结果要先导入归档才有会话；找不到时停在当前界面，不切到无关的会话。
        if (agentState.openArchivedConversation(request.source, request.conversationKey)) {
            revealIncomingConversation()
        }
        onArchivedConversationOpened()
    }

    LaunchedEffect(requestedScheduledTaskId) {
        val taskId = requestedScheduledTaskId ?: return@LaunchedEffect
        conversationPaneOpen = false
        navigator.push(AppRoute.ScheduledTaskDetail(taskId))
        onScheduledTaskOpened()
    }

    LaunchedEffect(assistantConversationKey) {
        val conversationKey = assistantConversationKey ?: return@LaunchedEffect
        val opened = agentState.openAssistantConversation(conversationKey)
        if (opened) revealIncomingConversation()
        onAssistantConversationOpened(opened)
    }

    LaunchedEffect(sharedContent) {
        val request = sharedContent ?: return@LaunchedEffect
        if (backStack.lastOrNull() != AppRoute.Home) navigationResetKey++
        newDraftGeneration++
        revealIncomingConversation()
        agentState.acceptSharedContent(request)
        onSharedContentAccepted()
    }

    fun pushRoute(
        route: AppRoute,
        restoreConversationPaneOnBack: Boolean = conversationPaneOpen,
    ) {
        conversationPaneOpen = restoreConversationPaneOnBack
        navigator.push(route)
    }

    /** 从项目进入终端时新会话落在项目目录并复用该项目的会话；无项目入口只清除项目上下文。 */
    fun openTerminal(project: Project?) {
        val target = project?.let { TerminalProjectTarget.of(context, it) }
        appViewModel.terminalStore.focusProject(target)
        appViewModel.consoleStore.focusProject(target)
        pushRoute(AppRoute.Terminal)
    }

    fun popRoute() {
        if (!navigator.pop()) {
            // 和首页一样退到后台，不关掉页面：关掉会把界面这层整个收掉，回来要重新加载，后台任务也得重新对账。
            (context as? Activity)?.moveTaskToBack(true)
        }
    }

    // 31.2：PANG 上次意外退出（崩溃或卡死，不含内存不足被关）时提示一次，点「查看」打开本地诊断。
    val lastExitText = stringResource(R.string.crash_notice_last_exit)
    val lastExitAction = stringResource(R.string.crash_notice_view)
    LaunchedEffect(Unit) {
        kotlinx.coroutines.withTimeoutOrNull(5_000) { StartupGuard.exitsCollected.await() }
        val crash = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { StartupGuard.unseenCrash(io.github.mangi.eta.agent.runtime.LocalCrashLog(appContext).records()) }
                .getOrNull()
        } ?: return@LaunchedEffect
        StartupGuard.markSeen(crash.time)
        io.github.mangi.eta.ui.components.EtaToastCenter.showAction(lastExitText, lastExitAction) {
            pushRoute(AppRoute.LocalDiagnostics)
        }
    }

    fun selectConversation(conversationId: String) {
        draftRelay.trip = null
        paneReturn = PaneReturn.Current
        returnToSearch = false
        hubDictationPending = false
        showHub = false
        workbenchReturnId = null
        tasksPanelOpen = false
        focusManager.clearFocus()
        agentState.selectConversation(conversationId)
        navigator.popToHome()
        conversationPaneOpen = false
    }

    fun createConversation(initialInput: String = "", projectId: String? = null) {
        paneReturn = PaneReturn.Current
        returnToSearch = false
        focusNewDraft = false
        hubDictationPending = false
        // 从主页点「新对话」进来：返回回到主页，不回到别的对话。
        workbenchReturnId = if (showHub) null else WorkbenchBack.returnTargetOnNew(agentState.conversationPaneState.selectedConversationId, workbenchReturnId)
        showHub = false
        tasksPanelOpen = false
        if (!draftRelay.departing) focusManager.clearFocus()
        newDraftGeneration++
        agentState.createConversation(initialInput, projectId)
        navigator.popToHome()
        conversationPaneOpen = false
    }

    LaunchedEffect(newChat) {
        if (newChat) {
            createConversation()
            pendingComposeId = null
            focusNewDraft = composeReply
            onNewChatOpened()
        }
    }

    fun openConversationBrowser() {
        focusManager.clearFocus()
        val sessionKey = agentState.conversationPaneState.selectedConversationId
            ?: BrowserSessionRegistry.MANUAL_SESSION_KEY
        context.startActivity(AgentBrowserActivity.createIntent(context, sessionKey))
    }

    fun runHomeTask(task: CommonTask) {
        if (navigator.current() == AppRoute.Home || navigator.current() is AppRoute.Tasks) {
            requestSavedTask(task, UUID.randomUUID().toString())
        }
    }

    fun openArchivedTask(source: String, key: String) {
        uiScope.launch {
            if (agentState.openArchivedConversation(source, key)) {
                showHub = false
                tasksPanelOpen = false
                conversationPaneOpen = false
                navigator.popToHome()
            }
        }
    }

    // 技能、记忆页的操作（整页路由和底部标签共用；[back] 是各自的返回）。
    fun onSkillsAction(action: AgentSkillsAction, back: () -> Unit) {
        when (action) {
            AgentSkillsAction.NavigateBack -> back()
            is AgentSkillsAction.ImportZip -> skills.importSkillZip(action.uri, action.archiveSha256)
            AgentSkillsAction.ConfirmZipReplacement -> skills.confirmSkillZipReplacement()
            AgentSkillsAction.CancelZipReplacement -> skills.cancelSkillZipReplacement()
            AgentSkillsAction.DismissNotice -> skills.dismissSkillNotice()
            is AgentSkillsAction.ToggleSkill -> skills.toggleSkill(action.skillId, action.enabled)
            is AgentSkillsAction.DeleteSkill -> skills.deleteSkill(action.skillId)
            is AgentSkillsAction.ReinstallBuiltin -> skills.reinstallBuiltin(action.skillId)
        }
    }

    fun onMemoryAction(action: AgentMemoryAction, back: () -> Unit) {
        when (action) {
            AgentMemoryAction.NavigateBack -> back()
            is AgentMemoryAction.ToggleEnabled -> memory.setMemoryEnabled(action.enabled)
            is AgentMemoryAction.DraftChanged -> memory.updateMemoryDraft(action.content)
            AgentMemoryAction.Save -> memory.saveMemory()
            AgentMemoryAction.Clear -> memory.clearMemory()
            AgentMemoryAction.DismissNotice -> memory.dismissMemoryNotice()
        }
    }

    // 17.1 上手引导：「模型可用」= 有启用的服务商填了密钥或登录了账号。
    suspend fun onboardingModelReady(): Boolean = withContext(Dispatchers.IO) {
        catchUnlessCancelled {
            io.github.mangi.eta.ui.app.hub.Onboarding.modelReady(io.github.mangi.eta.data.repository.ProviderRepository.allProviders()) { provider ->
                catchUnlessCancelled {
                    io.github.mangi.eta.data.repository.ProviderCredentialRepository.account(provider.id, provider.authMode) != null
                }.getOrDefault(false)
            }
        }.getOrDefault(true)
    }

    /** 引导最后一步：安卓看手机型号，卓易通用一个不需要操作屏幕的对话示例。 */
    fun runSampleTask(harmony: Boolean) {
        navigator.popToHome()
        val instruction = resources.getString(io.github.mangi.eta.ui.app.hub.Onboarding.sampleTask(
            harmony, io.github.mangi.eta.agent.device.RootAccess.isGranted,
        ))
        if (agentState.startCommonTask("onboarding_sample", instruction, UUID.randomUUID().toString())) {
            showHub = false
            requestExecutionNotifications()
        }
    }

    // 新装第一次打开、还没有可用模型时自动打开一次引导；老用户升级上来只记一下「看过了」。
    LaunchedEffect(Unit) {
        if (!io.github.mangi.eta.ui.app.hub.Onboarding.autoShowEnabled ||
            hubPrefs.getBoolean(io.github.mangi.eta.ui.app.hub.Onboarding.PREF_SEEN, false)) return@LaunchedEffect
        val ready = onboardingModelReady()
        hubPrefs.edit().putBoolean(io.github.mangi.eta.ui.app.hub.Onboarding.PREF_SEEN, true).apply()
        if (io.github.mangi.eta.ui.app.hub.Onboarding.shouldAutoShow(seen = false, modelReady = ready)) pushRoute(AppRoute.Onboarding)
    }

    // 17.3：这条回答是回应哪句话的（往前找最近的一条用户消息）。
    fun promptBefore(messageId: String): String? = turnPromptBefore(agentState.homeState.messages, messageId)

    val turnReuse = io.github.mangi.eta.ui.components.TurnReuseSupport(
        onSaveAsCommon = { id ->
            val prompt = promptBefore(id)
            if (prompt == null) io.github.mangi.eta.ui.components.EtaToastCenter.show(context, R.string.turn_no_prompt)
            else commonTasks.save(null, prompt.lineSequence().first().take(24), prompt.take(io.github.mangi.eta.data.repository.CommonTaskRepository.MAX_INSTRUCTION_LENGTH)) {
                io.github.mangi.eta.ui.components.EtaToastCenter.show(context, R.string.turn_saved_common)
            }
        },
        onRepeatDaily = { id ->
            val prompt = promptBefore(id)
            if (prompt == null) io.github.mangi.eta.ui.components.EtaToastCenter.show(context, R.string.turn_no_prompt)
            else pushRoute(AppRoute.ScheduledTaskEditor(prompt = prompt))
        },
        onRemember = { agentState.sendCurrentMessage(resources.getString(R.string.turn_remember_prompt)) },
    )

    fun openTasks() {
        conversationPaneOpen = false
        // 16 号方案：任务是主页的一个标签（17.0：底部没放「任务」时打开整页）。
        if (navigator.current() == AppRoute.Home && io.github.mangi.eta.ui.app.hub.HubTab.Tasks in hubBarTabs) {
            hubTab = io.github.mangi.eta.ui.app.hub.HubTab.Tasks; showHub = true
        } else pushRoute(AppRoute.Tasks())
    }

    fun exportCurrentConversation() {
        val id = agentState.conversationPaneState.selectedConversationId ?: return
        val target = agentState.conversationPaneState.conversations.firstOrNull { it.id == id }
            ?: ConversationSummaryUi(id, resources.getString(R.string.conversation_export_default_name), "", "", mode = ConversationModeUi.Chat)
        conversationExportTarget = target
        conversationExportLauncher.launch(ConversationMarkdownExporter.defaultFileName(target.title.ifBlank { target.preview },
            resources.getString(R.string.conversation_export_default_name)))
    }

    val paneManagementActions = remember(agentState) {
        io.github.mangi.eta.ui.components.PaneManagementActions(
            delete = agentState::deleteConversations,
            recentlyDeleted = agentState.recentlyDeleted,
            restore = agentState::restoreConversations,
            deleteForever = agentState::deleteConversationsForever,
            archive = agentState::archiveConversations,
            unarchive = agentState::unarchiveConversations,
            pin = agentState::setConversationsPinned,
            moveToGroup = agentState::moveConversationsToGroup,
            createGroup = agentState::createConversationGroup,
            renameGroup = agentState::renameConversationGroup,
            toggleGroup = agentState::toggleConversationGroup,
            reorderGroup = agentState::moveConversationGroup,
            deleteGroup = agentState::deleteConversationGroup,
            editProject = { id -> projectEditor = ProjectEditorTarget(id) },
            newConversationInProject = { id -> createConversation(projectId = id) },
        )
    }

    /** 16 号方案的主页：对话、任务、电脑、我。 */
    @Composable
    fun HubPage() {
        val hubLifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
        val target = io.github.mangi.eta.ui.app.hub.HubLaunch.backTarget(hubTab)
        androidx.navigationevent.compose.NavigationBackHandler(
            androidx.navigationevent.compose.rememberNavigationEventState(androidx.navigationevent.NavigationEventInfo.None),
            // 对话页盖在上面时（20.1 起首页留在下面）不接返回。
            isBackEnabled = hubLifecycle == Lifecycle.State.RESUMED && navigator.current() == AppRoute.Home &&
                !io.github.mangi.eta.ui.navigation.LocalEtaLevelCovered.current,
            onBackCompleted = { if (target != null) hubTab = target else (context as? Activity)?.moveTaskToBack(true) },
        )
        val desktopApprovals by io.github.mangi.eta.agent.remote.DesktopBridge.approvals.collectAsState()
        val desktopQuestions by io.github.mangi.eta.agent.remote.DesktopBridge.questions.collectAsState()
        val pending = permissionHealth.permissionHealthState.items.count { it.status != PermissionStatusUi.Available }
        val workspace = rememberPaneWorkspaceActions(
            onNewConversation = ::createConversation, onOpenCommonTasks = ::openTasks,
            onOpenTerminal = { pushRoute(AppRoute.Terminal) }, onOpenBrowser = { openConversationBrowser() },
            runningTaskCount = taskCount, permissionsPending = pending,
            onOpenDesktop = if (desktopConfig?.isComplete == true) ({
                if (io.github.mangi.eta.ui.app.hub.HubTab.Desktop in hubBarTabs) hubTab = io.github.mangi.eta.ui.app.hub.HubTab.Desktop
                else pushRoute(AppRoute.DesktopSessions)
            }) else null,
            desktopRunning = desktopRows.rows.count { it.busy && it.listed },
            onOpenDesktopSession = { id -> pushRoute(AppRoute.DesktopChat(id)) },
        )
        val modelLabel = agentState.modelPickerState.selectedModel?.let { model ->
            listOfNotNull(model.displayName.ifBlank { model.id },
                agentState.homeState.reasoningEffort.takeIf { it != io.github.mangi.eta.data.model.ReasoningEffort.OFF }
                    ?.let { stringResource(R.string.hub_effort_on) }).joinToString(" · ")
        }
        androidx.compose.runtime.CompositionLocalProvider(
            io.github.mangi.eta.ui.components.LocalPaneManagement provides paneManagementActions,
            io.github.mangi.eta.ui.components.LocalPaneWorkspace provides workspace,
        ) {
            // 底部换掉了当前标签：回到「对话」。
            LaunchedEffect(hubBarTabs) { if (hubTab !in hubBarTabs) hubTab = io.github.mangi.eta.ui.app.hub.HubTab.Chat }
            val backToChat = { hubTab = io.github.mangi.eta.ui.app.hub.HubTab.Chat }
            // 首页右上和侧栏底部的搜索：全局搜索（对话标题、常用任务、技能、设置一起搜）。
            val openSearch: () -> Unit = {
                hubDrawerOpen = false
                searchState.removeState("results")
                returnToSearch = false
                pushRoute(AppRoute.SettingsSearch)
            }
            val chatActions = io.github.mangi.eta.ui.app.hub.ChatHubActions(
                    onCompose = ::createConversation,
                    onSendPrompt = { prompt ->
                        createConversation(prompt)
                        requestExecutionNotifications()
                        agentState.sendCurrentMessage(prompt)
                    },
                    commonTasks = commonTasks.tasks,
                    onRunCommonTask = ::runHomeTask,
                    onVoice = {
                        createConversation()
                        hubDictationPending = true
                    },
                    onOpenTasks = ::openTasks,
                    onSearchChange = { query -> agentState.updateSearchQuery(query) },
                    onConversationSelected = { id -> hubDrawerOpen = false; selectConversation(id) },
                    onConversationRename = { conversationRenameTarget = it },
                    onConversationExport = { conversation ->
                        conversationExportTarget = conversation
                        conversationExportLauncher.launch(ConversationMarkdownExporter.defaultFileName(
                            conversation.title.ifBlank { conversation.preview },
                            resources.getString(R.string.conversation_export_default_name)))
                    },
                    onConversationDelete = { agentState.deleteConversation(it.id) },
                    onOpenSettings = { pushRoute(AppRoute.Settings) },
                    onOpenModelProviders = { pushRoute(AppRoute.ModelProviders) },
                    onOpenTools = { pushRoute(AppRoute.Tools) },
                    onOpenSkills = { pushRoute(AppRoute.Skills) },
                    onOpenCharacters = { pushRoute(AppRoute.Characters) },
                    onOpenPermissions = { pushRoute(AppRoute.Permissions) },
                    onOpenDrawer = { hubDrawerOpen = true },
                    onSearch = openSearch,
                )
            // 侧栏「更多」：在底栏上的直接换到那个标签，不在的打开整页。
            fun openTabOr(tab: io.github.mangi.eta.ui.app.hub.HubTab, fallback: () -> Unit) {
                hubDrawerOpen = false
                if (tab in hubBarTabs) hubTab = tab else fallback()
            }
            val entry = { icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tab: io.github.mangi.eta.ui.app.hub.HubTab?, open: () -> Unit ->
                io.github.mangi.eta.ui.app.hub.PangSidebarEntry(icon, label, tab, open)
            }
            val sym = io.github.mangi.eta.ui.components.EtaSymbols
            val sidebarEntries = buildList {
                if (io.github.mangi.eta.ui.app.hub.HubTab.Projects !in hubBarTabs) add(entry(sym.Folder, stringResource(R.string.hub_tab_projects), io.github.mangi.eta.ui.app.hub.HubTab.Projects) {
                    hubDrawerOpen = false; hubTab = io.github.mangi.eta.ui.app.hub.HubTab.Chat; hubManage.value = true })
                if (io.github.mangi.eta.ui.app.hub.HubTab.Desktop !in hubBarTabs) add(entry(sym.Computer, stringResource(R.string.hub_tab_desktop), io.github.mangi.eta.ui.app.hub.HubTab.Desktop) {
                    openTabOr(io.github.mangi.eta.ui.app.hub.HubTab.Desktop) { pushRoute(AppRoute.DesktopSessions) } })
                if (io.github.mangi.eta.ui.app.hub.HubTab.Tasks !in hubBarTabs) add(entry(sym.TaskAlt, stringResource(R.string.hub_tab_tasks), io.github.mangi.eta.ui.app.hub.HubTab.Tasks) {
                    hubDrawerOpen = false; openTasks() })
                add(entry(sym.Image, stringResource(R.string.hub_tab_images), io.github.mangi.eta.ui.app.hub.HubTab.Images) { openTabOr(io.github.mangi.eta.ui.app.hub.HubTab.Images) { pushRoute(AppRoute.ImageGenGallery) } })
                add(entry(sym.Inventory2, stringResource(R.string.artifact_library_title), null) {
                    hubDrawerOpen = false; pushRoute(AppRoute.ArtifactLibrary())
                })
                add(entry(sym.Schedule, stringResource(R.string.hub_tab_scheduled), io.github.mangi.eta.ui.app.hub.HubTab.Scheduled) { openTabOr(io.github.mangi.eta.ui.app.hub.HubTab.Scheduled) { pushRoute(AppRoute.ScheduledTasks) } })
                add(entry(sym.MenuBook, stringResource(R.string.hub_tab_skills), io.github.mangi.eta.ui.app.hub.HubTab.Skills) { openTabOr(io.github.mangi.eta.ui.app.hub.HubTab.Skills) { pushRoute(AppRoute.Skills) } })
                add(entry(sym.Neurology, stringResource(R.string.hub_tab_memory), io.github.mangi.eta.ui.app.hub.HubTab.Memory) { openTabOr(io.github.mangi.eta.ui.app.hub.HubTab.Memory) { pushRoute(AppRoute.Memory) } })
                add(entry(sym.Contacts, stringResource(R.string.hub_tab_characters), io.github.mangi.eta.ui.app.hub.HubTab.Characters) { openTabOr(io.github.mangi.eta.ui.app.hub.HubTab.Characters) { pushRoute(AppRoute.Characters) } })
                add(entry(sym.Terminal, stringResource(R.string.hub_tab_terminal), io.github.mangi.eta.ui.app.hub.HubTab.Terminal) { openTabOr(io.github.mangi.eta.ui.app.hub.HubTab.Terminal) { pushRoute(AppRoute.Terminal) } })
                add(entry(sym.Language, stringResource(R.string.eta_browser), null) { hubDrawerOpen = false; openConversationBrowser() })
                add(entry(sym.Link, stringResource(R.string.hub_me_mcp), null) { hubDrawerOpen = false; pushRoute(AppRoute.McpServers) })
                add(entry(sym.Memory, stringResource(R.string.hub_me_models), null) { hubDrawerOpen = false; pushRoute(AppRoute.ModelProviders) })
            }
            val pinnedNotice = R.string.sidebar_pinned_to_bar
            val sidebar = io.github.mangi.eta.ui.app.hub.PangSidebarActions(
                onClose = { hubDrawerOpen = false },
                onViewAll = { hubDrawerOpen = false; hubTab = io.github.mangi.eta.ui.app.hub.HubTab.Chat; hubManage.value = true },
                onNewChat = { hubDrawerOpen = false; createConversation() },
                onSearch = openSearch,
                onSettings = { hubDrawerOpen = false; pushRoute(AppRoute.Settings) },
                entries = sidebarEntries,
                onPin = { tab ->
                    saveHubBar(io.github.mangi.eta.ui.app.hub.HubBar.pin(hubBarSlots, tab))
                    io.github.mangi.eta.ui.components.EtaToastCenter.show(context.applicationContext,
                        resources.getString(pinnedNotice, resources.getString(when (tab) {
                            io.github.mangi.eta.ui.app.hub.HubTab.Images -> R.string.hub_tab_images; io.github.mangi.eta.ui.app.hub.HubTab.Scheduled -> R.string.hub_tab_scheduled
                            io.github.mangi.eta.ui.app.hub.HubTab.Skills -> R.string.hub_tab_skills; io.github.mangi.eta.ui.app.hub.HubTab.Memory -> R.string.hub_tab_memory
                            io.github.mangi.eta.ui.app.hub.HubTab.Characters -> R.string.hub_tab_characters; io.github.mangi.eta.ui.app.hub.HubTab.Terminal -> R.string.hub_tab_terminal
                            io.github.mangi.eta.ui.app.hub.HubTab.Desktop -> R.string.hub_tab_desktop; io.github.mangi.eta.ui.app.hub.HubTab.Tasks -> R.string.hub_tab_tasks
                            io.github.mangi.eta.ui.app.hub.HubTab.Projects -> R.string.hub_tab_projects; io.github.mangi.eta.ui.app.hub.HubTab.Chat -> R.string.hub_tab_chat
                        })), android.widget.Toast.LENGTH_SHORT)
                },
            )
            io.github.mangi.eta.ui.app.hub.PangDrawer(
                open = hubDrawerOpen, onOpenChange = { hubDrawerOpen = it },
                gestureEnabled = hubTab == io.github.mangi.eta.ui.app.hub.HubTab.Chat && !hubManage.value,
                drawer = { io.github.mangi.eta.ui.app.hub.PangSidebar(agentState.conversationPaneState, chatActions, sidebar) },
            ) {
            io.github.mangi.eta.ui.app.hub.MainHub(
                tab = hubTab.takeIf { it in hubBarTabs } ?: io.github.mangi.eta.ui.app.hub.HubTab.Chat, onTab = { hubTab = it },
                badges = io.github.mangi.eta.ui.app.hub.HubBadges(tasks = taskCount, desktop = desktopApprovals.size + desktopQuestions.size),
                tabs = hubBarTabs,
                onEditBar = { hubBarEditing = true },
            ) { tab ->
                when (tab) {
                    io.github.mangi.eta.ui.app.hub.HubTab.Chat -> io.github.mangi.eta.ui.app.hub.ChatHubTab(
                        agentState.conversationPaneState, modelLabel, chatActions, manage = hubManage)
                    io.github.mangi.eta.ui.app.hub.HubTab.Projects -> io.github.mangi.eta.ui.app.hub.ProjectsHubTab(
                        agentState.conversationPaneState, chatActions.onConversationSelected)
                    io.github.mangi.eta.ui.app.hub.HubTab.Tasks -> TasksScreen(commonTasks, { hubTab = io.github.mangi.eta.ui.app.hub.HubTab.Chat },
                        ::runHomeTask, ::selectConversation,
                        visible = showHub && hubTab == io.github.mangi.eta.ui.app.hub.HubTab.Tasks && navigator.current() == AppRoute.Home,
                        onArchivedConversation = ::openArchivedTask,
                        onOpenDesktopSession = { id -> pushRoute(AppRoute.DesktopChat(id)) },
                        onNavigate = { route -> pushRoute(route) })
                    io.github.mangi.eta.ui.app.hub.HubTab.Desktop -> DesktopSessionsScreen(
                        onBack = { hubTab = io.github.mangi.eta.ui.app.hub.HubTab.Chat },
                        onOpenSession = { id -> pushRoute(AppRoute.DesktopChat(id)) },
                        onOpenSettings = { pushRoute(AppRoute.DesktopBridgeSettings) },
                        onOpenSchedules = { pushRoute(AppRoute.DesktopSchedules) },
                    )
                    io.github.mangi.eta.ui.app.hub.HubTab.Scheduled ->
                        ScheduledTasksScreen(onNavigate = { route -> pushRoute(route) }, onBack = backToChat)
                    io.github.mangi.eta.ui.app.hub.HubTab.Terminal -> {
                        LaunchedEffect(Unit) { requestExecutionNotifications() }
                        io.github.mangi.eta.ui.app.hub.HubTitledPage(stringResource(R.string.route_terminal)) {
                            TerminalEntryScreen(
                                terminalStore = appViewModel.terminalStore,
                                consoleStore = appViewModel.consoleStore,
                                onOpenEnvironment = { pushRoute(AppRoute.LinuxEnvironment) },
                            )
                        }
                    }
                    io.github.mangi.eta.ui.app.hub.HubTab.Characters -> {
                        LaunchedEffect(Unit) { characterStore.loadLibrary() }
                        CharacterLibraryScreen(characterStore, { pushRoute(it) }, backToChat)
                    }
                    io.github.mangi.eta.ui.app.hub.HubTab.Skills -> {
                        LaunchedEffect(Unit) { skills.refreshSkills() }
                        AgentSkillsScreen(state = skills.skillsState, onAction = { action -> onSkillsAction(action, backToChat) })
                    }
                    io.github.mangi.eta.ui.app.hub.HubTab.Memory -> {
                        LaunchedEffect(Unit) { memory.refreshMemory() }
                        AgentMemoryScreen(state = memory.memoryState, onAction = { action -> onMemoryAction(action, backToChat) })
                    }
                    io.github.mangi.eta.ui.app.hub.HubTab.Images -> ImageGenGalleryScreen(onBack = backToChat)
                }
            }
            }
        }
    }

    @Composable
    fun RoutedShell(
        route: AppRoute,
        content: @Composable () -> Unit,
    ) {
        AgentAppShell(
            currentRoute = route,
            isCurrentRoute = backStack.lastOrNull() == route,
            conversationPaneState = if (route is AppRoute.Home) agentState.conversationPaneState else null,
            compactDrawerEnabled = false,
            isConversationPaneOpen = false,
            onBack = { popRoute() },
            onOpenConversationPane = { conversationPaneOpen = true },
            onDismissConversationPane = { conversationPaneOpen = false },
            onSearchConversations = { query -> agentState.updateSearchQuery(query) },
            onNewConversation = { createConversation() },
            onOpenCommonTasks = ::openTasks,
            onOpenDesktop = if (desktopConfig?.isComplete == true) ({ pushRoute(AppRoute.DesktopSessions) }) else null,
            desktopRunning = desktopRows.rows.count { it.busy && it.listed },
            onOpenDesktopSession = { id -> conversationPaneOpen = false; pushRoute(AppRoute.DesktopChat(id)) },
            onOpenTerminal = { openTerminal(agentState.currentConversationProject) },
            onOpenBrowser = { openConversationBrowser() },
            onSelectConversation = { id ->
                if (id != agentState.conversationPaneState.selectedConversationId) selectConversation(id)
            },
            onConversationRename = { conversation ->
                conversationRenameTarget = conversation
            },
            onConversationExport = { conversation ->
                conversationExportTarget = conversation
                conversationExportLauncher.launch(
                    ConversationMarkdownExporter.defaultFileName(
                        title = conversation.title.ifBlank { conversation.preview },
                        fallback = resources.getString(R.string.conversation_export_default_name),
                    ),
                )
            },
            paneManagement = paneManagementActions,
            onConversationDelete = { conversation ->
                if ((backStack.lastOrNull() as? AppRoute.Browser)?.sessionKey == conversation.id) navigator.popToHome()
                agentState.deleteConversation(conversation.id)
            },
            onOpenTools = { pushRoute(AppRoute.Tools) },
            onOpenSkills = { pushRoute(AppRoute.Skills) },
            onOpenScheduledTasks = { pushRoute(AppRoute.ScheduledTasks) },
            onOpenCharacters = { pushRoute(AppRoute.Characters) },
            onOpenPermissions = { pushRoute(AppRoute.Permissions) },
            onOpenSettings = { pushRoute(AppRoute.Settings) },
            onOpenModelProviders = { pushRoute(AppRoute.ModelProviders) },
            runningTaskCount = taskCount,
            permissionsPending = permissionHealth.permissionHealthState.items.count { it.status != PermissionStatusUi.Available },
            onDismissHomeSidePanel = { tasksPanelOpen = false },
            homeSidePanel = if (route is AppRoute.Home && wideHome && tasksPanelOpen) ({
                TasksScreen(commonTasks, { tasksPanelOpen = false }, ::runHomeTask, ::selectConversation,
                    embedded = true, visible = backStack.lastOrNull() == AppRoute.Home, onArchivedConversation = ::openArchivedTask,
                    onOpenDesktopSession = { id -> tasksPanelOpen = false; pushRoute(AppRoute.DesktopChat(id)) })
            }) else null,
            homeTopBar = if (route is AppRoute.Home) ({
                val home = agentState.homeState
                val models = agentState.modelPickerState
                val usage = remember(home.messages, models.selectedModel) { latestContextUsage(home.messages, models.selectedModel) }
                val modelPresets by remember { io.github.mangi.eta.data.repository.ModelPresetRepository.presetsFlow() }
                    .collectAsState(initial = emptyList())
                val presetScope = rememberCoroutineScope()
                val searchId = agentState.conversationPaneState.selectedConversationId
                if (findMessages.open && searchId != null)
                    io.github.mangi.eta.ui.components.ChatFindHeader(findMessages, searchId, home)
                else HomeConversationTopBar(models, home.isStreaming, home.isCompacting, usage,
                    home.canCompactContext, home.isConversationLoaded && home.messages.isNotEmpty(),
                    home.roleplayChatUi(),
                    onHistory = { showHub = true }, onNew = ::createConversation,
                    onTasks = ::openTasks,
                    onCharacter = { home.roleplay?.let { pushRoute(AppRoute.CharacterDetail(it.characterId)) } },
                    onModel = agentState::selectModel, onCompact = agentState::compactCurrentContext,
                    onExport = ::exportCurrentConversation, onManageModels = { pushRoute(AppRoute.ModelProviders) },
                    conversationTitle = agentState.currentConversationTitle,
                    currentConversationId = agentState.conversationPaneState.selectedConversationId,
                    onOpenConversation = ::selectConversation,
                    onOpenDesktopSession = { id -> conversationPaneOpen = false; pushRoute(AppRoute.DesktopChat(id)) },
                    onRename = {
                        val pane = agentState.conversationPaneState
                        conversationRenameTarget = pane.conversations.firstOrNull { it.id == pane.selectedConversationId }
                    },
                    showBackgroundCapsule = home.messages.isNotEmpty(),
                    onConversationSettings = { pushRoute(AppRoute.ConversationTitleSettings) },
                    onShareConversation = {
                        agentState.conversationPaneState.selectedConversationId?.let { id ->
                            val title = agentState.conversationPaneState.conversations.firstOrNull { it.id == id }?.title.orEmpty()
                            uiScope.launch {
                                try {
                                    val markdown = requireNotNull(agentState.exportConversationMarkdown(id))
                                    shareConversation(context, title, markdown)
                                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    io.github.mangi.eta.ui.components.EtaToastCenter.show(context, R.string.hig_share_chat_failed)
                                }
                            }
                        }
                    },
                    onFindMessages = { findMessages.open = true }.takeIf {
                        home.roleplay == null && home.isConversationLoaded && !home.isStreaming && home.messageEdit == null &&
                            agentState.conversationPaneState.selectedConversationId != null
                    },
                    onSelectMessages = { messageSelection.start() }.takeIf { !home.isStreaming && home.messages.isNotEmpty() },
                    presets = modelPresets,
                    reasoningEffort = home.reasoningEffort,
                    efforts = home.availableReasoningEfforts,
                    onEffort = agentState::updateReasoningEffort,
                    onApplyPreset = agentState::applyPreset,
                    onSavePreset = { name ->
                        val modelId = models.selectedModel?.id
                        if (modelId != null) presetScope.launch {
                            io.github.mangi.eta.data.repository.ModelPresetRepository.add(name, modelId, home.reasoningEffort)
                            io.github.mangi.eta.ui.components.EtaToastCenter.show(context, resources.getString(R.string.model_presets_saved, name))
                        }
                    })
            }) else null,
            homeCharacter = if (route is AppRoute.Home) agentState.homeState.roleplayChatUi() else null,
            onOpenCharacter = {
                agentState.homeState.roleplay?.let { pushRoute(AppRoute.CharacterDetail(it.characterId)) }
            },
        ) { padding ->
            // 对话页：内容延伸到玻璃顶栏下面，滚动时消息从顶栏后模糊透出；列表自己留出顶栏高度。
            val underTopBar = route is AppRoute.Home
            val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (underTopBar) Modifier.padding(
                        start = padding.calculateStartPadding(layoutDirection),
                        end = padding.calculateEndPadding(layoutDirection),
                        bottom = padding.calculateBottomPadding(),
                    ) else Modifier.padding(padding))
            ) {
                androidx.compose.runtime.CompositionLocalProvider(
                    io.github.mangi.eta.ui.components.LocalTopBarInset provides if (underTopBar) (padding.calculateTopPadding() - io.github.mangi.eta.ui.components.ChatScrollEdgeTail).coerceAtLeast(0.dp) else 0.dp,
                ) { content() }
            }
        }
    }

    val swipeBackDirection = if (LocalLayoutDirection.current == LayoutDirection.Rtl) {
        NavSwipeDirection.RightToLeft
    } else {
        NavSwipeDirection.LeftToRight
    }
    val swipeDismiss = swipeBackDirection.takeIf {
        LocalAppearanceSettings.current.swipeDismissEnabled
    }
    // 对话页顶部按钮随消息滚动收缩/还原的共享进度（消息列表写、顶栏读）。
    val chatChrome = remember { io.github.mangi.eta.ui.components.EtaChromeState() }
    EtaAppOverlayHost {
    // 上游 ec9bfb67：换页面（或回到首页重置导航）时立刻收起全屏看图，避免预览留在新页面上面。
    val imagePreviewer = io.github.mangi.eta.ui.components.LocalChatImagePreviewer.current
    val currentRouteForPreview = navigator.current()
    LaunchedEffect(currentRouteForPreview, navigationResetKey) {
        if (imagePreviewer?.request != null) imagePreviewer.closeImmediately()
    }
    androidx.compose.runtime.CompositionLocalProvider(io.github.mangi.eta.ui.components.LocalEtaChrome provides chatChrome,
        LocalReferenceHost provides remember(agentState) {
            ReferenceHost(
                sources = agentState::referenceSources,
                dispatch = agentState::withReferences,
                restored = { agentState.homeState.draftReferences },
                openChat = ::selectConversation,
                openMcp = { pushRoute(AppRoute.McpServers) },
            )
        },
        LocalModelSettings37 provides { pushRoute(AppRoute.ModelProviders) },
        LocalReviewModelFailure37 provides { id ->
            agentState.homeState.roleplay == null &&
                AgentConversationRevisionReducer.reviewBeforeRetry(agentState.homeState.messages, id)
        },
        LocalSendWaiting37 provides agentState::confirmWaitingMessage37,
        LocalContinueInterrupted37 provides agentState::continueInterrupted37,
        io.github.mangi.eta.ui.components.LocalMessageSelection provides messageSelection) {
    // 所有路由的页面内容只定义一次：整页导航与玻璃窗口里的导航共用。
    val routeMotion = io.github.mangi.eta.ui.theme.EtaTheme.motion
    val routeCanvas = io.github.mangi.eta.ui.theme.EtaTheme.colors.canvas
    val portraitTransition = remember(routeMotion, routeCanvas) {
        if (routeMotion.reduceMotion) null else top.yukonga.miuix.kmp.nav.transition.NavTransitions.expansion(
            containerColor = routeCanvas,
            motion = top.yukonga.miuix.kmp.nav.transition.NavMotion(
                programmatic = top.yukonga.miuix.kmp.nav.transition.NavSettleSpec.Tween(routeMotion.pageOpenMillis, routeMotion.pageEasing)
            ))
    }
    val appEntries: top.yukonga.miuix.kmp.nav.core.NavEntryBuilder.() -> Unit = {
            entry<AppRoute.Home>(swipeDismiss = swipeDismiss) {
                // 放在首页内容之前注册：侧栏、任务面板、多选、看图这些后注册的返回处理优先。
                val homeLifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
                val selectedId = agentState.conversationPaneState.selectedConversationId
                // 对话被删掉后来处作废（选中别的对话时 selectConversation 已清掉）。
                LaunchedEffect(selectedId) { if (selectedId != null) workbenchReturnId = null }
                val homePages = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                // 20 号方案 20.1：首页和对话页是同一个路由里的两层，用和二级页同一套推入；
                // 首页被盖住后保持组合（返回时不重建），返回手势拖动时能看到首页跟着出来。
                val chatBackState = androidx.navigationevent.compose.rememberNavigationEventState(androidx.navigationevent.NavigationEventInfo.None)
                // 返回去的不是首页（回到搜索页、回到原来那个对话）时不预览首页。
                val compact = !rememberIsWideScreen()
                val backShowsHub = HomeBackRules.previewsHub(returnToSearch, selectedId, workbenchReturnId) { id ->
                    agentState.conversationPaneState.conversations.any { it.id == id }
                }
                // 保留返回手势的首页预览。新页面在前面时，读屏焦点不能退回预览里的输入框和标签。
                val preview = if (navigator.current() == AppRoute.Home) Modifier
                    else Modifier.clearAndSetSemantics { hideFromAccessibility() }
                Box(Modifier.fillMaxSize().then(preview)) {
                io.github.mangi.eta.ui.components.HomeDraftHost(
                    draftRelay, showHub,
                    if (showHub) hubTab == HubTab.Chat && !hubDrawerOpen && !hubManage.value
                    else !conversationPaneOpen && !tasksPanelOpen,
                    newDraftGeneration, selectedId,
                ) { composing ->
                io.github.mangi.eta.ui.navigation.EtaLevelHost(
                    deep = !showHub, composerArrival = composing,
                    destination = selectedId, captureRows = true,
                    backState = chatBackState,
                    previewBack = backShowsHub,
                    topColor = io.github.mangi.eta.ui.theme.EtaTheme.colors.canvas,
                    base = { homePages.SaveableStateProvider("hub") { HubPage() } },
                ) {
                homePages.SaveableStateProvider("chat") {
                androidx.navigationevent.compose.NavigationBackHandler(
                    chatBackState,
                    isBackEnabled = homeLifecycle == Lifecycle.State.RESUMED && navigator.current() == AppRoute.Home &&
                        !conversationPaneOpen && !tasksPanelOpen,
                    onBackCompleted = {
                        // 返回回到哪见 HomeBackRules 的总表（20 号方案 L1）。
                        when (val action = HomeBackRules.fromChat(returnToSearch, selectedId, workbenchReturnId) { id ->
                            agentState.conversationPaneState.conversations.any { it.id == id }
                        }) {
                            HomeBackRules.ChatBack.ToSettingsSearch -> {
                                returnToSearch = false
                                focusManager.clearFocus()
                                showHub = true
                                navigator.push(AppRoute.SettingsSearch)
                            }
                            is HomeBackRules.ChatBack.ToConversation -> selectConversation(action.id)
                            is HomeBackRules.ChatBack.ToHub -> {
                                if (action.forgetReturn) workbenchReturnId = null
                                if (paneReturn.showHistory(compact, hubTab == HubTab.Tasks, action.forgetReturn)) {
                                    hubTab = HubTab.Chat
                                    hubManage.value = true
                                }
                                if (paneReturn == PaneReturn.Tasks && HubTab.Tasks !in hubBarTabs) navigator.push(AppRoute.Tasks())
                                focusManager.clearFocus()
                                showHub = true
                            }
                        }
                    },
                )
                RoutedShell(route = AppRoute.Home) {
                    val requestDelete = androidx.compose.runtime.key(selectedId) {
                        chatDeleteSelectionAction(agentState, selectedId, messageSelection)
                    }
                    androidx.compose.runtime.CompositionLocalProvider(io.github.mangi.eta.ui.components.LocalTurnReuse provides turnReuse,
                        io.github.mangi.eta.ui.components.LocalMessageDelete provides requestDelete,
                        io.github.mangi.eta.ui.components.LocalChatFind provides findMessages) {

                    val currentProject = agentState.currentConversationProject
                    AgentHomeScreen(
                        state = agentState.homeState,
                        modelPickerState = agentState.modelPickerState,
                        homeShortcuts = ChatHomeShortcuts(
                            commands = ChatCommandSource(
                                refresh = { skills.refreshSkills(); characterStore.loadLibrary() },
                                entries = { chatCommands(commonTasks.tasks, skills.skillsState.skills, characterStore.characters) },
                                openCharacter = { if (navigator.current() == AppRoute.Home) pushRoute(AppRoute.CharacterDetail(it)) },
                            ),
                            conversationId = agentState.conversationPaneState.selectedConversationId, onOpenTasks = ::openTasks,
                            tasks = commonTasks.tasks.sortedWith(compareBy { task -> recentTaskIds.indexOf(task.id).takeIf { it >= 0 } ?: Int.MAX_VALUE }),
                            missingSetupCount = if (agentState.conversationPaneState.conversations.all { it.preview.isBlank() || it.preview == resources.getString(R.string.conversation_preview_empty) })
                                permissionHealth.permissionHealthState.items.count { it.id in setOf("root", "accessibility", "overlay", "notifications") && it.status != PermissionStatusUi.Available } else 0,
                            onRunTask = ::runHomeTask, onOpenSettings = { pushRoute(AppRoute.Settings) },
                            onExportConversation = ::exportCurrentConversation,
                            onOpenSpeechSettings = { pushRoute(AppRoute.SpeechRecognition) },
                            consumeHubDictation = if (!hubDictationPending) null else ({
                                val pending = hubDictationPending
                                hubDictationPending = false
                                pending
                            }),
                            recent = remember(agentState.conversationPaneState.conversations, agentState.conversationPaneState.selectedConversationId) {
                                val current = agentState.conversationPaneState.selectedConversationId
                                agentState.conversationPaneState.conversations.asSequence()
                                    .filter { it.archivedAt == null && it.title.isNotBlank() && it.id != current && it.characterName == null }
                                    .sortedByDescending { it.updatedAtMillis }.take(3).toList()
                            },
                            onOpenConversation = ::selectConversation,
                            onOpenDesktopSession = { id -> pushRoute(AppRoute.DesktopChat(id)) },
                        ),
                        isBranching = agentState.isBranchingCurrentConversation,
                        conversationKey = agentState.conversationPaneState.selectedConversationId,
                        newDraftGeneration = newDraftGeneration,
                        focusInputRequest = if (focusNewDraft && agentState.conversationPaneState.selectedConversationId == null) {
                            "new-draft"
                        } else pendingComposeId?.takeIf { it == agentState.conversationPaneState.selectedConversationId },
                        onInputFocusHandled = {
                            focusNewDraft = false
                            pendingComposeId = null
                        },
                        onAction = { action ->
                            when (action) {
                                is AgentHomeAction.ReasoningEffortChanged ->
                                    agentState.updateReasoningEffort(action.effort)
                                AgentHomeAction.CompactContext -> agentState.compactCurrentContext()
                                AgentHomeAction.LoadEarlierMessages -> agentState.loadEarlierMessages()
                                is AgentHomeAction.HistoryViewportChanged -> agentState.updateHistoryViewport(action.atLatest)
                                AgentHomeAction.RetryConversationLoad -> agentState.retryConversationLoad()
                                is AgentHomeAction.ModelSelected -> agentState.selectModel(action.modelId)
                                is AgentHomeAction.SubmitMessage -> { requestExecutionNotifications(); agentState.sendCurrentMessage(action.text) }
                                is AgentHomeAction.InterruptAndSubmitMessage -> { requestExecutionNotifications(); agentState.interruptAndSendCurrentMessage(action.text) }
                                is AgentHomeAction.SteerQueuedMessage -> { requestExecutionNotifications(); agentState.steerQueuedMessage(action.id) }
                                is AgentHomeAction.RecallQueuedMessage -> agentState.recallQueuedMessage(action.id, action.currentDraftText)
                                is AgentHomeAction.RemoveQueuedMessage -> agentState.removeQueuedMessage(action.id)
                                AgentHomeAction.StopRun -> agentState.stopCurrentRun()
                                is AgentHomeAction.ImageAttached -> agentState.attachImage(action.uri)
                                is AgentHomeAction.RemoveImage -> agentState.removePendingImage(action.id)
                                is AgentHomeAction.FilesAttached -> agentState.attachFiles(action.uris)
                                is AgentHomeAction.FolderAttached -> agentState.attachFolder(action.uri)
                                is AgentHomeAction.FilePathAttached -> agentState.attachFilePath(action.path)
                                is AgentHomeAction.RemoveFileReference ->
                                    agentState.removePendingFileReference(action.id)
                                is AgentHomeAction.EditMessage -> agentState.beginMessageEdit(action.id)
                                AgentHomeAction.CancelMessageEdit -> agentState.cancelMessageEdit()
                                is AgentHomeAction.DeleteMessage -> {
                                    agentState.messageRevisionImpact(action.id)?.let { impact ->
                                        messageDeleteTarget = MessageMutationTarget(action.id, impact.laterTurnCount)
                                    }
                                }
                                is AgentHomeAction.RegenerateMessage -> {
                                    val impact = agentState.messageRevisionImpact(action.id)
                                    if (agentState.isRoleplayReplyRewrite(action.id) || impact?.laterTurnCount == 0) {
                                        agentState.regenerateMessage(action.id)
                                    } else if (impact != null) {
                                        messageRegenerateTarget = MessageMutationTarget(action.id, impact.laterTurnCount)
                                    }
                                }
                                is AgentHomeAction.RegenerateWithModel -> {
                                    val impact = agentState.messageRevisionImpact(action.id)
                                    if (agentState.isRoleplayReplyRewrite(action.id) || impact?.laterTurnCount == 0) {
                                        agentState.regenerateWithModel(action.id, action.modelId)
                                    } else if (impact != null) {
                                        messageRegenerateTarget = MessageMutationTarget(action.id, impact.laterTurnCount, action.modelId)
                                    }
                                }
                                is AgentHomeAction.BranchConversation ->
                                    agentState.branchConversation(action.conversationId, action.messageId)
                                is AgentHomeAction.SelectReplyCandidate -> agentState.selectReplyCandidate(action.id, action.index)
                                AgentHomeAction.OpenTools -> pushRoute(AppRoute.Tools)
                                AgentHomeAction.OpenSkills -> pushRoute(AppRoute.Skills)
                                AgentHomeAction.OpenPermissions -> pushRoute(AppRoute.Permissions)
                                AgentHomeAction.OpenSystemEnhance -> pushRoute(AppRoute.SystemEnhance)
                                AgentHomeAction.OpenSettings -> pushRoute(AppRoute.Settings)
                                AgentHomeAction.OpenBrowser -> openConversationBrowser()
                                AgentHomeAction.ExpandRunTrace -> Unit
                            }
                        },
                        isLoadingConversation = agentState.isLoadingConversation,
                        conversationLoadFailed = agentState.conversationLoadFailed,
                        historyLoadState = agentState.historyLoadState,
                        isDrawerOpen = conversationPaneOpen,
                        emptyContent = currentProject?.let { project ->
                            { emptyModifier ->
                                io.github.mangi.eta.ui.screens.projects.ProjectEmptyChatState(
                                    project = project,
                                    onEditProject = { projectEditor = ProjectEditorTarget(project.id) },
                                    onOpenWorkspaceFiles = { pushRoute(AppRoute.Workspace) },
                                    onOpenTerminal = { openTerminal(project) },
                                    modifier = emptyModifier,
                                )
                            }
                        },
                        inputPlaceholderOverride = currentProject?.takeIf { agentState.homeState.messages.isEmpty() }
                            ?.let { stringResource(R.string.project_hub_input_placeholder, it.name) },
                    )
                    }
                }
                }
                }
                }
                }
            }
            entry<AppRoute.Browser> { route ->
                // 保留已保存路由的恢复入口；新打开操作直接进入原生浏览器窗口。
                LaunchedEffect(route) {
                    context.startActivity(AgentBrowserActivity.createIntent(context, route.sessionKey))
                    backStack.remove(route)
                    if (backStack.isEmpty()) backStack.add(AppRoute.Home)
                }
            }
            entry<AppRoute.Terminal>(swipeDismiss = swipeDismiss) {
                LaunchedEffect(Unit) { requestExecutionNotifications() }
                RoutedShell(route = AppRoute.Terminal) {
                    TerminalEntryScreen(
                        terminalStore = appViewModel.terminalStore,
                        consoleStore = appViewModel.consoleStore,
                        onOpenEnvironment = { pushRoute(AppRoute.LinuxEnvironment) },
                    )
                }
            }
            entry<AppRoute.Tools>(swipeDismiss = swipeDismiss) {
                AgentToolsScreen(
                    state = toolsState,
                    onAction = { action ->
                        when (action) {
                            AgentToolsAction.NavigateBack -> popRoute()
                            AgentToolsAction.OpenBrowser -> openConversationBrowser()
                            AgentToolsAction.OpenWebToolsSettings -> pushRoute(AppRoute.WebToolsSettings)
                            AgentToolsAction.OpenImageGenSettings -> pushRoute(AppRoute.ImageGenSettings)
                            AgentToolsAction.OpenEnhancements -> pushRoute(AppRoute.SystemEnhance)
                            AgentToolsAction.OpenPermissions -> pushRoute(AppRoute.Permissions)
                        }
                    },
                )
            }
            entry<AppRoute.WebToolsSettings>(swipeDismiss = swipeDismiss) {
                WebToolsSettingsScreen(onBack = ::popRoute)
            }
            entry<AppRoute.DesktopSessions>(swipeDismiss = swipeDismiss) {
                DesktopSessionsScreen(
                    onBack = ::popRoute,
                    onOpenSession = { sessionId -> pushRoute(AppRoute.DesktopChat(sessionId)) },
                    onOpenSettings = { pushRoute(AppRoute.DesktopBridgeSettings) },
                    onOpenSchedules = { pushRoute(AppRoute.DesktopSchedules) },
                )
            }
            entry<AppRoute.DesktopSchedules>(swipeDismiss = swipeDismiss) {
                io.github.mangi.eta.ui.screens.desktop.DesktopSchedulesScreen(
                    onBack = ::popRoute,
                    onOpenSession = { sessionId -> pushRoute(AppRoute.DesktopChat(sessionId)) },
                    onOpenSettings = { pushRoute(AppRoute.DesktopBridgeSettings) },
                )
            }
            entry<AppRoute.DesktopChat>(swipeDismiss = swipeDismiss) { route ->
                DesktopChatScreen(
                    sessionId = route.sessionId,
                    onOpenSettings = { pushRoute(AppRoute.DesktopBridgeSettings) },
                    onBack = ::popRoute,
                    parentId = route.parentId,
                    mode = route.mode,
                    onOpenSubagent = { child -> pushRoute(AppRoute.DesktopChat(child.id, route.sessionId, child.mode)) },
                    onOpenConversation = ::selectConversation,
                    onOpenDesktopSession = { id -> pushRoute(AppRoute.DesktopChat(id)) },
                    onOpenTasks = ::openTasks,
                )
            }
            entry<AppRoute.DesktopBridgeSettings>(swipeDismiss = swipeDismiss) {
                DesktopBridgeSettingsScreen(onBack = ::popRoute, onOpenIndicators = { pushRoute(AppRoute.AppearanceSettings) })
            }
            entry<AppRoute.Subagents>(swipeDismiss = swipeDismiss) {
                SubagentSettingsScreen(onBack = ::popRoute)
            }
            entry<AppRoute.ContextCompactionSettings>(swipeDismiss = swipeDismiss) {
                io.github.mangi.eta.ui.screens.settings.ContextCompactionSettingsScreen(onBack = ::popRoute)
            }
            entry<AppRoute.ModelPresets>(swipeDismiss = swipeDismiss) {
                io.github.mangi.eta.ui.screens.settings.ModelPresetsScreen(onBack = ::popRoute)
            }
            entry<AppRoute.ConversationTitleSettings>(swipeDismiss = swipeDismiss) {
                ConversationTitleSettingsScreen(onBack = ::popRoute)
            }
            entry<AppRoute.AssistantOverlaySettings>(swipeDismiss = swipeDismiss) {
                AssistantOverlaySettingsScreen(onBack = ::popRoute)
            }
            entry<AppRoute.Skills>(swipeDismiss = swipeDismiss) {
                LaunchedEffect(Unit) {
                    skills.refreshSkills()
                }
                AgentSkillsScreen(state = skills.skillsState, onAction = { action -> onSkillsAction(action, ::popRoute) })
            }
            entry<AppRoute.CommonTasks>(swipeDismiss = swipeDismiss) {
                LaunchedEffect(Unit) { navigator.replace(AppRoute.Tasks(tab = 2)) }
            }
            entry<AppRoute.Tasks>(swipeDismiss = swipeDismiss) { route ->
                TasksScreen(commonTasks, ::popRoute, ::runHomeTask, { id -> selectConversation(id); navigator.popToHome() },
                    initialTab = route.tab, visible = navigator.current() == route, onArchivedConversation = ::openArchivedTask,
                    onOpenDesktopSession = { id -> pushRoute(AppRoute.DesktopChat(id)) }, onNavigate = { r -> pushRoute(r) })
            }
            entry<AppRoute.ImageGenSettings>(swipeDismiss = swipeDismiss) {
                ImageGenSettingsScreen(onBack = ::popRoute, onOpenGallery = { pushRoute(AppRoute.ImageGenGallery) })
            }
            entry<AppRoute.ImageGenGallery>(swipeDismiss = swipeDismiss) {
                ImageGenGalleryScreen(onBack = ::popRoute)
            }
            entry<AppRoute.ArtifactLibrary>(swipeDismiss = swipeDismiss) { route ->
                io.github.mangi.eta.ui.library.LibraryScreen(
                    onBack = ::popRoute,
                    onOpenConversation = { id ->
                        if (agentState.conversationPaneState.conversations.any { it.id == id }) selectConversation(id)
                        else io.github.mangi.eta.ui.components.EtaToastCenter.show(appContext, R.string.artifact_library_missing)
                    },
                    initialQuery = route.initialQuery,
                    initialEntryId = route.initialEntryId,
                )
            }
            entry<AppRoute.ScheduledTasks>(swipeDismiss = swipeDismiss) {
                ScheduledTasksScreen(onNavigate = { route -> pushRoute(route) }, onBack = ::popRoute)
            }
            entry<AppRoute.ScheduledTaskDetail>(swipeDismiss = swipeDismiss) { route ->
                ScheduledTaskDetailScreen(
                    taskId = route.taskId,
                    onNavigate = { target -> pushRoute(target) },
                    onOpenRun = { run, task, isLive ->
                        val archiveKey = run.archiveConversationKey?.takeIf { it.isNotBlank() }
                            ?: return@ScheduledTaskDetailScreen
                        uiScope.launch {
                            val opened = agentState.openScheduledTaskRun(
                                runId = run.id,
                                archiveConversationKey = archiveKey,
                                taskTitle = task.name,
                                taskPrompt = task.prompt,
                                isRunning = isLive,
                            )
                            if (opened) {
                                focusManager.clearFocus()
                                conversationPaneOpen = false
                                navigator.popToHome()
                            } else {
                                io.github.mangi.eta.ui.components.EtaToastCenter.show(
                                    context, R.string.scheduled_run_no_conversation, android.widget.Toast.LENGTH_SHORT,
                                )
                            }
                        }
                    },
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.ScheduledTaskEditor>(swipeDismiss = swipeDismiss) { route ->
                ScheduledTaskEditorScreen(
                    taskId = route.taskId,
                    presetId = route.presetId,
                    initialPrompt = route.prompt,
                    onSaved = { savedId ->
                        if (route.taskId.isNullOrBlank()) navigator.replace(AppRoute.ScheduledTaskDetail(savedId)) else popRoute()
                    },
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.Characters>(swipeDismiss = swipeDismiss) {
                LaunchedEffect(navigator.current() == AppRoute.Characters) {
                    if (navigator.current() == AppRoute.Characters) characterStore.loadLibrary()
                }
                CharacterLibraryScreen(characterStore, { if (navigator.current() == AppRoute.Characters) pushRoute(it) }, ::popRoute, routeSource = true)
            }
            entry<AppRoute.CharacterDetail>(transition = portraitTransition, swipeDismiss = swipeDismiss) { route ->
                LaunchedEffect(route.characterId, navigator.current() == route) {
                    if (navigator.current() == route) characterStore.loadDetail(route.characterId)
                }
                CharacterDetailScreen(route.characterId, characterStore, { if (navigator.current() == route) pushRoute(it) }, ::popRoute) { binding, greeting ->
                    if (navigator.current() == route) {
                        agentState.startCharacterConversation(binding, greeting)
                        conversationPaneOpen = false
                        navigator.popToHome()
                        // 开始新故事直接呈现首页；重置导航呈现态，避免多层退栈扫过角色列表。
                        navigationResetKey++
                    }
                }
            }
            entry<AppRoute.CharacterEditor>(swipeDismiss = swipeDismiss) { route ->
                LaunchedEffect(route.characterId, navigator.current() == route) {
                    if (navigator.current() == route) characterStore.loadEditor(route.characterId)
                }
                CharacterEditorScreen(route.characterId, characterStore, ::popRoute) { id ->
                    if (navigator.current() == route) navigator.replace(AppRoute.CharacterDetail(id))
                }
            }
            entry<AppRoute.CharacterPersona>(swipeDismiss = swipeDismiss) {
                LaunchedEffect(navigator.current() == AppRoute.CharacterPersona) {
                    if (navigator.current() == AppRoute.CharacterPersona) characterStore.loadPersona()
                }
                CharacterPersonaScreen(characterStore) {
                    if (navigator.current() == AppRoute.CharacterPersona) popRoute()
                }
            }
            entry<AppRoute.CharacterMemory>(swipeDismiss = swipeDismiss) { route ->
                LaunchedEffect(route.characterId, navigator.current() == route) {
                    if (navigator.current() == route) characterStore.loadMemory(route.characterId)
                }
                CharacterMemoryScreen(route.characterId, characterStore, ::popRoute)
            }
            entry<AppRoute.ActionSafety>(swipeDismiss = swipeDismiss) {
                io.github.mangi.eta.ui.screens.safety.ActionSafetyScreen(onBack = ::popRoute,
                    onOpenTimeline = { pushRoute(AppRoute.ActionTimeline) })
            }
            entry<AppRoute.Usage>(swipeDismiss = swipeDismiss) {
                io.github.mangi.eta.ui.screens.usage.UsageScreen(onBack = ::popRoute)
            }
            entry<AppRoute.ActionTimeline>(swipeDismiss = swipeDismiss) {
                io.github.mangi.eta.ui.screens.safety.ActionTimelineScreen(onBack = ::popRoute)
            }
            entry<AppRoute.Onboarding>(swipeDismiss = swipeDismiss) {
                val onboardingLifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
                val resumed = onboardingLifecycle.isAtLeast(Lifecycle.State.RESUMED)
                // 从系统设置、服务商页回来时重新看一遍各步的状态。
                LaunchedEffect(resumed) { if (resumed) permissionHealth.refreshPermissionHealth() }
                val modelReady by androidx.compose.runtime.produceState(false, resumed) { if (resumed) value = onboardingModelReady() }
                val phoneSystem = io.github.mangi.eta.ui.components.rememberPhoneSystem()
                val engineReady = if (phoneSystem.harmony) false else
                    io.github.mangi.eta.ui.components.rememberEngineReadiness(permissionHealth.permissionHealthState)
                io.github.mangi.eta.ui.app.hub.OnboardingScreen(
                    steps = io.github.mangi.eta.ui.app.hub.Onboarding.steps(modelReady, permissionHealth.permissionHealthState, engineReady,
                        harmony = phoneSystem.harmony),
                    system = phoneSystem,
                    onStep = { key ->
                        when (key) {
                            io.github.mangi.eta.ui.app.hub.Onboarding.MODELS -> pushRoute(AppRoute.ModelProviders)
                            io.github.mangi.eta.ui.app.hub.Onboarding.PERMISSIONS,
                            io.github.mangi.eta.ui.app.hub.Onboarding.ENGINE -> pushRoute(AppRoute.Permissions)
                            io.github.mangi.eta.ui.app.hub.Onboarding.TRY -> runSampleTask(phoneSystem.harmony)
                        }
                    },
                    onFinish = ::popRoute,
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.Permissions>(swipeDismiss = swipeDismiss) {
                LaunchedEffect(Unit) {
                    permissionHealth.refreshPermissionHealth()
                }
                PermissionHealthScreen(
                    state = permissionHealth.permissionHealthState,
                    onAction = { action ->
                        when (action) {
                            PermissionHealthAction.NavigateBack -> popRoute()
                            PermissionHealthAction.Refresh -> permissionHealth.refreshPermissionHealth()
                            is PermissionHealthAction.OpenItemAction -> {
                                if (action.itemId != "overlay") HarmonySettings.explain(context, action.itemId)
                                when (action.itemId) {
                                    LOCAL_NETWORK_PERMISSION_ITEM_ID -> requestLocalNetworkPermission()
                                    "calendar" -> requestOrOpenRuntimePermissions(
                                        io.github.mangi.eta.agent.device.CalendarPermissions.requested,
                                        io.github.mangi.eta.agent.device.CalendarPermissions.granted(context, true),
                                    )
                                    "microphone" -> requestOrOpenRuntimePermissions(
                                        arrayOf(Manifest.permission.RECORD_AUDIO),
                                        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
                                    )
                                    "exact_alarm" -> {
                                        if (!startActivityIfAvailable(context,
                                                io.github.mangi.eta.agent.scheduler.ScheduledTaskHealthChecker.exactAlarmSettingsIntent(context))
                                        ) openAppDetailsSettings(context)
                                    }
                                    "all_files" -> {
                                        val opened = startActivityIfAvailable(context, Intent(
                                            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                            Uri.parse("package:${context.packageName}"),
                                        )) || startActivityIfAvailable(context, Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                                        if (!opened) openAppDetailsSettings(context)
                                    }
                                    "notification_policy" -> context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                                    "accessibility" -> {
                                        runCatching {
                                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                        }
                                    }
                                    "overlay" -> {
                                        OverlayPermissionSettings.open(context)
                                    }
                                    "background" -> {
                                        if (!HarmonyContainer.active(context) && RootAccess.isGranted && Build.MANUFACTURER.lowercase() in setOf("oppo", "realme", "oneplus")) {
                                            uiScope.launch(Dispatchers.IO) {
                                                BoundedRootCommandExecutor(AndroidAgentLogger).use {
                                                    it.execute(
                                                        "am start --user current -n " +
                                                            "com.oplus.battery/com.oplus.powermanager.fuelgaue.PowerControlActivity " +
                                                            "--es title Eta --es pkgName io.github.mangi.eta --es drainType APP",
                                                    )
                                                }
                                            }
                                        } else {
                                            runCatching {
                                                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                            }
                                        }
                                    }
                                    "app_list" -> {
                                        runCatching {
                                            context.startActivity(
                                                Intent(
                                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                    Uri.parse("package:${context.packageName}")
                                                )
                                            )
                                        }
                                    }
                                    "location" -> {
                                        when (DeviceLocationProvider.accessState(context)) {
                                            DeviceLocationProvider.AccessState.DENIED -> {
                                                requestOrOpenRuntimePermissions(
                                                    arrayOf(
                                                        Manifest.permission.ACCESS_COARSE_LOCATION,
                                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                                    ),
                                                    false,
                                                )
                                            }
                                            DeviceLocationProvider.AccessState.FOREGROUND_ONLY -> {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(
                                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                            Uri.parse("package:${context.packageName}")
                                                        )
                                                    )
                                                }
                                            }
                                            DeviceLocationProvider.AccessState.DISABLED -> {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                                                    )
                                                }
                                            }
                                            DeviceLocationProvider.AccessState.AVAILABLE -> {
                                                permissionHealth.refreshPermissionHealth()
                                            }
                                        }
                                    }
                                    "notification_history" -> {
                                        runCatching {
                                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                                        }
                                    }
                                    "usage_access" -> {
                                        runCatching {
                                            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                                        }
                                    }
                                    "notifications" -> {
                                        if (!startActivityIfAvailable(context, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))) openAppDetailsSettings(context)
                                    }
                                    "root" -> pushRoute(AppRoute.SystemEnhance)
                                }
                            }
                        }
                    },
                )
            }
            entry<AppRoute.SystemEnhance>(swipeDismiss = swipeDismiss) {
                SystemEnhanceScreen(
                    onAction = { action ->
                        when (action) {
                            AgentSystemEnhanceAction.NavigateBack -> popRoute()
                            AgentSystemEnhanceAction.RequestRoot -> { RootAccess.request(context) }
                            AgentSystemEnhanceAction.RefreshRoot -> { RootAccess.refresh(context) }
                        }
                    },
                )
            }
            entry<AppRoute.Workspace>(swipeDismiss = swipeDismiss) {
                WorkspaceScreen(onBack = ::popRoute)
            }
            entry<AppRoute.Settings>(swipeDismiss = swipeDismiss) {
                LaunchedEffect(Unit) { permissionHealth.refreshPermissionHealth() }
                val today = java.time.LocalDate.now()
                val startOfDay = today.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                // 30 号：设置首页最上面是默认模型（新对话、系统助手、定时任务用的），不是当前对话的模型。
                val defaultModel = agentState.defaultModelPickerState.selectedModel
                val homeState = io.github.mangi.eta.ui.app.hub.SettingsHomeState(
                    modelLabel = defaultModel?.let { m -> m.displayName.ifBlank { m.id } },
                    conversationsToday = agentState.conversationPaneState.conversations.count { it.updatedAtMillis >= startOfDay },
                    tasksRunning = taskCount,
                    desktopToday = desktopRows.rows.count { it.updatedAt >= startOfDay },
                    permissions = permissionHealth.permissionHealthState,
                    barSummary = io.github.mangi.eta.ui.app.hub.hubBarSummary(hubBarSlots),
                    models = agentState.defaultModelPickerState,
                )
                val homeActions = io.github.mangi.eta.ui.app.hub.SettingsHomeActions(
                    onModels = { pushRoute(AppRoute.ModelProviders) },
                    onPickDefaultModel = { id -> agentState.selectDefaultModel(id) },
                    onTasks = { openTasks() },
                    onUsage = { pushRoute(AppRoute.Usage) },
                    onPermissions = { pushRoute(AppRoute.Permissions) },
                    onEditBar = { hubBarEditing = true },
                    onOnboarding = { pushRoute(AppRoute.Onboarding) },
                )
                SettingsScreen(
                    context = context,
                    onNavigate = { route -> pushRoute(route) },
                    onBack = ::popRoute,
                    permissionHealthState = permissionHealth.permissionHealthState,
                    home = io.github.mangi.eta.ui.app.hub.settingsHomeHeader(homeState, homeActions),
                    footer = io.github.mangi.eta.ui.app.hub.settingsHomeFooter(homeState, homeActions),
                )
            }
            entry<AppRoute.SettingsCategory>(swipeDismiss = swipeDismiss) { route ->
                // 认不出的分类（以后改了名字的旧返回栈）退回设置首页，不留空白页。
                val category = io.github.mangi.eta.ui.SettingsCategory.of(route.key)
                if (category == null) LaunchedEffect(Unit) { popRoute() }
                else io.github.mangi.eta.ui.SettingsCategoryScreen(context, category, onNavigate = { pushRoute(it) }, onBack = ::popRoute)
            }
            entry<AppRoute.SettingsSearch>(swipeDismiss = swipeDismiss) {
                // One cancellable local index stream for this search page, never one full DB scan per keystroke.
                val creationFlow = remember(appContext) { io.github.mangi.eta.data.library.LibraryRepository(appContext).observe() }
                searchState.SaveableStateProvider("results") {
                    io.github.mangi.eta.ui.app.hub.SettingsSearchScreen(onNavigate = { pushRoute(it) }, onBack = ::popRoute,
                        global = GlobalSearchSources(
                            refresh = skills::refreshSkills,
                            conversations = agentState::searchConversationTitles,
                            commands = { chatCommands(commonTasks.tasks, skills.skillsState.skills, emptyList()) },
                            creations = creationFlow.takeIf { navigator.current() == AppRoute.SettingsSearch && !navigator.windowClosing },
                            openCreation = { item, term -> pushRoute(AppRoute.ArtifactLibrary(term, item.id)) },
                            openChat = { id ->
                                selectConversation(id)
                                returnToSearch = true
                            },
                            draft = { item ->
                                val text = if (item.kind == ChatCommandKind.Skill) {
                                    resources.getString(R.string.command_skill_draft, item.name)
                                } else item.draft
                                createConversation(text)
                                returnToSearch = true
                            },
                        ),
                    )
                }
            }
            entry<AppRoute.AssistantSettings>(swipeDismiss = swipeDismiss) {
                io.github.mangi.eta.ui.AssistantSettingsScreen(context, { route -> pushRoute(route) }, ::popRoute)
            }
            entry<AppRoute.SpeechSettings>(swipeDismiss = swipeDismiss) {
                SpeechSettingsScreen(
                    onBack = ::popRoute,
                    onNavigate = { route -> pushRoute(route) },
                )
            }
            entry<AppRoute.SpeechRecognition>(swipeDismiss = swipeDismiss) {
                SpeechRecognitionScreen(
                    onBack = ::popRoute,
                    onOpenOss = { pushRoute(AppRoute.SpeechOss) },
                )
            }
            entry<AppRoute.SpeechSynthesis>(swipeDismiss = swipeDismiss) {
                SpeechSynthesisScreen(onBack = ::popRoute)
            }
            entry<AppRoute.SpeechOss>(swipeDismiss = swipeDismiss) {
                SpeechOssScreen(onBack = ::popRoute)
            }
            entry<AppRoute.AppearanceSettings>(swipeDismiss = swipeDismiss) {
                AppearanceSettingsScreen(onBack = ::popRoute, onCalibrateIsland = { navigator.push(AppRoute.IslandCalibration) })
            }
            entry<AppRoute.IslandCalibration>(swipeDismiss = swipeDismiss) {
                io.github.mangi.eta.ui.screens.settings.IslandCalibrationScreen(onBack = ::popRoute)
            }
            entry<AppRoute.EvidenceStorage>(swipeDismiss = swipeDismiss) {
                io.github.mangi.eta.ui.TaskEvidenceStorageScreen(onBack = ::popRoute)
            }
            entry<AppRoute.LocalDiagnostics>(swipeDismiss = swipeDismiss) {
                io.github.mangi.eta.ui.LocalDiagnosticsScreen(onBack = ::popRoute)
            }
            entry<AppRoute.DataBackup>(swipeDismiss = swipeDismiss) {
                DataBackupScreen(
                    context = context,
                    onBack = ::popRoute,
                    onReviewDevice = { pushRoute(AppRoute.Permissions) },
                    onExport = agentState::exportBackup,
                    onImport = agentState::importBackup,
                    onImportChats = agentState::importChats,
                )
            }
            entry<AppRoute.Memory>(swipeDismiss = swipeDismiss) {
                LaunchedEffect(Unit) {
                    memory.refreshMemory()
                }
                AgentMemoryScreen(state = memory.memoryState, onAction = { action -> onMemoryAction(action, ::popRoute) })
            }
            entry<AppRoute.LinuxEnvironment>(swipeDismiss = swipeDismiss) {
                LinuxEnvironmentScreen(
                    context = context,
                    onNavigate = { route -> pushRoute(route) },
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.SharedFolders>(swipeDismiss = swipeDismiss) {
                SharedFoldersScreen(
                    context = context,
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.LinuxFiles>(swipeDismiss = swipeDismiss) { route ->
                LinuxFilesScreen(
                    context = context,
                    distribution = route.distribution,
                    onBack = ::popRoute,
                    onOpenEnvironment = { pushRoute(AppRoute.LinuxEnvironment) },
                )
            }
            entry<AppRoute.ModelProviders>(swipeDismiss = swipeDismiss) {
                ModelProviderListScreen(
                    onNavigate = { route -> pushRoute(route) },
                    onBack = ::popRoute
                )
            }
            entry<AppRoute.CommunityCatalog>(swipeDismiss = swipeDismiss) {
                CommunityCatalogScreen(
                    store = communityCatalogStore,
                    onNavigate = { route -> pushRoute(route) },
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.CommunityCatalogProvider>(swipeDismiss = swipeDismiss) { route ->
                CommunityCatalogProviderScreen(
                    catalogId = route.catalogId,
                    store = communityCatalogStore,
                    onImported = { providerId -> navigator.replace(AppRoute.ModelProviderDetail(providerId)) },
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.McpServers>(swipeDismiss = swipeDismiss) {
                McpServersScreen(
                    onNavigate = { route -> pushRoute(route) },
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.McpServerHost>(swipeDismiss = swipeDismiss) {
                McpServerHostScreen(
                    onNavigate = { route -> pushRoute(route) },
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.McpServerCalls>(swipeDismiss = swipeDismiss) {
                McpServerCallsScreen(onBack = ::popRoute)
            }
            entry<AppRoute.McpServerDetail>(swipeDismiss = swipeDismiss) { route ->
                McpServerDetailScreen(
                    serverId = route.serverId,
                    onBack = ::popRoute,
                )
            }
            entry<AppRoute.ModelProviderDetail>(swipeDismiss = swipeDismiss) { route ->
                ModelProviderDetailScreen(
                    providerId = route.providerId,
                    onBack = ::popRoute
                )
            }
            entry<AppRoute.ModelProviderNew>(swipeDismiss = swipeDismiss) { route ->
                ModelProviderDetailScreen(
                    newType = route.providerType,
                    onBack = ::popRoute
                )
            }
    }
    val activeRoute = navigator.current()
    val keyboardHost = androidx.activity.compose.LocalActivity.current as? io.github.mangi.eta.ui.MainActivity
    SideEffect {
        keyboardHost?.chatKeyboardActions = if (activeRoute != AppRoute.Home) emptyMap() else buildMap {
            if (!showHub && agentState.conversationPaneState.selectedConversationId != null &&
                agentState.homeState.roleplay == null && !agentState.homeState.isStreaming) {
                put(android.view.KeyEvent.KEYCODE_F, resources.getString(R.string.find_chat_messages) to { findMessages.open = true })
            }
            put(android.view.KeyEvent.KEYCODE_N, resources.getString(R.string.action_new_conversation) to {
                hubDrawerOpen = false
                createConversation()
            })
            put(android.view.KeyEvent.KEYCODE_K, resources.getString(R.string.hub_settings_search) to {
                hubDrawerOpen = false
                pushRoute(AppRoute.SettingsSearch)
            })
        }
    }
    DisposableEffect(keyboardHost) { onDispose { keyboardHost?.chatKeyboardActions = emptyMap() } }
    val page = when {
        activeRoute == AppRoute.Settings || activeRoute is AppRoute.SettingsCategory -> WorkspacePage.Settings
        activeRoute is AppRoute.Tasks || activeRoute == AppRoute.ScheduledTasks || activeRoute is AppRoute.ScheduledTaskDetail -> WorkspacePage.Tasks
        activeRoute != AppRoute.Home -> null
        hubTab == HubTab.Tasks -> WorkspacePage.Tasks
        hubTab == HubTab.Chat || !showHub -> WorkspacePage.Chat
        else -> null
    }
    val chatRows = rememberLazyListState()
    val taskRows = rememberLazyListState()
    val categoryRows = rememberLazyListState()
    AdaptiveWorkspace(page, hubBarTabs, hubTab, { target ->
        focusManager.clearFocus()
        navigator.popToHome()
        hubTab = target
        showHub = true
    }, io.github.mangi.eta.ui.app.hub.HubBadges(tasks = taskCount), list = { section ->
        when (section) {
            WorkspacePage.Chat -> {
                val pane = agentState.conversationPaneState
                val threads = remember(pane.conversations) { pane.conversations.filter { it.archivedAt == null } }
                WorkspaceList(R.string.conversation_pane_recent, chatRows) {
                    item { WorkspaceLink(stringResource(R.string.action_new_conversation), EtaSymbols.Add) { createConversation() } }
                    item { WorkspaceLink(stringResource(R.string.hub_settings_search), EtaSymbols.Search) { pushRoute(AppRoute.SettingsSearch) } }
                    item { WorkspaceLink(stringResource(R.string.route_settings), EtaSymbols.Settings) { pushRoute(AppRoute.Settings) } }
                    items(threads, key = { it.id }) { thread ->
                        WorkspaceLink(thread.title.ifBlank { thread.preview.ifBlank { stringResource(R.string.action_new_conversation) } },
                            EtaSymbols.Chat, !showHub && thread.id == pane.selectedConversationId) {
                            selectConversation(thread.id)
                            paneReturn = PaneReturn.Conversations
                        }
                    }
                }
            }
            WorkspacePage.Settings -> WorkspaceList(R.string.route_settings, categoryRows) {
                items(io.github.mangi.eta.ui.SettingsCategory.entries, key = { it.name }) { category ->
                    val destination = category.direct ?: AppRoute.SettingsCategory(category.name)
                    WorkspaceLink(stringResource(category.title), category.icon, activeRoute == destination) {
                        if (activeRoute is AppRoute.SettingsCategory) navigator.replace(destination) else navigator.push(destination)
                    }
                }
            }
            WorkspacePage.Tasks -> {
                val cards by AgentExecutionService.taskSnapshots.collectAsState()
                WorkspaceList(R.string.hub_tab_tasks, taskRows) {
                    item { WorkspaceLink(stringResource(R.string.route_scheduled_tasks), EtaSymbols.Schedule,
                        activeRoute == AppRoute.ScheduledTasks) { pushRoute(AppRoute.ScheduledTasks) } }
                    items(cards.filter { it.conversationId != null }, key = { it.runId }) { card ->
                        WorkspaceLink(card.title.ifBlank { stringResource(R.string.eta_tasks) }, EtaSymbols.TaskAlt,
                            !showHub && card.conversationId == agentState.conversationPaneState.selectedConversationId) {
                            card.conversationId?.let { id ->
                                selectConversation(id)
                                if (HubTab.Tasks in hubBarTabs) hubTab = HubTab.Tasks
                                paneReturn = PaneReturn.Tasks
                            }
                        }
                    }
                    if (activeRoute == AppRoute.Home || activeRoute is AppRoute.Tasks) {
                        items(commonTasks.tasks, key = { "saved-" + it.id }) { task ->
                            WorkspaceLink(task.name, EtaSymbols.PlayArrow) { runHomeTask(task) }
                        }
                    }
                }
            }
        }
    }) {
    key(navigationResetKey) {
        NavDisplay(
            backStack = backStack,
            transition = io.github.mangi.eta.ui.navigation.rememberEtaNavigationTransition(),
            onBack = { popRoute() },
            effects = NavDisplayEffects(
                cornerClipRadius = rememberNavSystemCornerRadius(),
            ),
        ) { appEntries() }
    }
    }
    }

    characterStore.notice?.let { notice ->
        io.github.mangi.eta.ui.components.EtaWindowDialog(
            show = true,
            title = stringResource(R.string.character_library_title),
            summary = notice,
            onDismissRequest = characterStore::dismissNotice,
        ) {}
    }

    }

    conversationRenameTarget?.let { conversation ->
        var renameInput by remember(conversation.id) { mutableStateOf(conversation.title) }
        // 与上游一致的 COUI 输入对话框。
        io.github.mangi.eta.ui.components.coui.EtaCouiInputDialog(
            visible = true,
            title = stringResource(R.string.conversation_rename_title),
            value = renameInput,
            onValueChange = { renameInput = it },
            placeholder = stringResource(R.string.conversation_rename_hint),
            confirmText = stringResource(R.string.action_save),
            confirmEnabled = renameInput.isNotBlank(),
            onConfirm = {
                agentState.renameConversation(conversation.id, renameInput)
                conversationRenameTarget = null
            },
            onDismissRequest = { conversationRenameTarget = null },
        )
    }

    messageDeleteTarget?.let { target ->
        io.github.mangi.eta.ui.components.EtaWindowDialog(
            show = true,
            title = stringResource(R.string.conversation_delete_message_title),
            summary = if (target.laterTurnCount == 0) {
                stringResource(R.string.conversation_delete_message_body)
            } else {
                pluralStringResource(
                    R.plurals.conversation_delete_later_turns,
                    target.laterTurnCount,
                    target.laterTurnCount,
                )
            },
            onDismissRequest = { messageDeleteTarget = null },
        ) {
            MiuixDialogActions(
                confirmText = stringResource(R.string.action_delete),
                destructive = true,
                onCancel = { messageDeleteTarget = null },
                onConfirm = {
                    agentState.deleteMessageTurn(target.messageId)
                    messageDeleteTarget = null
                },
            )
        }
    }

    messageRegenerateTarget?.let { target ->
        io.github.mangi.eta.ui.components.EtaWindowDialog(
            show = true,
            title = stringResource(R.string.conversation_regenerate_title),
            summary = if (target.laterTurnCount == 0) {
                stringResource(R.string.conversation_regenerate_current_turn)
            } else {
                pluralStringResource(
                    R.plurals.conversation_regenerate_later_turns,
                    target.laterTurnCount,
                    target.laterTurnCount,
                )
            },
            onDismissRequest = { messageRegenerateTarget = null },
        ) {
            MiuixDialogActions(
                confirmText = stringResource(R.string.action_regenerate),
                destructive = true,
                onCancel = { messageRegenerateTarget = null },
                onConfirm = {
                    target.modelId?.let { agentState.regenerateWithModel(target.messageId, it) }
                        ?: agentState.regenerateMessage(target.messageId)
                    messageRegenerateTarget = null
                },
            )
        }
    }

    // 28.13：项目设置（分组即项目）。保存出错时面板不关，错误写在面板里。
    val editingProject = projectEditor
    io.github.mangi.eta.ui.screens.projects.ProjectEditorSheet(
        show = editingProject != null,
        editingProject = editingProject?.id?.let(agentState::project),
        onDismiss = { projectEditor = null },
        onSave = { project, createDir ->
            val target = projectEditor
            agentState.saveProject(project, isNew = target?.id == null, createDir = createDir,
                moveConversationIds = target?.moveIds.orEmpty())
                .also { if (it == null) projectEditor = null }
        },
    )
    // 「底部导航」设置：长按底栏、或设置首页的「底部导航」一行打开（30 号起「我」页取消）。
    io.github.mangi.eta.ui.app.hub.HubBarEditorDialog(hubBarEditing, hubBarSlots, ::saveHubBar) { hubBarEditing = false }
}

/** 正在编辑的项目；[id] 为 null 是新建，[moveIds] 是新建后要移进去的对话。 */
private data class ProjectEditorTarget(val id: String?, val moveIds: Set<String> = emptySet())

private data class MessageMutationTarget(
    val messageId: String,
    val laterTurnCount: Int,
    /** 换模型重答时选的模型；为 null 是普通的重新生成。 */
    val modelId: String? = null,
)

private fun startActivityIfAvailable(context: Context, intent: Intent): Boolean =
    try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

private fun openAppDetailsSettings(context: Context) {
    startActivityIfAvailable(
        context,
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
    )
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}
