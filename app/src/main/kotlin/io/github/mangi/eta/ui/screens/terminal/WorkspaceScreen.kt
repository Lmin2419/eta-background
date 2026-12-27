package io.github.mangi.eta.ui.screens.terminal

import android.content.ActivityNotFoundException
import androidx.compose.foundation.layout.Column
import io.github.mangi.eta.ui.components.EtaListSkeleton
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.app.HarmonySettings
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaSymbols

import io.github.mangi.eta.ui.components.etaAnimateItem

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import io.github.mangi.eta.ui.components.LoadingLayout
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.WorkspaceEntry
import io.github.mangi.eta.ui.app.WorkspaceFileStore
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceDefaults
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupItem
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Icon
import io.github.mangi.eta.ui.components.EtaIconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun WorkspaceScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val store = remember(context.applicationContext) { WorkspaceFileStore(context) }
    val scope = rememberCoroutineScope()
    var path by rememberSaveable { mutableStateOf("") }
    var pendingExport by rememberSaveable { mutableStateOf<String?>(null) }
    // null 表示尚未读到首个结果；与“目录为空”区分，避免加载期间闪出空态。
    var entries by remember { mutableStateOf<List<WorkspaceEntry>?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<WorkspaceMessage?>(null) }
    var publicAccess by remember { mutableStateOf(hasPublicStorageAccess()) }
    val accessLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        publicAccess = hasPublicStorageAccess()
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            busy = true
            try {
                var succeeded = 0
                uris.forEach { if (store.importFile(it)) succeeded++ }
                message = if (succeeded == uris.size) {
                    WorkspaceMessage(resources.getString(R.string.capability_workspace_imported), isError = false)
                } else {
                    WorkspaceMessage(
                        resources.getQuantityString(R.plurals.capability_workspace_partial_import, succeeded, succeeded),
                        isError = true,
                    )
                }
                if (succeeded > 0) path = "imports"
                revision++
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = WorkspaceMessage(resources.getString(R.string.capability_workspace_failed), isError = true)
            } finally {
                busy = false
            }
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val source = pendingExport
        pendingExport = null
        if (uri != null && source != null) scope.launch {
            busy = true
            try {
                store.exportFile(source, uri)
                message = WorkspaceMessage(resources.getString(R.string.capability_workspace_exported), isError = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = WorkspaceMessage(resources.getString(R.string.capability_workspace_failed), isError = true)
            } finally {
                busy = false
            }
        }
    }
    LaunchedEffect(path) { entries = null }
    LaunchedEffect(path, revision) {
        try {
            entries = store.list(path)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            entries = emptyList()
            message = WorkspaceMessage(resources.getString(R.string.capability_workspace_failed), isError = true)
        }
    }
    MiuixScaffoldPage(title = stringResource(R.string.capability_workspace), onBack = onBack) {
        // 苹果分组：「私有工作区」作分组标题、说明作卡片下的脚注。以前是一行不在卡片里的列表行，浮在灰底上。
        item(key = "workspace-info") {
            EtaPreferenceGroupTitle(stringResource(R.string.capability_workspace_private))
        }
        item(key = "actions") {
            Column {
            EtaPreferenceGroup(modifier = Modifier.padding(horizontal = EtaPreferenceDefaults.SidePadding)) {
                EtaArrowPreference(
                    title = stringResource(R.string.capability_workspace_import),
                    enabled = !busy,
                    startAction = {
                        if (busy) {
                            Box(Modifier.size(EtaPreferenceDefaults.IconSize), contentAlignment = Alignment.Center) {
                                InfiniteProgressIndicator(size = 20.dp)
                            }
                        } else {
                            EtaPreferenceIcon(EtaSymbols.DriveFolderUpload, tint = EtaPreferenceColors.Orange)
                        }
                    },
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                )

                EtaPreferenceDivider(hasLeading = true)
                EtaArrowPreference(
                    title = stringResource(R.string.capability_workspace_public),
                    startAction = { EtaPreferenceIcon(EtaSymbols.FolderOpen, tint = EtaPreferenceColors.Orange) },
                    summary = if (publicAccess) stringResource(R.string.capability_workspace_public_granted) else stringResource(R.string.capability_workspace_public_summary),
                    onClick = {
                        HarmonySettings.explain(context, "all_files")
                        try {
                            accessLauncher.launch(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                Uri.parse("package:${context.packageName}")))
                        } catch (_: ActivityNotFoundException) {
                            message = WorkspaceMessage(resources.getString(R.string.capability_workspace_failed), isError = true)
                        }
                    },
                )
            }
            top.yukonga.miuix.kmp.basic.Text(stringResource(R.string.capability_workspace_private_summary),
                Modifier.padding(start = 32.dp, end = 32.dp, top = 8.dp, bottom = EtaPreferenceDefaults.GroupSpacing),
                style = EtaTheme.type.footnote,
                color = EtaTheme.colors.textSecondary)
            }
        }
        message?.let { current ->
            item(key = "message") {
                EtaPreferenceGroup(modifier = etaAnimateItem().padding(horizontal = EtaPreferenceDefaults.SidePadding).padding(bottom = EtaPreferenceDefaults.GroupSpacing)) {
                    EtaPreference(
                        title = current.text,
                        titleColor = BasicComponentDefaults.titleColor(
                            color = if (current.isError) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onBackground,
                        ),
                        endActions = {
                            EtaIconButton(onClick = { message = null }) {
                                Icon(
                                    imageVector = EtaSymbols.Close,
                                    contentDescription = stringResource(R.string.action_close),
                                    modifier = Modifier.size(18.dp),
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                )
                            }
                        },
                    )
                }
            }
        }
        item(key = "path") {
            EtaPreferenceGroupTitle(if (path.isBlank()) stringResource(R.string.capability_workspace_files) else path)
        }
        val currentEntries = entries
        val hasParent = path.isNotBlank()
        if (hasParent) {
            item(key = "parent") {
                EtaPreferenceGroupItem(
                    isFirst = true,
                    isLast = currentEntries.isNullOrEmpty(),
                    hasLeading = true,
                ) {
                    EtaArrowPreference(
                        title = stringResource(R.string.capability_workspace_parent),
                        startAction = { EtaPreferenceIcon(EtaSymbols.FolderOpen, tint = EtaPreferenceColors.Orange) },
                        onClick = { path = path.substringBeforeLast('/', "") },
                    )
                }
            }
        }
        when {
            currentEntries == null -> item(key = "loading") { EtaListSkeleton(LoadingLayout.Files) }
            currentEntries.isEmpty() -> item(key = "empty") {
                ListEmptyState(
                    title = stringResource(R.string.capability_workspace_empty),
                    summary = stringResource(R.string.capability_workspace_empty_summary),
                    icon = EtaSymbols.FolderOpen,
                    action = { EtaButton(stringResource(R.string.capability_workspace_import), { importLauncher.launch(arrayOf("*/*")) }, enabled = !busy) },
                )
            }
            // 文件逐项进入 Lazy 列表，但画成一个连续分组，与其他设置页的分组列表一致。
            else -> itemsIndexed(currentEntries, key = { _, entry -> entry.path }) { index, entry ->
                EtaPreferenceGroupItem(
                    isFirst = index == 0 && !hasParent,
                    isLast = index == currentEntries.lastIndex,
                    hasLeading = true,
                ) {
                    EtaArrowPreference(
                        title = entry.name,
                        summary = if (entry.directory) stringResource(R.string.capability_workspace_directory)
                            else stringResource(
                                R.string.capability_workspace_file_export,
                                Formatter.formatShortFileSize(context, entry.size),
                            ),
                        startAction = {
                            EtaPreferenceIcon(
                                icon = if (entry.directory) EtaSymbols.Folder else EtaSymbols.Draft,
                                enabled = !busy,
                                tint = EtaPreferenceColors.Orange,
                            )
                        },
                        enabled = !busy,
                        onClick = {
                            if (entry.directory) path = entry.path else {
                                pendingExport = entry.path
                                exportLauncher.launch(entry.name)
                            }
                        },
                    )
                }
            }
        }
    }
}

/** 导入导出结果；失败需要醒目区分，不能和成功提示同色。 */
private data class WorkspaceMessage(val text: String, val isError: Boolean)


// Some devices have no mounted shared-storage volume; the private workspace is still usable.
private fun hasPublicStorageAccess(): Boolean =
    try { Environment.isExternalStorageManager() } catch (_: IndexOutOfBoundsException) { false }
