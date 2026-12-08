package io.github.mangi.eta.ui.app.hub

import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.mangi.eta.data.repository.CommonTask
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import io.github.mangi.eta.data.model.AppearanceThemePreset
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.AgentExecutionService
import io.github.mangi.eta.ui.components.ConversationPanePanel
import io.github.mangi.eta.ui.components.EtaSearchField
import io.github.mangi.eta.ui.components.GlassIconSize
import io.github.mangi.eta.ui.components.StatusRing
import io.github.mangi.eta.ui.components.etaGlass
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.model.TaskVisualStatus
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.glass.Mic
import top.yukonga.miuix.kmp.icon.glass.NewMessage
import top.yukonga.miuix.kmp.icon.glass.Send

/** 「对话」标签上需要的回调（列表本身沿用原侧栏的组件和管理操作）。 */
internal class ChatHubActions(
    val onCompose: () -> Unit,
    val onVoice: () -> Unit,
    val onOpenTasks: () -> Unit,
    val onSearchChange: (String) -> Unit,
    val onConversationSelected: (String) -> Unit,
    val onConversationRename: (ConversationSummaryUi) -> Unit,
    val onConversationExport: (ConversationSummaryUi) -> Unit,
    val onConversationDelete: (ConversationSummaryUi) -> Unit,
    val onOpenSettings: () -> Unit,
    val onOpenModelProviders: () -> Unit,
    val onOpenTools: () -> Unit,
    val onOpenSkills: () -> Unit,
    val onOpenCharacters: () -> Unit,
    val onOpenPermissions: () -> Unit,
    val onSendPrompt: (String) -> Unit = {},
    val commonTasks: List<CommonTask> = emptyList(),
    val onRunCommonTask: (CommonTask) -> Unit = {},
)

/**
 * 16.1「对话」标签：大标题、搜索、输入卡片（点一下开新对话）、正在后台的一行，下面是置顶、分组和按时间的对话列表
 * （原侧栏的列表，长按菜单、多选、归档、分组都还在）。
 */
@Composable
internal fun ChatHubTab(state: ConversationPaneUiState, modelLabel: String?, actions: ChatHubActions) {
    val preset = LocalAppearanceSettings.current.themePreset
    val layouts = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    layouts.SaveableStateProvider(preset.key) { ChatHubPage(preset, state, modelLabel, actions) }
}

private enum class ChatHubLevel { Home, Manage }

/**
 * 19 号方案：主题首页只有两层——首页（各主题自己的布局）和「全部对话」（经典的完整列表，带搜索、分组、多选）。
 * 以前中间还有一层各主题自己的「浏览对话」页，找对话有五条路，现在合成一条。
 */
@Composable
private fun ChatHubPage(preset: AppearanceThemePreset, state: ConversationPaneUiState, modelLabel: String?, actions: ChatHubActions) {
    val bottom = LocalHubTabPage.current?.bottomInset ?: 0.dp
    var level by rememberSaveable { mutableStateOf(ChatHubLevel.Home) }
    var selectedDay by rememberSaveable { mutableStateOf(java.time.LocalDate.now().toEpochDay()) }
    val pages = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    fun back() { level = ChatHubLevel.Home }
    if (preset == AppearanceThemePreset.CLASSIC) {
        // 经典主题首页就是完整列表，没有第二层。
        pages.SaveableStateProvider(ChatHubLevel.Home.name) { ConversationManager(state, modelLabel, actions, bottom, null) }
        return
    }
    // 20 号方案 20.1：「全部对话」是第二层，和二级页同一套推入，返回手势能预览首页。
    val backState = androidx.navigationevent.compose.rememberNavigationEventState(androidx.navigationevent.NavigationEventInfo.None)
    androidx.navigationevent.compose.NavigationBackHandler(backState,
        isBackEnabled = level != ChatHubLevel.Home && !io.github.mangi.eta.ui.navigation.LocalEtaLevelCovered.current,
        onBackCompleted = ::back)
    io.github.mangi.eta.ui.navigation.EtaLevelHost(
        deep = level == ChatHubLevel.Manage,
        backState = backState,
        topColor = io.github.mangi.eta.ui.theme.EtaTheme.colors.canvas,
        base = {
            pages.SaveableStateProvider(ChatHubLevel.Home.name) {
                Box(Modifier.fillMaxSize().statusBarsPadding().padding(bottom = bottom)) {
                    val all = { level = ChatHubLevel.Manage }
                    // 20 号方案 L2：三套主题首页长按对话，弹和「全部对话」同一个菜单。
                    ThemeConversationMenuHost(state, actions) {
                        when (preset) {
                            AppearanceThemePreset.CELADON -> FocusHome(state, modelLabel, actions, all)
                            AppearanceThemePreset.TIDE -> TaskBoardHome(state, actions, all)
                            AppearanceThemePreset.MULBERRY -> JournalHome(state, actions, selectedDay, { selectedDay = it }, all)
                            AppearanceThemePreset.CLASSIC -> Unit
                        }
                    }
                }
            }
        },
    ) {
        pages.SaveableStateProvider(ChatHubLevel.Manage.name) { ConversationManager(state, modelLabel, actions, bottom, ::back) }
    }
}

