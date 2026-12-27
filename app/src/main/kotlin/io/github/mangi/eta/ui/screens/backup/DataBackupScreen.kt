package io.github.mangi.eta.ui.screens.backup

import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.components.EtaProgressTrack
import io.github.mangi.eta.ui.components.EtaSymbols

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.core.safeStackTrace
import io.github.mangi.eta.data.repository.EtaBackupSummary
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.data.repository.EtaBackupEncryption
import io.github.mangi.eta.ui.components.EtaToastCenter
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceDefaults
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaWindowDialog
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import io.github.mangi.eta.ui.components.EtaTextField
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun DataBackupScreen(
    context: Context,
    onBack: () -> Unit,
    onReviewDevice: () -> Unit,
    onExport: suspend (OutputStream, CharArray?) -> EtaBackupSummary,
    onImport: suspend (InputStream, CharArray?) -> EtaBackupSummary,
    onImportChats: ImportChats,
) {
    val scope = rememberCoroutineScope()
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var busy by remember { mutableStateOf(false) }
    val externalPreview = rememberExternalChatPreview(context, onImportChats)
    var showRestoreGuide by rememberSaveable { mutableStateOf(false) }
    var importUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var encryptedImport by remember(importUri) { mutableStateOf<Boolean?>(null) }
    var askExportPassword by rememberSaveable { mutableStateOf(false) }
    var exportUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    // Only the picker request survives recreation. A missing secret always reopens the prompt.
    val pickerPassword = remember { mutableStateOf<CharArray?>(null) }
    DisposableEffect(Unit) { onDispose { pickerPassword.value?.fill('\u0000') } }

    fun showFailure(failure: Throwable) {
        if (failure is CancellationException) throw failure
        AndroidAgentLogger.error("Agent backup UI failed: type=${failure.safeLogType()}\n${failure.safeStackTrace()}")
        EtaToastCenter.show(context, failure.message ?: context.getString(R.string.data_backup_failed), Toast.LENGTH_LONG)
    }

    fun transfer(uri: Uri, importing: Boolean, password: CharArray?) {
        busy = true
        if (importing) showRestoreGuide = false
        scope.launch {
            try {
                val summary = if (importing) {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { withContext(Dispatchers.Main.immediate) { onImport(it, password) } }
                    }
                } else {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri, "wt")?.use { onExport(it, password) }
                    }
                } ?: error(context.getString(R.string.data_backup_file_open_failed))
                if (importing) {
                    showRestoreGuide = true
                    listState.requestScrollToItem(0)
                }
                val message = if (importing) R.string.data_backup_imported else R.string.data_backup_exported
                EtaToastCenter.show(context, context.getString(message, summary.conversationCount, summary.providerCount), Toast.LENGTH_SHORT)
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                password?.fill('\u0000')
                busy = false
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) transfer(uri, importing = false, password = null)
    }
    val encryptedLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val password = pickerPassword.value
        pickerPassword.value = null
        when {
            uri == null -> password?.fill('\u0000')
            password != null -> transfer(uri, importing = false, password = password)
            else -> {
                exportUri = uri
                askExportPassword = true
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> importUri = uri }
    LaunchedEffect(importUri) {
        val uri = importUri ?: return@LaunchedEffect
        try {
            encryptedImport = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.buffered()?.use(EtaBackupEncryption::isEncrypted)
                    ?: error(context.getString(R.string.data_backup_file_open_failed))
            }
        } catch (failure: Exception) {
            showFailure(failure)
            importUri = null
        }
    }

    MiuixScaffoldPage(
        title = stringResource(R.string.data_backup_title),
        listState = listState,
        onBack = onBack,
    ) {
        if (showRestoreGuide) {
            item(key = "restored-device") {
                RestoreDeviceGuide(onReviewDevice, onDismiss = { showRestoreGuide = false })
            }
        }
        item(key = "warning") {
            EtaPreferenceGroup(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                EtaPreference(
                    title = stringResource(R.string.data_backup_warning_title),
                    summary = stringResource(R.string.data_backup_warning_summary),
                )
            }
        }
        item(key = "actions-title") {
            EtaPreferenceGroupTitle(stringResource(R.string.data_backup_actions))
        }
        if (busy) item(key = "transfer-progress") {
            // The backup provider does not expose a total for a compressed/encrypted stream.
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                EtaProgressTrack(null)
                Text(stringResource(R.string.data_backup_working), style = MiuixTheme.textStyles.footnote1)
            }
        }
        item(key = "actions-card") {
            EtaPreferenceGroup(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                EtaArrowPreference(
                    title = stringResource(R.string.backup_encrypted_export),
                    summary = stringResource(R.string.backup_encrypted_export_summary),
                    enabled = !busy && !externalPreview.active,
                    startAction = { BackupIcon(EtaSymbols.Lock, false) },
                    onClick = { askExportPassword = true },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaArrowPreference(
                    title = stringResource(R.string.data_backup_export),
                    summary = stringResource(R.string.data_backup_export_summary),
                    enabled = !busy && !externalPreview.active,
                    startAction = {
                        BackupIcon(
                            icon = EtaSymbols.Download,
                            loading = false,
                        )
                    },
                    onClick = {
                        exportLauncher.launch(defaultBackupFileName())
                    },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaArrowPreference(
                    title = stringResource(R.string.data_backup_import),
                    summary = stringResource(R.string.data_backup_import_summary),
                    enabled = !busy && !externalPreview.active,
                    startAction = {
                        BackupIcon(
                            icon = EtaSymbols.Description,
                            loading = false,
                        )
                    },
                    onClick = {
                        importLauncher.launch(arrayOf("*/*"))
                    },
                )
                EtaPreferenceDivider(hasLeading = true)
                EtaArrowPreference(
                    title = stringResource(R.string.external_chat_preview_title),
                    summary = stringResource(R.string.external_chat_preview_entry_summary),
                    enabled = !busy && !externalPreview.active,
                    startAction = { BackupIcon(EtaSymbols.Chat, false) },
                    onClick = externalPreview.open,
                )
            }
        }
    }

    if (askExportPassword) {
        BackupDialog(exporting = true, encrypted = true, onCancel = {
            askExportPassword = false
            exportUri = null
        }) { password ->
            val secret = requireNotNull(password)
            askExportPassword = false
            val uri = exportUri
            exportUri = null
            if (uri != null) {
                transfer(uri, importing = false, password = secret)
            } else {
                pickerPassword.value = secret
                try {
                    encryptedLauncher.launch(defaultBackupFileName().removeSuffix(".json") + ".enc")
                } catch (failure: Exception) {
                    pickerPassword.value = null
                    secret.fill('\u0000')
                    showFailure(failure)
                }
            }
        }
    }
    val uri = importUri
    val encrypted = encryptedImport
    if (uri != null && encrypted != null) {
        BackupDialog(exporting = false, encrypted = encrypted, onCancel = { importUri = null }) { password ->
            importUri = null
            transfer(uri, importing = true, password = password)
        }
    }
}

