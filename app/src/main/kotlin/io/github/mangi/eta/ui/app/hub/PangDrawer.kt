package io.github.mangi.eta.ui.app.hub

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import io.github.mangi.eta.agent.runtime.FinishedUnseen
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import io.github.mangi.eta.ui.components.etaAnimateItem
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import io.github.mangi.eta.ui.components.UnseenDot
import io.github.mangi.eta.ui.components.UnseenLevel
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.etaPageScroll
import io.github.mangi.eta.ui.components.CircleIconButton
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.components.StatusRing
import io.github.mangi.eta.ui.components.etaPressScale
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.model.TaskVisualStatus
import io.github.mangi.eta.ui.navigation.LocalEtaLevelCovered
import io.github.mangi.eta.ui.theme.EtaElevation
import io.github.mangi.eta.ui.theme.etaElevation
import io.github.mangi.eta.ui.theme.EtaMotion
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/** 侧栏宽度：屏宽的 84%，最宽 340dp（和以前的对话侧栏一样）。 */
private val DrawerMaxWidth = 340.dp
private const val DrawerWidthFraction = 0.84f
/** 松手时手指速度超过这个（px/s）就按方向开或关，不看拉到哪。 */
private const val FlingVelocity = 800f
/** 侧栏「最近」里最多列几条，更多的去「查看全部」。 */
private const val RecentRows = 8

/**
 * 30 号第 3 节的侧栏容器：从左边拉出、正文被推开并压暗 20%（跟手；松手按速度和位置吸附，吸附用 `settle`）。
 * [gestureEnabled] 时在正文上向右滑就能拉出（只在「对话」标签上开，别的页可能有横滑的东西）；打开后在任何地方向左滑、
 * 点压暗的正文或按返回都会收起。
 */
@Composable
internal fun PangDrawer(
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    gestureEnabled: Boolean,
    drawer: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val motion = EtaTheme.motion
    val scope = rememberCoroutineScope()
    val currentOpen by rememberUpdatedState(open)
    val change by rememberUpdatedState(onOpenChange)
    val closeLabel = stringResource(R.string.sidebar_close)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = minOf(maxWidth * DrawerWidthFraction, DrawerMaxWidth)
        val widthPx = with(LocalDensity.current) { width.toPx() }
        var progress by remember { mutableFloatStateOf(if (open) 1f else 0f) }
        var settling by remember { mutableStateOf<Job?>(null) }
        fun settle(target: Float, velocity: Float = 0f) {
            settling?.cancel()
            settling = scope.launch {
                animate(progress, target, velocity / widthPx, motion.settle()) { value, _ -> progress = value }
            }
        }
        LaunchedEffect(open) { settle(if (open) 1f else 0f) }
        val dragState = rememberDraggableState { delta -> progress = (progress + delta / widthPx).coerceIn(0f, 1f) }
        Box(Modifier.fillMaxSize().draggable(dragState, Orientation.Horizontal, enabled = gestureEnabled || open || progress > 0f,
            onDragStarted = { settling?.cancel() },
            onDragStopped = { velocity ->
                val target = when {
                    velocity > FlingVelocity -> true
                    velocity < -FlingVelocity -> false
                    else -> progress > 0.5f
                }
                settle(if (target) 1f else 0f, velocity)
                if (target != currentOpen) change(target)
            })) {
            Box(Modifier.fillMaxSize().graphicsLayer { translationX = widthPx * progress }) {
                content()
                if (progress > 0f) Box(Modifier.fillMaxSize()
                    .background(Color.Black.copy(alpha = EtaMotion.ScrimAlpha * progress))
                    .pointerInput(Unit) { detectTapGestures { change(false) } }
                    .semantics { contentDescription = closeLabel; role = Role.Button; onClick { change(false); true } })
            }
            if (progress > 0f || open) Box(Modifier.width(width).fillMaxHeight()
                .graphicsLayer { translationX = -widthPx * (1f - progress) }
                .background(EtaTheme.colors.canvas).testTag("pang-sidebar")
                .semantics { paneTitle = "PANG" }) { drawer() }
        }
    }
    val backState = androidx.navigationevent.compose.rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(backState,
        isBackEnabled = open && !LocalEtaLevelCovered.current, onBackCompleted = { onOpenChange(false) })
}

/** 侧栏「更多」里的一行；[tab] 不为空时可以长按固定到底栏。 */
internal class PangSidebarEntry(val icon: ImageVector, val label: String, val tab: HubTab?, val onClick: () -> Unit)

internal class PangSidebarActions(
    val onClose: () -> Unit,
    val onViewAll: () -> Unit,
    val onNewChat: () -> Unit,
    val onSearch: () -> Unit,
    val onSettings: () -> Unit,
    val entries: List<PangSidebarEntry>,
    val onPin: ((HubTab) -> Unit)? = null,
)

