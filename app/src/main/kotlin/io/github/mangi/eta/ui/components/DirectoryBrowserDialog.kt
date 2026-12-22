package io.github.mangi.eta.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.terminal.TerminalDirectoryBrowser
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text

/** 目录浏览的快捷入口，例如工作区、共享文件夹或手机存储。 */
internal data class DirectoryShortcut(val label: String, val path: String)

/**
 * 应用内目录选择（28.13，取自上游 82d7e69b，换成我们的面板和行）：逐级进子目录，可直接输入路径跳过去，确认当前所在目录。
 * 目录怎么列由调用方给，好按目标环境（Linux 或 Android）解释路径；Linux rootfs 里的目录系统选择器看不到，只能这样选。
 */
@Composable
internal fun DirectoryBrowserDialog(
    show: Boolean,
    title: String,
    initialPath: String,
    shortcuts: List<DirectoryShortcut>,
    list: suspend (String) -> TerminalDirectoryBrowser.Listing,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    extraAction: (@Composable () -> Unit)? = null,
) {
    EtaSheet(show, title = title, onDismissRequest = onDismiss, scrollContent = true) {
        // 每次打开都从调用方给的位置重新开始，不沿用上次关掉时的位置。
        if (show) key(initialPath) { DirectoryBrowserBody(initialPath, shortcuts, list, onSelect, extraAction) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DirectoryBrowserBody(
    initialPath: String,
    shortcuts: List<DirectoryShortcut>,
    list: suspend (String) -> TerminalDirectoryBrowser.Listing,
    onSelect: (String) -> Unit,
    extraAction: (@Composable () -> Unit)?,
) {
    val start = remember(initialPath) { TerminalDirectoryBrowser.normalizeDirectory(initialPath) ?: "/" }
    var path by remember { mutableStateOf(start) }
    var typed by remember { mutableStateOf(start) }
    var listing by remember { mutableStateOf<TerminalDirectoryBrowser.Listing?>(null) }
    fun navigateTo(target: String) {
        val normalized = TerminalDirectoryBrowser.normalizeDirectory(target) ?: return
        path = normalized
        typed = normalized
    }
    LaunchedEffect(path) {
        listing = null
        listing = list(path)
    }
    val colors = EtaTheme.colors
    val current = listing
    Column(Modifier.fillMaxWidth()) {
        EtaPreferenceGroup(Modifier.padding(bottom = 8.dp)) {
            EtaFormField(typed, { typed = it }, label = stringResource(R.string.shared_folders_path_label),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                trailingIcon = {
                    EtaIconButton(onClick = { navigateTo(typed) }) {
                        Icon(EtaSymbols.ArrowForward, stringResource(R.string.shared_folders_path_label))
                    }
                },
                modifier = Modifier.padding(horizontal = 16.dp))
        }
        if (shortcuts.isNotEmpty() || extraAction != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp)) {
                shortcuts.forEach { shortcut ->
                    EtaButton(shortcut.label, { navigateTo(shortcut.path) }, minHeight = 44.dp, size = EtaButtonSize.Small,
                        kind = if (path == shortcut.path) EtaButtonKind.Primary else EtaButtonKind.Tonal)
                }
                extraAction?.invoke()
            }
        }
        if (current is TerminalDirectoryBrowser.Listing.Failure) {
            Text(stringResource(current.reason.messageRes()), style = EtaTheme.type.footnote, color = colors.dangerText,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        }
        EtaPreferenceGroup(Modifier.padding(bottom = 12.dp)) {
            TerminalDirectoryBrowser.parentOf(path)?.let { parent ->
                EtaArrowPreference("../", startAction = { FolderIcon() }, onClick = { navigateTo(parent) })
            }
            when (current) {
                null -> Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                    InfiniteProgressIndicator(size = 20.dp)
                }
                is TerminalDirectoryBrowser.Listing.Failure -> Unit
                is TerminalDirectoryBrowser.Listing.Success -> if (current.directories.isEmpty()) {
                    Text(stringResource(R.string.shared_folders_picker_no_subfolders), style = EtaTheme.type.footnote,
                        color = colors.textSecondary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp))
                } else {
                    current.directories.forEach { name ->
                        EtaArrowPreference(name, startAction = { FolderIcon() },
                            onClick = { navigateTo(path.trimEnd('/') + "/" + name) })
                    }
                }
            }
        }
        EtaButton(stringResource(R.string.directory_browser_select), { onSelect(path) },
            enabled = current is TerminalDirectoryBrowser.Listing.Success, kind = EtaButtonKind.Primary,
            modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun FolderIcon() {
    Icon(EtaSymbols.Folder, null, Modifier.size(22.dp), tint = EtaTheme.colors.textSecondary)
}

private fun TerminalDirectoryBrowser.Reason.messageRes(): Int = when (this) {
    TerminalDirectoryBrowser.Reason.LINUX_NOT_READY -> R.string.directory_browser_linux_not_ready
    TerminalDirectoryBrowser.Reason.ROOT_REQUIRED -> R.string.directory_browser_root_required
    TerminalDirectoryBrowser.Reason.UNREADABLE -> R.string.shared_folders_browse_unavailable
}
