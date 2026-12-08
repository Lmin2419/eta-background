package io.github.mangi.eta.ui.screens.tasks

import io.github.mangi.eta.ui.components.EtaSymbols

import io.github.mangi.eta.ui.components.coui.rememberEtaMenuAnchor
import io.github.mangi.eta.ui.components.coui.etaMenuAnchor
import androidx.compose.foundation.combinedClickable
import io.github.mangi.eta.ui.components.etaAnimateItem
import io.github.mangi.eta.ui.components.etaPageScroll
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import io.github.mangi.eta.ui.theme.EtaElevation
import io.github.mangi.eta.ui.theme.etaElevation
import androidx.compose.ui.Alignment
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.components.EtaIconButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.components.EtaButtonSize
import top.yukonga.miuix.kmp.basic.Icon
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.repository.CommonTask
import io.github.mangi.eta.data.repository.CommonTaskRepository
import io.github.mangi.eta.ui.CommonTaskShortcuts
import io.github.mangi.eta.ui.app.CommonTasksStore
import io.github.mangi.eta.ui.components.EtaCard
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaWindowDialog
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun CommonTasksScreen(store: CommonTasksStore, onBack: () -> Unit, onRun: (CommonTask) -> Unit, embedded: Boolean = false) {
    val context = LocalContext.current
    val resources = LocalResources.current
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var editRevision by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var instruction by rememberSaveable { mutableStateOf("") }
    var parameterized by rememberSaveable { mutableStateOf(false) }
    var menuId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    val editable = !store.busy && !store.loadFailed
    val listState = rememberLazyListState()
    val collapsed by remember { derivedStateOf {
        listState.isScrollInProgress || listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
    } }

    fun edit(task: CommonTask?, copy: Boolean = false) {
        editId = if (copy) null else task?.id
        editRevision = if (copy) null else task?.revision
        name = if (copy && task != null) resources.getString(R.string.common_tasks_copy_name, task.name)
            .take(CommonTaskRepository.MAX_NAME_LENGTH) else task?.name.orEmpty()
        instruction = task?.instruction.orEmpty()
        parameterized = task?.parameterized ?: false
        editorOpen = true
        menuId = null
    }

    LaunchedEffect(store.error) {
        if (store.error) {
            io.github.mangi.eta.ui.components.EtaToastCenter.show(context, if (store.conflict) R.string.common_tasks_conflict else R.string.common_tasks_save_failed,
                Toast.LENGTH_LONG)
            store.dismissError()
        }
    }

    val taskContent: LazyListScope.() -> Unit = {
        item(key = "description") {
            Text(stringResource(R.string.common_tasks_description),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                style = EtaTheme.type.subhead, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
        if (store.loadFailed) {
            item(key = "error") {
                ListEmptyState(title = stringResource(R.string.common_tasks_load_failed),
                    summary = stringResource(R.string.common_tasks_load_preserved), icon = EtaSymbols.Bookmark,
                    action = { EtaButton(stringResource(R.string.common_tasks_retry), store::refresh, enabled = !store.busy) })
            }
        } else if (store.tasks.isEmpty()) {
            item(key = "empty") {
                ListEmptyState(title = stringResource(if (store.busy) R.string.common_tasks_loading else R.string.common_tasks_empty),
                    summary = stringResource(R.string.common_tasks_empty_hint), icon = EtaSymbols.Bookmark,
                    action = { EtaButton(stringResource(R.string.common_tasks_create), { edit(null) }, enabled = editable) })
            }
        }
        items(store.tasks, key = { it.id }) { task ->
            // 2026120401：和设置行同一套字号（名字 16 Medium、指令 13），运行和更多放在右边，一张卡一行，不再像大标题。
            val menuAnchor = rememberEtaMenuAnchor()
            // 20 号方案 L2：点卡片改这条，长按卡片和「⋯」弹同一个菜单。
            EtaCard(modifier = etaAnimateItem().fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                .etaMenuAnchor(menuAnchor).clip(EtaTheme.shapes.radiusMd)
                .combinedClickable(enabled = editable, onClickLabel = stringResource(R.string.common_tasks_edit),
                    onLongClickLabel = stringResource(R.string.common_tasks_manage),
                    onLongClick = { menuAnchor.open { menuId = task.id } }) { edit(task) },
                insideMargin = PaddingValues(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(task.name, style = EtaTheme.type.rowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(task.instruction, style = EtaTheme.type.footnote,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    EtaButton(stringResource(R.string.common_tasks_run), { onRun(task) },
                        enabled = editable, kind = EtaButtonKind.Tonal, size = EtaButtonSize.Small)
                    EtaIconButton({ menuAnchor.open { menuId = task.id } }, enabled = editable) {
                        Icon(EtaSymbols.MoreHoriz, stringResource(R.string.common_tasks_manage))
                    }
                }
            }
            CommonTaskMenu(task, menuId == task.id, menuAnchor, onDismiss = { menuId = null },
                canCopy = store.tasks.size < CommonTaskRepository.MAX_TASKS,
                onEdit = { edit(task) }, onCopy = { edit(task, copy = true) },
                onPin = {
                    val accepted = runCatching { CommonTaskShortcuts.requestPin(context, task) }.getOrDefault(false)
                    io.github.mangi.eta.ui.components.EtaToastCenter.show(context, if (accepted) R.string.common_tasks_pin_requested else R.string.common_tasks_pin_unavailable,
                        Toast.LENGTH_LONG)
                },
                onDelete = { deleteId = task.id })
        }
        if (store.tasks.size >= CommonTaskRepository.MAX_TASKS) {
            item(key = "limit") {
                Text(stringResource(R.string.common_tasks_limit, CommonTaskRepository.MAX_TASKS),
                    modifier = Modifier.padding(20.dp), style = MiuixTheme.textStyles.footnote1)
            }
        }
    }

    val createButton: @Composable () -> Unit = {
        val createLabel = stringResource(R.string.common_tasks_create)
        Box(Modifier.fillMaxSize()) {
            val enabled = editable && store.tasks.size < CommonTaskRepository.MAX_TASKS
            Row(Modifier.align(Alignment.BottomEnd).padding(16.dp)
                .etaElevation(EtaElevation.E2, EtaTheme.shapes.radiusFull)
                .clip(EtaTheme.shapes.radiusFull)
                .background(EtaTheme.colors.accent.copy(alpha = if (enabled) 1f else .38f))
                .clickable(enabled = enabled, role = Role.Button) { edit(null) }
                .semantics { contentDescription = createLabel }
                .heightIn(min = 52.dp).widthIn(min = 52.dp)
                .padding(horizontal = if (collapsed) 14.dp else 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                Icon(EtaSymbols.Add, null, Modifier.size(24.dp), tint = EtaTheme.colors.onAccent)
                if (!collapsed) Text(createLabel, style = EtaTheme.type.rowTitle, color = EtaTheme.colors.onAccent)
            }
        }
    }
    if (embedded) Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().etaPageScroll(), state = listState, contentPadding = PaddingValues(bottom = 96.dp), content = taskContent)
        createButton()
    } else MiuixScaffoldPage(title = stringResource(R.string.common_tasks_title), onBack = onBack, listState = listState,
        overlay = createButton, content = { taskContent(); item { Spacer(Modifier.height(96.dp)) } })

    if (editorOpen) {
        EtaSheet(show = true, title = stringResource(if (editId == null) R.string.common_tasks_create else R.string.common_tasks_edit),
            onDismissRequest = { if (!store.busy) editorOpen = false }) {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextField(value = name, onValueChange = { if (it.length <= CommonTaskRepository.MAX_NAME_LENGTH) name = it },
                    label = stringResource(R.string.common_tasks_name), singleLine = true, enabled = !store.busy,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Text, imeAction = androidx.compose.ui.text.input.ImeAction.Done))
                TextField(value = instruction,
                    onValueChange = { if (it.length <= CommonTaskRepository.MAX_INSTRUCTION_LENGTH) instruction = it },
                    label = stringResource(R.string.common_tasks_instruction), minLines = 4, maxLines = 10,
                    enabled = !store.busy, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Text, imeAction = androidx.compose.ui.text.input.ImeAction.Default))
                io.github.mangi.eta.ui.components.EtaSwitchPreference(
                    title = stringResource(R.string.task_parameters),
                    summary = stringResource(R.string.task_parameters_hint),
                    checked = parameterized, onCheckedChange = { parameterized = it }, enabled = !store.busy,
                )
                Text(stringResource(R.string.common_tasks_input_limit, CommonTaskRepository.MAX_NAME_LENGTH,
                    CommonTaskRepository.MAX_INSTRUCTION_LENGTH), style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                MiuixDialogActions(confirmText = stringResource(R.string.common_tasks_save),
                    onCancel = { editorOpen = false }, cancelEnabled = !store.busy,
                    confirmEnabled = editable && name.isNotBlank() && instruction.isNotBlank(),
                    onConfirm = {
                        store.save(editId, name, instruction, editRevision, parameterized) { saved ->
                            editorOpen = false
                            // Shortcut metadata failures do not undo the saved task.
                            runCatching { CommonTaskShortcuts.update(context, saved) }
                        }
                    })
            }
        }
    }

    store.tasks.firstOrNull { it.id == deleteId }?.let { task ->
        EtaWindowDialog(show = true, title = stringResource(R.string.common_tasks_delete),
            summary = stringResource(R.string.common_tasks_delete_confirm, task.name),
            onDismissRequest = { if (!store.busy) deleteId = null }) {
            MiuixDialogActions(confirmText = stringResource(R.string.common_tasks_delete), destructive = true,
                onCancel = { deleteId = null }, cancelEnabled = !store.busy, confirmEnabled = editable,
                onConfirm = { store.delete(task.id, task.revision) { deleteId = null; runCatching { CommonTaskShortcuts.disable(context, task.id) } } })
        }
    }
}

/** 一条常用任务的菜单：长按卡片和「⋯」都弹这个（改、复制一份、放到桌面、删除）。 */
@Composable
private fun CommonTaskMenu(task: CommonTask, show: Boolean, anchor: io.github.mangi.eta.ui.components.coui.EtaMenuAnchor,
    onDismiss: () -> Unit, canCopy: Boolean, onEdit: () -> Unit, onCopy: () -> Unit, onPin: () -> Unit, onDelete: () -> Unit) {
    io.github.mangi.eta.ui.components.EtaContextMenu(show, onDismiss = onDismiss, couiAnchor = anchor, header = task.name) {
        io.github.mangi.eta.ui.components.EtaMenuItem(stringResource(R.string.common_tasks_edit), onEdit, icon = EtaSymbols.Edit)
        io.github.mangi.eta.ui.components.EtaMenuItem(stringResource(R.string.common_tasks_copy), onCopy, enabled = canCopy,
            icon = EtaSymbols.ContentCopy)
        io.github.mangi.eta.ui.components.EtaMenuItem(stringResource(R.string.common_tasks_pin), onPin, icon = EtaSymbols.AddToQueue)
        io.github.mangi.eta.ui.components.EtaMenuDivider()
        io.github.mangi.eta.ui.components.EtaMenuItem(stringResource(R.string.common_tasks_delete), onDelete, destructive = true,
            icon = EtaSymbols.Delete)
    }
}
