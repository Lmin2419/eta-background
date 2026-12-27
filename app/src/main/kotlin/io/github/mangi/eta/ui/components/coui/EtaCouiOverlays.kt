package io.github.mangi.eta.ui.components.coui

import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.input.KeyboardType
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.components.EtaSheetTextAction
import io.github.mangi.eta.ui.components.EtaTextField
import io.github.mangi.eta.ui.theme.EtaShapes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import io.github.mangi.eta.ui.theme.EtaElevation
import io.github.mangi.eta.ui.theme.etaElevation
import androidx.compose.ui.zIndex
import io.github.mangi.eta.ui.components.EtaSymbols

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaCouiSupport
import io.github.mangi.eta.ui.components.glass.EtaDemandSceneBackdrop
import io.github.mangi.eta.ui.components.glass.EtaGlassTokens
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.MiuixPopupHost

/*
 * 15 号方案第 0–1 期：对话框、输入对话框用 Miuix 的 GlassDialog；菜单 2026122301 起自己画实色底板（[EtaMenuPanel]）。
 *
 * [EtaCouiOverlayRoot] 放在应用最外层：它是根上的 Miuix Scaffold（Miuix 弹窗画在它的弹层宿主上），
 * 整页内容的采样源按需录制——只有弹窗正在取用时才录（[EtaDemandSceneBackdrop]），平时不多录一遍整屏。
 * 菜单在调用处不放任何布局节点，由宿主里的菜单层画出来（在弹窗之上，弹窗里打开的下拉菜单也看得见）。
 *
 * 名字沿用 14.4 的 `EtaCoui*`，调用处不用改；COUI 2.1.0 的弹层已全部退役。
 * 本机测试（Robolectric）没有着色器：[EtaCouiSupport.shaders] 为 false 时不给玻璃采样源、不画边缘高光，退回实色面板。
 */

/** 弹窗、菜单取用的整页采样源（按需录制）；关闭模糊或设备不支持时为 null。 */
internal val LocalEtaSceneBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/** 菜单的根挂载点。 */
internal val LocalEtaCouiMenuHost = staticCompositionLocalOf<EtaCouiMenuHost?> { null }

/** 当前弹层可用的玻璃采样源：没有着色器时为 null（实色面板）。 */
@Composable
internal fun etaOverlayBackdrop(): Backdrop? =
    if (EtaCouiSupport.shaders && !EtaTheme.colors.increasedContrast) LocalEtaSceneBackdrop.current else null

/**
 * 应用最外层的弹层宿主。[content] 收到的 Modifier 要挂在页面内容上（按需录整页供弹层取样），
 * 不要挂在提示条、渲染诊断这类浮在上面的东西上。
 */
@Composable
internal fun EtaCouiOverlayRoot(blurEnabled: Boolean, content: @Composable (pageRecording: Modifier) -> Unit) {
    val canvas = EtaTheme.colors.canvas
    val demand = remember { EtaPageRecordingDemand() }
    val delegate: LayerBackdrop? = io.github.mangi.eta.ui.components.trackRenderSource(
        "应用弹层(玻璃对话框与菜单)",
        if (blurEnabled && EtaCouiSupport.shaders && isRuntimeShaderSupported()) {
            rememberLayerBackdrop(backgroundColor = canvas)
        } else {
            null
        },
    )
    val scene = remember(delegate, canvas) { delegate?.let { EtaDemandSceneBackdrop(it, fallbackColor = canvas) } }
    val popups = remember { EtaPopupActivity() }
    val menuHost = remember { EtaCouiMenuHost() }
    if (scene != null) {
        val capture = popups.active || demand.users > 0 || scene.isActive
        SideEffect { scene.setDelegateAttached(capture) }
        LaunchedEffect(scene, scene.isActive, capture) {
            // 弹层都收起后，采样源再空闲一会儿（没人取用）就停止录制。
            while (scene.isActive && !popups.active && demand.users == 0) {
                delay(250L)
                scene.refreshIdleState()
            }
        }
    }
    // 先在外层读一次系统栏边距：这样边距监听在第一次组合时就注册好（Scaffold 用子组合摆放内容）。
    WindowInsets.systemBars.hashCode()
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0.dp),
        popupHost = {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.onSizeChanged { popups.active = it.width > 0 && it.height > 0 }) { MiuixPopupHost() }
                CompositionLocalProvider(LocalEtaSceneBackdrop provides scene) { EtaCouiMenuLayer(menuHost) }
            }
        },
    ) {
        CompositionLocalProvider(
            LocalEtaSceneBackdrop provides scene,
            LocalEtaPageRecordingDemand provides demand,
            LocalEtaCouiMenuHost provides menuHost,
        ) {
            content(if (delegate != null && scene != null) Modifier.recordWhen(delegate) {
                popups.active || demand.users > 0 || scene.isActive
            } else Modifier)
        }
    }
}

