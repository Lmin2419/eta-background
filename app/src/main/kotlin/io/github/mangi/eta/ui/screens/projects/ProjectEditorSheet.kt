package io.github.mangi.eta.ui.screens.projects

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.terminal.SharedFolderMount
import io.github.mangi.eta.agent.terminal.SharedFolderMounts
import io.github.mangi.eta.agent.terminal.TerminalDirectoryBrowser
import io.github.mangi.eta.agent.terminal.TerminalEnvironment
import io.github.mangi.eta.agent.terminal.TerminalExecutionContext
import io.github.mangi.eta.agent.terminal.TerminalRuntime
import io.github.mangi.eta.agent.terminal.androidPathOf
import io.github.mangi.eta.agent.terminal.isLinux
import io.github.mangi.eta.agent.terminal.isLinuxPrivatePath
import io.github.mangi.eta.agent.terminal.linuxPathOf
import io.github.mangi.eta.data.model.Project
import io.github.mangi.eta.data.model.ProjectWorkingDirKind
import io.github.mangi.eta.data.repository.ProjectRepository
import io.github.mangi.eta.ui.components.DirectoryBrowserDialog
import io.github.mangi.eta.ui.components.DirectoryShortcut
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.components.EtaButtonSize
import io.github.mangi.eta.ui.components.EtaFormField
import io.github.mangi.eta.ui.components.EtaIconButton
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaSegmented
import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/**
 * 项目设置（28.13，取自上游 c092c8f0、82d7e69b 的项目编辑面板与工作目录区，换成我们的组件）。
 * 我们的项目就是分组：这里改的是分组名、绑定的工作目录和项目说明。
 *
 * 工作目录三选一：不绑定、Linux 目录（不存在时保存时建出来）、Android 目录（选已有的文件夹）。
 * 旧版本建的「工作区相对路径」项目打开时按 Linux 目录显示，保存后改存绝对路径。
 *
 * [onSave] 返回出错文案（名称重复、路径不对）时面板不关，把错误写在底下；返回 null 表示已保存。
 */
@Composable
internal fun ProjectEditorSheet(
    show: Boolean,
    editingProject: Project?,
    onDismiss: () -> Unit,
    onSave: (project: Project, createDir: Boolean) -> String?,
) {
    EtaSheet(
        show = show,
        title = stringResource(if (editingProject == null) R.string.project_create else R.string.project_edit),
        onDismissRequest = onDismiss,
        scrollContent = true,
    ) {
        if (show) key(editingProject?.id) { ProjectEditorForm(editingProject, onSave) }
    }
}

private val KindOrder = listOf(ProjectWorkingDirKind.NONE, ProjectWorkingDirKind.LINUX, ProjectWorkingDirKind.ANDROID)

