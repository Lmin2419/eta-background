package io.github.mangi.eta.ui.screens.characters

import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.components.EtaToastCenter
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import io.github.mangi.eta.agent.roleplay.CharacterShareLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.roleplay.CharacterCard
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaWindowDialog
import io.github.mangi.eta.ui.components.MiuixDialogActions

@Composable
internal fun CharacterSharePreference(card: CharacterCard, enabled: Boolean, exportFile: () -> Unit) {
    val context = LocalContext.current
    val shareScope = rememberCoroutineScope()
    val shareTitle = stringResource(R.string.role_link_share)
    var sharing by remember(card) { mutableStateOf(false) }
    var showExport by remember(card) { mutableStateOf(false) }
    EtaArrowPreference(
        title = shareTitle,
        summary = stringResource(R.string.role_link_share_summary),
        enabled = enabled && !sharing,
        onClick = {
            if (!sharing) shareScope.launch {
                sharing = true
                try {
                    val link = withContext(Dispatchers.Default) { CharacterShareLink.encode(card) }
                    if (link == null) {
                        showExport = true
                    } else {
                        shareCharacterLink(context, link, shareTitle)
                    }
                } catch (_: ActivityNotFoundException) {
                    EtaToastCenter.show(context, R.string.character_error_export, Toast.LENGTH_LONG)
                } finally {
                    sharing = false
                }
            }
        },
    )
    if (showExport) EtaSheet(show = true, title = shareTitle, summary = stringResource(R.string.role_link_large),
        onDismissRequest = { showExport = false }, scrollContent = true) {
        MiuixDialogActions(confirmText = stringResource(R.string.character_action_export_json),
            cancelText = stringResource(R.string.action_close), onCancel = { showExport = false },
            onConfirm = { showExport = false; exportFile() })
    }
}

internal fun shareCharacterLink(context: Context, link: String, title: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
    context.startActivity(Intent.createChooser(send, title))
}
