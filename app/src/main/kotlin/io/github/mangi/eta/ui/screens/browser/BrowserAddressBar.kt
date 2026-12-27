package io.github.mangi.eta.ui.screens.browser

import io.github.mangi.eta.ui.components.EtaContextMenu
import io.github.mangi.eta.ui.components.EtaMenuItem
import io.github.mangi.eta.ui.components.EtaSymbols

import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.components.coui.etaMenuAnchor

import io.github.mangi.eta.ui.components.EtaAnimatedVisibility as AnimatedVisibility
import io.github.mangi.eta.ui.components.EtaCrossfade as Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.browser.BrowserSessionSnapshot
import io.github.mangi.eta.agent.browser.BrowserViewportMode
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun BrowserAddressBar(
    snapshot: BrowserSessionSnapshot,
    address: TextFieldValue,
    onAddressChange: (TextFieldValue) -> Unit,
    focused: Boolean,
    onFocusChange: (Boolean) -> Unit,
    actionPending: Boolean,
    onExit: () -> Unit,
    onGo: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onRefreshOrStop: () -> Unit,
    onToggleViewportMode: () -> Unit,
    onOpenExternal: () -> Unit,
    onClosePage: () -> Unit,
    onClearData: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val addressLabel = stringResource(R.string.browser_search_or_address)
    val canRefresh = !focused && snapshot.available && (snapshot.isLoading || !actionPending)
    BrowserBarRow { compact ->
        AnimatedVisibility(
            visible = !focused,
            enter = fadeIn() + expandHorizontally(),
            exit = fadeOut() + shrinkHorizontally(),
        ) {
            Row {
                BrowserControlButton(
                    icon = EtaSymbols.ChevronLeft,
                    description = stringResource(if (snapshot.canGoBack) R.string.browser_back else R.string.action_back),
                    enabled = !snapshot.canGoBack || !actionPending,
                    onClick = if (snapshot.canGoBack) onBack else onExit,
                )
                if (!compact) BrowserControlButton(
                    icon = EtaSymbols.ArrowForward,
                    description = stringResource(R.string.browser_forward),
                    enabled = snapshot.canGoForward && !actionPending,
                    onClick = onForward,
                )
            }
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp)
                .height(44.dp)
                .squircleSurface(color = colors.surfaceContainerHigh, cornerRadius = 20.dp)
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 250dp 横屏再扣掉挖孔后，优先留给输入，不挤掉光标和确认按钮。
            if (!compact || snapshot.url.startsWith("https://")) {
                Icon(
                    imageVector = if (snapshot.url.startsWith("https://")) EtaSymbols.Lock else EtaSymbols.Language,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = colors.onSurfaceVariantSummary,
                )
                Spacer(Modifier.width(8.dp))
            }
            BasicTextField(
                value = address,
                onValueChange = onAddressChange,
                singleLine = true,
                textStyle = MiuixTheme.textStyles.body2.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onGo() }),
                modifier = Modifier.weight(1f).height(44.dp)
                    .semantics { contentDescription = addressLabel }
                    .onFocusChanged { onFocusChange(it.isFocused) },
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        // 提示属于可点击的输入框，读屏由输入框报一次，保留文字的排版信息。
                        if (address.text.isEmpty()) Box(Modifier.clearAndSetSemantics {}) {
                            Text(
                                text = addressLabel,
                                style = MiuixTheme.textStyles.body2,
                                color = colors.onSurfaceVariantSummary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        inner()
                    }
                },
            )
            if (!compact || focused) BrowserSubmitAction(
                focused = focused,
                canSubmit = address.text.isNotBlank() && !actionPending,
                onGo = onGo,
            )
        }
        if (!compact) AnimatedVisibility(
            visible = !focused,
            enter = fadeIn() + expandHorizontally(),
            exit = fadeOut() + shrinkHorizontally(),
        ) {
            BrowserRefreshButton(
                loading = snapshot.isLoading,
                enabled = canRefresh,
                onClick = onRefreshOrStop,
            )
        }
        BrowserOverflowMenu(
            items = buildList {
                if (compact) {
                    add(BrowserMenuItem(
                        text = stringResource(R.string.browser_forward),
                        enabled = snapshot.canGoForward && !actionPending,
                        icon = EtaSymbols.ArrowForward,
                        onClick = onForward,
                    ))
                    add(BrowserMenuItem(
                        text = stringResource(if (snapshot.isLoading) R.string.browser_stop_loading else R.string.browser_refresh),
                        enabled = canRefresh,
                        icon = if (snapshot.isLoading) EtaSymbols.Close else EtaSymbols.Refresh,
                        onClick = onRefreshOrStop,
                    ))
                }
                add(BrowserMenuItem(
                    text = stringResource(
                        if (snapshot.viewportMode == BrowserViewportMode.DESKTOP) {
                            R.string.browser_stage_mobile_mode
                        } else {
                            R.string.browser_stage_desktop_mode
                        },
                    ),
                    enabled = !actionPending,
                    icon = if (snapshot.viewportMode == BrowserViewportMode.DESKTOP) EtaSymbols.Smartphone else EtaSymbols.Computer,
                    onClick = onToggleViewportMode,
                ))
                add(BrowserMenuItem(
                    text = stringResource(R.string.browser_open_external),
                    enabled = snapshot.url.startsWith("http://") || snapshot.url.startsWith("https://"),
                    icon = EtaSymbols.OpenInNew,
                    onClick = onOpenExternal,
                ))
                add(BrowserMenuItem(
                    text = stringResource(R.string.browser_close_page),
                    enabled = snapshot.available && !actionPending,
                    icon = EtaSymbols.Remove,
                    onClick = onClosePage,
                ))
                add(BrowserMenuItem(
                    text = stringResource(R.string.browser_clear_shared_data),
                    enabled = !actionPending,
                    icon = EtaSymbols.Close,
                    destructive = true,
                    onClick = onClearData,
                ))
            },
        )
    }
}

