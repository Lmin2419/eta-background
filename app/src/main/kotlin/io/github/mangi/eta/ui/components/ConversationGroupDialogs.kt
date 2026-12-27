package io.github.mangi.eta.ui.components

import io.github.mangi.eta.ui.components.coui.EtaCouiInputDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text

internal class ConversationGroupDialogState {
    var moveIds by mutableStateOf<Set<String>?>(null)
    var menuId by mutableStateOf<String?>(null)
    var edit by mutableStateOf<ConversationGroupEdit?>(null)
    var deleteId by mutableStateOf<String?>(null)
    fun dismiss() { moveIds = null; menuId = null; edit = null; deleteId = null }
}
internal data class ConversationGroupEdit(val id: String?, val name: String, val moveIds: Set<String> = emptySet())

@Composable
internal fun ConversationGroupDialogs(state: ConversationPaneUiState, actions: PaneManagementActions,
    dialogs: ConversationGroupDialogState, onMoved: () -> Unit) {
    val groups = state.groups.sortedWith(compareBy({ it.sortOrder }, { it.id }))
    val moving = dialogs.moveIds
    EtaSheet(moving != null, title = stringResource(R.string.eta_move_to_group), onDismissRequest = { dialogs.moveIds = null }) {
        if (moving != null) Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            ConversationGroupPicker(state, actions, dialogs, moving, close = { dialogs.moveIds = null }, onMoved = onMoved)
        }
    }
    val group = groups.firstOrNull { it.id == dialogs.menuId }
    EtaSheet(group != null, title = group?.name, onDismissRequest = { dialogs.menuId = null }, scrollContent = true) {
        if (group != null) Column {
            val index = groups.indexOf(group)
            EtaArrowPreference(stringResource(R.string.project_new_chat_desc, group.name), onClick = {
                actions.newConversationInProject(group.id); dialogs.menuId = null; onMoved()
            })
            // 项目设置里也能改名；这里保留「重命名」是给只想改名的人一个快捷入口。
            EtaArrowPreference(stringResource(R.string.project_edit), summary = group.workingDirLabel, onClick = {
                actions.editProject(group.id); dialogs.menuId = null
            })
            EtaArrowPreference(stringResource(R.string.eta_rename_group), onClick = {
                dialogs.edit = ConversationGroupEdit(group.id, group.name); dialogs.menuId = null
            })
            EtaArrowPreference(stringResource(R.string.eta_move_group_up), enabled = index > 0,
                onClick = { actions.reorderGroup(group.id, -1); dialogs.menuId = null })
            EtaArrowPreference(stringResource(R.string.eta_move_group_down), enabled = index < groups.lastIndex,
                onClick = { actions.reorderGroup(group.id, 1); dialogs.menuId = null })
            EtaArrowPreference(stringResource(R.string.eta_delete_group), onClick = { dialogs.deleteId = group.id; dialogs.menuId = null })
        }
    }
    val editing = dialogs.edit
    if (editing != null) key(editing) {
        var value by remember { mutableStateOf(editing.name) }
        var error by remember { mutableStateOf<String?>(null) }
        EtaCouiInputDialog(
            visible = true,
            title = stringResource(if (editing.id == null) R.string.eta_new_group else R.string.eta_rename_group),
            value = value,
            onValueChange = { value = it; error = null },
            placeholder = stringResource(R.string.eta_group_name),
            error = error,
            confirmText = stringResource(R.string.action_save),
            onConfirm = {
                error = if (editing.id == null) actions.createGroup(value, editing.moveIds) else actions.renameGroup(editing.id, value)
                if (error == null) { dialogs.edit = null; if (editing.id == null) onMoved() }
            },
            onDismissRequest = { dialogs.edit = null },
        )
    }
    val deleting = groups.firstOrNull { it.id == dialogs.deleteId }
    if (deleting != null) EtaWindowDialog(true, title = stringResource(R.string.eta_delete_group),
        summary = pluralStringResource(R.plurals.eta_delete_group_body, deleting.conversationCount, deleting.conversationCount),
        onDismissRequest = { dialogs.deleteId = null }) {
        MiuixDialogActions(confirmText = stringResource(R.string.action_delete), destructive = true,
            onCancel = { dialogs.deleteId = null }, onConfirm = { actions.deleteGroup(deleting.id); dialogs.deleteId = null })
    }
}

/** A single picker body, shared by the row menu and the second page of the multi-select sheet. */
@Composable
internal fun ConversationGroupPicker(
    state: ConversationPaneUiState,
    actions: PaneManagementActions,
    dialogs: ConversationGroupDialogState,
    moving: Set<String>,
    close: () -> Unit,
    onMoved: () -> Unit,
) {
    val groups = remember(state.groups) { state.groups.sortedWith(compareBy({ it.sortOrder }, { it.id })) }
    groups.forEach { group ->
        EtaArrowPreference(stringResource(R.string.eta_group_count, group.name, group.conversationCount),
            onClick = { actions.moveToGroup(moving, group.id); close(); onMoved() })
    }
    EtaArrowPreference(stringResource(R.string.eta_new_group), onClick = {
        dialogs.edit = ConversationGroupEdit(null, "", moving)
        close()
    })
    if (state.conversations.any { it.id in moving && it.groupId != null }) {
        EtaArrowPreference(stringResource(R.string.eta_remove_from_group), onClick = {
            actions.moveToGroup(moving, null)
            close()
            onMoved()
        })
    }
}
