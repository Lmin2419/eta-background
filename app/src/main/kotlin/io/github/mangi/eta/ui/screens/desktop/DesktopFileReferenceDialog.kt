package io.github.mangi.eta.ui.screens.desktop

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.components.etaAnimateItem

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.remote.DesktopBridge
import io.github.mangi.eta.agent.remote.DesktopBridgeException
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaWindowDialog
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Text
import io.github.mangi.eta.ui.components.EtaTextField

@Composable
internal fun DesktopFileReferenceDialog(
    sessionId: String,
    onDismiss: () -> Unit,
    onSelect: (DesktopBridge.FileCandidate) -> Unit,
) {
    var query by rememberSaveable(sessionId) { mutableStateOf("") }
    var attempt by remember { mutableIntStateOf(0) }
    var error by remember(query, attempt) { mutableStateOf<String?>(null) }
    var items by remember(query, attempt) { mutableStateOf<List<DesktopBridge.FileCandidate>?>(null) }
    val resources = LocalContext.current.resources
    LaunchedEffect(sessionId, query, attempt) {
        delay(180)
        try {
            items = DesktopBridge.completeFiles(sessionId, query.trim())
        } catch (failure: DesktopBridgeException) {
            error = failure.display(resources)
        }
    }
    EtaSheet(show = true, title = stringResource(R.string.desktop_file_browse), onDismissRequest = onDismiss) {
        EtaTextField(value = query, onValueChange = { if (it.length <= 1024) query = it },
            label = stringResource(R.string.desktop_file_query), singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done))
        val rows = items
        val failed = error
        when {
            failed != null -> EtaPreference(title = stringResource(R.string.desktop_file_retry), summary = failed, onClick = { attempt++ })
            rows == null -> Text(stringResource(R.string.desktop_file_searching))
            rows.isEmpty() -> Text(stringResource(R.string.desktop_file_empty))
            else -> LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 288.dp)) {
                items(rows, key = { it.path }) { item ->
                    EtaPreference(modifier = etaAnimateItem(), title = if (item.directory) item.path.trimEnd('/') + "/" else item.path,
                        onClick = { onSelect(item) }, endActions = {
                            if (item.directory) EtaButton(text = stringResource(R.string.desktop_file_open_folder),
                                onClick = { query = item.path.trimEnd('/') + "/" })
                        })
                }
            }
        }
    }
}
