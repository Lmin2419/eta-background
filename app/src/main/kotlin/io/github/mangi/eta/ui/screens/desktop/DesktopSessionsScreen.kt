package io.github.mangi.eta.ui.screens.desktop

import android.content.Context
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import io.github.mangi.eta.ui.components.EtaAnimatedVisibility
import io.github.mangi.eta.ui.components.EtaSkeletonRows
import io.github.mangi.eta.ui.components.EtaToastCenter
import io.github.mangi.eta.ui.theme.EtaTypography
import androidx.core.content.edit
import io.github.mangi.eta.ui.components.EtaToolbarActions
import io.github.mangi.eta.ui.components.EtaToolbarAction
import io.github.mangi.eta.ui.components.EtaSymbols

import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import io.github.mangi.eta.ui.app.ConversationTimeLabels
import io.github.mangi.eta.ui.components.EtaSearchField
import io.github.mangi.eta.ui.components.etaAnimateItem
import io.github.mangi.eta.ui.components.etaTouchScale
import io.github.mangi.eta.ui.components.label
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.mangi.eta.ui.components.EtaPreferenceGroupItem
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.mangi.eta.agent.remote.DesktopLinkController
import io.github.mangi.eta.agent.remote.DesktopLinkSettings
import io.github.mangi.eta.agent.remote.DesktopQuestion
import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.components.EtaSwitchPreference
import io.github.mangi.eta.ui.components.StatusRing
import io.github.mangi.eta.ui.model.TaskVisualStatus
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Text
import io.github.mangi.eta.ui.components.EtaTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.remote.DesktopApproval
import io.github.mangi.eta.agent.remote.DesktopBridge
import io.github.mangi.eta.agent.remote.DesktopBridgeClient
import io.github.mangi.eta.agent.remote.DesktopBridgeException
import io.github.mangi.eta.agent.remote.DesktopSessionRow
import io.github.mangi.eta.agent.remote.DesktopSessionsState
import io.github.mangi.eta.agent.remote.DesktopWorkspace
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaIconButton
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceDefaults
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import kotlinx.coroutines.launch
import io.github.mangi.eta.agent.remote.DesktopAgentPreset
import top.yukonga.miuix.kmp.basic.Icon