@Stable
private class EtaPopupActivity {
    var active by mutableStateOf(false)
}

/** 只在 [needed] 为真时录制整页；读状态的只是这一个修饰符，不会让整页重组。 */
private fun Modifier.recordWhen(backdrop: LayerBackdrop, needed: () -> Boolean): Modifier =
    composed { if (needed()) Modifier.layerBackdrop(backdrop) else Modifier }

/** 弹层（对话框）里的内容：换回调用处的环境（主题、导航、页面状态都和调用处一样）。 */
@Composable
private fun CallSiteContent(locals: CompositionLocalContext, content: @Composable () -> Unit) {
    CompositionLocalProvider(locals) { content() }
}

/** 弹层必须画在 [EtaCouiOverlayRoot] 的宿主上；没有宿主时不显示，这里记一条日志便于排查。 */
@Composable
private fun WarnIfNoHost(show: Boolean, what: String) {
    if (show && LocalEtaCouiMenuHost.current == null) SideEffect {
        AndroidAgentLogger.warnThrottled("glass_overlay_no_host_$what") {
            "Glass $what shown outside EtaCouiOverlayRoot; it will not be visible"
        }
    }
}

/**
 * 旧消费者（不经过 [LocalEtaSceneBackdrop] 取样、自己挂整页模糊的弹层）的录制需求计数。
 * 挂上 [demandPageRecording] 的节点在界面上时整页会被录制，移除后停止。
 */
@Stable
internal class EtaPageRecordingDemand {
    var users by mutableIntStateOf(0)
        internal set
}

internal val LocalEtaPageRecordingDemand = staticCompositionLocalOf<EtaPageRecordingDemand?> { null }

/** 挂在用到整页模糊的弹层背景上：挂上时登记，移除时撤销。 */
internal fun Modifier.demandPageRecording(demand: EtaPageRecordingDemand): Modifier = this then RecordingDemandElement(demand)

/** 只在 [needed] 为真时录制 [backdrop]；读状态的只是这一个修饰符，不会让整页重组。 */
internal fun Modifier.recordBackdropWhen(backdrop: LayerBackdrop, needed: () -> Boolean): Modifier = recordWhen(backdrop, needed)

private class RecordingDemandElement(private val demand: EtaPageRecordingDemand) :
    ModifierNodeElement<RecordingDemandNode>() {
    override fun create() = RecordingDemandNode(demand)
    override fun update(node: RecordingDemandNode) = node.retarget(demand)
    override fun equals(other: Any?) = other is RecordingDemandElement && other.demand === demand
    override fun hashCode() = System.identityHashCode(demand)
}

private class RecordingDemandNode(private var demand: EtaPageRecordingDemand) : Modifier.Node() {
    private var held = false
    override fun onAttach() = acquire()
    override fun onDetach() = release()
    fun retarget(next: EtaPageRecordingDemand) {
        if (next === demand) return
        release(); demand = next; if (isAttached) acquire()
    }
    private fun acquire() { if (!held) { held = true; demand.users++ } }
    private fun release() { if (held) { held = false; demand.users-- } }
}

// ---------------------------------------------------------------------------------------------
// 菜单
// ---------------------------------------------------------------------------------------------

/**
 * 弹出菜单的锚点：挂在被点或被长按的元素上（[etaMenuAnchor]），打开时用 [open] 记下元素位置。
 * 小元素（按钮）贴着元素弹出；大元素（消息气泡、列表行）从手指按下的位置弹出。
 */
