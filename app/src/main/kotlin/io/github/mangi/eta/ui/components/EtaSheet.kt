package io.github.mangi.eta.ui.components

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.coui.*
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/** Bottom panel for short forms and selections. Alerts and page editors use separate hosts. */
@Composable
internal fun EtaSheet(
    show: Boolean, modifier: Modifier = Modifier, title: String? = null,
    startAction: (@Composable () -> Unit)? = null, endAction: (@Composable () -> Unit)? = null,
    onDismissRequest: (() -> Unit)? = null, onDismissFinished: (() -> Unit)? = null,
    insideMargin: DpSize = DpSize(16.dp, 16.dp),
    allowDismiss: Boolean = true, enableNestedScroll: Boolean = true, renderInRootScaffold: Boolean = true,
    /** 底部关闭按钮的文字，默认「关闭」；先不处理、回头再来的弹窗用「稍后」；空字符串表示不画（内容里已有按钮行）。 */
    closeText: String? = null,
    initiallyExpanded: Boolean = false,
    summary: String? = null,
    content: @Composable () -> Unit,
) {
    val locals = currentCompositionLocalContext
    var expanded by rememberSaveable(show) { mutableStateOf(initiallyExpanded) }
    val windowSize = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val height = with(density) { windowSize.height.toDp() }
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val available = (height - status - 10.dp).coerceAtLeast(1.dp)
    val short = (height / 2).coerceAtMost(available)
    val motion = EtaTheme.motion
    val panelHeight by animateDpAsState(if (expanded) available else short,
        animationSpec = motion.follow(), label = "panel height")
    val screenRadius = top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius()
    val radius = if (screenRadius > 8.dp) screenRadius - 8.dp else 32.dp
    val shape = RoundedCornerShape(topStart = radius, topEnd = radius,
        bottomStart = if (expanded) 0.dp else radius, bottomEnd = if (expanded) 0.dp else radius)
    val sink = remember { EtaDialogActionSink() }
    val dismiss = { if (allowDismiss) onDismissRequest?.invoke(); Unit }
    val resize = stringResource(if (expanded) R.string.hig_sheet_half else R.string.hig_sheet_expand)
    val backdrop = etaOverlayBackdrop()
    val currentDismiss by rememberUpdatedState(dismiss)
    GlassBottomSheet(show = show, onDismissRequest = dismiss, onDismissFinished = onDismissFinished,
        backdrop = backdrop, title = null, allowDismiss = allowDismiss,
        enableNestedScroll = enableNestedScroll, renderInRootScaffold = renderInRootScaffold,
        containerColor = EtaTheme.colors.surfaceRaised, progressiveBlur = backdrop != null,
        stroke = null, cornerRadius = radius,
        modifier = modifier.padding(horizontal = if (expanded) 0.dp else 8.dp)
            .padding(bottom = if (expanded) 0.dp else 8.dp).clip(shape)
            .height(panelHeight).semantics { title?.let { paneTitle = it } }
            .pointerInput(allowDismiss, expanded) {
                // Claim vertical drags on the handle only; fields, lists and header buttons keep their gestures.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (down.position.y > 38.dp.toPx() || down.position.x !in size.width * .25f..size.width * .75f) return@awaitEachGesture
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var dragging = false
                    var dy: Float
                    do {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                            ?: return@awaitEachGesture
                        if (change.isConsumed) return@awaitEachGesture
                        dy = change.position.y - down.position.y
                        tracker.addPosition(change.uptimeMillis, change.position)
                        if (!dragging && kotlin.math.abs(dy) > viewConfiguration.touchSlop) dragging = true
                        if (dragging) change.consume()
                    } while (change.pressed)
                    if (dragging) {
                        val speed = tracker.calculateVelocity().y
                        when {
                            dy < -viewConfiguration.touchSlop && (dy < -48.dp.toPx() || speed < -600.dp.toPx()) -> expanded = true
                            dy > viewConfiguration.touchSlop && (dy > size.height * .25f || speed > 800.dp.toPx()) -> currentDismiss()
                            expanded && dy > 48.dp.toPx() -> expanded = false
                        }
                    }
                }
            },
        outsideMargin = DpSize(0.dp, 0.dp), insideMargin = insideMargin,
        startAction = startAction, endAction = { Row {
            EtaIconButton(onClick = { expanded = !expanded }) {
                top.yukonga.miuix.kmp.basic.Icon(
                    EtaSymbols.UnfoldMore, resize)
            }
            endAction?.invoke()
        } },
    ) { header ->
        CompositionLocalProvider(locals) {
            Column(Modifier.fillMaxSize().padding(header)) {
                title?.let {
                    top.yukonga.miuix.kmp.basic.Text(it, modifier = Modifier.fillMaxWidth().semantics { heading() },
                        style = EtaTheme.type.dialogTitle, color = EtaTheme.colors.textPrimary,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                summary?.let { top.yukonga.miuix.kmp.basic.Text(it, style = EtaTheme.type.subhead) }
                Column(Modifier.fillMaxWidth().weight(1f)) {
                    CompositionLocalProvider(LocalEtaDialogActionSink provides sink) { content() }
                }
                EtaDialogButtons(sink, closeText?.takeUnless { it.isEmpty() }
                    ?: if (closeText == null) stringResource(R.string.action_close) else null, dismiss, allowDismiss)
            }
        }
    }
}