/** 电脑端会话列表：最近任务在前，其后按 DSH 工作区分组（可收起）；空白「新对话」与归档会话不进主列表。 */
@Composable
internal fun DesktopSessionsScreen(
    onBack: () -> Unit,
    onOpenSession: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSchedules: () -> Unit = {},
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    // Keep the existing once-per-install marker, but the tip must never cover toolbar actions.
    val tips = remember(context) { context.getSharedPreferences("screen_tips", Context.MODE_PRIVATE) }
    var firstVisit by rememberSaveable { mutableStateOf(!tips.getBoolean("desktop", false)) }
    LaunchedEffect(tips) { if (firstVisit) tips.edit { putBoolean("desktop", true) } }
    DisposableEffect(Unit) {
        DesktopBridge.acquire(context)
        onDispose { DesktopBridge.release() }
    }
    val linkPrefs = remember { DesktopLinkSettings.init(context) }
    val config by DesktopBridge.config.collectAsState()
    val connection by DesktopBridge.client.state.collectAsState()
    val sessions by DesktopBridge.sessions.collectAsState()
    val approvals by DesktopBridge.approvals.collectAsState()
    val questions by DesktopBridge.questions.collectAsState()
    val unread by DesktopBridge.unread.collectAsState()
    val touched by DesktopBridge.touched.collectAsState()
    val prefs by linkPrefs.collectAsState()
    val scope = rememberCoroutineScope()
    var creating by remember { mutableStateOf(false) }
    val connected = connection is DesktopBridgeClient.State.Connected
    var query by rememberSaveable { mutableStateOf("") }
    var hits by remember(query, connected) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var failure by remember { mutableStateOf<DesktopBridgeException?>(null) }
    var searchFailure by remember(query, connected) { mutableStateOf<DesktopBridgeException?>(null) }
    var menuFor by remember { mutableStateOf<DesktopSessionRow?>(null) }
    var renaming by remember { mutableStateOf<DesktopSessionRow?>(null) }

    // 每次回到列表（包括从会话返回、从后台回来）都和电脑核对一次；平时靠推送保持最新。
    LifecycleResumeEffect(connected) {
        if (connected) scope.launch { DesktopBridge.refreshSessions() }
        onPauseOrDispose { }
    }
    // 标题在本地过滤，聊天内容交给电脑搜索（输入停顿后再查）。
    LaunchedEffect(query, connected) {
        val trimmed = query.trim()
        if (trimmed.length < 2 || !connected) { hits = emptyMap(); return@LaunchedEffect }
        delay(400)
        hits = try {
            DesktopBridge.search(trimmed).toMap()
        } catch (error: DesktopBridgeException) {
            searchFailure = error
            emptyMap()
        }
    }

    fun failed(error: DesktopBridgeException) { failure = error }
    failure?.let {
        EtaSheet(show = true, title = stringResource(R.string.desktop_failure_details),
            scrollContent = true, onDismissRequest = { failure = null }) { DesktopFailureDetails(it) }
    }

    // 电脑上有多个可用的 Agent 预设时，新建会话前先选一个（21 号 D9）；只有一个时直接建。
    val server by DesktopBridge.server.collectAsState()
    var presets by remember { mutableStateOf<List<DesktopAgentPreset>>(emptyList()) }
    var pickFor by remember { mutableStateOf<Pair<DesktopWorkspace?, List<DesktopAgentPreset>>?>(null) }
    LaunchedEffect(connected, server) {
        if (connected && server?.supports("presets") == true) {
            presets = runCatching { DesktopBridge.agentPresets() }.getOrDefault(emptyList())
        }
    }

    // 电脑上的定时任务（插件 1.0.0）：入口行上写进行中几个、下一个什么时候跑。
    val scheduleChanges by DesktopBridge.scheduleChanges.collectAsState()
    var schedulesSummary by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(connected, server, scheduleChanges) {
        schedulesSummary = if (connected && server?.supports("schedule") == true) {
            runCatching { DesktopBridge.schedules() }.getOrNull()?.let { list ->
                val active = list.items.filter { it.active }
                val next = active.mapNotNull { it.scheduledAt }.minOrNull()?.let { DesktopScheduleText.moment(resources, it) }
                when {
                    list.items.isEmpty() -> resources.getString(R.string.desktop_schedule_entry_empty)
                    next != null -> resources.getString(R.string.desktop_schedule_entry_next, active.size, next)
                    else -> resources.getString(R.string.desktop_schedule_entry_count, active.size)
                }
            } ?: resources.getString(R.string.desktop_schedule_entry_summary)
        } else null
    }

    fun createWith(workspace: DesktopWorkspace?, preset: String?) {
        if (creating) return
        creating = true
        scope.launch {
            try {
                val created = DesktopBridge.createSession(workspace?.id, workspace?.path, preset)
                if (created.workspaceMoved) {
                    EtaToastCenter.show(context, resources.getString(R.string.desktop_connection_workspace_moved), Toast.LENGTH_LONG)
                }
                onOpenSession(created.sessionId)
            } catch (error: DesktopBridgeException) {
                failed(error)
            } finally {
                creating = false
            }
        }
    }

    fun create(workspace: DesktopWorkspace?) {
        when (desktopPresetAction(presets)) {
            DesktopPresetAction.Ask -> pickFor = workspace to presets
            DesktopPresetAction.Repair -> failed(DesktopBridgeException("preset", resources.getString(R.string.desktop_failure_preset)))
            DesktopPresetAction.Default -> createWith(workspace, null)
        }
    }
    DesktopPresetDialog(
        presets = pickFor?.second,
        onDismiss = { pickFor = null },
        onPick = { preset ->
            val workspace = pickFor?.first
            pickFor = null
            createWith(workspace, preset)
        },
    )

    fun act(block: suspend () -> Unit) {
        scope.launch {
            try { block() } catch (error: DesktopBridgeException) { failed(error) }
        }
    }

    var answering by remember { mutableStateOf(emptySet<String>()) }
    DesktopSessionsContent(
        configured = config?.isComplete == true,
        firstVisit = firstVisit,
        onDismissTip = { firstVisit = false },
        enabled = prefs.enabled,
        connection = connection,
        sessions = sessions,
        approvals = approvals,
        answering = answering,
        onAnswerApproval = { approval, allow ->
            if (approval.id !in answering && connection is DesktopBridgeClient.State.Connected &&
                DesktopBridge.approvals.value.any { it == approval }) {
                answering = answering + approval.id
                act {
                    try { DesktopBridge.answerApproval(approval.id, allow) }
                    finally { answering = answering - approval.id }
                }
            }
        },
        questions = questions,
        unread = unread,
        touched = touched,
        toggled = prefs.toggledGroups,
        creating = creating,
        query = query,
        contentHits = hits,
        searchFailure = searchFailure,
        onQueryChange = { query = it },
        onBack = onBack,
        onOpenSession = onOpenSession,
        onOpenSettings = onOpenSettings,
        schedulesSummary = schedulesSummary,
        upgradeSchedule = connected && desktopNeedsDeskUpgrade(server?.version) && server?.supports("schedule") != true,
        onOpenSchedules = onOpenSchedules,
        onCreate = ::create,
        onRetry = DesktopBridge::retry,
        onRefresh = { scope.launch { DesktopBridge.refreshSessions() } },
        onToggleGroup = DesktopLinkSettings::toggleGroup,
        onEnable = { DesktopLinkController.setEnabled(context, true) },
        onMore = { menuFor = it },
        overlay = {
            DesktopSessionMenu(
                row = menuFor,
                remindOn = menuFor?.let { prefs.reminds(it.id) } == true,
                unread = menuFor?.id in unread,
                canMarkUnread = server?.supports("reading") == true,
                onDismiss = { menuFor = null },
                onUnread = { row, on -> act { DesktopBridge.setUnread(row.id, on) } },
                onPin = { row -> act { DesktopBridge.setPinned(row.id, !row.pinned) } },
                onArchive = { row -> act { DesktopBridge.setArchived(row.id, !row.archived) } },
                onRename = { row -> renaming = row },
                onRemind = { row, on -> DesktopLinkSettings.setSessionReminders(row.id, on) },
            )
            DesktopRenameSheet(
                row = renaming,
                onDismiss = { renaming = null },
                onRename = { row, title -> act { DesktopBridge.rename(row.id, title) } },
            )
        },
    )
}