/** 只记最近分区的键。首次加载、重新打开侧栏和滚动都不抬升已有的置顶行。 */
internal class SidebarRowMotion(private val motion: EtaMotion) {
    val enter = if (motion.reduceMotion) null else tween<Float>(motion.short, motion.micro, motion.emphasizedDecelerate)
    val placement = if (motion.reduceMotion) null else motion.settle<IntOffset>()
    val exit = if (motion.reduceMotion) null else tween<Float>(motion.exitDuration(motion.medium), easing = motion.accelerate)
    private var previousRecent = emptySet<String>()

    fun newlyPinned(recent: Set<String>, pinned: Set<String>): Set<String> {
        val moved = if (motion.reduceMotion) emptySet() else previousRecent.intersect(pinned)
        previousRecent = recent
        return moved
    }
}

private fun Modifier.sidebarRow(scope: LazyItemScope, motion: SidebarRowMotion): Modifier = with(scope) {
    this@sidebarRow.animateItem(fadeInSpec = motion.enter, placementSpec = motion.placement, fadeOutSpec = motion.exit)
}

/**
 * 侧栏内容（30 号第 3 节）：顶部宋体「PANG」和收起钮；中间置顶、最近对话（长按是和「全部对话」同一个菜单）、
 * 「查看全部 ›」；「更多」里是作品、定时、技能这些不在底栏的页面；最下面一行是 ⚙ 设置、搜索胶囊、黑色 ✎ 新对话。
 */
@Composable
internal fun PangSidebar(state: ConversationPaneUiState, chat: ChatHubActions, side: PangSidebarActions) {
    val visible = remember(state.conversations) {
        state.conversations.filter { it.archivedAt == null }.sortedByDescending { it.updatedAtMillis }
    }
    val pinned = remember(visible) { visible.filter { it.isPinned } }
    val recent = remember(visible) { visible.filterNot { it.isPinned }.take(RecentRows) }
    val motion = EtaTheme.motion
    val rows = remember(motion) { SidebarRowMotion(motion) }
    val recentIds = remember(recent) { recent.map { it.id }.toSet() }
    val pinnedIds = remember(pinned) { pinned.map { it.id }.toSet() }
    val lift = remember(rows) { Animatable(0f) }
    var raised by remember(rows) { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(rows, recentIds, pinnedIds) {
        val moved = rows.newlyPinned(recentIds, pinnedIds)
        if (moved.isEmpty()) return@LaunchedEffect
        lift.snapTo(0f)
        raised = moved
        try {
            lift.animateTo(1f, tween(motion.micro, easing = motion.emphasizedDecelerate))
            lift.animateTo(0f, tween(motion.short, motion.micro, motion.accelerate))
        } finally {
            raised = emptySet()
        }
    }
    val unseen by FinishedUnseen.state.collectAsState()
    val firstRunning = pinned.firstOrNull { it.isActiveRun } ?: recent.firstOrNull { it.isActiveRun }
    ThemeConversationMenuHost(state, chat) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("PANG", Modifier.weight(1f).semantics { heading() }, style = EtaTheme.type.brandTitle, color = EtaTheme.colors.textPrimary)
                CircleIconButton(EtaSymbols.ChevronLeft, stringResource(R.string.sidebar_close), side.onClose)
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth().etaPageScroll(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                // 同一个会话跨分区时复用同一个节点，置顶和撤销都从当前位置让位。
                if (pinned.isNotEmpty()) {
                    stickyHeader(key = "pinned-title") {
                        SidebarSection(stringResource(R.string.sidebar_pinned))
                    }
                    items(pinned, key = { "conversation:" + it.id }) { row ->
                        val moving = row.id in raised
                        Box(Modifier.sidebarRow(this, rows).zIndex(if (moving) 1f else 0f)) {
                            if (moving) {
                                val shape = EtaTheme.shapes.radiusMd
                                Box(Modifier.matchParentSize().graphicsLayer {
                                    alpha = lift.value
                                    compositingStrategy = CompositingStrategy.ModulateAlpha
                                }.etaElevation(EtaElevation.E1, shape).background(EtaTheme.colors.surface, shape))
                            }
                            SidebarConversation(row, chat.onConversationSelected, unseen[row.id], row == firstRunning)
                        }
                    }
                }
                // 分区标题跟相邻会话一起补位，否则原地吸顶的底色会先盖住还没走完的字。
                stickyHeader(key = "recent-title") {
                    Box(Modifier.animateItem(fadeInSpec = null, placementSpec = rows.placement, fadeOutSpec = null)) {
                        if (recent.isEmpty()) SidebarHistoryLink(side.onViewAll)
                        else SidebarSection(stringResource(R.string.history_recent), stringResource(R.string.sidebar_view_all), side.onViewAll)
                    }
                }
                items(recent, key = { "conversation:" + it.id }) { row ->
                    Box(Modifier.sidebarRow(this, rows)) { SidebarConversation(row, chat.onConversationSelected, unseen[row.id], row == firstRunning) }
                }
                stickyHeader(key = "more-title") {
                    Box(Modifier.animateItem(fadeInSpec = null, placementSpec = rows.placement, fadeOutSpec = null)) {
                        SidebarSection(stringResource(R.string.sidebar_more))
                    }
                }
                items(side.entries, key = { "more:" + it.label }) { entry ->
                    Box(etaAnimateItem()) { SidebarEntryRow(entry, side.onPin) }
                }
                item(key = "end") { Spacer(Modifier.height(8.dp)) }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                CircleIconButton(EtaSymbols.Settings, stringResource(R.string.route_settings), side.onSettings, homeTouchHeight())
                val searchLabel = stringResource(R.string.hub_settings_search)
                Row(Modifier.weight(1f).heightIn(min = homeTouchHeight(44.dp)).clip(RoundedCornerShape(50)).background(EtaTheme.colors.surfaceSunken)
                    .clickable(role = Role.Button, onClickLabel = searchLabel, onClick = side.onSearch).padding(horizontal = 14.dp)
                    .testTag("sidebar-search"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(EtaSymbols.Search, null, Modifier.size(18.dp), tint = EtaTheme.colors.textSecondary)
                    Text(searchLabel, style = EtaTheme.type.body, color = EtaTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                PrimaryCircleButton(EtaSymbols.EditSquare, stringResource(R.string.eta_new_session), side.onNewChat)
            }
        }
    }
}

/** 黑色圆钮（浅色模式黑底白图标，深色反过来）：新对话、确认。 */
@Composable
internal fun PrimaryCircleButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    Box(Modifier.requiredSize(homeTouchHeight()).clickable(interactionSource = press, indication = null, onClickLabel = description, onClick = onClick)
        .semantics { contentDescription = description; role = Role.Button }, contentAlignment = Alignment.Center) {
        Box(Modifier.requiredSize(40.dp).etaPressScale(press, pressedScale = EtaMotion.PressScale).clip(RoundedCornerShape(50))
            .background(EtaTheme.colors.primaryButton), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = EtaTheme.colors.onPrimaryButton)
        }
    }
}