@Stable
internal class EtaMenuAnchor {
    internal var previewing by mutableStateOf(false)
    internal var touchedLargeItem = false
    internal var coordinates: LayoutCoordinates? = null
    /** 最近一次按下的位置（窗口坐标）。 */
    internal var touch: Offset? = null
    internal var release: ((Offset) -> Unit)? = null
    internal var largeAnchorPx: Float = 0f
    internal var bounds by mutableStateOf<Rect?>(null)
        private set
    internal var alignEnd by mutableStateOf(true)
        private set

    fun open(show: () -> Unit) {
        val current = coordinates?.takeIf { it.isAttached }?.boundsInWindow()
        val finger = touch?.takeIf { current != null && current.inflate(1f).contains(it) }
        touchedLargeItem = finger != null && current != null &&
            (current.width > largeAnchorPx * 2 || current.height > largeAnchorPx)
        bounds = when {
            current == null -> null
            finger != null && current.height > largeAnchorPx -> Rect(finger.x - 1f, finger.y - 1f, finger.x + 1f, finger.y + 1f)
            else -> current
        }
        val window = coordinates?.takeIf { it.isAttached }?.let { root(it).size }
        val centerX = bounds?.center?.x
        // 占满整行的（设置里的下拉行）值写在右边，菜单也靠右，离值近。
        alignEnd = if (window != null && centerX != null) centerX > window.width / 2f - 1f else true
        touch = null
        show()
    }

    private fun root(c: LayoutCoordinates): LayoutCoordinates {
        var node = c
        while (true) node = node.parentLayoutCoordinates ?: return node
    }
}

@Composable
internal fun rememberEtaMenuAnchor(): EtaMenuAnchor = remember { EtaMenuAnchor() }

/** 记下元素位置和按下的位置；不消费触摸，不影响元素自己的点击、长按。 */
internal fun Modifier.etaMenuAnchor(anchor: EtaMenuAnchor): Modifier =
    composed {
        if (!anchor.previewing) Modifier else {
            val shape = EtaShapes.radiusMd
            val scale = if (EtaTheme.motion.reduceMotion) 1f else 1.025f
            Modifier.zIndex(1f).graphicsLayer { scaleX = scale; scaleY = scale }
                .etaElevation(EtaElevation.E2, shape)
                .background(EtaTheme.colors.surfaceRaised, shape)
        }
    }.onGloballyPositioned { anchor.coordinates = it }
        .pointerInput(anchor) {
            anchor.largeAnchorPx = EtaGlassTokens.MenuLargeAnchor.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                anchor.coordinates?.takeIf { it.isAttached }?.let { anchor.touch = it.localToWindow(down.position) }
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    if (event.changes.size != 1) break
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                            anchor.coordinates?.takeIf { it.isAttached }?.let { anchor.release?.invoke(it.localToWindow(change.position)) }
                        }
                        break
                    }
                }
            }
        }

/** 弹出菜单的一项（与 [io.github.mangi.eta.ui.components.EtaMenuCollector.Entry] 一一对应）。 */
internal class EtaCouiMenuEntry(
    val text: String,
    val icon: ImageVector?,
    val enabled: Boolean,
    val destructive: Boolean,
    val selected: Boolean,
    val dividerBefore: Boolean,
    val onClick: () -> Unit,
    /** 第二行小字（如预设对应的模型和思考强度）。 */
    val summary: String? = null,
)

/** 一个正在显示（或正在收起）的菜单。 */
@Stable
internal class EtaCouiMenuRequest {
    var show by mutableStateOf(false)
    var entries by mutableStateOf<List<EtaCouiMenuEntry>>(emptyList())
    var header by mutableStateOf<String?>(null)
    var anchor by mutableStateOf<EtaMenuAnchor?>(null)
    var onDismiss: () -> Unit = {}
}

internal class EtaCouiMenuHost {
    val requests = mutableStateListOf<EtaCouiMenuRequest>()
}

/**
 * 弹出菜单：从 [anchor] 处弹出，底板见 [EtaMenuPanel]；危险项用警示色。
 * 调用处不放任何布局节点（有的父布局按子节点顺序摆放），菜单由根上的菜单层画出来。
 */