@Composable
private fun ProjectEditorForm(editingProject: Project?, onSave: (Project, Boolean) -> String?) {
    val context = LocalContext.current
    val colors = EtaTheme.colors
    var executionContext by remember { mutableStateOf(TerminalExecutionContext.capture(context)) }
    val browser = remember(executionContext) { TerminalDirectoryBrowser(executionContext) }
    DisposableEffect(browser) { onDispose { browser.close() } }

    var name by remember { mutableStateOf(editingProject?.name.orEmpty()) }
    var kind by remember {
        mutableStateOf(when (editingProject?.workingDirKind) {
            ProjectWorkingDirKind.WORKSPACE, ProjectWorkingDirKind.LINUX -> ProjectWorkingDirKind.LINUX
            ProjectWorkingDirKind.ANDROID -> ProjectWorkingDirKind.ANDROID
            else -> ProjectWorkingDirKind.NONE
        })
    }
    var linuxPath by remember { mutableStateOf(editingProject?.let(ProjectRepository::linuxPathOf).orEmpty()) }
    var androidPath by remember {
        mutableStateOf(editingProject?.workingDirPath.takeIf { editingProject?.workingDirKind == ProjectWorkingDirKind.ANDROID }.orEmpty())
    }
    var instructions by remember { mutableStateOf(editingProject?.instructions.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    var mountError by remember { mutableStateOf<String?>(null) }
    var browsing by remember { mutableStateOf<TerminalEnvironment?>(null) }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(::treeUriToLocalPath)?.let { androidPath = it; error = null; mountError = null }
    }
    fun chooseKind(next: ProjectWorkingDirKind) {
        kind = next
        error = null
        // 第一次选 Linux 时按项目名给一个 /workspace 下的目录，省得从头敲。
        if (next == ProjectWorkingDirKind.LINUX && linuxPath.isBlank()) {
            linuxPath = "${TerminalRuntime.LINUX_WORKSPACE_PATH}/${ProjectRepository.suggestWorkspaceSlug(name)}"
        }
    }
    val save = {
        val path = when (kind) {
            ProjectWorkingDirKind.LINUX -> linuxPath.trim()
            ProjectWorkingDirKind.ANDROID -> androidPath.trim()
            else -> ""
        }
        val draft = (editingProject ?: Project(id = "", name = "")).copy(
            name = name, instructions = instructions,
            workingDirKind = if (path.isEmpty()) ProjectWorkingDirKind.NONE else kind, workingDirPath = path.ifEmpty { null },
        )
        error = onSave(draft, kind == ProjectWorkingDirKind.LINUX)
    }

    Column(Modifier.fillMaxWidth()) {
        EtaPreferenceGroup(Modifier.padding(bottom = 16.dp)) {
            EtaFormField(name, { name = it.take(ProjectRepository.MAX_NAME_LENGTH); error = null },
                label = stringResource(R.string.project_name_label), placeholder = stringResource(R.string.project_name_placeholder),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                modifier = Modifier.padding(horizontal = 16.dp))
        }
        Hint(stringResource(R.string.project_working_dir_label), colors.textSecondary, Modifier.padding(start = 16.dp, bottom = 6.dp))
        EtaSegmented(
            items = listOf(stringResource(R.string.project_working_dir_none_short),
                stringResource(R.string.project_working_dir_linux), stringResource(R.string.project_working_dir_android)),
            selectedIndex = KindOrder.indexOf(kind).coerceAtLeast(0),
            onSelectedIndexChange = { chooseKind(KindOrder[it]) },
            modifier = Modifier.fillMaxWidth(),
        )
        Hint(stringResource(if (kind == ProjectWorkingDirKind.NONE) R.string.project_working_dir_none_hint else R.string.project_working_dir_hint),
            colors.textSecondary, Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp))
        when (kind) {
            ProjectWorkingDirKind.LINUX -> {
                PathField(linuxPath, { linuxPath = it; error = null }, stringResource(R.string.project_working_dir_linux),
                    stringResource(R.string.project_working_dir_linux_placeholder), stringResource(R.string.project_working_dir_browse_linux),
                    onBrowse = { browsing = executionContext.linuxEnvironment })
                val normalized = ProjectRepository.normalizeLinuxPath(linuxPath)
                val mapped = normalized?.let(executionContext::androidPathOf)
                when {
                    normalized == null -> Unit
                    executionContext.isLinuxPrivatePath(normalized) -> Hint(stringResource(R.string.project_working_dir_linux_only))
                    mapped != null -> Hint(stringResource(R.string.project_working_dir_android_preview, mapped), colors.accent)
                }
                Hint(stringResource(R.string.project_working_dir_create_hint))
                if (!executionContext.linuxReady) Hint(stringResource(R.string.project_working_dir_linux_not_ready), colors.tileOrange)
            }
            ProjectWorkingDirKind.ANDROID -> {
                PathField(androidPath, { androidPath = it; error = null; mountError = null }, stringResource(R.string.project_working_dir_android),
                    stringResource(R.string.project_working_dir_android_placeholder), stringResource(R.string.project_working_dir_browse_android),
                    onBrowse = { browsing = TerminalEnvironment.ANDROID })
                val raw = androidPath.trim()
                val normalized = SharedFolderMounts.normalizeSourcePath(raw)
                val mapped = normalized?.let(executionContext::linuxPathOf)
                when {
                    raw.isEmpty() -> Hint(stringResource(R.string.project_working_dir_android_example))
                    mapped != null -> Hint(stringResource(R.string.project_working_dir_linux_preview, mapped), colors.accent)
                    normalized != null -> {
                        // Linux 里看不到这个目录：可以顺手加成共享文件夹（要 Root 或所有文件访问权限）。
                        Hint(stringResource(R.string.project_working_dir_not_in_linux))
                        if (TerminalRuntime.rootAvailable || Environment.isExternalStorageManager()) {
                            EtaButton(stringResource(R.string.project_working_dir_add_mount), {
                                mountError = addSharedFolder(context, normalized)
                                if (mountError == null) executionContext = TerminalExecutionContext.capture(context)
                            }, minHeight = 44.dp, size = EtaButtonSize.Small, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                        } else {
                            Hint(stringResource(R.string.project_working_dir_mount_permission_hint))
                        }
                    }
                }
                mountError?.let { Hint(it, colors.dangerText) }
            }
            else -> Unit
        }
        EtaPreferenceGroup(Modifier.padding(top = 16.dp, bottom = 6.dp)) {
            EtaFormField(instructions, { instructions = it.take(ProjectRepository.MAX_INSTRUCTIONS_LENGTH) },
                label = stringResource(R.string.project_instructions_label),
                placeholder = stringResource(R.string.project_instructions_placeholder),
                singleLine = false, maxLines = 8,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.padding(horizontal = 16.dp))
        }
        Hint(stringResource(R.string.project_instructions_hint))
        error?.let { Hint(it, colors.dangerText, Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        EtaButton(stringResource(if (editingProject == null) R.string.project_create_confirm else R.string.action_save), save,
            enabled = name.isNotBlank(), kind = EtaButtonKind.Primary, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
    }

    val browsingEnvironment = browsing
    val linuxBrowsing = browsingEnvironment?.isLinux == true
    val androidIdentity = executionContext.identityFor(TerminalEnvironment.ANDROID, TerminalRuntime.rootAvailable)
    DirectoryBrowserDialog(
        show = browsingEnvironment != null,
        title = stringResource(if (linuxBrowsing) R.string.project_working_dir_browse_linux else R.string.project_working_dir_browse_android),
        initialPath = if (linuxBrowsing) {
            ProjectRepository.normalizeLinuxPath(linuxPath) ?: TerminalRuntime.LINUX_WORKSPACE_PATH
        } else {
            SharedFolderMounts.normalizeSourcePath(androidPath) ?: executionContext.androidWorkspaceFor(androidIdentity)
        },
        shortcuts = if (linuxBrowsing) linuxShortcuts(executionContext) else androidShortcuts(executionContext, androidIdentity),
        list = { path -> withContext(Dispatchers.IO) { browser.list(browsingEnvironment ?: TerminalEnvironment.ANDROID, path) } },
        onDismiss = { browsing = null },
        onSelect = { path ->
            if (linuxBrowsing) linuxPath = path else androidPath = path
            browsing = null; mountError = null; error = null
        },
        extraAction = if (linuxBrowsing) null else ({
            // Android 目录也可以交给系统选择器选（外置存储里的目录）。
            EtaButton(stringResource(R.string.directory_shortcut_system_picker), { browsing = null; pickFolder.launch(null) },
                minHeight = 44.dp, size = EtaButtonSize.Small, kind = EtaButtonKind.Tonal)
        }),
    )
}

@Composable
private fun PathField(value: String, onValueChange: (String) -> Unit, label: String, placeholder: String,
    browseDescription: String, onBrowse: () -> Unit) {
    EtaPreferenceGroup(Modifier.padding(bottom = 6.dp)) {
        EtaFormField(value, onValueChange, label = label, placeholder = placeholder,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            trailingIcon = { EtaIconButton(onClick = onBrowse) { Icon(EtaSymbols.FolderOpen, browseDescription) } },
            modifier = Modifier.padding(horizontal = 16.dp))
    }
}

@Composable
private fun Hint(text: String, color: Color = EtaTheme.colors.textSecondary,
    modifier: Modifier = Modifier.padding(horizontal = 16.dp, vertical = 3.dp)) {
    Text(text, style = EtaTheme.type.footnote, color = color, modifier = modifier)
}

private const val SHARED_STORAGE = "/storage/emulated/0"
private const val LINUX_HOME = "/root"

@Composable
private fun linuxShortcuts(executionContext: TerminalExecutionContext): List<DirectoryShortcut> = buildList {
    add(DirectoryShortcut(stringResource(R.string.directory_shortcut_workspace), executionContext.linuxWorkspacePath))
    add(DirectoryShortcut(stringResource(R.string.directory_shortcut_home), LINUX_HOME))
    executionContext.sharedMounts.forEach { mount -> add(DirectoryShortcut(mount.name, "${SharedFolderMounts.LINUX_MOUNTS_ROOT}/${mount.name}")) }
    executionContext.linuxPathOf(SHARED_STORAGE)?.let { add(DirectoryShortcut(stringResource(R.string.directory_shortcut_storage), it)) }
    add(DirectoryShortcut(stringResource(R.string.directory_shortcut_root), "/"))
}

@Composable
private fun androidShortcuts(executionContext: TerminalExecutionContext, identity: String): List<DirectoryShortcut> = buildList {
    add(DirectoryShortcut(stringResource(R.string.directory_shortcut_workspace), executionContext.androidWorkspaceFor(identity)))
    add(DirectoryShortcut(stringResource(R.string.directory_shortcut_storage), SHARED_STORAGE))
    executionContext.sharedMounts.forEach { mount -> add(DirectoryShortcut(mount.name, mount.sourcePath)) }
}

/** 把 Android 目录加成共享文件夹，让 Linux 也能看到。返回失败原因文案，成功返回 null。 */
private fun addSharedFolder(context: Context, androidPath: String): String? {
    val existing = SharedFolderMounts.current()
    val error = SharedFolderMounts.validateSource(androidPath, existing, SharedFolderMounts.environmentForbiddenRoots(context.applicationContext))
    val message = when {
        error == SharedFolderMounts.SourceError.FORBIDDEN_ROOT -> R.string.shared_folders_error_path_forbidden
        error == SharedFolderMounts.SourceError.DUPLICATE -> R.string.shared_folders_error_path_duplicate
        error != null -> R.string.shared_folders_error_path_invalid
        existing.size >= SharedFolderMounts.MAX_MOUNTS -> return context.getString(R.string.shared_folders_error_limit, SharedFolderMounts.MAX_MOUNTS)
        else -> null
    }
    if (message != null) return context.getString(message)
    val mount = SharedFolderMount(name = SharedFolderMounts.uniqueName(androidPath, existing), sourcePath = androidPath)
    return if (SharedFolderMounts.save(existing + mount)) null else context.getString(R.string.shared_folders_error_save)
}

/** 系统文件夹选择器给的树形 URI 换成本地路径；只认外置存储（primary 与 SD 卡卷号）。 */
internal fun treeUriToLocalPath(uri: Uri): String? {
    if (uri.authority != "com.android.externalstorage.documents") return null
    val docId = try { DocumentsContract.getTreeDocumentId(uri) } catch (_: IllegalArgumentException) { return null }
    val volume = docId.substringBefore(':')
    val relative = docId.substringAfter(':', "").trim('/')
    val root = if (volume.equals("primary", ignoreCase = true)) "/storage/emulated/0" else "/storage/$volume"
    return if (relative.isEmpty()) root else "$root/$relative"
}