@Composable
private fun BrowserBarRow(content: @Composable RowScope.(compact: Boolean) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // 横屏挖孔会再占去一截宽度。窄窗口将前进与刷新放进更多，编辑时才留提交槽。
        val compact = maxWidth < 320.dp
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { content(compact) }
    }
}

@Composable
private fun BrowserRefreshButton(
    loading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val uiMotion = EtaTheme.motion
    val description = stringResource(if (loading) R.string.browser_stop_loading else R.string.browser_refresh)
    val tint by animateColorAsState(
        targetValue = if (enabled) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.disabledOnSecondaryVariant,
        animationSpec = uiMotion.inkIn(),
        label = "browser_refresh_tint",
    )
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics { contentDescription = description },
    ) {
        // 只交叉淡化图标，点击区域和地址框宽度不参与加载状态切换。
        Crossfade(
            targetState = loading,
            animationSpec = uiMotion.inkIn(),
            modifier = Modifier.size(20.dp),
            label = "browser_refresh_icon",
        ) { isLoading ->
            Icon(
                imageVector = if (isLoading) EtaSymbols.Close else EtaSymbols.Refresh,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = tint,
            )
        }
    }
}

@Composable
private fun BrowserSubmitAction(
    focused: Boolean,
    canSubmit: Boolean,
    onGo: () -> Unit,
) {
    // 操作槽保持固定宽度，输入动画只作用于图标，不改变网页的布局尺寸。
    Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible = focused,
            enter = fadeIn() + slideInHorizontally { it / 2 },
            exit = fadeOut() + slideOutHorizontally { it / 2 },
        ) {
            BrowserControlButton(
                icon = EtaSymbols.ArrowForward,
                description = stringResource(R.string.browser_search_or_address),
                enabled = focused && canSubmit,
                onClick = onGo,
                size = 36.dp,
            )
        }
    }
}

@Composable
private fun BrowserOverflowMenu(items: List<BrowserMenuItem>) {
    var expanded by remember { mutableStateOf(false) }
    // 20 号方案 T10：和其它「⋯」、长按菜单同一套玻璃小窗，贴着按钮展开。
    val anchor = io.github.mangi.eta.ui.components.coui.rememberEtaMenuAnchor()
    Box(Modifier.etaMenuAnchor(anchor)) {
        BrowserControlButton(
            icon = EtaSymbols.MoreHoriz,
            description = stringResource(R.string.action_more),
            onClick = { anchor.open { expanded = true } },
        )
    }
    EtaContextMenu(expanded, onDismiss = { expanded = false }, couiAnchor = anchor) {
        items.forEach { item ->
            EtaMenuItem(item.text, item.onClick, enabled = item.enabled,
                destructive = item.destructive, icon = item.icon)
        }
    }
}

private class BrowserMenuItem(
    val text: String,
    val enabled: Boolean,
    val icon: ImageVector,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

@Composable
private fun BrowserControlButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    size: Dp = 40.dp,
) {
    IconButton(onClick = onClick, enabled = enabled, minWidth = size, minHeight = size) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            modifier = Modifier.size(20.dp),
            tint = if (enabled) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.disabledOnSecondaryVariant,
        )
    }
}
