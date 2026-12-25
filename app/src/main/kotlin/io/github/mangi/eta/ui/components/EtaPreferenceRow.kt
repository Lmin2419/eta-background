package io.github.mangi.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Constraints
import top.yukonga.miuix.kmp.basic.BasicComponentColors
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun EtaArrowPreference(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    startAction: (@Composable () -> Unit)? = null,
    endActions: @Composable RowScope.() -> Unit = {},
    bottomAction: (@Composable () -> Unit)? = null,
    titleColor: BasicComponentColors = BasicComponentDefaults.titleColor(),
    enabled: Boolean = true,
    holdDownState: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    EtaPreference(
        title = title, summary = summary, modifier = modifier,
        startAction = startAction, bottomAction = bottomAction,
        titleColor = titleColor, enabled = enabled,
        holdDownState = holdDownState, onClick = onClick,
        endActions = {
            Row(Modifier.weight(1f, fill = false), content = endActions)
            Spacer(Modifier.width(8.dp))
            val direction = LocalLayoutDirection.current
            Icon(
                imageVector = EtaSymbols.ChevronRight,
                contentDescription = null,
                modifier = Modifier.preferenceTrailingGlyph().graphicsLayer {
                    scaleX = if (direction == LayoutDirection.Rtl) -1f else 1f
                },
                tint = if (enabled) EtaTheme.colors.textTertiary
                    else MiuixTheme.colorScheme.disabledOnSurface,
            )
        },
    )
}

@Composable
internal fun EtaPreference(
    title: String? = null,
    modifier: Modifier = Modifier,
    summary: String? = null,
    startAction: (@Composable () -> Unit)? = null,
    endActions: (@Composable RowScope.() -> Unit)? = null,
    bottomAction: (@Composable () -> Unit)? = null,
    titleColor: BasicComponentColors = BasicComponentDefaults.titleColor(),
    summaryColor: BasicComponentColors = BasicComponentDefaults.summaryColor(),
    enabled: Boolean = true,
    holdDownState: Boolean = false,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    role: Role? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    EtaPreferenceRow(
        title = title, summary = summary, modifier = modifier,
        startAction = startAction, endActions = endActions, bottomAction = bottomAction,
        titleColor = titleColor, summaryColor = summaryColor, titleContent = content,
        enabled = enabled, holdDownState = holdDownState,
        interaction = if (onClick != null) {
            Modifier.clickable(enabled = enabled, onClickLabel = onClickLabel, role = role, onClick = onClick)
        } else Modifier,
    )
}

