package io.github.mangi.eta.ui.components

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.animateContentSize
import io.github.mangi.eta.ui.theme.EtaElevation
import io.github.mangi.eta.ui.theme.etaElevation
import androidx.compose.animation.core.snap
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.coui.*
import io.github.mangi.eta.ui.theme.EtaTheme
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/**
 * Bottom panel for short forms and selections. Alerts and page editors use separate hosts.
 *
 * 头部一行（23 号第 5.3 节）：标题居中；内容里用 [MiuixDialogActions] 登记了按钮时，左上是取消类、右上是确认类
 * （主色粗体，危险操作红色）；没登记按钮时右上是圆形 ✕。
 *
 * 高度跟着内容走，最高到状态栏下面；拖动条上拉（读屏用「展开」操作）占满可用高度。内容比面板高时：
 * 内容自己带滚动列表（`LazyColumn` 或限高的 `verticalScroll`）的照旧；普通的一列行传 [scrollContent] = true，
 * 由面板负责滚动。不要给内容写死比面板还高的高度。
 */
@Composable
internal fun EtaSheet(
    show: Boolean, modifier: Modifier = Modifier, title: String? = null,
    startAction: (@Composable () -> Unit)? = null, endAction: (@Composable () -> Unit)? = null,
    onDismissRequest: (() -> Unit)? = null, onDismissFinished: (() -> Unit)? = null,
    insideMargin: DpSize = DpSize(16.dp, 16.dp),
    allowDismiss: Boolean = true, enableNestedScroll: Boolean = true, renderInRootScaffold: Boolean = true,
    /** 右上 ✕ 的读屏文字，默认「关闭」（如「稍后」「取消」）；空字符串表示不画 ✕（内容里已有自己的按钮）。 */
    closeText: String? = null,
    initiallyExpanded: Boolean = false,
    summary: String? = null,
    /** 内容是普通的一列（没有自己的滚动列表）时传 true：放不下就在面板里上下滚动。 */
    scrollContent: Boolean = false,
    content: @Composable () -> Unit,
) {
    var expanded by rememberSaveable(show) { mutableStateOf(initiallyExpanded) }
    val windowSize = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val height = with(density) { windowSize.height.toDp() }
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val available = (height - status - 10.dp).coerceAtLeast(1.dp)
    val motion = EtaTheme.motion
    val radius = EtaTheme.shapes.xl
    val shape = RoundedCornerShape(topStart = radius, topEnd = radius,
        bottomStart = if (expanded) 0.dp else radius, bottomEnd = if (expanded) 0.dp else radius)
    val sink = remember { EtaDialogActionSink() }
    val dismiss = { if (allowDismiss) onDismissRequest?.invoke(); Unit }
    val resize = stringResource(if (expanded) R.string.hig_sheet_half else R.string.hig_sheet_expand)
    val closeLabel = stringResource(R.string.action_close)
    val frameHeight = remember { mutableIntStateOf(1) }
    val extra = if (expanded) 0f else with(density) { 8.dp.toPx() }
    val pull = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(show) { if (show) pull.floatValue = 0f }
    val scroll = rememberScrollState()
    val bodyScroll = remember(show) { SheetBodyScroll() }
    val rebound = androidx.compose.animation.core.animateFloatAsState(
        pull.floatValue, if (pull.floatValue != 0f) snap() else motion.calm(), label = "sheetDrag",
    )
    val currentDismiss by rememberUpdatedState(dismiss)
    val latestShow by rememberUpdatedState(show)
    // If the caller vetoes dismissal, settle after the next frame. Otherwise keep the
    // release position while the shared progress takes the sheet off-screen.
    val releasing = remember { mutableStateOf(false) }
    LaunchedEffect(releasing.value, show) {
        if (releasing.value && show) {
            withFrameNanos { }
            if (latestShow) pull.floatValue = 0f
        }
        releasing.value = false
    }
    val nested = remember(enableNestedScroll, allowDismiss, density, motion) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y >= 0f) return Offset.Zero
                val take = minOf(pull.floatValue.coerceAtLeast(0f), -available.y)
                pull.floatValue -= take
                return Offset(0f, -take)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || !enableNestedScroll || !allowDismiss ||
                    motion.reduceMotion || available.y <= 0f || consumed.y != 0f) return Offset.Zero
                pull.floatValue = (pull.floatValue + available.y).coerceAtMost(frameHeight.intValue.toFloat())
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pull.floatValue <= 0f) return Velocity.Zero
                if (sheetDismiss(pull.floatValue, frameHeight.intValue, available.y / density.density)) {
                    releasing.value = true
                    currentDismiss()
                } else pull.floatValue = 0f
                return Velocity(0f, available.y)
            }
        }
    }
    val drag = { if (pull.floatValue != 0f) pull.floatValue else rebound.value }
    EtaModal(show, allowDismiss, dismiss, onDismissFinished, centered = false, renderInRoot = renderInRootScaffold,
        pull = { drag() / (frameHeight.intValue + extra) }) { progress, opening ->
        Column(modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = if (expanded) 0.dp else 8.dp)
            .padding(bottom = if (expanded) 0.dp else 8.dp)
            .then(if (motion.reduceMotion || WindowInsets.ime.getBottom(density) > 0) Modifier else Modifier.animateContentSize(motion.calm()))
            // 2026-12-09：原来固定半屏高，内容高过半屏就被截掉又不能滚（新会话的工作模式、模型列表拉不到底）。
            .heightIn(max = available).then(if (expanded) Modifier.fillMaxHeight() else Modifier)
            .semantics {
                title?.let { paneTitle = it }
                customActions = listOf(CustomAccessibilityAction(resize) { expanded = !expanded; true })
            }
            .onSizeChanged { frameHeight.intValue = it.height.coerceAtLeast(1) }
            .nestedScroll(nested)
            .pointerInput(allowDismiss, expanded, motion.reduceMotion) {
                // Claim vertical drags on the handle only; fields, lists and header buttons keep their gestures.
                try { awaitEachGesture {
                    pull.floatValue = 0f
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (down.position.y > 38.dp.toPx() || down.position.x !in size.width * .25f..size.width * .75f) return@awaitEachGesture
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var dragging = false
                    var dy: Float
                    do {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                            ?: run { pull.floatValue = 0f; return@awaitEachGesture }
                        if (change.isConsumed) { pull.floatValue = 0f; return@awaitEachGesture }
                        dy = change.position.y - down.position.y
                        tracker.addPosition(change.uptimeMillis, change.position)
                        if (!dragging && kotlin.math.abs(dy) > viewConfiguration.touchSlop) dragging = true
                        if (dragging) {
                            if (allowDismiss && !motion.reduceMotion) {
                                val limit = 24.dp.toPx()
                                pull.floatValue = if (dy < 0f && !expanded) dy * limit / (limit - dy)
                                    else dy.coerceIn(0f, size.height.toFloat())
                            }
                            change.consume()
                        }
                    } while (change.pressed)
                    if (dragging) {
                        val speed = tracker.calculateVelocity().y
                        when {
                            dy < -viewConfiguration.touchSlop && (dy < -48.dp.toPx() || speed < -600.dp.toPx()) -> expanded = true
                            allowDismiss && dy > viewConfiguration.touchSlop && sheetDismiss(dy, size.height, speed / density.density) -> {
                                releasing.value = true
                                currentDismiss()
                            }
                            expanded && dy > 48.dp.toPx() -> expanded = false
                        }
                    }
                    if (!releasing.value) pull.floatValue = 0f
                } } finally { if (latestShow) pull.floatValue = 0f }
            }.graphicsLayer {
                val offset = if (expanded) 0f else 8.dp.toPx()
                translationY = (1f - progress()) * (size.height + offset) + drag().coerceAtMost(0f)
            }
            .etaElevation(EtaElevation.E2, shape).clip(shape)
            .background(EtaTheme.colors.surfaceRaised)
            .pointerInput(Unit) { detectTapGestures {} }
            .padding(horizontal = insideMargin.width)
            .padding(bottom = insideMargin.height)) {
            Box(Modifier.fillMaxWidth().height(24.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
                Spacer(Modifier.size(40.dp, 4.dp).background(EtaTheme.colors.outlineStrong, EtaTheme.shapes.radiusFull))
            }
            val spec = sink.spec
            val start: (@Composable () -> Unit)? = startAction ?: spec?.let { action ->
                { EtaSheetTextAction(action.cancelText, { sink.onCancel() }, enabled = action.cancelEnabled) }
            }
            val end: (@Composable () -> Unit)? = endAction ?: spec?.let { action ->
                { EtaSheetTextAction(action.confirmText, { sink.onConfirm() }, enabled = action.confirmEnabled,
                    prominent = true, destructive = action.destructive) }
            } ?: if (closeText != "" && allowDismiss) {
                { EtaSheetCloseButton(closeText ?: closeLabel, dismiss) }
            } else null
            Box(Modifier.graphicsLayer { alpha = motion.capsuleBody(opening()) }) { EtaSheetHeader(title, start, end) }
            Column(Modifier.fillMaxWidth().weight(1f, fill = expanded).padding(top = insideMargin.height)
                .graphicsLayer { alpha = motion.capsuleBody(opening() - (1f - opening()) * .4f) }) {
                summary?.let {
                    top.yukonga.miuix.kmp.basic.Text(it, Modifier.fillMaxWidth().padding(bottom = 8.dp), style = EtaTheme.type.subhead,
                        color = EtaTheme.colors.textSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                Column(Modifier.fillMaxWidth().weight(1f, fill = expanded)
                    .graphicsLayer { alpha = motion.capsuleBody(opening() - (1f - opening())) }
                    .etaSheetFog(EtaTheme.colors.surfaceRaised) {
                        if (scrollContent) scroll.canScrollBackward else bodyScroll.pastTop
                    }
                    .then(if (scrollContent) Modifier.verticalScroll(scroll) else Modifier.nestedScroll(bodyScroll))) {
                    CompositionLocalProvider(LocalEtaDialogActionSink provides sink) { content() }
                }
            }
        }
    }
}

/**
 * 头部：两侧按钮按较宽的一边对称留位，标题在中间。标题在中间放不下（一行放不下且中间不到三成宽，
 * 或两行也放不下）时改成两行：按钮一行在上，标题占满宽度在下，大字号和长按钮文字下标题不被挤成单字。
 */
@Composable
private fun EtaSheetHeader(title: String?, start: (@Composable () -> Unit)?, end: (@Composable () -> Unit)?) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val titleStyle = EtaTheme.type.dialogTitle
    androidx.compose.ui.layout.Layout(
        content = {
            // 读屏顺序固定为 左按钮 → 标题 → 右按钮，两行排法下也一样。
            Box(Modifier.semantics { traversalIndex = 0f }, contentAlignment = androidx.compose.ui.Alignment.CenterStart) { start?.invoke() }
            Box(Modifier.semantics { traversalIndex = 1f }, contentAlignment = androidx.compose.ui.Alignment.Center) {
                title?.let {
                    top.yukonga.miuix.kmp.basic.Text(it, Modifier.semantics { heading() }, style = titleStyle,
                        color = EtaTheme.colors.textPrimary, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
            Box(Modifier.semantics { traversalIndex = 2f }, contentAlignment = androidx.compose.ui.Alignment.CenterEnd) { end?.invoke() }
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).semantics { isTraversalGroup = true },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val gap = 8.dp.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val sideMax = ((width - gap) / 2).coerceAtLeast(0)
        val startPlaceable = measurables[0].measure(loose.copy(maxWidth = sideMax))
        val endPlaceable = measurables[2].measure(loose.copy(maxWidth = sideMax))
        val side = maxOf(startPlaceable.width, endPlaceable.width)
        val middle = (width - 2 * (side + if (side > 0) gap else 0)).coerceAtLeast(0)
        val stacked = side > 0 && title != null && run {
            val fit = measurer.measure(title, titleStyle, maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                constraints = androidx.compose.ui.unit.Constraints(maxWidth = middle))
            fit.hasVisualOverflow || (fit.lineCount > 1 && middle < width * 0.3f)
        }
        val titlePlaceable = measurables[1].measure(loose.copy(maxWidth = if (stacked) width else middle))
        val minHeight = 44.dp.roundToPx()
        val row = maxOf(minHeight, startPlaceable.height, endPlaceable.height)
        val height = if (stacked) row + titlePlaceable.height + 4.dp.roundToPx()
            else maxOf(row, titlePlaceable.height)
        layout(width, height) {
            val rowHeight = if (stacked) row else height
            startPlaceable.placeRelative(0, (rowHeight - startPlaceable.height) / 2)
            endPlaceable.placeRelative(width - endPlaceable.width, (rowHeight - endPlaceable.height) / 2)
            if (stacked) titlePlaceable.placeRelative((width - titlePlaceable.width) / 2, height - titlePlaceable.height)
            else titlePlaceable.placeRelative((width - titlePlaceable.width) / 2, (height - titlePlaceable.height) / 2)
        }
    }
}

/** 头部文字按钮：取消类常规字重，确认类主色粗体，危险操作红色。 */
@Composable
internal fun EtaSheetTextAction(text: String, onClick: () -> Unit, enabled: Boolean = true,
    prominent: Boolean = false, destructive: Boolean = false) {
    EtaButton(text, onClick, enabled = enabled, minWidth = 44.dp,
        kind = if (destructive) EtaButtonKind.Destructive else EtaButtonKind.Ghost,
        insideMargin = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
        textStyle = if (prominent) EtaTheme.type.headline else EtaTheme.type.body.copy(lineHeight = EtaTheme.type.headline.lineHeight))
}

/** 头部右上的圆形 ✕：灰底小圆，触控区 44dp。 */
@Composable
private fun EtaSheetCloseButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(androidx.compose.foundation.shape.CircleShape)
            .clickable(onClickLabel = label, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        Box(Modifier.size(30.dp).clip(androidx.compose.foundation.shape.CircleShape)
            .background(EtaTheme.colors.controlFill), contentAlignment = androidx.compose.ui.Alignment.Center) {
            top.yukonga.miuix.kmp.basic.Icon(EtaSymbols.Close, null, Modifier.size(16.dp), tint = EtaTheme.colors.textSecondary)
        }
    }
}

/** Observe only scroll consumed by a nested list. Dragging the panel never fades its first row. */
private class SheetBodyScroll : NestedScrollConnection {
    private var offset by mutableFloatStateOf(0f)
    val pastTop get() = offset > 1f

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        offset = if (available.y > 0f) 0f else (offset - consumed.y).coerceAtLeast(0f)
        return Offset.Zero
    }
}

internal fun sheetDismiss(dy: Float, height: Int, speedDp: Float) =
    speedDp > 600f || dy > height / 2f && speedDp > -600f
