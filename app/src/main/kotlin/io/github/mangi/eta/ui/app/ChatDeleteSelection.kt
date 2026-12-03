package io.github.mangi.eta.ui.app

import androidx.compose.runtime.*
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaWindowDialog
import io.github.mangi.eta.ui.components.MessageSelectionState
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.model.AgentChatHomeUiState
import kotlinx.coroutines.launch

private data class DeleteRequest(val state: AgentChatHomeUiState, val ids: Set<String>)

@Composable
internal fun chatDeleteSelectionAction(
    app: AgentAppState, id: String?, selection: MessageSelectionState,
): ((Set<String>) -> Unit)? {
    if (id == null) return null
    val scope = rememberCoroutineScope()
    var request by remember { mutableStateOf<DeleteRequest?>(null) }
    var result by remember { mutableStateOf<SelectedMessageDeletion.Result?>(null) }
    var saving by remember { mutableStateOf(false) }
    request?.let { target ->
        val count = target.ids.size
        val summary = when (result) {
            SelectedMessageDeletion.Result.Changed -> stringResource(R.string.chat_delete_changed)
            SelectedMessageDeletion.Result.Unmapped -> stringResource(R.string.chat_delete_unmapped)
            SelectedMessageDeletion.Result.WriteFailed -> stringResource(R.string.chat_delete_write_failed)
            else -> pluralStringResource(R.plurals.chat_delete_count, count, count)
        }
        val close = { if (!saving) request = null }
        val title = stringResource(R.string.chat_delete_selected)
        if (result == SelectedMessageDeletion.Result.Unmapped || result == SelectedMessageDeletion.Result.Changed) {
            EtaWindowDialog(true, title = title, summary = summary, onDismissRequest = close) {}
        } else {
            EtaWindowDialog(true, title = title, summary = summary, onDismissRequest = close) {
                MiuixDialogActions(confirmText = stringResource(if (result == null) R.string.action_delete else R.string.action_retry),
                    destructive = true, cancelEnabled = !saving, confirmEnabled = !saving, onCancel = close, onConfirm = {
                        if (!saving) {
                            saving = true
                            val commit = app.deleteSelectedMessages(id, target.state, target.ids)
                            scope.launch {
                                result = commit.await()
                                saving = false
                                if (result == SelectedMessageDeletion.Result.Saved) {
                                    if (selection.selected == target.ids) selection.clear()
                                    request = null
                                }
                            }
                        }
                    })
            }
        }
    }
    if (!app.canDeleteSelectedMessages) return null
    return { ids ->
        if (ids.isNotEmpty()) {
            result = null
            request = DeleteRequest(app.homeState, ids.toSet())
        }
    }
}
