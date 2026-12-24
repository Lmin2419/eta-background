package io.github.mangi.eta.ui.app.hub

import io.github.mangi.eta.ui.components.etaAnimateItem
import io.github.mangi.eta.ui.theme.EtaShapes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.CircleIconButton
import io.github.mangi.eta.ui.components.ConversationGroupDialogState
import io.github.mangi.eta.ui.components.ConversationGroupDialogs
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.components.LocalPaneManagement
import io.github.mangi.eta.ui.components.etaPageScroll
import io.github.mangi.eta.ui.model.ConversationGroupUi
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/** 每个项目卡片上先列几条最近的对话，多的点「全部 N 个」展开。 */
private const val ProjectPreviewRows = 3

/**
 * 30 号底栏的「项目」页：大标题「项目」+ 新建；每个项目一张白卡，卡头是名字、对话数和绑定的文件夹，
 * 右边「＋」在这个项目里开新对话、「⋯」是项目菜单（编辑、改名、排序、删除，和侧栏同一套）；下面是项目里最近的对话。
 * 项目详情页（对话 · 资料 · 定时）留到 30.6。
 */
@Composable
internal fun ProjectsHubTab(state: ConversationPaneUiState, onConversationSelected: (String) -> Unit) {
    val actions = LocalPaneManagement.current
    val dialogs = remember { ConversationGroupDialogState() }
    ConversationGroupDialogs(state, actions, dialogs, onMoved = {})
    val bottom = (LocalHubTabPage.current?.bottomInset ?: 0.dp) + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val groups = remember(state.groups) { state.groups.sortedWith(compareBy({ it.sortOrder }, { it.id })) }
    val byGroup = remember(state.conversations) {
        state.conversations.filter { it.archivedAt == null && it.groupId != null }
            .sortedByDescending { it.updatedAtMillis }.groupBy { it.groupId }
    }
    var expanded by rememberSaveable { mutableStateOf(listOf<String>()) }
    LazyColumn(
        Modifier.fillMaxSize().background(EtaTheme.colors.groupedCanvas).statusBarsPadding().etaPageScroll(),
        state = rememberLazyListState(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottom + 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "projects-title") {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.hub_tab_projects), Modifier.weight(1f).semantics { heading() },
                    style = EtaTheme.type.title2, color = EtaTheme.colors.textPrimary)
                CircleIconButton(EtaSymbols.Add, stringResource(R.string.project_create), { actions.editProject(null) }, glass = false)
            }
        }
        if (groups.isEmpty()) item(key = "projects-empty") { ProjectsEmpty { actions.editProject(null) } }
        groups.forEach { group ->
            item(key = "project:" + group.id) {
                val rows = byGroup[group.id].orEmpty()
                val open = group.id in expanded
                Box(etaAnimateItem()) {
                    ProjectCard(group, rows, open,
                    onToggle = { expanded = if (open) expanded - group.id else expanded + group.id },
                    onNew = { actions.newConversationInProject(group.id) },
                    onMenu = { dialogs.menuId = group.id },
                        onOpen = onConversationSelected)
                }
            }
        }
    }
}

@Composable
private fun ProjectsEmpty(onCreate: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 48.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(56.dp).clip(EtaShapes.radiusLg).background(EtaTheme.colors.surface), contentAlignment = Alignment.Center) {
            Icon(EtaSymbols.Folder, null, Modifier.size(26.dp), tint = EtaTheme.colors.textSecondary)
        }
        Text(stringResource(R.string.projects_empty_title), style = EtaTheme.type.headline, color = EtaTheme.colors.textPrimary)
        Text(stringResource(R.string.projects_empty_hint), style = EtaTheme.type.subhead, color = EtaTheme.colors.textSecondary,
            textAlign = TextAlign.Center)
        Spacer(Modifier.size(4.dp))
        EtaButton(stringResource(R.string.project_create), onCreate)
    }
}

@Composable
private fun ProjectCard(
    group: ConversationGroupUi, rows: List<ConversationSummaryUi>, expanded: Boolean,
    onToggle: () -> Unit, onNew: () -> Unit, onMenu: () -> Unit, onOpen: (String) -> Unit,
) {
    val shape = EtaShapes.radiusMd
    Column(Modifier.fillMaxWidth().clip(shape).background(EtaTheme.colors.surface).testTag("project-card-" + group.id)) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(EtaShapes.radiusMd).background(EtaTheme.colors.surfaceSunken), contentAlignment = Alignment.Center) {
                Icon(EtaSymbols.Folder, null, Modifier.size(20.dp), tint = EtaTheme.colors.textPrimary)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(group.name, style = EtaTheme.type.rowTitle, color = EtaTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val count = pluralStringResource(R.plurals.project_conversation_count, group.conversationCount, group.conversationCount)
                Text(listOfNotNull(count, group.workingDirLabel).joinToString(" · "), style = EtaTheme.type.footnote,
                    color = EtaTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            CircleIconButton(EtaSymbols.EditSquare, stringResource(R.string.project_new_chat_desc, group.name), onNew, iconSize = 20.dp)
            CircleIconButton(EtaSymbols.MoreHoriz, stringResource(R.string.projects_more_actions, group.name), onMenu, iconSize = 20.dp)
        }
        if (rows.isEmpty()) {
            Text(stringResource(R.string.project_empty_topic_hint), Modifier.padding(start = 62.dp, end = 16.dp, bottom = 14.dp),
                style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        } else {
            val shown = if (expanded) rows else rows.take(ProjectPreviewRows)
            shown.forEach { row ->
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(row.id) }.heightIn(min = 44.dp)
                    .padding(start = 62.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(row.title.ifBlank { row.preview }, Modifier.weight(1f), style = EtaTheme.type.body,
                        color = EtaTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(row.timeLabel, Modifier.padding(start = 8.dp), style = EtaTheme.type.footnote, color = EtaTheme.colors.textTertiary)
                }
            }
            if (rows.size > ProjectPreviewRows) {
                Text(if (expanded) stringResource(R.string.project_show_less) else stringResource(R.string.projects_show_all, rows.size),
                    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onToggle).heightIn(min = 44.dp)
                        .padding(start = 62.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
                    style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
            } else Spacer(Modifier.size(6.dp))
        }
    }
}
