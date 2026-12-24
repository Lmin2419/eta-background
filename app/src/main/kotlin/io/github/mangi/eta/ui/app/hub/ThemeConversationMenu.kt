package io.github.mangi.eta.ui.app.hub

import androidx.compose.ui.composed
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import io.github.mangi.eta.ui.components.ConversationGroupDialogState
import io.github.mangi.eta.ui.components.ConversationGroupDialogs
import io.github.mangi.eta.ui.components.ConversationRowMenu
import io.github.mangi.eta.ui.components.LocalPaneManagement
import io.github.mangi.eta.ui.components.coui.etaMenuAnchor
import io.github.mangi.eta.ui.components.coui.rememberEtaMenuAnchor
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.navigation.LocalEtaLevelCovered

/** 20 号方案 L2：主题首页里长按一条对话时调用；null 表示这一页没有长按菜单（只能点）。 */
internal val LocalThemeConversationLongPress = staticCompositionLocalOf<((ConversationSummaryUi) -> Unit)?> { null }

/**
 * 三套主题首页（留白、看板、手记）的对话长按菜单：和经典首页、「全部对话」是同一个菜单（[ConversationRowMenu]），
 * 从按住的位置展开。首页没有多选，所以菜单里没有「多选」，多选在「全部对话」里。
 */
@Composable
internal fun ThemeConversationMenuHost(state: ConversationPaneUiState, actions: ChatHubActions, content: @Composable () -> Unit) {
    val anchor = rememberEtaMenuAnchor()
    var target by remember { mutableStateOf<ConversationSummaryUi?>(null) }
    val groupDialogs = remember { ConversationGroupDialogState() }
    val management = LocalPaneManagement.current
    // 被「全部对话」或对话页盖住时收起。
    val covered = LocalEtaLevelCovered.current
    LaunchedEffect(covered) { if (covered) { target = null; groupDialogs.dismiss() } }
    val open = remember(anchor) { { item: ConversationSummaryUi -> anchor.open { target = item } } }
    Box(Modifier.fillMaxSize().etaMenuAnchor(anchor)) {
        CompositionLocalProvider(LocalThemeConversationLongPress provides open) { content() }
    }
    ConversationRowMenu(target, anchor, onDismiss = { target = null },
        onPin = { management.pin(setOf(it.id), !it.isPinned) },
        onMoveToGroup = { groupDialogs.moveIds = setOf(it.id) },
        onRename = actions.onConversationRename, onExport = actions.onConversationExport,
        onSelect = null, onDelete = actions.onConversationDelete)
    ConversationGroupDialogs(state, management, groupDialogs) {}
}

/** 主题首页里一条对话的点击：点开；有长按菜单时长按弹菜单（触感由 combinedClickable 自己给）。 */
internal fun Modifier.themeConversationClick(
    item: ConversationSummaryUi,
    onOpen: (String) -> Unit,
    longPress: ((ConversationSummaryUi) -> Unit)?,
    longPressLabel: String,
): Modifier = composed {
    val source = io.github.mangi.eta.ui.navigation.rememberFlightSource(item.id)
    val row = onGloballyPositioned { source.coords = it }
    val open = { source.open(item.id, item.title); onOpen(item.id) }
    if (longPress == null) row.clickable(role = Role.Button, onClick = open)
    else row.combinedClickable(role = Role.Button, onLongClickLabel = longPressLabel, onLongClick = { longPress(item) }, onClick = open)
}