@Composable
internal fun EtaCouiMenu(
    show: Boolean,
    entries: List<EtaCouiMenuEntry>,
    onDismiss: () -> Unit,
    anchor: EtaMenuAnchor?,
    header: String?,
    @Suppress("UNUSED_PARAMETER") dark: Boolean,
) {
    WarnIfNoHost(show, "menu")
    val host = LocalEtaCouiMenuHost.current ?: return
    val request = remember { EtaCouiMenuRequest() }
    val visible = show && entries.isNotEmpty()
    SideEffect {
        request.show = visible
        // 目标先清空时，退场仍画最后一帧的内容；关闭后释放回调和锚点。
        if (visible) {
            request.entries = entries
            request.header = header
            request.anchor = anchor
        }
        request.onDismiss = onDismiss
    }
    DisposableEffect(visible, anchor) {
        if (visible && anchor?.touchedLargeItem == true) anchor.previewing = true
        onDispose { if (visible) anchor?.previewing = false }
    }
    LaunchedEffect(visible) {
        if (visible) {
            // Keep the outgoing menu mounted until its own animation completes. Only queue the newest.
            val replaced = host.requests.filter { it !== request && it.show }
            host.requests.remove(request)
            host.requests.add(request)
            replaced.forEach { it.onDismiss() }
        }
    }
    DisposableEffect(host) {
        onDispose { host.requests.remove(request) }
    }
}

@Composable
private fun EtaCouiMenuLayer(host: EtaCouiMenuHost) {
    if (host.requests.isEmpty()) return
    Box(Modifier.fillMaxSize()) {
        val request = host.requests.first()
        key(request) {
            val anchor = request.anchor
            EtaMenuPanel(
                show = request.show && host.requests.size == 1,
                anchor = anchor?.bounds ?: Rect.Zero,
                alignEnd = anchor?.alignEnd != false,
                dim = remember(anchor) { anchor?.touchedLargeItem == true },
                onDismiss = { request.onDismiss() },
                replay = null,
                onClosed = {
                    host.requests.remove(request)
                    if (!request.show) {
                        request.entries = emptyList()
                        request.header = null
                        request.anchor = null
                    }
                },
            ) {
                // Miuix 的条目字号取 body1（16）/body2（14），菜单里换成小一号的 menuItem（15）/menuSummary（12）。
                val styles = MiuixTheme.textStyles
                val type = EtaTheme.type
                MiuixTheme(colors = MiuixTheme.colorScheme, textStyles = styles.copy(
                    body1 = styles.body1.copy(fontSize = type.menuItem.fontSize, lineHeight = type.menuItem.lineHeight),
                    body2 = styles.body2.copy(fontSize = type.menuSummary.fontSize, lineHeight = type.menuSummary.lineHeight),
                )) {
                    EtaCouiMenuItems(request)
                }
            }
        }
    }
}

internal fun allowMenuAction(ready: Boolean, showing: Boolean, enabled: Boolean, destructive: Boolean, slide: Boolean) =
    ready && showing && enabled && !(slide && destructive)

