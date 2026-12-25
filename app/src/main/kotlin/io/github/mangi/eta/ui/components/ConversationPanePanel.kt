package io.github.mangi.eta.ui.components

import io.github.mangi.eta.ui.theme.EtaShapes
import io.github.mangi.eta.ui.components.coui.rememberEtaMenuAnchor
import io.github.mangi.eta.ui.components.coui.rememberEtaBackdrop
import io.github.mangi.eta.ui.components.coui.etaMenuAnchor
import io.github.mangi.eta.ui.components.coui.etaFloatingGlassAvailable
import io.github.mangi.eta.ui.components.coui.etaBackdrop
import io.github.mangi.eta.ui.components.coui.EtaBackdrop
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.animation.*
import io.github.mangi.eta.ui.components.EtaAnimatedContent as AnimatedContent
import io.github.mangi.eta.ui.components.EtaAnimatedVisibility as AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.*
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.compose.foundation.layout.*
import io.github.mangi.eta.ui.theme.EtaTypography
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.data.model.AppearanceThemePreset
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.app.hub.homeTouchHeight
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.AgentExecutionService
import io.github.mangi.eta.agent.runtime.TaskNotificationState
import io.github.mangi.eta.ui.model.*
import io.github.mangi.eta.ui.theme.EtaTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

internal data class PaneWorkspaceActions(
    val onNew: () -> Unit = {}, val onTasks: () -> Unit = {}, val onTerminal: () -> Unit = {},
    val onBrowser: () -> Unit = {},
    val runningCount: Int = 0, val permissionsPending: Int = 0,
    /** 已配对电脑时显示「电脑」入口；[desktopRunning] 是电脑上正在运行的会话数。 */
    val onDesktop: (() -> Unit)? = null, val desktopRunning: Int = 0,
    /** 侧栏里直接列出的电脑会话（最近几条），点开直达电脑会话。 */
    val desktopSessions: List<PaneDesktopSession> = emptyList(),
    val desktopName: String? = null, val desktopOnline: Boolean = false,
    /** true：电脑会话按时间与本机对话混排；false：单独一个「电脑」分组。 */
    val desktopMixed: Boolean = true,
    val onOpenDesktopSession: (String) -> Unit = {},
)

/** 侧栏里的一条电脑会话。[status] 只在运行中 / 需要你时有值。 */
internal data class PaneDesktopSession(val id: String, val title: String, val updatedAt: Long, val status: TaskVisualStatus? = null,
    /** 跑完了还没在手机上看过（DesktopBridge.unread）。 */
    val unread: Boolean = false)
internal data class PaneManagementActions(
    val recentlyDeleted: kotlinx.coroutines.flow.Flow<List<io.github.mangi.eta.data.db.LauncherConversation>> = kotlinx.coroutines.flow.flowOf(emptyList()),
    val restore: (Set<String>) -> Unit = {},
    /** 从「最近删除」里彻底删掉，不能撤销。 */
    val deleteForever: (Set<String>) -> Unit = {},
    val delete: (Set<String>, (Int) -> Unit) -> Unit = { _, _ -> },
    val archive: (Set<String>) -> ConversationArchiveChange = { ConversationArchiveChange(emptySet(), 0, 0) },
    val unarchive: (Set<String>, Long?) -> Int = { _, _ -> 0 },
    val pin: (Set<String>, Boolean) -> Unit = { _, _ -> },
    val moveToGroup: (Set<String>, String?) -> Unit = { _, _ -> },
    val createGroup: (String, Set<String>) -> String? = { _, _ -> null },
    val renameGroup: (String, String) -> String? = { _, _ -> null },
    val toggleGroup: (String) -> Unit = {},
    val reorderGroup: (String, Int) -> Unit = { _, _ -> },
    val deleteGroup: (String) -> Unit = {},
    /** 28.13：分组即项目。打开项目设置（名称、工作目录、说明）；null 表示新建。 */
    val editProject: (String?) -> Unit = {},
    /** 在这个项目里开一个新对话（第一条消息发出后才真正建对话）。 */
    val newConversationInProject: (String) -> Unit = {},
)
internal val LocalPaneManagement = staticCompositionLocalOf { PaneManagementActions() }

internal val LocalPaneWorkspace = staticCompositionLocalOf { PaneWorkspaceActions() }

@Composable
internal fun conversationPaneContainerColor(): Color = EtaTheme.colors.groupedPageBackground