@Composable
private fun RestoreDeviceGuide(onReviewDevice: () -> Unit, onDismiss: () -> Unit) {
    EtaPreferenceGroup(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        EtaPreference(
            title = stringResource(R.string.backup_restore_complete),
            summary = stringResource(R.string.backup_restore_device_summary),
        )
        EtaPreferenceDivider()
        EtaArrowPreference(title = stringResource(R.string.backup_review_device), onClick = onReviewDevice)
        EtaPreferenceDivider()
        EtaPreference(title = stringResource(R.string.action_done), onClick = onDismiss)
    }
}

@Composable
internal fun BackupDialog(exporting: Boolean, encrypted: Boolean, onCancel: () -> Unit, onConfirm: (CharArray?) -> Unit) {
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    val mismatch = exporting && confirmation.isNotEmpty() && confirmation != password
    EtaSheet(
        show = true,
        title = stringResource(if (exporting) R.string.backup_encrypted_export else R.string.data_backup_import_confirm_title),
        summary = stringResource(if (exporting) R.string.backup_password_keep else R.string.data_backup_import_confirm_summary),
        onDismissRequest = onCancel, scrollContent = true
    ) {
        if (encrypted) {
            PasswordField(password, R.string.backup_password) { password = it }
            if (exporting) PasswordField(confirmation, R.string.backup_password_repeat) { confirmation = it }
            if (mismatch) Text(stringResource(R.string.backup_password_mismatch), color = MiuixTheme.colorScheme.error)
        }
        MiuixDialogActions(
            confirmText = stringResource(if (exporting) R.string.action_export else R.string.action_import),
            confirmEnabled = !encrypted || (password.isNotEmpty() && (!exporting || password == confirmation)),
            destructive = !exporting,
            onCancel = onCancel,
            onConfirm = {
                val secret = if (encrypted) password.toCharArray() else null
                password = ""
                confirmation = ""
                onConfirm(secret)
            },
        )
    }
}

@Composable
private fun PasswordField(value: String, label: Int, onChange: (String) -> Unit) {
    EtaTextField(
        value = value,
        onValueChange = onChange,
        label = stringResource(label),
        singleLine = true,
        keyboardOptions = io.github.mangi.eta.ui.components.secretKeyboardOptions(),
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    )
}

@Composable
private fun BackupIcon(icon: ImageVector, loading: Boolean) {
    Box(
        // 与 EtaPreferenceIcon 同宽，正文和分割线起点保持对齐。
        modifier = Modifier.size(EtaPreferenceDefaults.IconSize),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            InfiniteProgressIndicator(size = 20.dp)
        } else {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = MiuixTheme.colorScheme.onBackground,
            )
        }
    }
}

private fun defaultBackupFileName(): String =
    "Eta-backup-${SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())}.eta-backup.json"