@Composable
internal fun DesktopSessionsContent(
    configured: Boolean,
    connection: DesktopBridgeClient.State,
    sessions: DesktopSessionsState,
    approvals: List<DesktopApproval>,
    creating: Boolean,
    onBack: () -> Unit,
    onOpenSession: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onCreate: (DesktopWorkspace?) -> Unit,
    onRetry: () -> Unit,
    enabled: Boolean = true,
    answering: Set<String> = emptySet(),
    onAnswerApproval: ((DesktopApproval, Boolean) -> Unit)? = null,
    questions: List<DesktopQuestion> = emptyList(),
    unread: Set<String> = emptySet(),
    touched: Map<String, Long> = emptyMap(),
    toggled: Set<String> = emptySet(),
    query: String = "",
    contentHits: Map<String, String> = emptyMap(),
    searchFailure: DesktopBridgeException? = null,
    onQueryChange: (String) -> Unit = {},
    onRefresh: () -> Unit = {},
    onToggleGroup: (String) -> Unit = {},
    onEnable: () -> Unit = {},
    onMore: (DesktopSessionRow) -> Unit = {},
    /** 定时任务入口行的摘要；为空时不显示（未连接或插件太旧）。 */
    schedulesSummary: String? = null,
    upgradeSchedule: Boolean = false,
    firstVisit: Boolean = false,
    onDismissTip: () -> Unit = {},
    onOpenSchedules: () -> Unit = {},
    overlay: @Composable () -> Unit = {},
) {
    val connected = connection is DesktopBridgeClient.State.Connected
    var showArchived by rememberSaveable { mutableStateOf(false) }
    val needsYou = buildSet {
        approvals.forEach { add(it.sessionId) }
        questions.forEach { add(it.sessionId) }
    }
    val listed = sessions.rows.filter { it.listed }
    val recent = recentSessions(listed, needsYou, touched)
    val ready = configured && enabled
    // 顶栏只放两个图标：新建（在最近用过的工作区）、设置，不收进「⋯」。搜索框常驻在列表顶上
    // （第 3 期把搜索钮收进「⋯」后，手机上看起来就是搜索没了）。连接状态在标题下一行。
    MiuixScaffoldPage(
        title = (connection as? DesktopBridgeClient.State.Connected)?.host?.takeIf { it.isNotBlank() } ?: stringResource(R.string.desktop_title),
        onBack = onBack,
        compactTitle = false,
        // 已连上电脑时可下拉刷新会话列表。
        refreshing = sessions.loading,
        onRefresh = onRefresh.takeIf { connected && ready },
        actions = {
            val settingsAction = EtaToolbarAction(stringResource(R.string.desktop_settings_title), EtaSymbols.Settings, run = onOpenSettings)
            if (ready) EtaToolbarActions(
                EtaToolbarAction(stringResource(R.string.desktop_new_session), EtaSymbols.Add, connected && !creating) {
                    val workspaceId = recent.firstOrNull()?.workspaceId
                    onCreate(sessions.workspaces.firstOrNull { it.id == workspaceId } ?: sessions.workspaces.firstOrNull())
                },
                settingsAction,
            ) else EtaToolbarActions(settingsAction)
        },
        overlay = overlay,
    ) {
        item(key = "desktop-tip") {
            EtaAnimatedVisibility(firstVisit) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                        .background(EtaTheme.colors.surfaceSunken, EtaTheme.shapes.radiusMd)
                        .padding(start = 14.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.hig_desktop_tip), modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                        style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
                    EtaIconButton(onClick = onDismissTip, modifier = Modifier.size(44.dp)) {
                        Icon(EtaSymbols.Close, stringResource(R.string.action_close), tint = EtaTheme.colors.textSecondary)
                    }
                }
            }
        }
        if (configured && !enabled) {
            item(key = "disabled") {
                ListEmptyState(
                    title = stringResource(R.string.desktop_link_disabled),
                    summary = stringResource(R.string.desktop_link_disabled_summary),
                    icon = EtaSymbols.Computer,
                    action = { EtaButton(text = stringResource(R.string.desktop_link_enable), onClick = onEnable) },
                )
            }
            return@MiuixScaffoldPage
        }
        item(key = "status") {
            // 状态行同时是手动刷新：点一下和电脑重新核对列表。
            DesktopConnectionBanner(
                connection,
                configured = configured,
                onRetry = onRetry,
                refreshing = sessions.loading,
                onRefresh = onRefresh.takeIf { connected },
            )
        }
        if (!configured) {
            item(key = "setup") {
                ListEmptyState(
                    title = stringResource(R.string.desktop_not_configured),
                    summary = stringResource(R.string.desktop_settings_entry_summary),
                    icon = EtaSymbols.Computer,
                    action = { EtaButton(text = stringResource(R.string.desktop_configure), onClick = onOpenSettings) },
                )
            }
            return@MiuixScaffoldPage
        }
        // 首次同步失败时 loaded 还是 false。继续画骨架会把失败伪装成仍在请求。
        // 连接还在就只重读列表，连接已断则由上面的状态行重连，保留已同步的会话。
        if (connected && !sessions.loading && sessions.error != null) {
            item(key = "list-retry") {
                EtaButton(stringResource(R.string.conversation_retry_earlier_messages), onRefresh,
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
            }
        } else if (!connected && listed.isNotEmpty()) {
            item(key = "list-offline") {
                Text(stringResource(R.string.desktop_offline_hint),
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    color = EtaTheme.colors.textSecondary, style = EtaTheme.type.footnote)
            }
        }
        item(key = "search") {
            EtaSearchField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = stringResource(R.string.desktop_search_hint),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
            )
        }
        if (searchFailure != null) item(key = "search-failure") {
            Column(etaAnimateItem().padding(horizontal = 16.dp, vertical = 8.dp)) {
                DesktopFailureDetails(searchFailure)
            }
        }
        if ((schedulesSummary != null || upgradeSchedule) && query.isEmpty()) {
            item(key = "schedules") {
                EtaPreferenceGroup {
                    EtaArrowPreference(
                        title = stringResource(R.string.desktop_schedule_title),
                        summary = if (upgradeSchedule) stringResource(R.string.desktop_failure_plugin) else schedulesSummary,
                        enabled = !upgradeSchedule,
                        startAction = {
                            Icon(EtaSymbols.Schedule, contentDescription = null, modifier = Modifier.padding(end = 12.dp).size(22.dp),
                                tint = EtaTheme.colors.textSecondary)
                        },
                        onClick = onOpenSchedules,
                    )
                }
            }
        }
        val workspaceTitles = sessions.workspaces.associate { it.id to it.title }

        fun sessionRows(group: String, rows: List<DesktopSessionRow>, showWorkspace: Boolean = false, snippets: Map<String, String> = emptyMap()) {
            items(rows, key = { "$group/${it.id}" }, contentType = { "session" }) { row ->
                DesktopSessionLine(
                    row = row,
                    needsYou = row.id in needsYou,
                    unread = row.id in unread,
                    context = if (showWorkspace) row.workspaceId?.let(workspaceTitles::get) else null,
                    snippet = snippets[row.id],
                    onClick = { onOpenSession(row.id) },
                    onLongClick = { onMore(row) },
                    modifier = etaAnimateItem(),
                )
                if (configured && enabled && onAnswerApproval != null && group != RECENT_GROUP) {
                    for (approval in approvals.filter { it.sessionId == row.id }) {
                        androidx.compose.runtime.key(approval.id) {
                            DesktopApprovalCard(approval, enabled = connection is DesktopBridgeClient.State.Connected && approval.id !in answering) {
                                onAnswerApproval(approval, it)
                            }
                        }
                    }
                }
            }
        }

        val trimmed = query.trim()
        if (trimmed.isNotEmpty()) {
            val matches = (listed + sessions.rows.filter { it.archived && !it.blank && !it.subagent })
                .filter { row -> row.title.orEmpty().contains(trimmed, ignoreCase = true) || row.id in contentHits }
                .sortedByDescending { it.updatedAt }
            if (matches.isEmpty()) {
                item(key = "results-empty") { ListEmptyState(title = stringResource(R.string.desktop_search_empty), icon = EtaSymbols.Search, action = { EtaButton(stringResource(R.string.eta_clear_search), { onQueryChange("") }) }) }
            } else {
                sessionRows("results", matches, showWorkspace = true, snippets = contentHits)
            }
            return@MiuixScaffoldPage
        }

        val groups = groupByWorkspace(listed, sessions.workspaces)
        if (!sessions.loaded && listed.isEmpty() && connected && (sessions.loading || sessions.error == null)) {
            item(key = "skeleton") {
                val label = stringResource(R.string.desktop_loading)
                Box(Modifier.semantics { contentDescription = label }) {
                    EtaSkeletonRows(modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
        if (sessions.loaded && sessions.error == null && listed.isEmpty() && groups.none { it.workspace != null }) {
            item(key = "empty") {
                ListEmptyState(
                    title = stringResource(R.string.desktop_no_sessions),
                    icon = EtaSymbols.Computer,
                    action = { EtaButton(text = stringResource(R.string.desktop_new_session), onClick = { onCreate(sessions.workspaces.firstOrNull()) }, enabled = connected && !creating) },
                )
            }
        }
        // 一屏 = 「最近」5 条 + 工作区目录。工作区默认收起（像文件夹），点开才看里面的会话；
        // 会话很少、没有「最近」时，工作区默认展开。[toggled] 记录用户相对默认值改过的分组。
        val showRecent = listed.size > RECENT_LIMIT || groups.count { it.rows.isNotEmpty() } > 1
        if (showRecent) {
            val open = RECENT_GROUP !in toggled
            item(key = "h-$RECENT_GROUP", contentType = "header") {
                DesktopGroupHeader(
                    title = stringResource(R.string.desktop_recent),
                    count = null,
                    running = recent.count { it.busy },
                    attention = recent.count { it.id in needsYou },
                    expanded = open,
                    onToggle = { onToggleGroup(RECENT_GROUP) },
                    modifier = etaAnimateItem(),
                )
            }
            if (open) sessionRows(RECENT_GROUP, recent, showWorkspace = true)
            item(key = "h-workspaces", contentType = "label") {
                Text(
                    text = stringResource(R.string.desktop_workspaces),
                    style = EtaTheme.type.caption,
                    color = EtaTheme.colors.textTertiary,
                    modifier = etaAnimateItem().padding(start = 28.dp, top = 16.dp, bottom = 4.dp),
                )
            }
        }
        for (group in groups) {
            val open = (group.key in toggled) == showRecent
            item(key = "h-${group.key}", contentType = "header") {
                DesktopGroupHeader(
                    title = group.workspace?.title ?: stringResource(R.string.desktop_other_sessions),
                    count = group.rows.size,
                    running = group.rows.count { it.busy },
                    attention = group.rows.count { it.id in needsYou },
                    expanded = open,
                    onToggle = { onToggleGroup(group.key) },
                    onCreate = group.workspace?.let { workspace -> { onCreate(workspace) } },
                    createEnabled = connected && !creating,
                    modifier = etaAnimateItem(),
                )
            }
            if (!open) continue
            if (group.rows.isEmpty()) {
                item(key = "${group.key}/empty", contentType = "hint") {
                    Text(
                        text = stringResource(R.string.desktop_group_empty),
                        style = EtaTheme.type.caption,
                        color = EtaTheme.colors.textTertiary,
                        modifier = etaAnimateItem().padding(start = 44.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
                    )
                }
            } else {
                sessionRows(group.key, group.rows)
            }
        }
        val archived = sessions.rows.filter { it.archived && !it.blank && !it.subagent }
            .sortedByDescending { it.updatedAt }
        if (archived.isNotEmpty()) {
            item(key = "h-archived", contentType = "header") {
                DesktopGroupHeader(
                    title = stringResource(R.string.desktop_archived_title),
                    count = archived.size,
                    running = 0,
                    expanded = showArchived,
                    onToggle = { showArchived = !showArchived },
                    modifier = etaAnimateItem().padding(top = 8.dp),
                )
            }
            if (showArchived) sessionRows("archived", archived, showWorkspace = true)
        }
        item(key = "bottom", contentType = "gap") { Spacer(Modifier.height(24.dp)) }
    }
}

/** 主列表显示的会话：不含子代理、桌面预建的空白「新对话」和已归档会话（与桌面侧栏一致）。 */
// 分支出来的会话（电脑上的「分支」）也带着来源会话的 parentId，但它是独立的会话，照常列出；只有子代理不列。
internal val DesktopSessionRow.listed: Boolean get() = !subagent && !blank && !archived

/** 给 ui.app 用的同一判断（扩展属性在别的包里不便直接引用）。 */
internal object DesktopListing {
    fun DesktopSessionRow.isListed(): Boolean = listed
}

internal const val RECENT_GROUP = "__recent"
internal const val OTHER_GROUP = "__other"
internal const val RECENT_LIMIT = 5

/** 一个可收起的分组；[workspace] 为空表示不属于任何工作区的「其他」。 */
internal data class DesktopSessionGroup(val key: String, val workspace: DesktopWorkspace?, val rows: List<DesktopSessionRow>)

/**
 * 分组标题：点按收起或展开。收起时仍能看到会话数，以及里面有几个在运行、几个需要你处理，
 * 不用展开就知道要不要点进去。
 */
@Composable
private fun DesktopGroupHeader(
    title: String,
    count: Int?,
    running: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    attention: Int = 0,
    onCreate: (() -> Unit)? = null,
    createEnabled: Boolean = true,
) {
    val uiMotion = EtaTheme.motion
    // 外屏正文缩放时给相邻的两个操作各自留出系统坐标里的 44dp。
    val groupTouch = io.github.mangi.eta.ui.app.hub.homeTouchHeight()
    val state = stringResource(if (expanded) R.string.desktop_group_expanded else R.string.desktop_group_collapsed)
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp).heightIn(min = groupTouch),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = groupTouch)
                .clip(EtaTheme.shapes.radiusMd)
                .clickable(onClickLabel = state, role = Role.Button, onClick = onToggle)
                .semantics { stateDescription = state }
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // 固定列：标题占满剩余宽度；状态圈、箭头、「+」各占固定宽度，所有分组的箭头在同一条竖线上。
            Text(
                text = if (count != null) stringResource(R.string.eta_group_count, title, count) else title,
                style = EtaTheme.type.subhead,
                color = EtaTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                // 组里的动静提到标题上：需要你 > 运行中（展开时行内已有状态圈，这里只在收起时显示）。
                if (!expanded && attention > 0) StatusRing(TaskVisualStatus.Attention, size = 12.dp)
                else if (!expanded && running > 0) StatusRing(TaskVisualStatus.Running, size = 12.dp)
            }
            val rotation by animateFloatAsState(if (expanded) 90f else 0f, uiMotion.follow(), label = "group_chevron")
            Icon(
                EtaSymbols.ChevronRight,
                contentDescription = null,
                tint = EtaTheme.colors.textSecondary,
                modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = rotation },
            )
        }
        // 「+」列始终占位，没有新建入口的分组（最近、其他、已归档）也对齐。
        Box(Modifier.size(groupTouch), contentAlignment = Alignment.Center) {
            if (onCreate != null) {
                EtaIconButton(onClick = onCreate, enabled = createEnabled, modifier = Modifier.size(groupTouch)) {
                    Icon(EtaSymbols.Add, contentDescription = stringResource(R.string.desktop_new_session_in, title), modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

/**
 * 会话行，与 PANG 侧栏同一套样式：单行标题、右侧相对时间；状态圈只在「需要你」「运行中」时出现，
 * 已完成未读用一个小圆点。点按打开，长按出操作面板。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DesktopSessionLine(
    row: DesktopSessionRow,
    needsYou: Boolean,
    unread: Boolean,
    context: String?,
    snippet: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val colors = EtaTheme.colors
    val yesterday = stringResource(R.string.eta_yesterday)
    val time = remember(row.updatedAt, yesterday) {
        if (row.updatedAt <= 0) "" else ConversationTimeLabels.label(row.updatedAt, yesterdayLabel = yesterday, recentLabel = "")
    }
    val status = when {
        needsYou -> TaskVisualStatus.Attention
        row.busy -> TaskVisualStatus.Running
        else -> null
    }
    val statusText = status?.label()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(EtaTheme.shapes.radiusMd)
            .etaTouchScale().combinedClickable(
                onClick = onClick,
                onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onLongClick() },
                onLongClickLabel = stringResource(R.string.desktop_session_actions),
            )
            .semantics { statusText?.let { stateDescription = it } }
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            status?.let { StatusRing(it, size = 12.dp, contentDescription = null) }
            Text(
                text = row.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.desktop_untitled),
                style = EtaTheme.type.rowTitle,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (row.pinned) Icon(EtaSymbols.PushPin, contentDescription = stringResource(R.string.desktop_pinned), tint = colors.textTertiary, modifier = Modifier.size(14.dp))
            context?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = EtaTheme.type.caption, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 96.dp))
            }
            if (unread && status == null) {
                Box(Modifier.size(7.dp).background(colors.accent, CircleShape).semantics { contentDescription = "" })
            }
            if (time.isNotEmpty()) Text(time, style = EtaTypography.tabular(EtaTheme.type.caption), color = colors.textTertiary, maxLines = 1)
        }
        snippet?.takeIf { it.isNotBlank() }?.let {
            Text(
                text = it.take(120),
                style = EtaTheme.type.caption,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp, start = if (status != null) 20.dp else 0.dp),
            )
        }
    }
}

/** 会话的操作：置顶、重命名、归档，以及是否提醒这个会话（与桌面侧栏右键菜单对应）。 */
@Composable
private fun DesktopSessionMenu(
    row: DesktopSessionRow?,
    remindOn: Boolean,
    onDismiss: () -> Unit,
    onPin: (DesktopSessionRow) -> Unit,
    unread: Boolean = false,
    canMarkUnread: Boolean = false,
    onUnread: (DesktopSessionRow, Boolean) -> Unit = { _, _ -> },
    onArchive: (DesktopSessionRow) -> Unit,
    onRename: (DesktopSessionRow) -> Unit,
    onRemind: (DesktopSessionRow, Boolean) -> Unit,
) {
    var last by remember { mutableStateOf(row) }
    if (row != null) last = row
    val target = last ?: return
    EtaSheet(show = row != null, title = target.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.desktop_untitled), onDismissRequest = onDismiss, scrollContent = true) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            EtaPreferenceGroup(modifier = Modifier) {
                if (!target.archived) {
                    EtaArrowPreference(
                        title = stringResource(if (target.pinned) R.string.desktop_unpin else R.string.desktop_pin),
                        startAction = { EtaPreferenceIcon(EtaSymbols.PushPin, tint = EtaPreferenceColors.Blue) },
                        onClick = { onPin(target); onDismiss() },
                    )
                    EtaPreferenceDivider(hasLeading = false)
                }
                // 和桌面侧栏共用一份已读记录（DSH 0.2.3 起），标了两边一起变。
                if (canMarkUnread) {
                    EtaArrowPreference(
                        title = stringResource(if (unread) R.string.desktop_mark_read else R.string.desktop_mark_unread),
                        startAction = { EtaPreferenceIcon(if (unread) EtaSymbols.MarkChatRead else EtaSymbols.MarkChatUnread, tint = EtaPreferenceColors.Violet) },
                        onClick = { onUnread(target, !unread); onDismiss() },
                    )
                    EtaPreferenceDivider(hasLeading = false)
                }
                EtaArrowPreference(
                    title = stringResource(R.string.desktop_rename),
                    startAction = { EtaPreferenceIcon(EtaSymbols.Edit, tint = EtaPreferenceColors.Green) },
                    onClick = { onRename(target); onDismiss() },
                )
                EtaPreferenceDivider(hasLeading = false)
                EtaArrowPreference(
                    title = stringResource(if (target.archived) R.string.desktop_unarchive else R.string.desktop_archive),
                    startAction = { EtaPreferenceIcon(EtaSymbols.Inventory2, tint = EtaPreferenceColors.Orange) },
                    onClick = { onArchive(target); onDismiss() },
                )
            }
            EtaPreferenceGroup(modifier = Modifier.padding(top = 12.dp)) {
                EtaSwitchPreference(
                    title = stringResource(R.string.desktop_session_remind),
                    summary = stringResource(R.string.desktop_session_remind_summary),
                    checked = remindOn,
                    onCheckedChange = { on -> onRemind(target, on) },
                )
            }
        }
    }
}

@Composable
private fun DesktopRenameSheet(row: DesktopSessionRow?, onDismiss: () -> Unit, onRename: (DesktopSessionRow, String) -> Unit) {
    var last by remember { mutableStateOf(row) }
    if (row != null) last = row
    val target = last ?: return
    var title by remember(target.id) { mutableStateOf(target.title.orEmpty()) }
    EtaSheet(show = row != null, title = stringResource(R.string.desktop_rename), onDismissRequest = onDismiss, scrollContent = true) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            EtaTextField(value = title, onValueChange = { title = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done))
            EtaButton(
                text = stringResource(R.string.desktop_rename_save),
                modifier = Modifier.fillMaxWidth(),
                enabled = title.isNotBlank() && title.trim() != target.title,
                onClick = { onRename(target, title.trim()); onDismiss() },
            )
        }
    }
}

