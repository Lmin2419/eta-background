package io.github.mangi.eta.ui.screens.permissions

import android.content.ClipData
import android.content.ClipboardManager
import io.github.mangi.eta.core.compat.readAtMost
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaWindowDialog
import io.github.mangi.eta.ui.components.MiuixDialogActions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun EngineSmokeReportPreference() {
    val context = LocalContext.current
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> selected = uri?.toString() }
    EtaArrowPreference(title = stringResource(R.string.engine_smoke_report),
        summary = stringResource(R.string.engine_smoke_select_file), onClick = { picker.launch(arrayOf("text/plain", "application/octet-stream")) })
    val path = selected ?: return
    var states by remember(path) { mutableStateOf<List<EngineSmokeReport.State>?>(null) }
    var finished by remember(path) { mutableStateOf(false) }
    LaunchedEffect(path) {
        states = withContext(Dispatchers.IO) {
            try {
                context.contentResolver.openInputStream(Uri.parse(path))?.use { stream ->
                    val bytes = stream.readAtMost(256 * 1024 + 1)
                    if (bytes.size > 256 * 1024) null else EngineSmokeReport.parse(bytes.toString(Charsets.UTF_8))
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { null }
        }
        finished = true
    }
    if (!finished) return
    val steps = stringArrayResource(R.array.engine_smoke_steps)
    val labels = stringArrayResource(R.array.engine_smoke_states)
    val title = stringResource(R.string.engine_smoke_report)
    val summary = states?.mapIndexed { i, state -> steps[i] + " · " + labels[state.ordinal] }?.joinToString("\n")
    EtaWindowDialog(show = true, title = title, summary = summary ?: stringResource(R.string.engine_smoke_invalid),
        onDismissRequest = { selected = null }) {
        if (summary != null) MiuixDialogActions(confirmText = stringResource(android.R.string.copy),
            cancelText = stringResource(R.string.action_close), onCancel = { selected = null }, onConfirm = {
                context.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText(title, summary))
                selected = null
            })
    }
}
