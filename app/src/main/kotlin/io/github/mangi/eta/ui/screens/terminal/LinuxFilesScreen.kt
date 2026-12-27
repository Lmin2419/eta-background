package io.github.mangi.eta.ui.screens.terminal

import io.github.mangi.eta.ui.components.EtaListSkeleton
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaSymbols

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import io.github.mangi.eta.ui.components.LoadingLayout
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.terminal.LinuxDistribution
import io.github.mangi.eta.agent.terminal.LinuxEnvironmentPaths
import io.github.mangi.eta.agent.terminal.LinuxFileExplorer
import io.github.mangi.eta.agent.terminal.ShellProcessSupervisor
import io.github.mangi.eta.ui.components.EtaCard
import io.github.mangi.eta.ui.components.EtaMonospace
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceDefaults
import io.github.mangi.eta.ui.components.EtaPreferenceGroupItem
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Linux rootfs 只读文件浏览：目录列举与文件读取都经一次性 root Shell 完成，
 * 查看文件时进入屏内查看态，页面返回键先退回列表再退出页面。
 */
@Composable
internal fun LinuxFilesScreen(
    context: Context,
    distribution: String,
    onBack: () -> Unit,
    onOpenEnvironment: () -> Unit = {},
) {
    val appContext = context.applicationContext
    val linuxDistribution = remember(distribution) {
        LinuxDistribution.entries.firstOrNull { it.wireName == distribution }
    }
    val rootfsDir = remember(linuxDistribution) {
        linuxDistribution?.let { LinuxEnvironmentPaths.rootfsDir(appContext, it) }
    }
    val installed = rootfsDir != null && LinuxEnvironmentPaths.rootfsReady(rootfsDir.absolutePath)

    val shellSupervisor = remember { ShellProcessSupervisor() }
    DisposableEffect(Unit) {
        onDispose { shellSupervisor.beginClosing() }
    }

    var currentPath by remember { mutableStateOf("/") }
    var entries by remember { mutableStateOf<List<LinuxFileExplorer.Entry>?>(null) }
    var listError by remember { mutableStateOf<Int?>(null) }
    var openFilePath by remember { mutableStateOf<String?>(null) }
    var fileResult by remember { mutableStateOf<LinuxFileExplorer.ReadResult?>(null) }

    LaunchedEffect(currentPath, linuxDistribution) {
        val dir = rootfsDir ?: return@LaunchedEffect
        if (!installed) return@LaunchedEffect
        entries = null
        listError = null
        val result = withContext(Dispatchers.IO) {
            LinuxFileExplorer.list(shellSupervisor, dir, currentPath)
        }
        when (result) {
            is LinuxFileExplorer.ListResult.Success -> entries = result.entries
            LinuxFileExplorer.ListResult.NotDirectory ->
                listError = R.string.linux_files_error_not_directory
            LinuxFileExplorer.ListResult.Unreadable,
            LinuxFileExplorer.ListResult.CommandFailed,
            LinuxFileExplorer.ListResult.NotInstalled ->
                listError = R.string.linux_files_error_unreadable
        }
    }

    LaunchedEffect(openFilePath) {
        val path = openFilePath ?: return@LaunchedEffect
        val dir = rootfsDir ?: return@LaunchedEffect
        fileResult = null
        fileResult = withContext(Dispatchers.IO) {
            LinuxFileExplorer.readText(shellSupervisor, dir, path)
        }
    }

    fun closeFile() {
        openFilePath = null
        fileResult = null
    }

    // 查看文件时系统返回键先退回列表，再退出页面。
    val viewerBackState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = viewerBackState,
        isBackEnabled = openFilePath != null,
        onBackCompleted = { closeFile() },
    )

    MiuixScaffoldPage(
        title = stringResource(R.string.linux_files_title),
        onBack = { if (openFilePath != null) closeFile() else onBack() },
    ) {
        when {
            linuxDistribution == null -> {
                item(key = "invalid-distribution") {
                    ListEmptyState(title = stringResource(R.string.linux_files_invalid_distribution), icon = EtaSymbols.Error,
                        action = { EtaButton(stringResource(R.string.ui_linux_tool_environment_314d22), onOpenEnvironment) })
                }
            }
            !installed -> {
                item(key = "not-installed") {
                    // 空状态的按钮要能解决问题：去装环境，而不是「返回」。
                    ListEmptyState(title = stringResource(R.string.linux_files_not_installed), icon = EtaSymbols.Terminal,
                        action = { EtaButton(stringResource(R.string.linux_install_base), onOpenEnvironment) })
                }
            }
            openFilePath != null -> {
                item(key = "viewer-path") {
                    PathBar(openFilePath.orEmpty())
                }
                when (val result = fileResult) {
                    is LinuxFileExplorer.ReadResult.Text -> {
                        if (result.truncated) {
                            item(key = "viewer-truncated") {
                                HintText(stringResource(R.string.linux_files_truncated_hint))
                            }
                        }
                        item(key = "viewer-content") {
                            EtaCard(
                                modifier = Modifier
                                    .padding(horizontal = EtaPreferenceDefaults.SidePadding)
                                    .padding(bottom = EtaPreferenceDefaults.GroupSpacing),
                                insideMargin = PaddingValues(16.dp),
                            ) {
                                SelectionContainer {
                                    Text(
                                        text = result.content,
                                        style = MiuixTheme.textStyles.footnote1
                                            .copy(fontFamily = EtaMonospace),
                                    )
                                }
                            }
                        }
                    }
                    LinuxFileExplorer.ReadResult.Binary -> {
                        item(key = "viewer-binary") {
                            StateMessage(stringResource(R.string.linux_files_binary_hint), EtaSymbols.Draft, ::closeFile)
                        }
                    }
                    LinuxFileExplorer.ReadResult.NotFile -> {
                        item(key = "viewer-not-file") {
                            StateMessage(stringResource(R.string.linux_files_error_not_file), EtaSymbols.Error, ::closeFile)
                        }
                    }
                    LinuxFileExplorer.ReadResult.Unreadable,
                    LinuxFileExplorer.ReadResult.CommandFailed,
                    LinuxFileExplorer.ReadResult.NotInstalled -> {
                        item(key = "viewer-error") {
                            StateMessage(stringResource(R.string.linux_files_error_unreadable), EtaSymbols.Error, ::closeFile)
                        }
                    }
                    null -> item(key = "viewer-loading") { LoadingRow() }
                }
            }
            else -> {
                item(key = "path-bar") {
                    PathBar(currentPath)
                }
                val currentEntries = entries
                val hasParent = currentPath != "/"
                if (hasParent) {
                    item(key = "..") {
                        FileRow(
                            name = "../",
                            isDir = true,
                            summary = null,
                            isFirst = true,
                            isLast = currentEntries.isNullOrEmpty() || listError != null,
                            onClick = {
                                currentPath = currentPath.trimEnd('/')
                                    .substringBeforeLast('/')
                                    .ifBlank { "/" }
                            },
                        )
                    }
                }
                when {
                    listError != null -> {
                        item(key = "list-error") {
                            StateMessage(stringResource(listError ?: R.string.linux_files_error_unreadable), EtaSymbols.Error, { if (currentPath == "/") onBack() else currentPath = currentPath.substringBeforeLast('/').ifEmpty { "/" } })
                        }
                    }
                    currentEntries == null -> {
                        item(key = "list-loading") { LoadingRow() }
                    }
                    currentEntries.isEmpty() -> {
                        item(key = "list-empty") {
                            StateMessage(stringResource(R.string.linux_files_empty), EtaSymbols.FolderOpen, { if (currentPath == "/") onBack() else currentPath = currentPath.substringBeforeLast('/').ifEmpty { "/" } })
                        }
                    }
                    else -> {
                        itemsIndexed(currentEntries, key = { _, entry -> entry.name }) { index, entry ->
                            FileRow(
                                name = entry.name,
                                isDir = entry.isDir,
                                isFirst = index == 0 && !hasParent,
                                isLast = index == currentEntries.lastIndex,
                                summary = if (entry.isDir) {
                                    null
                                } else {
                                    Formatter.formatShortFileSize(appContext, entry.sizeBytes)
                                },
                                onClick = {
                                    val target = currentPath.trimEnd('/') + "/" + entry.name
                                    if (entry.isDir) {
                                        currentPath = target
                                    } else {
                                        openFilePath = target
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 路径与提示文字和分组标题同一起点。 */
@Composable
private fun PathBar(path: String) {
    Text(
        text = path,
        style = MiuixTheme.textStyles.body2.copy(fontFamily = EtaMonospace),
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier
            .padding(horizontal = 32.dp)
            .padding(top = 4.dp, bottom = 8.dp),
    )
}

@Composable
private fun StateMessage(message: String, icon: ImageVector, onReturn: () -> Unit) {
    ListEmptyState(title = message, icon = icon, action = { EtaButton(stringResource(R.string.action_back), onReturn) })
}

@Composable
private fun LoadingRow() {
    EtaListSkeleton(LoadingLayout.Files)
}

@Composable
private fun HintText(message: String) {
    Text(
        text = message,
        style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier
            .padding(horizontal = 32.dp)
            .padding(bottom = 8.dp),
    )
}

@Composable
private fun FileRow(
    name: String,
    isDir: Boolean,
    summary: String?,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
) {
    EtaPreferenceGroupItem(isFirst = isFirst, isLast = isLast, hasLeading = true) {
        EtaPreference(
            startAction = {
                EtaPreferenceIcon(
                    icon = if (isDir) EtaSymbols.Folder else EtaSymbols.Draft,
                    tint = if (isDir) EtaPreferenceColors.Orange else MiuixTheme.colorScheme.onSurfaceVariantActions,
                )
            },
            onClick = onClick,
        ) {
            Text(name, style = MiuixTheme.textStyles.body1,
                maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            if (summary != null) Text(summary, style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