/**
 * 按电脑上的工作区顺序分组（与桌面侧栏一致），没有会话的工作区也保留，方便直接在里面新建。
 * 组内置顶在前，其余按最近活动排序；不属于任何已知工作区的会话归入「其他」。
 */
internal fun groupByWorkspace(
    rows: List<DesktopSessionRow>,
    workspaces: List<DesktopWorkspace>,
): List<DesktopSessionGroup> {
    val known = workspaces.mapTo(HashSet()) { it.id }
    val byWorkspace = rows
        .sortedWith(compareByDescending<DesktopSessionRow> { it.pinned }.thenByDescending { it.updatedAt })
        .groupBy { row -> row.workspaceId?.takeIf { it in known } }
    val groups = workspaces.map { DesktopSessionGroup(it.id, it, byWorkspace[it.id].orEmpty()) }
    val other = byWorkspace[null].orEmpty()
    return if (other.isEmpty()) groups else groups + DesktopSessionGroup(OTHER_GROUP, null, other)
}

/**
 * 「最近任务」：等你处理的在最前，其次是正在运行的，再按最近一次活动
 * （你发消息的时间，或本机看到它开始、结束运行的时间）排序。
 */
internal fun recentSessions(
    rows: List<DesktopSessionRow>,
    needsYou: Set<String>,
    touched: Map<String, Long>,
    limit: Int = RECENT_LIMIT,
): List<DesktopSessionRow> = rows
    .sortedWith(
        compareByDescending<DesktopSessionRow> { it.id in needsYou }
            .thenByDescending { it.busy }
            .thenByDescending { maxOf(it.updatedAt, touched[it.id] ?: 0L) },
    )
    .take(limit)
