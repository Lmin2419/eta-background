package io.github.mangi.eta.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.coui.EtaMenuAnchor
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.glass.Delete
import top.yukonga.miuix.kmp.icon.glass.Edit
import top.yukonga.miuix.kmp.icon.glass.FolderOutline
import top.yukonga.miuix.kmp.icon.glass.MultiSelect
import top.yukonga.miuix.kmp.icon.glass.Pin
import top.yukonga.miuix.kmp.icon.glass.Share

/**
 * 一条对话的长按菜单（20 号方案 L2）：经典首页、「全部对话」和三套主题首页都弹这一个，从按住的位置展开。
 * 置顶 / 移到分组 / 改名 / 导出 / 多选（[onSelect] 为 null 的页面没有多选，不显示）/ 删除。
 * 点了哪一项都先关菜单再做事（菜单本身点完也会关）。
 */
@Composable
internal fun ConversationRowMenu(
    target: ConversationSummaryUi?,
    anchor: EtaMenuAnchor,
    onDismiss: () -> Unit,
    onPin: (ConversationSummaryUi) -> Unit,
    onMoveToGroup: (ConversationSummaryUi) -> Unit,
    onRename: (ConversationSummaryUi) -> Unit,
    onExport: (ConversationSummaryUi) -> Unit,
    onSelect: ((ConversationSummaryUi) -> Unit)?,
    onDelete: (ConversationSummaryUi) -> Unit,
) {
    EtaContextMenu(target != null, onDismiss = onDismiss, couiAnchor = anchor,
        header = target?.title?.takeIf { it.isNotBlank() }) {
        val item = target ?: return@EtaContextMenu
        fun run(action: (ConversationSummaryUi) -> Unit) { onDismiss(); action(item) }
        EtaMenuItem(stringResource(if (item.isPinned) R.string.eta_unpin else R.string.eta_pin), icon = MiuixIcons.Glass.Pin,
            enabled = item.archivedAt == null, onClick = { run(onPin) })
        EtaMenuItem(stringResource(R.string.eta_move_to_group), icon = MiuixIcons.Glass.FolderOutline, onClick = { run(onMoveToGroup) })
        EtaMenuItem(stringResource(R.string.action_rename), icon = MiuixIcons.Glass.Edit, onClick = { run(onRename) })
        EtaMenuItem(stringResource(R.string.action_export), icon = MiuixIcons.Glass.Share, onClick = { run(onExport) })
        if (onSelect != null) EtaMenuItem(stringResource(R.string.conversation_select_multiple), icon = MiuixIcons.Glass.MultiSelect,
            onClick = { run(onSelect) })
        EtaMenuDivider()
        EtaMenuItem(stringResource(R.string.action_delete), icon = MiuixIcons.Glass.Delete, destructive = true, onClick = { run(onDelete) })
    }
}
