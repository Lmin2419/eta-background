package io.github.mangi.eta.ui.app.hub

import io.github.mangi.eta.ui.components.EtaDropdownPreference
import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.theme.EtaShapes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.coui.EtaCouiDialog
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/** 设置里「底部导航」一行的说明：后三格的名字，都不显示时说明只剩「对话」。 */
@Composable
internal fun hubBarSummary(slots: List<HubTab?>): String {
    val names = slots.filterNotNull().map { hubTabLabel(it) }
    return if (names.isEmpty()) stringResource(R.string.hub_bar_only_fixed) else names.joinToString(" · ")
}

/**
 * 「底部导航」设置：上面实时预览，下面三格各选一项（或不显示）。30 号起第一格固定「对话」，后三格默认「项目 · 电脑 · 任务」。
 * 「完成」保存 [onSave] 选好的三格；「恢复默认」传 null；点框外不保存。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HubBarEditorDialog(
    show: Boolean,
    slots: List<HubTab?>,
    onSave: (List<HubTab?>?) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember(show, slots) { mutableStateOf(slots) }
    EtaSheet(
        show = show,
        title = stringResource(R.string.hub_bar_title),
        summary = stringResource(R.string.hub_bar_summary),
        onDismissRequest = onDismiss,
        closeText = stringResource(R.string.action_close), scrollContent = true
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BarPreview(HubBar.tabs(draft), draft)
            // 每格一行，点开弹出菜单选页面（iOS 表单里的弹出式选择），不再用一排胶囊。
            val options = HubBar.choices + listOf<HubTab?>(null)
            val labels = options.map { choice -> choice?.let { hubTabLabel(it) } ?: stringResource(R.string.hub_bar_none) }
            for (index in 0 until HubBar.SLOTS) {
                EtaDropdownPreference(
                    title = stringResource(R.string.hub_bar_slot, index + 2),
                    items = labels.map { top.yukonga.miuix.kmp.basic.DropdownItem(text = it) },
                    selectedIndex = options.indexOf(draft[index]).coerceAtLeast(0),
                    useWindow = false,
                ) { picked -> if (picked in options.indices) draft = HubBar.pick(draft, index, options[picked]) }
            }
        }
        MiuixDialogActions(
            confirmText = stringResource(R.string.action_done),
            cancelText = stringResource(R.string.hub_bar_reset),
            onCancel = { onSave(null) },
            onConfirm = { onSave(draft) },
        )
    }
}

@Composable
private fun BarPreview(tabs: List<HubTab>, slots: List<HubTab?>) {
    Row(
        Modifier.fillMaxWidth().clip(EtaShapes.radiusLg).background(EtaTheme.colors.surfaceSunken).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tabs.forEach { tab ->
            val custom = tab in slots
            val color = if (custom) EtaTheme.colors.textPrimary else EtaTheme.colors.textSecondary
            Column(
                Modifier.weight(1f).clip(EtaShapes.radiusMd)
                    .then(if (custom) Modifier.background(EtaTheme.colors.canvas) else Modifier)
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(hubTabIcon(tab), null, Modifier.size(20.dp), tint = color)
                Text(hubTabLabel(tab), style = EtaTheme.type.caption, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * 放进底部导航的整页（终端这类原本靠外壳给顶栏的页面）：页面标题 + 内容，底部给浮动导航让出位置，
 * 打字时（导航让开）不再留空。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HubTitledPage(title: String, content: @Composable () -> Unit) {
    val reserve = LocalHubTabPage.current?.bottomInset ?: 0.dp
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottom = if (WindowInsets.isImeVisible) 0.dp else reserve + nav
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(bottom = bottom)) {
        Text(title, Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp)
            .semantics { heading() },
            style = EtaTheme.type.largeTitle, color = EtaTheme.colors.textPrimary)
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
    }
}