@Composable
private fun EtaCouiMenuItems(request: EtaCouiMenuRequest) {
    val entries = request.entries
    val items = remember(entries) { mutableMapOf<Int, LayoutCoordinates>() }
    val active = request.anchor
    val ready = LocalMenuReady.current
    DisposableEffect(active, request.show, entries, ready) {
        if (active != null && request.show && ready) active.release = { point ->
            val hit = items.filterValues { it.isAttached && it.boundsInWindow().contains(point) }.keys.singleOrNull()
            val item = hit?.let(entries::getOrNull)
            // A slip may never confirm a destructive operation.
            if (item != null && allowMenuAction(ready, request.show, item.enabled, item.destructive, slide = true)) {
                item.onClick()
                request.onDismiss()
            }
        }
        onDispose { active?.release = null }
    }
    request.header?.let {
        Text(
            it,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
    }
    entries.forEachIndexed { index, entry ->
        if (index != 0 && entry.dividerBefore) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                thickness = 0.5.dp,
                color = MiuixTheme.colorScheme.dividerLine,
            )
        }
        Box(Modifier.onGloballyPositioned { items[index] = it }) {
        GlassPopupItem(
            text = entry.text,
            onClick = {
                if (allowMenuAction(ready, request.show, entry.enabled, entry.destructive, slide = false)) {
                    entry.onClick()
                    request.onDismiss()
                }
            },
            icon = entry.icon,
            summary = entry.summary,
            enabled = ready && request.show && entry.enabled,
            selected = entry.selected,
            contentColor = if (entry.destructive) EtaTheme.colors.dangerText else MiuixTheme.colorScheme.onSurfaceContainer,
        )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// 对话框
// ---------------------------------------------------------------------------------------------

/**
 * 对话框里 [io.github.mangi.eta.ui.components.MiuixDialogActions] 声明的按钮，交给对话框底部的按钮行绘制。
 * 只把可比较的文案与开关放进状态，点击回调走普通字段，避免反复重组。
 */
internal class EtaDialogActionSink {
    data class Spec(
        val confirmText: String,
        val confirmEnabled: Boolean,
        val destructive: Boolean,
        val cancelText: String,
        val cancelEnabled: Boolean,
    )
    var spec by mutableStateOf<Spec?>(null)
    var onConfirm: () -> Unit = {}
    var onCancel: () -> Unit = {}
}

internal val LocalEtaDialogActionSink = staticCompositionLocalOf<EtaDialogActionSink?> { null }

@Composable
private fun EtaGlassDialogButton(text: String, role: GlassDialogButtonRole, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    GlassDialogButton(onClick = onClick, enabled = enabled, role = role, modifier = modifier) {
        Text(
            text,
            style = MiuixTheme.textStyles.button,
            color = if (role == GlassDialogButtonRole.Destructive && enabled) EtaTheme.colors.dangerText else Color.Unspecified,
            maxLines = 2,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 按钮行：声明了按钮时是「取消 / 确定」（危险操作的确定用警示色），否则是 [closeText]（为空时不显示）。 */
@Composable
internal fun EtaDialogButtons(sink: EtaDialogActionSink, closeText: String?, onClose: () -> Unit, closeEnabled: Boolean) {
    val spec = sink.spec
    val top = Modifier.padding(top = EtaGlassTokens.DialogButtonTop)
    if (spec != null) {
        Row(top.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(EtaGlassTokens.DialogButtonGap)) {
            EtaGlassDialogButton(spec.cancelText, GlassDialogButtonRole.Normal, spec.cancelEnabled, Modifier.weight(1f)) { sink.onCancel() }
            EtaGlassDialogButton(
                spec.confirmText,
                if (spec.destructive) GlassDialogButtonRole.Destructive else GlassDialogButtonRole.Primary,
                spec.confirmEnabled,
                Modifier.weight(1f),
            ) { sink.onConfirm() }
        }
    } else if (closeText != null) {
        // 只有「关闭」时用普通按钮（灰色），不用强调色。
        EtaGlassDialogButton(closeText, GlassDialogButtonRole.Normal, closeEnabled, top.fillMaxWidth(), onClose)
    }
}

/** Keep the dialog title, summary and actions in their original reading order. */
@Composable
private fun EtaDialogHeader(
    title: String?,
    summary: String?,
    summaryColor: Color = EtaTheme.colors.textSecondary,
) {
    if (title != null) {
        Text(
            title, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).semantics { heading() },
            style = EtaTheme.type.dialogTitle, textAlign = TextAlign.Center,
            color = EtaTheme.colors.textPrimary,
        )
    }
    if (summary != null) {
        Text(
            summary, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            fontSize = MiuixTheme.textStyles.body1.fontSize, textAlign = TextAlign.Center, color = summaryColor,
        )
    }
}

/** 窗口低于这个高度时对话框贴底弹出（居中小框最高只有窗口的 2/3）。 */
internal val EtaDialogCenteredMinHeight = 560.dp

/**
 * 居中小框，标题、说明、内容，底部按钮行。
 * 内容里的 MiuixDialogActions 会变成底部按钮；没有声明按钮时底部是「关闭」。
 */
@Composable
internal fun EtaCouiDialog(
    show: Boolean,
    title: String?,
    message: String?,
    onDismissRequest: () -> Unit,
    /** 为空时不画底部的关闭按钮（内容里已有自己的按钮行）。 */
    closeText: String?,
    modifier: Modifier = Modifier,
    contentPadding: Dp = EtaGlassTokens.DialogInsideHorizontal,
    maxContentHeight: Dp = Dp.Unspecified,
    dismissible: Boolean = true,
    onDismissFinished: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val locals = currentCompositionLocalContext
    val sink = remember { EtaDialogActionSink() }
    WarnIfNoHost(show, "dialog")
    // 矮窗口里靠下排列，内容与操作行共享扣除系统边距后的高度。
    val tall = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.height.toDp() >= EtaDialogCenteredMinHeight
    }
    val motion = EtaTheme.motion
    EtaModal(show, dismissible, onDismissRequest, onDismissFinished, centered = tall) { progress, _ ->
        Column(
            Modifier.padding(horizontal = 12.dp, vertical = 16.dp).then(modifier)
                .widthIn(max = 420.dp).fillMaxWidth()
                .graphicsLayer {
                    val p = progress()
                    scaleX = motion.panelScale(p, true)
                    scaleY = scaleX
                    alpha = motion.panelAlpha(p)
                }
                .etaElevation(EtaElevation.E2, EtaShapes.radiusXl)
                .clip(EtaShapes.radiusXl)
                .background(EtaTheme.colors.surfaceRaised)
                .pointerInput(Unit) { detectTapGestures {} }
                .semantics { title?.let { paneTitle = it } }
                .padding(horizontal = contentPadding, vertical = EtaGlassTokens.DialogInsideVertical)
                .graphicsLayer { alpha = motion.panelInk(progress()) },
        ) {
            EtaDialogHeader(title, message)
            CallSiteContent(locals) {
                Column(Modifier.fillMaxWidth()) {
                    CompositionLocalProvider(LocalEtaDialogActionSink provides sink) {
                        // 内容按列排布；限制最大高度，里面的列表可以自己滚动。按钮行先量、内容分剩下的高度：
                        // 窗口矮时内容被压短（列表自己滚），按钮不会被挤出框外。
                        Column(
                            Modifier.fillMaxWidth().weight(1f, fill = false)
                                .then(if (maxContentHeight != Dp.Unspecified) Modifier.heightIn(max = maxContentHeight) else Modifier),
                        ) { content() }
                    }
                    EtaDialogButtons(sink, closeText, onDismissRequest, dismissible)
                }
            }
        }
    }
}

/**
 * 玻璃输入对话框：标题、单行输入框（带一键清除）、底部「取消 / 确定」，打开时自动聚焦。
 * [error] 不为空时代替说明文字显示（警示色）。
 */
@Composable
internal fun EtaCouiInputDialog(
    visible: Boolean,
    title: String?,
    value: String,
    onValueChange: (String) -> Unit,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismissRequest: () -> Unit,
    message: String? = null,
    placeholder: String? = null,
    confirmEnabled: Boolean = true,
    error: String? = null,
    cancelText: String = stringResource(R.string.action_cancel),
) {
    WarnIfNoHost(visible, "input_dialog")
    val focus = remember { FocusRequester() }
    EtaSheet(
        show = visible, title = title, onDismissRequest = onDismissRequest, closeText = "",
        startAction = { EtaSheetTextAction(cancelText, onDismissRequest) },
        endAction = { EtaSheetTextAction(confirmText, onConfirm, enabled = confirmEnabled, prominent = true) }, scrollContent = true
    ) {
        if (error != null || message != null) Text(error ?: message.orEmpty(), style = EtaTheme.type.footnote,
            color = if (error != null) EtaTheme.colors.dangerText else EtaTheme.colors.textSecondary)
        Column(Modifier.fillMaxWidth()) {
            EtaTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                label = placeholder.orEmpty(),
                useLabelAsPlaceholder = true,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (confirmEnabled) onConfirm() }),
                trailingIcon = if (value.isNotEmpty()) {
                    {
                        IconButton(onClick = { onValueChange("") }, modifier = Modifier.padding(end = 4.dp)) {
                            Icon(
                                EtaSymbols.Cancel,
                                contentDescription = stringResource(R.string.tool_clear_text),
                                modifier = Modifier.size(18.dp),
                                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                } else null,
            )

        }
    }
    LaunchedEffect(visible) {
        if (visible) {
            // 等弹窗挂上焦点树再请求焦点；没挂上时忽略。
            delay(120L)
            runCatching { focus.requestFocus() }
        }
    }
}
