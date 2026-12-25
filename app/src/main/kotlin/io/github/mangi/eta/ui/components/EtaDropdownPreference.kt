package io.github.mangi.eta.ui.components

import io.github.mangi.eta.ui.components.coui.rememberEtaMenuAnchor
import io.github.mangi.eta.ui.components.coui.etaMenuAnchor
import androidx.compose.foundation.clickable
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun EtaDropdownPreference(
    title: String,
    items: List<DropdownItem>,
    selectedIndex: Int,
    startAction: (@Composable () -> Unit)? = null,
    summary: String? = null,
    modifier: Modifier = Modifier,
    bottomAction: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    useWindow: Boolean = true,
    onMenuAnchor: ((androidx.compose.ui.geometry.Rect?) -> Unit)? = null,
    onSelectedIndexChange: (Int) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var holding by remember { mutableStateOf(false) }
    val available = enabled && items.isNotEmpty()
    LaunchedEffect(available) {
        if (!available) { expanded = false; holding = false }
    }
    val haptics = LocalHapticFeedback.current
    val color = if (available) EtaTheme.colors.textSecondary
        else MiuixTheme.colorScheme.disabledOnSurface
    val selectedValue = items.getOrNull(selectedIndex)?.text
    // 字号放大后不再把值塞进窄的右栏。允许自然换行，右边仅留展开箭头。
    val stackValue = LocalDensity.current.fontScale > 1.3f
    val valueBelow: (@Composable () -> Unit)? = if (stackValue && selectedValue != null) ({
        // Measure the actual line(s) at the full detail width; never size large text to an
        // approximate intrinsic glyph width or reserve the header arrow's column beside it.
        BasicText(selectedValue, Modifier.fillMaxWidth().padding(top = 2.dp),
            style = EtaTheme.type.subhead.copy(color = color), softWrap = true,
            maxLines = Int.MAX_VALUE, overflow = androidx.compose.ui.text.style.TextOverflow.Clip)
    }) else null
    // 与上游设置页一致：选项用 COUI 菜单从这一行展开，当前项打勾。
    val anchor = rememberEtaMenuAnchor()
    var bounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    val notifyAnchor by androidx.compose.runtime.rememberUpdatedState(onMenuAnchor)
    if (expanded && available && onMenuAnchor != null) androidx.compose.runtime.DisposableEffect(Unit) {
        notifyAnchor?.invoke(bounds)
        onDispose { notifyAnchor?.invoke(null) }
    }
    @Suppress("UNUSED_VARIABLE") val unusedWindowChoice = useWindow
    EtaPreferenceRow(
        title = title,
        // 副标题只是当前选中的值时不再显示：右边已经写着这个值，不重复。
        summary = summary?.takeUnless { it == selectedValue },
        titleValue = valueBelow,
        modifier = modifier
            .onGloballyPositioned { bounds = it.boundsInWindow() }
            .etaMenuAnchor(anchor),
        bottomAction = bottomAction,
        startAction = startAction,
        enabled = available,
        holdDownState = holding && available,
        interaction = Modifier.clickable(enabled = available, role = Role.DropdownList) {
            anchor.open {
                expanded = !expanded
                if (expanded) {
                    holding = true
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                }
            }
        },
    ) {
        if (!stackValue) selectedValue?.let { value ->
            Text(
                text = value,
                modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp),
                style = EtaTheme.type.subhead,
                color = color,
                textAlign = TextAlign.End,
                // 正常字号紧凑排列；大字号的完整值在标题下方。
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        Row {
            Icon(EtaSymbols.UnfoldMore, null, Modifier.preferenceTrailingGlyph(), tint = color)
        }
    }
    EtaContextMenu(
        show = expanded && available,
        anchor = bounds,
        onDismiss = { expanded = false; holding = false },
        alignEnd = true,
        couiAnchor = anchor,
    ) {
        items.forEachIndexed { index, item ->
            EtaMenuItem(
                text = item.text,
                selected = index == selectedIndex,
                summary = item.summary,
                onClick = {
                    expanded = false
                    holding = false
                    onSelectedIndexChange(index)
                    item.onClick?.invoke()
                },
            )
        }
    }
}

@Composable
internal fun EtaOverlayDropdownPreference(
    title: String,
    items: List<String>,
    selectedIndex: Int,
    summary: String? = null,
    startAction: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    onSelectedIndexChange: (Int) -> Unit,
) = EtaDropdownPreference(
    title = title, items = items.map { DropdownItem(text = it) }, selectedIndex = selectedIndex,
    summary = summary, startAction = startAction, enabled = enabled, useWindow = false,
    onSelectedIndexChange = onSelectedIndexChange,
)