@Composable
internal fun ConversationPanePanel(
    state: ConversationPaneUiState, width: Dp, listState: LazyListState,
    onSearchChange: (String) -> Unit, onConversationSelected: (String) -> Unit,
    onConversationRename: (ConversationSummaryUi) -> Unit, onConversationExport: (ConversationSummaryUi) -> Unit,
    onConversationDelete: (ConversationSummaryUi) -> Unit, onOpenSettings: () -> Unit,
    onOpenModelProviders: () -> Unit, onOpenTools: () -> Unit, onOpenSkills: () -> Unit,
    onOpenCharacters: () -> Unit, onOpenPermissions: () -> Unit, modifier: Modifier = Modifier, active: Boolean = true,
    floating: Boolean = false,
    onOpenScheduledTasks: () -> Unit = {},
    /**
     * 16.1：放在主页「对话」标签里时传入——列表顶部换成主页自己的标题、搜索、输入卡片（这里插进列表），
     * 不显示侧栏标题、功能格和底部玻璃栏；底部给浮动导航让出 [hubBottomInset]。
     */
    hubHeader: (androidx.compose.foundation.lazy.LazyListScope.() -> Unit)? = null,
    hubBottomInset: Dp = 0.dp,
    showRecentlyDeletedEntry: Boolean = true,
) {
    val hub = hubHeader != null
    val rowHeight = if (hub) homeTouchHeight() else 48.dp
    val listBackground = if (hub) EtaTheme.colors.canvas else EtaTheme.colors.groupedPageBackground
    val workspace = LocalPaneWorkspace.current
    val management = LocalPaneManagement.current
    val resources = LocalResources.current
    var archived by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var showMore by remember { mutableStateOf(false) }
    val groupDialogs = remember { ConversationGroupDialogState() }
    var showTrash by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    fun remove(ids: Set<String>) {
        selectedIds = emptySet()
        management.delete(ids) {}
    }
    var toast by remember { mutableStateOf<String?>(null) }
    var toastVersion by remember { mutableIntStateOf(0) }
    var undo by remember { mutableStateOf<ConversationArchiveChange?>(null) }
    var desktopCollapsed by remember { mutableStateOf(false) }
    var menuTarget by remember { mutableStateOf<ConversationSummaryUi?>(null) }
    // 长按对话的菜单从按住的位置展开（上游 COUI 菜单）。
    val paneMenuAnchor = rememberEtaMenuAnchor()
    // 底部玻璃栏采样的列表画面（上游侧栏的 COUI 背景采样）；关闭模糊或本机测试时不采样。
    val paneBackdrop = trackRenderSource("侧栏(COUI)", if (!hub && io.github.mangi.eta.ui.app.LocalBlurEnabled.current && EtaCouiSupport.shaders)
        rememberEtaBackdrop(diagnosticName = "conversation-pane") else null)
    val selecting = selectedIds.isNotEmpty()
    val motion = EtaTheme.motion
    val visibleConversations = remember(state.conversations, state.searchQuery, archived) {
        state.conversations.filter { if (state.searchQuery.isNotBlank()) true else (it.archivedAt != null) == archived }
    }
    val visibleIds = remember(visibleConversations) { visibleConversations.mapTo(linkedSetOf()) { it.id } }
    LaunchedEffect(visibleIds) { selectedIds = selectedIds.intersect(visibleIds) }
    LaunchedEffect(selecting) { if (!selecting) showMore = false }
    LaunchedEffect(active) { if (!active) { selectedIds = emptySet(); showMore = false; showTrash = false; groupDialogs.dismiss() } }
    NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), isBackEnabled = active && (selecting || archived),
        onBackCompleted = { if (selecting) selectedIds = emptySet() else { archived = false; onSearchChange("") } })
    val snapshots by AgentExecutionService.taskSnapshots.collectAsState()
    val taskStatuses = remember(snapshots) { conversationTaskStatuses(snapshots) }
    val finishedUnseen by io.github.mangi.eta.agent.runtime.FinishedUnseen.state.collectAsState()
    val today = LocalDate.now()
    val sections = remember(state.conversations, state.groups, state.searchQuery, archived, today) { projectConversationSections(state, archived, today) }
    val groupNames = remember(state.groups) { state.groups.associate { it.id to it.name } }
    // 侧栏是浅灰底（与 Claude 一致），主页面纯白；选中行是更深一档的灰色胶囊。
    // 悬浮侧栏的底色由外层玻璃提供；宽屏常驻侧栏仍是浅灰实色。
    Column(modifier.width(width).fillMaxHeight().then(if (floating) Modifier else Modifier.background(listBackground))
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))) {
        AnimatedContent(selecting, transitionSpec = { fadeIn(tween(motion.short, easing = motion.standard)) togetherWith fadeOut(tween(motion.exitDuration(180), easing = motion.accelerate)) }, label = "selectionToolbar") { mode ->
            if (mode) ConversationSelectionHeader(selectedIds.size, visibleIds.isNotEmpty() && selectedIds.containsAll(visibleIds),
                { selectedIds = emptySet() }, { selectedIds = if (selectedIds.containsAll(visibleIds)) emptySet() else visibleIds })
            else if (archived) Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                EtaIconButton({ archived = false; onSearchChange("") }) { Icon(EtaSymbols.ChevronLeft, stringResource(R.string.action_back)) }
                Text(stringResource(R.string.eta_archived), style = EtaTheme.type.headline)
            } else if (hub) {
                // 主页模式：标题、搜索在列表里（随列表滚动）。
                androidx.compose.foundation.layout.Spacer(Modifier.size(0.dp))
            } else Column {
                // 与上游侧栏一致：左上大标题，右上「新建会话」；搜索、权限、设置在底部的玻璃栏里。
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.app_name), Modifier.weight(1f), style = EtaTheme.type.brandTitle, color = EtaTheme.colors.textPrimary)
                    CircleIconButton(EtaSymbols.EditSquare, stringResource(R.string.eta_new_session), glass = false, iconSize = GlassIconSize, onClick = workspace.onNew)
                }
            }
        }
        val showDock = !selecting && !hub
        Box(Modifier.weight(1f).fillMaxWidth()) {
        // 列表从底部玻璃栏下面穿过：玻璃栏采样这块列表做液态玻璃折射。
        Box(Modifier.fillMaxSize().then(if (paneBackdrop != null) Modifier.etaBackdrop(paneBackdrop)
            .background(listBackground) else Modifier)) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().etaMenuAnchor(paneMenuAnchor).etaPageScroll(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp,
                bottom = if (hub) hubBottomInset + 8.dp else if (showDock) PaneDockHeight + 8.dp else 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (hubHeader != null && !selecting && !archived) hubHeader()
            if (visibleConversations.isEmpty() && (state.groups.isEmpty() || archived || state.searchQuery.isNotBlank())) item {
                ListEmptyState(stringResource(if (state.searchQuery.isBlank()) R.string.conversation_empty else R.string.conversation_no_results), icon = EtaSymbols.Search,
                    action = {
                        val button = if (rowHeight > 48.dp) Modifier.heightIn(min = rowHeight) else Modifier
                        if (state.searchQuery.isBlank()) EtaButton(stringResource(R.string.eta_new_session), workspace.onNew, button)
                        else EtaButton(stringResource(R.string.eta_clear_search), { onSearchChange("") }, button)
                    })
            }
            // 功能入口是列表顶部的几行（图标 + 文字），随列表一起滚走；终端入口移到「设置」。
            if (!hub && !selecting && !archived && state.searchQuery.isBlank()) {
                // 功能入口：一排实色白色方块，图标在上、文字在下。09 第一期 1.5：加「终端」（原来只能从设置里进）；
                // 顺序按常用程度：任务、电脑、定时任务、终端、浏览器、角色。
                item(key = "nav-grid") {
                    val tiles = buildList {
                        add(PaneTile(EtaSymbols.TaskAlt, stringResource(R.string.eta_tasks), workspace.onTasks, workspace.runningCount))
                        workspace.onDesktop?.let { add(PaneTile(EtaSymbols.Computer, stringResource(R.string.desktop_entry), it, workspace.desktopRunning)) }
                        add(PaneTile(EtaSymbols.Schedule, stringResource(R.string.pane_tile_scheduled), onOpenScheduledTasks))
                        add(PaneTile(EtaSymbols.Terminal, stringResource(R.string.route_terminal), workspace.onTerminal))
                        add(PaneTile(EtaSymbols.Language, stringResource(R.string.eta_browser), workspace.onBrowser))
                        add(PaneTile(EtaSymbols.Contacts, stringResource(R.string.eta_characters), onOpenCharacters))
                    }
                    PaneTileRow(tiles, Modifier.padding(top = 4.dp, bottom = 12.dp))
                }
            }
            val showDesktop = !archived && !selecting && state.searchQuery.isBlank() && workspace.desktopSessions.isNotEmpty()
            // 分组样式：电脑会话单独一组，放在最上面，标题带电脑名和连接状态，右侧「全部」进完整电脑页。
            if (showDesktop && !workspace.desktopMixed) {
                item(key = "desktop-header") {
                    DesktopPaneHeader(workspace.desktopName, workspace.desktopOnline, desktopCollapsed,
                        onToggle = { desktopCollapsed = !desktopCollapsed }, onAll = workspace.onDesktop, modifier = etaAnimateItem())
                }
                if (!desktopCollapsed) items(workspace.desktopSessions.take(DesktopPaneLimit), key = { "desktop/${it.id}" }) { row ->
                    DesktopPaneRow(row, { workspace.onOpenDesktopSession(row.id) }, etaAnimateItem())
                }
            }
            // 混排样式：电脑会话按更新时间插进「今天 / 昨天 / 7 天内 / 更早」，只靠小电脑图标区分。
            val desktopByTime = if (showDesktop && workspace.desktopMixed)
                workspace.desktopSessions.take(DesktopPaneLimit).groupBy { timeSectionOf(it.updatedAt, today) } else emptyMap()
            val consumedTimes = HashSet<Int>()
            sections.forEach { section ->
                val group = section.group
                if (group != null) item(key = section.key) {
                    val drag = remember(section.key) { GroupDrag() }
                    val status = section.conversations.firstNotNullOfOrNull { row ->
                        taskStatuses[row.id] ?: TaskVisualStatus.Running.takeIf { row.isActiveRun }
                    }
                    val expandedText = stringResource(if (group.collapsed) R.string.eta_group_collapsed else R.string.eta_group_expanded)
                    Row(etaAnimateItem().groupLift(drag).heightIn(min = 44.dp).semantics { heading(); stateDescription = expandedText }
                        .combinedClickable(onClick = { management.toggleGroup(group.id) }, onLongClick = { groupDialogs.menuId = group.id })
                        .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.eta_group_count, group.name, section.conversations.size),
                                style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            // 绑了目录的分组就是项目：在组名下面小字标出目录，一眼能分清。
                            group.workingDirLabel?.let { dir ->
                                Text(dir, style = EtaTheme.type.footnote, color = EtaTheme.colors.textTertiary, maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.MiddleEllipsis)
                            }
                        }
                        status?.let { StatusRing(it, size = 12.dp) }
                        // 玻璃图标集的 ExpandMore 是「放大」四角图标，不是向下箭头：展开时把右箭头转 90°。
                        GroupHandle(group.collapsed, listState, section.key, drag, { management.reorderGroup(group.id, it) }) {
                            Icon(EtaSymbols.ChevronRight, null, Modifier.size(24.dp), tint = EtaTheme.colors.textSecondary)
                        }
                    }
                } else section.timeSection?.let { timeSection ->
                    stickyHeader(key = section.key) {
                        Text(stringResource(when (timeSection) { 0 -> R.string.conversation_section_pinned; 1 -> R.string.conversation_section_today;
                            2 -> R.string.eta_yesterday; 3 -> R.string.eta_last_week; else -> R.string.eta_earlier }),
                            Modifier.fillMaxWidth().background(listBackground).semantics { heading() }.padding(start = 12.dp, top = 12.dp, bottom = 8.dp), style = if (hub) EtaTheme.type.footnote else EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
                    }
                }
                val mixedDesktop = section.timeSection?.let { consumedTimes += it; desktopByTime[it] }.orEmpty()
                items(mixedDesktop, key = { "desktop/${it.id}" }) { row ->
                    DesktopPaneRow(row, { workspace.onOpenDesktopSession(row.id) }, etaAnimateItem())
                }
                items(section.visibleConversations, key = { it.id }) { conversation ->
                    val ids = setOf(conversation.id)
                    EtaSwipeRow(
                        trailing = stringResource(if (archived) R.string.eta_unarchive else R.string.eta_archive),
                        onTrailing = {
                            toastVersion++
                            if (archived) {
                                undo = null
                                toast = resources.getString(R.string.eta_unarchived_count, management.unarchive(ids, null))
                            } else {
                                val change = management.archive(ids)
                                undo = change.takeIf { it.ids.isNotEmpty() }
                                toast = if (change.skipped > 0) resources.getString(R.string.eta_archived_skipped, change.ids.size, change.skipped)
                                    else resources.getString(R.string.eta_archive_done, change.ids.size)
                            }
                        }, modifier = etaAnimateItem(),
                        leading = stringResource(if (conversation.isPinned) R.string.eta_unpin else R.string.eta_pin),
                        onLeading = if (archived) null else ({ management.pin(ids, !conversation.isPinned) }),
                        deleteLabel = stringResource(R.string.action_delete), onDelete = { remove(ids) }, enabled = hub && !selecting
                    ) {
                    ConversationTextRow(conversation, if (selecting) conversation.id in selectedIds else state.selectedConversationId == conversation.id, state.searchQuery,
                        taskStatuses[conversation.id] ?: TaskVisualStatus.Running.takeIf { conversation.isActiveRun }, selecting,
                        unseen = finishedUnseen[conversation.id],
                        { if (selecting) selectedIds = if (conversation.id in selectedIds) selectedIds - conversation.id else selectedIds + conversation.id
                          else onConversationSelected(conversation.id) },
                        { _ -> if (selecting) selectedIds = selectedIds + conversation.id else paneMenuAnchor.open { menuTarget = conversation } },
                        groupName = groupNames[conversation.groupId], rowHeight = rowHeight)
                    }
                }
            }
            desktopByTime.keys.filter { it !in consumedTimes }.sorted().forEach { time ->
                stickyHeader(key = "desktop-time-$time") {
                    Text(stringResource(when (time) { 1 -> R.string.conversation_section_today; 2 -> R.string.eta_yesterday; 3 -> R.string.eta_last_week; else -> R.string.eta_earlier }),
                        Modifier.fillMaxWidth().background(listBackground).semantics { heading() }.padding(start = 12.dp, top = 12.dp, bottom = 8.dp), style = if (hub) EtaTheme.type.footnote else EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
                }
                items(desktopByTime[time].orEmpty(), key = { "desktop/${it.id}" }) { row ->
                    DesktopPaneRow(row, { workspace.onOpenDesktopSession(row.id) }, etaAnimateItem())
                }
            }
            // 归档入口是列表最后一行，随列表滚动，不压在玻璃栏上。
            val archiveCount = state.conversations.count { it.archivedAt != null }
            if (showRecentlyDeletedEntry && !archived && !selecting && state.searchQuery.isBlank()) item(key = "recently-deleted") {
                androidx.compose.foundation.layout.Box(etaAnimateItem()) {
                    EtaArrowPreference(stringResource(R.string.hig_recently_deleted), Modifier.heightIn(min = rowHeight),
                        onClick = { showTrash = true })
                }
            }
            if (!archived && !selecting && state.searchQuery.isBlank() && archiveCount > 0) item(key = "archive-entry") {
                Box(etaAnimateItem().padding(top = 8.dp).clip(EtaTheme.shapes.radiusLg)) {
                    EtaArrowPreference(stringResource(R.string.eta_archived_count, archiveCount), Modifier.heightIn(min = rowHeight),
                        onClick = { archived = true; onSearchChange("") })
                }
            }
        }
        }
        Box(Modifier.align(Alignment.TopCenter).padding(top = 8.dp)) {
            key(toastVersion) {
                EtaToast(toast, { toast = null; undo = null }, Modifier.padding(horizontal = 12.dp),
                    actionLabel = if (undo != null) stringResource(R.string.eta_undo) else null,
                    onAction = undo?.let { change -> { management.unarchive(change.ids, change.archivedAt); undo = null; toast = null } })
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            if (showDock) PaneBottomDock(state.searchQuery, onSearchChange, workspace.permissionsPending > 0,
                onOpenPermissions, onOpenSettings, paneBackdrop)
        }
        }
        AnimatedContent(selecting, transitionSpec = { fadeIn(tween(motion.short, easing = motion.standard)) togetherWith fadeOut(tween(motion.exitDuration(180), easing = motion.accelerate)) }, label = "selectionActions") { mode ->
        if (mode) ConversationSelectionBar(archived,
            onArchive = {
                val ids = selectedIds
                selectedIds = emptySet(); toastVersion++
                if (archived) {
                    undo = null
                    toast = resources.getString(R.string.eta_unarchived_count, management.unarchive(ids, null))
                } else {
                    val change = management.archive(ids)
                    undo = change.takeIf { it.ids.isNotEmpty() }
                    toast = if (change.skipped > 0) resources.getString(R.string.eta_archived_skipped, change.ids.size, change.skipped)
                        else resources.getString(R.string.eta_archive_done, change.ids.size)
                }
            }, onDelete = { remove(selectedIds) }, onMore = { showMore = true })
        else Spacer(Modifier.height(0.dp))
    }
    }
    var choosingGroup by remember(showMore) { mutableStateOf(false) }
    // Keep the same sheet, position, and selected IDs when moving between the two levels.
    EtaSheet(
        showMore && selecting,
        title = stringResource(if (choosingGroup) R.string.eta_move_to_group else R.string.eta_more),
        startAction = if (choosingGroup) ({
            EtaSheetTextAction(stringResource(R.string.action_back), { choosingGroup = false })
        }) else null,
        onDismissRequest = { showMore = false },
        scrollContent = true,
    ) {
        AnimatedContent(choosingGroup, transitionSpec = {
            val direction = if (targetState) 1 else -1
            val enter = slideInHorizontally(motion.calm()) { direction * it / 3 } + fadeIn(motion.calm())
            val exit = slideOutHorizontally(motion.calm()) { -direction * it / 3 } + fadeOut(motion.calm())
            (enter togetherWith exit).using(null) // EtaSheet owns the resize spring.
        }, label = "groupPicker") { picking ->
            if (picking) Column(Modifier.fillMaxWidth()) {
                ConversationGroupPicker(state, management, groupDialogs, selectedIds,
                    close = { showMore = false }, onMoved = { selectedIds = emptySet() })
            } else {
                val target = visibleConversations.singleOrNull { it.id in selectedIds }
                Column {
                    val targets = visibleConversations.filter { it.id in selectedIds }
                    val unpin = targets.isNotEmpty() && targets.all { it.isPinned }
                    EtaArrowPreference(stringResource(if (unpin) R.string.eta_unpin else R.string.eta_pin),
                        enabled = targets.any { it.archivedAt == null }, onClick = {
                            management.pin(selectedIds, !unpin); showMore = false; selectedIds = emptySet()
                        })
                    EtaArrowPreference(stringResource(R.string.eta_move_to_group), onClick = {
                        choosingGroup = true
                    })
                    if (target == null) Text(stringResource(R.string.eta_single_only), Modifier.padding(16.dp), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
                    EtaArrowPreference(stringResource(R.string.action_rename), enabled = target != null, onClick = { target?.let(onConversationRename); showMore = false })
                    EtaArrowPreference(stringResource(R.string.action_export), enabled = target != null, onClick = { target?.let(onConversationExport); showMore = false })
                }
            }
        }
    }
    // 长按对话：从这一行展开玻璃小窗（置顶 / 移到分组 / 改名 / 导出 / 多选 / 删除）；三套主题首页也弹这一个（20 号方案 L2）。
    ConversationRowMenu(menuTarget, paneMenuAnchor, onDismiss = { menuTarget = null },
        onPin = { management.pin(setOf(it.id), !it.isPinned) },
        onMoveToGroup = { groupDialogs.moveIds = setOf(it.id) },
        onRename = onConversationRename, onExport = onConversationExport,
        onSelect = { selectedIds = setOf(it.id) }, onDelete = { remove(setOf(it.id)) })
    ConversationGroupDialogs(state, management, groupDialogs) { selectedIds = emptySet() }
    if (showTrash) {
        val trash by management.recentlyDeleted.collectAsState(initial = emptyList())
        // 2026-12-09：删除改进回收站后只剩「恢复」，想彻底删掉（隐私）没有入口；补上单条删除和全部删除，先确认再删。
        var purge by remember { mutableStateOf<Set<String>?>(null) }
        EtaSheet(purge == null, title = stringResource(R.string.hig_recently_deleted),
            summary = stringResource(R.string.hig_trash_retention), onDismissRequest = { showTrash = false },
            startAction = if (trash.isEmpty()) null else ({
                EtaSheetTextAction(stringResource(R.string.hig_trash_delete_all),
                    { purge = trash.mapTo(linkedSetOf()) { it.id } }, destructive = true)
            })) {
            androidx.compose.foundation.lazy.LazyColumn {
                if (trash.isEmpty()) item {
                    Text(stringResource(R.string.hig_trash_empty), Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        style = EtaTheme.type.subhead, color = EtaTheme.colors.textSecondary,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                items(trash.size, key = { trash[it].id }) { index ->
                    val row = trash[index]
                    Row(etaAnimateItem().fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(row.title.ifBlank { stringResource(R.string.conversation_export_default_name) },
                            Modifier.weight(1f), style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary,
                            maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        EtaButton(stringResource(R.string.hig_restore), { management.restore(setOf(row.id)) }, kind = EtaButtonKind.Ghost)
                        EtaIconButton({ purge = setOf(row.id) }) {
                            Icon(EtaSymbols.Delete, stringResource(R.string.action_delete), tint = EtaTheme.colors.dangerText)
                        }
                    }
                }
            }
        }
        purge?.let { ids ->
            EtaWindowDialog(true, title = stringResource(R.string.eta_delete_count_title, ids.size),
                summary = stringResource(R.string.eta_delete_count_body, ids.size), onDismissRequest = { purge = null }) {
                MiuixDialogActions(confirmText = stringResource(R.string.action_delete), destructive = true,
                    onCancel = { purge = null }, onConfirm = { management.deleteForever(ids); purge = null })
            }
        }
    }
}

internal fun conversationSection(conversation: ConversationSummaryUi, today: LocalDate): Int {
    if (conversation.isPinned) return 0
    if (conversation.updatedAtMillis <= 0) return 1
    val date = Instant.ofEpochMilli(conversation.updatedAtMillis).atZone(ZoneId.systemDefault()).toLocalDate()
    return when { !date.isBefore(today) -> 1; date == today.minusDays(1) -> 2; !date.isBefore(today.minusDays(7)) -> 3; else -> 4 }
}

/** Same snapshot/status mapping as the task center; attention wins when a chat has two runs. */
internal fun conversationTaskStatuses(tasks: List<TaskNotificationState>): Map<String, TaskVisualStatus> =
    tasks.filter { !it.completed && it.conversationId != null }.groupBy { it.conversationId!! }.mapValues { (_, runs) ->
        val states = runs.map { it.toTaskVisualStatus() }
        states.firstOrNull { it == TaskVisualStatus.Attention }
            ?: states.firstOrNull { it == TaskVisualStatus.Running } ?: states.first()
    }

@Composable
private fun ConversationTextRow(conversation: ConversationSummaryUi, selected: Boolean, query: String, taskStatus: TaskVisualStatus?,
    selecting: Boolean, unseen: Boolean? = null,
    onClick: () -> Unit, onLongClick: (androidx.compose.ui.geometry.Rect) -> Unit, groupName: String? = null, rowHeight: Dp) {
    val haptic = LocalHapticFeedback.current
    var bounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    val colors = EtaTheme.colors
    val preset = LocalAppearanceSettings.current.themePreset
    val source = io.github.mangi.eta.ui.navigation.rememberFlightSource(conversation.id)
    val title = conversation.title.ifBlank { conversation.preview }
    val markedTitle = remember(title, query, colors.accent) { buildAnnotatedString {
        append(title)
        if (query.isNotBlank()) {
            var index = title.indexOf(query, ignoreCase = true)
            while (index >= 0) { addStyle(SpanStyle(color = colors.accent), index, index + query.length); index = title.indexOf(query, index + query.length, ignoreCase = true) }
        }
    } }
    val target = if (selected) colors.textPrimary.copy(alpha = 0.06f) else Color.Transparent
    val background = if (EtaTheme.motion.reduceMotion) target else
        animateColorAsState(target, tween(EtaTheme.motion.short), label = "selectedConversation").value
    Row(Modifier.fillMaxWidth().heightIn(min = rowHeight).clip(EtaTheme.shapes.radiusMd)
        .semantics { this.selected = selected; if (selecting) role = Role.Checkbox }
        .background(background)
        .onGloballyPositioned { source.coords = it; bounds = it.boundsInWindow() }
        .combinedClickable(onClick = { if (!selecting) source.open(conversation.id, title); onClick() }, onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onLongClick(bounds) })
        .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val selectionMotion = EtaTheme.motion
        androidx.compose.animation.AnimatedVisibility(selecting,
            enter = androidx.compose.animation.expandHorizontally(selectionMotion.calm(), expandFrom = Alignment.Start),
            exit = androidx.compose.animation.shrinkHorizontally(selectionMotion.calm(), shrinkTowards = Alignment.Start)
        ) { ConversationSelectionMarker(selected) }
        if (!selecting) Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
            when {
                taskStatus != null -> StatusRing(taskStatus, size = 14.dp)
                unseen != null -> UnseenDot(if (unseen) UnseenLevel.Failed else UnseenLevel.Done)
                conversation.isPinned && query.isNotBlank() -> Icon(EtaSymbols.PushPin,
                    stringResource(R.string.eta_pin), Modifier.size(16.dp), tint = colors.textSecondary)
            }
        }
        if (preset == AppearanceThemePreset.MULBERRY) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(markedTitle, style = EtaTheme.type.rowTitle, color = colors.textPrimary,
                    maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                if (!selecting && query.isBlank() && conversation.archivedAt == null &&
                    conversation.preview.isNotBlank() && conversation.preview != title) {
                    Text(conversation.preview, style = EtaTheme.type.footnote, color = colors.textSecondary,
                        maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        } else Text(markedTitle, Modifier.weight(1f), style = EtaTheme.type.rowTitle,
            color = if (selected) colors.onAccentSoft else colors.textPrimary, maxLines = if (rowHeight > 48.dp) 2 else 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        if (selecting && taskStatus != null) StatusRing(taskStatus, size = 12.dp)
        if (conversation.archivedAt != null && query.isNotBlank()) Text(stringResource(R.string.eta_archived),
            Modifier.background(colors.surfaceRaised, EtaTheme.shapes.radiusFull).padding(horizontal = 6.dp, vertical = 2.dp),
            style = EtaTheme.type.caption, color = colors.textSecondary)
        if (groupName != null && query.isNotBlank()) Text(groupName,
            Modifier.widthIn(max = 80.dp).background(colors.surfaceRaised, EtaTheme.shapes.radiusFull).padding(horizontal = 6.dp, vertical = 2.dp),
            style = EtaTheme.type.caption, color = colors.textSecondary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Text(conversation.timeLabel, style = EtaTheme.type.caption, color = colors.textTertiary, maxLines = 1)
    }
}

private const val DesktopPaneLimit = 8

/** 与 [conversationSection] 同一套时间分段：1 今天、2 昨天、3 七天内、4 更早。 */
internal fun timeSectionOf(millis: Long, today: LocalDate): Int {
    if (millis <= 0) return 1
    val date = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
    return when { !date.isBefore(today) -> 1; date == today.minusDays(1) -> 2; !date.isBefore(today.minusDays(7)) -> 3; else -> 4 }
}

@Composable
private fun DesktopPaneHeader(name: String?, online: Boolean, collapsed: Boolean, onToggle: () -> Unit, onAll: (() -> Unit)?, modifier: Modifier) {
    Row(modifier.fillMaxWidth().heightIn(min = 44.dp).padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clip(EtaTheme.shapes.radiusMd).clickable(onClick = onToggle).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(EtaSymbols.Computer, null, Modifier.size(20.dp), tint = EtaTheme.colors.textSecondary)
            Text(listOfNotNull(stringResource(R.string.desktop_entry), name?.takeIf { it.isNotBlank() }).joinToString(" · "),
                Modifier.weight(1f, fill = false), style = EtaTheme.type.subhead, color = EtaTheme.colors.textSecondary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Box(Modifier.size(6.dp).background(if (online) EtaTheme.colors.success else EtaTheme.colors.textTertiary, EtaTheme.shapes.radiusFull))
            Spacer(Modifier.weight(1f))
            Icon(EtaSymbols.ChevronRight, null, Modifier.size(24.dp).rotate(if (collapsed) 0f else 90f), tint = EtaTheme.colors.textSecondary)
        }
        if (onAll != null) Text(stringResource(R.string.desktop_pane_all), Modifier.clip(EtaTheme.shapes.radiusMd).clickable(onClick = onAll)
            .padding(horizontal = 10.dp, vertical = 8.dp), style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
    }
}

/** 侧栏里的电脑会话行：与本机对话同一行样式，左侧是淡灰的小电脑图标（运行中 / 需要你时换成状态圈）。 */
@Composable
private fun DesktopPaneRow(row: PaneDesktopSession, onClick: () -> Unit, modifier: Modifier) {
    val colors = EtaTheme.colors
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp).etaTouchScale().clip(EtaTheme.shapes.radiusMd).clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // 与本机对话行同宽的图标位（20dp），标题左边缘对齐。
        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
            if (row.status != null) StatusRing(row.status, size = 14.dp)
            else Icon(EtaSymbols.Computer, stringResource(R.string.desktop_entry), Modifier.size(22.dp), tint = colors.textSecondary)
        }
        Text(row.title.ifBlank { stringResource(R.string.desktop_untitled) }, Modifier.weight(1f), style = EtaTheme.type.rowTitle,
            color = colors.textPrimary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        if (row.unread && row.status == null) UnseenDot(UnseenLevel.Done)
        val yesterday = stringResource(R.string.eta_yesterday)
        Text(remember(row.updatedAt, yesterday) { io.github.mangi.eta.ui.app.ConversationTimeLabels.label(row.updatedAt, yesterdayLabel = yesterday, recentLabel = "") },
            style = io.github.mangi.eta.ui.theme.EtaTypography.tabular(EtaTheme.type.caption), color = colors.textTertiary, maxLines = 1)
    }
}

/** 圆形描边图标按钮（44dp），用于侧栏的搜索与设置。 */
/** 底部玻璃栏的高度（含上下留白），列表底部按它留出空间。 */
private val PaneDockHeight = 72.dp

/**
 * 侧栏底部的玻璃栏（上游 ConversationPaneBottomDock）：左边搜索胶囊，右边权限和设置两枚圆钮。
 * 三者都是液态玻璃，浮在会话列表上面；有待处理的权限时权限钮带一个提示点。
 */
@Composable
private fun PaneBottomDock(
    query: String, onSearchChange: (String) -> Unit, permissionsAttention: Boolean,
    onOpenPermissions: () -> Unit, onOpenSettings: () -> Unit, backdrop: EtaBackdrop?,
) {
    // 15 号方案：搜索框、权限钮、设置钮都是 Miuix 液态玻璃（COUI 原生搜索栏随 thirdparty/coui 退役）。
    androidx.compose.runtime.CompositionLocalProvider(io.github.mangi.eta.ui.components.coui.LocalEtaCouiBackdrop provides backdrop) {
        Row(Modifier.fillMaxWidth().height(PaneDockHeight).padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            io.github.mangi.eta.ui.components.coui.EtaFloatingSurface(
                modifier = Modifier.weight(1f).height(48.dp),
                shape = EtaTheme.shapes.radiusFull,
                capsule = true,
                onClick = null,
            ) {
                EtaSearchField(query, onSearchChange, stringResource(R.string.conversation_search_hint),
                    Modifier.fillMaxWidth(), bare = true)
            }
            Box {
                CircleIconButton(EtaSymbols.VerifiedUser, stringResource(R.string.route_permissions), onClick = onOpenPermissions)
                if (permissionsAttention) Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(8.dp)
                    .background(EtaTheme.colors.attention, EtaTheme.shapes.radiusFull))
            }
            CircleIconButton(EtaSymbols.SettingsFilled, stringResource(R.string.route_settings), onClick = onOpenSettings)
        }
    }
}


@Composable
internal fun CircleIconButton(icon: ImageVector, description: String, onClick: () -> Unit, glass: Boolean = true,
    tint: Color? = null, iconSize: androidx.compose.ui.unit.Dp = 22.dp) {
    CircleIconButton(icon, description, onClick, io.github.mangi.eta.ui.app.hub.homeTouchHeight(), glass, tint, iconSize)
}

@Composable
internal fun CircleIconButton(icon: ImageVector, description: String, onClick: () -> Unit, touchSize: Dp,
    glass: Boolean = true, tint: Color? = null, iconSize: Dp = 22.dp) {
    val iconTint = tint ?: EtaTheme.colors.textPrimary
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    // 30 号第 3、5 节：圆钮 40dp 浅灰实色（触控区默认 48dp），按下缩到 0.95 再弹回；玻璃退役。
    // [glass] 沿用旧名：true 是放在内容底（白）上的浅灰圆，false 是放在灰底或面板上的白圆加细边。
    Box(Modifier.requiredSize(touchSize)
        .clickable(interactionSource = press, indication = null, onClickLabel = description, onClick = onClick)
        .semantics { contentDescription = description; role = Role.Button }, contentAlignment = Alignment.Center) {
        Box(Modifier.requiredSize(40.dp).etaPressScale(press, pressedScale = io.github.mangi.eta.ui.theme.EtaMotion.PressScale)
            .then(if (glass) Modifier.background(EtaTheme.colors.barButtonFill, EtaTheme.shapes.radiusFull)
                else Modifier.background(EtaTheme.colors.surfaceRaised, EtaTheme.shapes.radiusFull)
                    .border(0.5.dp, EtaTheme.colors.outline, EtaTheme.shapes.radiusFull)),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(iconSize.coerceAtMost(22.dp)), tint = iconTint)
        }
    }
}

/** MiuixIcons.Glass 视口四周留了安全边距：26dp 画出来的主体和 22dp 的 Material 线条图标一样大（上游同一做法）。 */
internal val GlassIconSize = 26.dp

/** 侧栏格子里已换成玻璃图标的（终端、浏览器还没有对应的玻璃图标，保持线条图标）。 */
private val GlassTileIcons by lazy {
    setOf(EtaSymbols.TaskAlt, EtaSymbols.Computer, EtaSymbols.Schedule, EtaSymbols.Contacts)
}


private class PaneTile(
    val icon: ImageVector,
    val label: String,
    val onClick: () -> Unit,
    val count: Int = 0,
    val onLongClick: (() -> Unit)? = null,
)

/** 能放下时等分，放不下就有意露出半个入口。 */
internal fun paneTileWidth(width: Dp, count: Int): Dp {
    if (count < 1) return 0.dp
    val stride = 80.dp
    val gap = 8.dp
    val columns = ((width + gap) / stride).toInt().coerceAtLeast(1)
    return if (count <= columns) (width + gap) / count - gap
    else ((width + gap / 2) / (columns + 0.5f) - gap).coerceAtLeast(44.dp)
}

/** 侧栏顶部的快捷入口，22dp 线条图标；有运行中的任务时右上角一个计数。 */
@Composable
private fun PaneTileRow(tiles: List<PaneTile>, modifier: Modifier = Modifier) {
    val colors = EtaTheme.colors
    val haptic = LocalHapticFeedback.current
    var stopTarget by remember { mutableStateOf<PaneTile?>(null) }
    CappedFontScale {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    val tileWidth = paneTileWidth(maxWidth, tiles.size)
    val scrolls = (tileWidth + 8.dp) * tiles.size > maxWidth + 8.dp
    Row(modifier.fillMaxWidth().then(if (scrolls) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.forEach { tile ->
            Column((if (scrolls) Modifier.width(tileWidth) else Modifier.weight(1f)).clip(EtaShapes.radiusMd).etaTouchScale(0.94f)
                .combinedClickable(onClickLabel = tile.label, onClick = tile.onClick,
                    onLongClick = tile.onLongClick?.let { { haptic.performHapticFeedback(HapticFeedbackType.LongPress); stopTarget = tile } }),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val shape = EtaShapes.radiusMd
                Box(Modifier.fillMaxWidth().height(44.dp)
                    .background(colors.surfaceRaised, shape),
                    contentAlignment = Alignment.Center) {
                    Icon(tile.icon, null, Modifier.size(if (tile.icon in GlassTileIcons) GlassIconSize else 22.dp), tint = colors.textPrimary)
                    if (tile.count > 0) Text(tile.count.toString(),
                        style = EtaTypography.tabular(EtaTheme.type.micro), color = colors.onBrand,
                        modifier = Modifier.align(Alignment.TopEnd).padding(5.dp)
                            .background(colors.brand, EtaTheme.shapes.radiusFull).padding(horizontal = 5.dp, vertical = 1.dp))
                }
                Text(tile.label, style = EtaTheme.type.caption, color = colors.textSecondary, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
    }
    }
    }
    val target = stopTarget
    if (target?.onLongClick != null) EtaSheet(true, title = target.label, onDismissRequest = { stopTarget = null }) {
        EtaButton(stringResource(R.string.action_stop), { stopTarget = null; target.onLongClick.invoke() },
            kind = EtaButtonKind.Destructive, modifier = Modifier.fillMaxWidth())
    }
}
