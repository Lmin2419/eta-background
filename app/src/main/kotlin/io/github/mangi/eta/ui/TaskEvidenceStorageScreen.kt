package io.github.mangi.eta.ui

import android.text.format.Formatter
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.EvidenceUsage
import io.github.mangi.eta.agent.runtime.TaskEvidenceStore
import io.github.mangi.eta.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun TaskEvidenceStorageScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { TaskEvidenceStore.get(context) }
    val revision by store.changes.collectAsState()
    val usage by produceState<EvidenceUsage?>(null, revision) { value = withContext(Dispatchers.IO) { store.usage() } }
    var confirm by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    MiuixScaffoldPage(title = stringResource(R.string.task_evidence_storage), onBack = onBack, overlay = {
        EtaWindowDialog(show = confirm, title = stringResource(R.string.task_evidence_clear), summary = stringResource(R.string.task_evidence_clear_confirm),
            onDismissRequest = { confirm = false }) {
            MiuixDialogActions(confirmText = stringResource(R.string.task_evidence_clear), onConfirm = {
                confirm = false
                scope.launch { failed = withContext(Dispatchers.IO) { runCatching { store.clear() }.isFailure } }
            }, onCancel = { confirm = false }, destructive = true)
        }
    }) {
        item {
            EtaListGroup {
                EtaPreference(title = stringResource(R.string.task_evidence_files), summary = usage?.let {
                    stringResource(R.string.task_evidence_usage, it.files, Formatter.formatShortFileSize(context, it.bytes))
                })
                EtaPreferenceDivider()
                EtaPreference(title = stringResource(R.string.task_evidence_clear), enabled = (usage?.bytes ?: 0) > 0,
                    summary = if (failed) stringResource(R.string.task_evidence_unavailable) else null, onClick = { confirm = true })
            }
        }
    }
}