/** 没有未置顶的最近对话时，仍可从整行进入历史和最近删除。 */
@Composable
private fun SidebarHistoryLink(onViewAll: () -> Unit) {
    val colors = EtaTheme.colors
    Row(Modifier.fillMaxWidth().background(colors.canvas).heightIn(min = homeTouchHeight())
        .clip(EtaTheme.shapes.radiusMd)
        .clickable(role = Role.Button, onClickLabel = stringResource(R.string.theme_all_conversations), onClick = onViewAll)
        .padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(EtaSymbols.History, null, Modifier.size(20.dp), tint = colors.textPrimary)
        Spacer(Modifier.width(12.dp))
        Text(stringResource(R.string.sidebar_view_all), Modifier.weight(1f), style = EtaTheme.type.body, color = colors.textPrimary)
        Icon(EtaSymbols.ChevronRight, null, Modifier.size(16.dp), tint = colors.textSecondary)
    }
}

@Composable
private fun SidebarSection(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().background(EtaTheme.colors.canvas).heightIn(min = 36.dp).padding(start = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        if (action != null && onAction != null) {
            Row(Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = onAction).heightIn(min = homeTouchHeight(44.dp))
                .padding(start = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(action, style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
                Icon(EtaSymbols.ChevronRight, null, Modifier.size(16.dp), tint = EtaTheme.colors.textSecondary)
            }
        }
    }
}

@Composable
internal fun SidebarConversation(item: ConversationSummaryUi, onOpen: (String) -> Unit) {
    SidebarConversation(item, onOpen, unseen = null, animate = false)
}

@Composable
private fun SidebarConversation(item: ConversationSummaryUi, onOpen: (String) -> Unit, unseen: Boolean?, animate: Boolean) {
    val longPress = LocalThemeConversationLongPress.current
    val moreLabel = stringResource(R.string.action_more)
    Row(Modifier.fillMaxWidth().heightIn(min = homeTouchHeight(44.dp)).clip(EtaTheme.shapes.radiusMd)
        .themeConversationClick(item, onOpen, longPress, moreLabel).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(24.dp), contentAlignment = Alignment.CenterStart) {
            if (item.isActiveRun) StatusRing(TaskVisualStatus.Running, size = 14.dp, visible = animate)
            else if (unseen != null) UnseenDot(if (unseen) UnseenLevel.Failed else UnseenLevel.Done)
        }
        Text(item.title.ifBlank { item.preview }, Modifier.weight(1f), style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SidebarEntryRow(entry: PangSidebarEntry, onPin: ((HubTab) -> Unit)?) {
    val pinLabel = stringResource(R.string.sidebar_pin_to_bar)
    val pin = entry.tab?.let { tab -> onPin?.let { { it(tab) } } }
    Row(Modifier.fillMaxWidth().heightIn(min = homeTouchHeight(44.dp)).clip(RoundedCornerShape(50))
        .then(if (pin != null) Modifier.combinedClickable(role = Role.Button, onLongClickLabel = pinLabel, onLongClick = pin, onClick = entry.onClick)
            else Modifier.clickable(role = Role.Button, onClick = entry.onClick))
        .padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(entry.icon, null, Modifier.size(20.dp), tint = EtaTheme.colors.textPrimary)
        Spacer(Modifier.width(12.dp))
        Text(entry.label, Modifier.weight(1f), style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
    }
}