@Composable
private fun ConversationManager(state: ConversationPaneUiState, modelLabel: String?, actions: ChatHubActions,
    bottom: androidx.compose.ui.unit.Dp, back: (() -> Unit)?) {
    val listState = rememberLazyListState()
    val search = rememberHistorySearch(state.searchQuery, actions.onSearchChange, initialQuery = if (back == null) state.searchQuery else "")
    BoxWithConstraints(Modifier.fillMaxSize()) {
        ConversationPanePanel(
            state = state, width = maxWidth, listState = listState,
            onSearchChange = search, onConversationSelected = actions.onConversationSelected,
            onConversationRename = actions.onConversationRename, onConversationExport = actions.onConversationExport,
            onConversationDelete = actions.onConversationDelete, onOpenSettings = actions.onOpenSettings,
            onOpenModelProviders = actions.onOpenModelProviders, onOpenTools = actions.onOpenTools,
            onOpenSkills = actions.onOpenSkills, onOpenCharacters = actions.onOpenCharacters,
            onOpenPermissions = actions.onOpenPermissions,
            hubBottomInset = bottom,
            hubHeader = {
                if (back != null) {
                    item(key = "history-back") {
                        ThemeAction(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.action_back), back)
                    }
                    item(key = "history-search") {
                        EtaSearchField(state.searchQuery, search, stringResource(R.string.conversation_search_hint), Modifier.fillMaxWidth())
                    }
                } else {
                    chatHubHeader(state, modelLabel, actions, search)
                }
            },
        )
    }
}

private fun LazyListScope.chatHubHeader(state: ConversationPaneUiState, modelLabel: String?, actions: ChatHubActions, search: (String) -> Unit) {
    item(key = "hub-title") {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.hub_tab_chat), Modifier.weight(1f).semantics { heading() }, style = EtaTheme.type.largeTitle, color = EtaTheme.colors.textPrimary)
            io.github.mangi.eta.ui.components.CircleIconButton(MiuixIcons.Glass.NewMessage, stringResource(R.string.eta_new_session),
                onClick = actions.onCompose, glass = false, iconSize = GlassIconSize)
        }
    }
    item(key = "hub-search") {
        Box(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(16.dp)).background(EtaTheme.colors.surfaceRaised)) {
            EtaSearchField(state.searchQuery, search, stringResource(R.string.conversation_search_hint),
                Modifier.fillMaxWidth(), bare = true)
        }
    }
    if (state.searchQuery.isBlank()) {
        item(key = "hub-compose") { ComposeCard(modelLabel, actions) }
        item(key = "hub-running") { RunningStrip(actions.onOpenTasks) }
    }
}

/** 输入卡片：看起来是输入框，点一下进入新对话并弹出键盘；麦克风直接语音输入。 */
@Composable
private fun ComposeCard(modelLabel: String?, actions: ChatHubActions) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier.fillMaxWidth().padding(bottom = 10.dp).etaGlass(shape, tint = EtaTheme.colors.surfaceRaised)
            .clip(shape).clickable(role = Role.Button, onClick = actions.onCompose).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.hub_compose_hint), style = EtaTheme.type.body, color = EtaTheme.colors.textTertiary)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (modelLabel != null) Text(modelLabel, Modifier.weight(1f, fill = false).clip(RoundedCornerShape(50))
                .background(EtaTheme.colors.surfaceSunken).padding(horizontal = 10.dp, vertical = 4.dp),
                style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = actions.onVoice),
                contentAlignment = Alignment.Center) {
                Icon(MiuixIcons.Glass.Mic, stringResource(R.string.hub_compose_voice), Modifier.size(24.dp), tint = EtaTheme.colors.textSecondary)
            }
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(50)).background(EtaTheme.colors.textPrimary), contentAlignment = Alignment.Center) {
                Icon(MiuixIcons.Glass.Send, null, Modifier.size(20.dp), tint = EtaTheme.colors.canvas)
            }
        }
    }
}

/** 正在后台跑的任务压成一行；点「查看」去「任务」标签。没有任务时不占位置。 */
@Composable
private fun RunningStrip(onOpenTasks: () -> Unit) {
    val snapshots by AgentExecutionService.taskSnapshots.collectAsState()
    val running = remember(snapshots) { snapshots.filter { !it.completed } }
    val first = running.firstOrNull() ?: return
    Row(
        Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(18.dp)).background(EtaTheme.colors.surfaceRaised)
            .clickable(role = Role.Button, onClick = onOpenTasks).heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusRing(if (first.paused) TaskVisualStatus.Attention else TaskVisualStatus.Running, size = 18.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.hub_running_title, first.title), style = EtaTheme.type.rowTitle, color = EtaTheme.colors.textPrimary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detail = first.streamPreview.lineSequence().lastOrNull { it.isNotBlank() }?.trim()
            val more = if (running.size > 1) stringResource(R.string.hub_running_more, running.size - 1) else null
            listOfNotNull(first.step?.let { stringResource(R.string.hub_running_step, it) }, detail, more).joinToString(" · ")
                .takeIf { it.isNotBlank() }?.let {
                    Text(it, style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
        }
        Text(stringResource(R.string.hub_running_view), Modifier.padding(start = 8.dp).clip(RoundedCornerShape(50))
            .background(EtaTheme.colors.accentSoft).padding(horizontal = 12.dp, vertical = 5.dp),
            style = EtaTheme.type.footnote, color = EtaTheme.colors.onAccentSoft)
    }
}
