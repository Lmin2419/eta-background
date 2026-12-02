package io.github.mangi.eta.ui.app.hub

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.repository.CommonTask
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

private val MastheadBg = Color(0xFF14263A)
private val MastheadFg = Color(0xFFF4F5F7)

@Composable
internal fun TaskBoardHome(state: ConversationPaneUiState, actions: ChatHubActions, openHistory: () -> Unit) {
    val running = state.conversations.filter { it.archivedAt == null && it.isActiveRun }
    val pinned = state.conversations.filter { it.archivedAt == null && it.isPinned && !it.isActiveRun }
    val fontScale = LocalDensity.current.fontScale
    Column(Modifier.fillMaxSize().background(EtaTheme.colors.canvas)) {
        Masthead(running.size, openHistory, actions.onCompose, actions.onVoice, actions.onOpenTasks)
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val wide = maxWidth >= 310.dp && fontScale < 1.5f
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (wide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        RunningLane(running, actions, Modifier.weight(1f))
                        SavedLane(actions.commonTasks, actions, Modifier.weight(1f))
                    }
                } else {
                    RunningLane(running, actions, Modifier.fillMaxWidth())
                    SavedLane(actions.commonTasks, actions, Modifier.fillMaxWidth())
                }
                if (pinned.isNotEmpty()) PinnedLane(pinned, actions)
            }
        }
    }
}

@Composable
private fun Masthead(runningCount: Int, onHistory: () -> Unit, onCompose: () -> Unit, onVoice: () -> Unit, onOpenTasks: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp)
        .clip(EtaTheme.shapes.radiusMd).background(MastheadBg).padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.theme_workspace_title),
                style = EtaTheme.type.title1,
                color = MastheadFg,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            ThemeAction(Icons.Outlined.Add, stringResource(R.string.eta_new_session), onCompose, tint = MastheadFg)
            ThemeAction(Icons.Outlined.Mic, stringResource(R.string.hub_compose_voice), onVoice, tint = MastheadFg)
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth().clip(EtaTheme.shapes.radiusXs).clickable(role = Role.Button,
            onClickLabel = stringResource(R.string.board_all_tasks), onClick = onOpenTasks)
            .heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(runningCount.toString(), style = EtaTheme.type.title1.copy(fontSize = 48.sp, lineHeight = 52.sp),
                color = MastheadFg)
            Text(stringResource(R.string.board_running), Modifier.weight(1f).padding(horizontal = 12.dp),
                style = EtaTheme.type.footnote, color = MastheadFg)
            Text(stringResource(R.string.board_all_tasks), style = EtaTheme.type.footnote, color = MastheadFg)
        }
        Row(Modifier.fillMaxWidth().clip(EtaTheme.shapes.radiusXs).clickable(role = Role.Button, onClick = onHistory)
            .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.board_browse), Modifier.weight(1f), style = EtaTheme.type.subhead, color = MastheadFg)
            Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp), tint = MastheadFg)
        }
    }
}

@Composable
private fun RunningLane(running: List<ConversationSummaryUi>, actions: ChatHubActions, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(EtaTheme.shapes.radiusMd).background(EtaTheme.colors.surfaceRaised)
            .border(1.dp, EtaTheme.colors.outline, EtaTheme.shapes.radiusMd).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.board_running), style = EtaTheme.type.footnote,
                color = EtaTheme.colors.textSecondary, modifier = Modifier.weight(1f).padding(start = 4.dp, top = 4.dp))
        }
        if (running.isEmpty()) {
            EmptyAction(R.string.board_empty_running, actions.onOpenTasks)
        } else {
            running.take(3).forEach { item ->
                LaneRule()
                Column(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(EtaTheme.shapes.radiusXs)
                        .clickable(role = Role.Button, onClick = { actions.onConversationSelected(item.id) })
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
                ) {
                    Text(item.title, style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    item.runStatus?.let {
                        Text(it, style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedLane(tasks: List<CommonTask>, actions: ChatHubActions, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(EtaTheme.shapes.radiusMd).background(EtaTheme.colors.surfaceRaised)
            .border(1.dp, EtaTheme.colors.outline, EtaTheme.shapes.radiusMd).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(stringResource(R.string.board_saved), Modifier.padding(start = 4.dp, top = 4.dp), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        if (tasks.isEmpty()) {
            EmptyAction(R.string.board_empty_saved, actions.onOpenTasks)
        } else {
            tasks.take(4).forEach { task ->
                LaneRule()
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(EtaTheme.shapes.radiusXs)
                        .clickable(role = Role.Button, onClick = { actions.onRunCommonTask(task) })
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(task.name, style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Icon(Icons.Outlined.ArrowUpward, contentDescription = null,
                        tint = EtaTheme.colors.accent, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun LaneRule() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp).height(0.5.dp).background(EtaTheme.colors.outline))
}

@Composable
private fun PinnedLane(pinned: List<ConversationSummaryUi>, actions: ChatHubActions) {
    Column(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.board_pinned), style = EtaTheme.type.footnote,
            color = EtaTheme.colors.textSecondary, modifier = Modifier.padding(bottom = 6.dp))
        pinned.take(5).forEachIndexed { index, item ->
            if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(EtaTheme.colors.outline))
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(EtaTheme.shapes.radiusXs)
                    .clickable(role = Role.Button, onClick = { actions.onConversationSelected(item.id) })
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(item.title, style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun EmptyAction(labelRes: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(EtaTheme.shapes.radiusXs)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(Icons.Outlined.Add, contentDescription = null, tint = EtaTheme.colors.textSecondary, modifier = Modifier.size(20.dp))
        Text(stringResource(labelRes), style = EtaTheme.type.footnote,
            color = EtaTheme.colors.textPrimary, modifier = Modifier.weight(1f))
    }
}