@Composable
internal fun EtaPreferenceRow(
    title: String?,
    modifier: Modifier = Modifier,
    interaction: Modifier = Modifier,
    startAction: (@Composable () -> Unit)? = null,
    summary: String? = null,
    enabled: Boolean = true,
    holdDownState: Boolean = false,
    titleColor: BasicComponentColors = BasicComponentDefaults.titleColor(),
    summaryColor: BasicComponentColors = BasicComponentDefaults.summaryColor(),
    bottomAction: (@Composable () -> Unit)? = null,
    titleContent: (@Composable ColumnScope.() -> Unit)? = null,
    titleValue: (@Composable () -> Unit)? = null,
    endActions: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = MiuixTheme.colorScheme
    // Only the accessibility-sized dropdown value uses this stacked structure.
    // Its arrow lives on the header; text beneath it can use the whole remaining row.
    val separateValue = titleValue != null && titleContent == null
    Column(
        modifier = modifier.fillMaxWidth()
            .background(if (holdDownState) EtaTheme.colors.pressed else Color.Transparent)
            .then(interaction),
    ) {
        Layout(
            modifier = Modifier.fillMaxWidth()
                .heightIn(min = EtaPreferenceDefaults.RowMinHeight)
                .padding(horizontal = EtaPreferenceDefaults.SidePadding, vertical = EtaPreferenceDefaults.RowVerticalPadding),
            content = {
                if (startAction != null) Box(contentAlignment = Alignment.Center) { startAction() }
                Column {
                    if (titleContent != null) {
                        titleContent()
                    } else {
                        if (title != null) Text(
                            text = title,
                            // 23 号第 19.1 节：列表行标题 17 常规字重（苹果设置页同款），不加粗。
                            style = if (separateValue) EtaTheme.type.rowTitle.copy(
                                lineBreak = androidx.compose.ui.text.style.LineBreak.Heading,
                            ) else EtaTheme.type.rowTitle,
                            color = if (enabled) titleColor.color else titleColor.disabledColor,
                        )
                        if (!separateValue) titleValue?.invoke()
                        if (!separateValue && summary != null) Text(
                            text = summary,
                            // 与 COUI 列表副标题一致：13sp，与标题间隔 2dp。
                            modifier = Modifier.padding(top = 2.dp),
                            style = EtaTheme.type.footnote,
                            color = if (enabled) summaryColor.color else summaryColor.disabledColor,
                        )
                    }
                }
                if (separateValue) Column(Modifier.fillMaxWidth()) {
                    titleValue?.invoke()
                    if (summary != null) Text(
                        text = summary,
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        style = EtaTheme.type.footnote,
                        color = if (enabled) summaryColor.color else summaryColor.disabledColor,
                    )
                }
                if (endActions != null) Row(verticalAlignment = Alignment.CenterVertically, content = endActions)
            },
        ) { measurables, constraints ->
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            var index = 0
            val leading = if (startAction != null) measurables[index++].measure(loose) else null
            val text = measurables[index++]
            val detail = if (separateValue) measurables[index++] else null
            val leadingCell = if (leading != null) maxOf(leading.width, EtaPreferenceDefaults.IconSize.roundToPx()) else 0
            val leadingWidth = leadingCell + if (leading != null) EtaPreferenceDefaults.IconTextGap.roundToPx() else 0
            val available = (constraints.maxWidth - leadingWidth).coerceAtLeast(0)
            val actionGap = if (endActions != null) 12.dp.roundToPx().coerceAtMost(available) else 0
            // 苹果设置页的右侧值：标题短时把剩下的宽度都给值，标题长时值最多占 45%，
            // 标题至少保住 55%。按 45% 一刀切时「前台操作和对话时」这种值会被省略。
            val shared = (available - actionGap).coerceAtLeast(0)
            val titleWant = if (endActions != null) text.maxIntrinsicWidth(Constraints.Infinity) else 0
            val titleKeep = minOf(titleWant, (shared * 0.55f).toInt())
            val actionWidth = maxOf((shared * 0.45f).toInt(), shared - titleKeep)
            val actions = if (endActions != null) measurables[index].measure(loose.copy(maxWidth = actionWidth)) else null
            val titleBlock = text.measure(loose.copy(maxWidth = (available - actionGap - (actions?.width ?: 0)).coerceAtLeast(0)))
            val headerHeight = maxOf(leading?.height ?: 0, titleBlock.height, actions?.height ?: 0)
            val details = detail?.measure(loose.copy(
                minWidth = available, maxWidth = available,
                maxHeight = if (constraints.hasBoundedHeight) (constraints.maxHeight - headerHeight).coerceAtLeast(0)
                    else Constraints.Infinity,
            ))
            val contentHeight = headerHeight + (details?.height ?: 0)
            val height = contentHeight.coerceIn(constraints.minHeight, constraints.maxHeight)
            layout(constraints.maxWidth, height) {
                if (details == null) {
                    // Keep ordinary row positions exactly, including pixel rounding.
                    leading?.placeRelative((leadingCell - leading.width) / 2, (height - leading.height) / 2)
                    titleBlock.placeRelative(leadingWidth, (height - titleBlock.height) / 2)
                    actions?.placeRelative(constraints.maxWidth - actions.width, (height - actions.height) / 2)
                } else {
                    // The stacked value does not push the header arrow/icon down into
                    // the middle of the separate detail text.
                    val top = ((height - contentHeight) / 2).coerceAtLeast(0)
                    leading?.placeRelative((leadingCell - leading.width) / 2, top + (headerHeight - leading.height) / 2)
                    titleBlock.placeRelative(leadingWidth, top + (headerHeight - titleBlock.height) / 2)
                    actions?.placeRelative(constraints.maxWidth - actions.width, top + (headerHeight - actions.height) / 2)
                    details.placeRelative(leadingWidth, top + headerHeight)
                }
            }
        }
        bottomAction?.let { action ->
            // 行下的附加内容（「管理权限」等）和标题文字左对齐，不从卡片边起。
            Column(Modifier.fillMaxWidth().padding(start = EtaPreferenceDefaults.contentStart(startAction != null),
                end = EtaPreferenceDefaults.SidePadding).padding(bottom = 12.dp)) {
                action()
            }
        }
    }
}
