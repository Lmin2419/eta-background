package io.github.mangi.eta.ui.app.hub

import io.github.mangi.eta.ui.components.EtaSymbols

import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.defaultMinSize
import io.github.mangi.eta.ui.theme.EtaTypography
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.*
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import io.github.mangi.eta.ui.components.CircleIconButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaCouiSupport
import io.github.mangi.eta.ui.components.coui.etaBackdrop
import io.github.mangi.eta.ui.components.coui.rememberEtaBackdrop
import io.github.mangi.eta.ui.components.etaGlass
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassNavigationRail
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.platform.LocalHapticFeedback

/** 导航上各标签的角标数（0 不显示）。 */
internal data class HubBadges(val tasks: Int = 0, val desktop: Int = 0)

/** 手机上浮动玻璃导航占的高度（导航本身 54 + 上下留白），各标签页底部要让出这么多（另加系统导航栏）。 */
internal val HubBarReserve = 54.dp + 28.dp

/** 标签名（底部导航用短名）。 */
@Composable
internal fun hubTabLabel(tab: HubTab): String = stringResource(when (tab) {
    HubTab.Chat -> R.string.hub_tab_chat
    HubTab.Tasks -> R.string.hub_tab_tasks
    HubTab.Desktop -> R.string.hub_tab_desktop
    HubTab.Scheduled -> R.string.hub_tab_scheduled
    HubTab.Terminal -> R.string.hub_tab_terminal
    HubTab.Characters -> R.string.hub_tab_characters
    HubTab.Skills -> R.string.hub_tab_skills
    HubTab.Memory -> R.string.hub_tab_memory
    HubTab.Images -> R.string.hub_tab_images
    HubTab.Me -> R.string.hub_tab_me
})

internal fun hubTabIcon(tab: HubTab): ImageVector = when (tab) {
    HubTab.Chat -> EtaSymbols.Chat
    HubTab.Tasks -> EtaSymbols.TaskAlt
    HubTab.Desktop -> EtaSymbols.Computer
    HubTab.Scheduled -> EtaSymbols.Schedule
    HubTab.Terminal -> EtaSymbols.Terminal
    HubTab.Characters -> EtaSymbols.Contacts
    HubTab.Skills -> EtaSymbols.MenuBook
    HubTab.Memory -> EtaSymbols.Neurology
    HubTab.Images -> EtaSymbols.Image
    HubTab.Me -> EtaSymbols.AccountCircle
}

private fun selectedHubIcon(tab: HubTab): ImageVector = when (tab) {
    HubTab.Chat -> EtaSymbols.ChatFilled
    HubTab.Tasks -> EtaSymbols.TaskAltFilled
    HubTab.Desktop -> EtaSymbols.ComputerFilled
    HubTab.Scheduled -> EtaSymbols.ScheduleFilled
    HubTab.Terminal -> EtaSymbols.TerminalFilled
    HubTab.Characters -> EtaSymbols.ContactsFilled
    HubTab.Skills -> EtaSymbols.MenuBookFilled
    HubTab.Memory -> EtaSymbols.NeurologyFilled
    HubTab.Images -> EtaSymbols.ImageFilled
    HubTab.Me -> EtaSymbols.AccountCircleFilled
}

/**
 * 主页：几个标签 + 浮在内容上的玻璃导航（手机在底部，宽屏在左侧）。每个标签的滚动位置等状态各自保留。
 * [tabs] 是底部从左到右的标签（17.0 可自定义）；[onEditBar] 不为空时长按导航打开「底部导航」设置。
 * 打字时（键盘弹出）底部导航让开。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MainHub(
    tab: HubTab,
    onTab: (HubTab) -> Unit,
    badges: HubBadges,
    tabs: List<HubTab> = HubBar.tabs(HubBar.defaults(desktopPaired = true)),
    onEditBar: (() -> Unit)? = null,
    onSearch: () -> Unit = {},
    keyboardVisible: Boolean = WindowInsets.isImeVisible,
    content: @Composable (HubTab) -> Unit,
) {
    val labels = tabs.map { hubTabLabel(it) }
    val icons = tabs.map { if (it == tab) selectedHubIcon(it) else hubTabIcon(it) }
    val counts = tabs.map { when (it) { HubTab.Tasks -> badges.tasks; HubTab.Desktop -> badges.desktop; else -> 0 } }
    val selectedIndex = tabs.indexOf(tab).coerceAtLeast(0)
    val imeVisible = keyboardVisible
    val holder = rememberSaveableStateHolder()
    var minimized by remember(tab) { mutableStateOf(false) }
    val threshold = with(LocalDensity.current) { 40.dp.toPx() }
    val detector = remember(tab, threshold) {
        object : NestedScrollConnection {
            var distance = 0f
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (tab == HubTab.Chat && source == NestedScrollSource.UserInput && consumed.y != 0f) {
                    if (consumed.y * distance < 0) distance = 0f
                    distance = (distance + consumed.y).coerceIn(-threshold, threshold)
                    if (distance <= -threshold) minimized = true
                    if (distance >= threshold) minimized = false
                }
                return Offset.Zero
            }
        }
    }
    val shortcuts = tabs.filter { it != tab }.map { dest ->
        CustomAccessibilityAction(hubTabLabel(dest)) { onTab(dest); true }
    }
    val collapseDuration = EtaTheme.motion.duration(250)
    val searchLabel = stringResource(R.string.hub_settings_search)
    val searchButton: @Composable () -> Unit = { CircleIconButton(EtaSymbols.Search, searchLabel, onSearch) }
    val pageBackground = if (tab == HubTab.Chat) EtaTheme.colors.canvas else EtaTheme.colors.groupedCanvas
    val backdrop = rememberEtaBackdrop("主页导航")
    BoxWithConstraints(Modifier.fillMaxSize().background(pageBackground).nestedScroll(detector)
        .semantics { customActions = shortcuts }) {
        val wide = maxWidth >= 840.dp
        val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val page = HubTabPage(bottomInset = if (wide) 0.dp else HubBarReserve)
        Box(Modifier.fillMaxSize().then(if (!wide && !imeVisible) Modifier.etaBackdrop(backdrop) else Modifier).background(pageBackground)
            .padding(start = if (wide) 152.dp else 0.dp)) {
            CompositionLocalProvider(LocalHubTabPage provides page) {
                HubTabFade(tab) { holder.SaveableStateProvider(tab.name) { content(tab) } }
            }
        }
        val items = remember(labels, icons, counts) {
            labels.indices.map { i ->
                GlassNavigationItem(icons[i], labels[i], labels[i],
                    badge = counts[i].takeIf { it > 0 }?.let { n -> { HubBadge(n) } })
            }
        }
        val layer = backdrop.layer
        val haptics = LocalHapticFeedback.current
        val editBar = onEditBar?.let { edit -> { haptics.performHapticFeedback(HapticFeedbackType.LongPress); edit() } }
        // 底栏文字最多放大到 1.3 倍：再大角标会压字、右端搜索钮被挤小（iOS 的底栏同样不跟随超大字号）。
        val density = LocalDensity.current
        val barDensity = remember(density) {
            androidx.compose.ui.unit.Density(density.density, minOf(density.fontScale, HubBarMaxFontScale))
        }
        CompositionLocalProvider(LocalDensity provides barDensity) {
        if (wide) {
            Column(Modifier.align(Alignment.CenterStart).widthIn(max = 148.dp).fillMaxHeight()
                .statusBarsPadding().navigationBarsPadding().padding(horizontal = 8.dp)) {
                searchButton()
                PlainHubBar(labels, icons, counts, tabs, tab, onTab, editBar, vertical = true, modifier = Modifier)
            }
        } else if (!imeVisible) {
            io.github.mangi.eta.ui.components.BottomScrollEdge(layer, pageBackground,
                Modifier.align(Alignment.BottomCenter).padding(bottom = navInset))
            val position = Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 16.dp).widthIn(max = 440.dp)
            io.github.mangi.eta.ui.components.EtaAnimatedContent(minimized, modifier = position,
                transitionSpec = { androidx.compose.animation.fadeIn(tween(collapseDuration)) togetherWith
                    androidx.compose.animation.fadeOut(tween(collapseDuration)) }, label = "hub-navigation") { compact ->
                if (compact) Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    io.github.mangi.eta.ui.components.EtaButton(labels[selectedIndex], { minimized = false })
                    searchButton()
                } else if (EtaCouiSupport.liquidControls && !EtaTheme.colors.increasedContrast) {
                    GlassNavigationBar(items, selectedIndex, { onTab(tabs[it]) }, layer,
                        modifier = Modifier.longPressToEdit(editBar), defaultWindowInsetsPadding = false,
                        selectedColor = EtaTheme.colors.accent, trailingAction = searchButton)
                } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlainHubBar(labels, icons, counts, tabs, tab, onTab, editBar, vertical = false,
                        modifier = Modifier.weight(1f))
                    searchButton()
                }
            }
        }
        }
    }
}

/** 底栏标签和角标跟随系统字号的上限。 */
internal const val HubBarMaxFontScale = 1.3f

@Composable
private fun HubBadge(count: Int) {
    Box(Modifier.defaultMinSize(minWidth = 18.dp, minHeight = 18.dp).clip(RoundedCornerShape(50)).background(EtaTheme.colors.danger).padding(horizontal = 3.dp), contentAlignment = Alignment.Center) {
        Text(if (count > 9) "9+" else count.toString(), style = EtaTypography.micro.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = androidx.compose.ui.graphics.Color.White)
    }
}

/**
 * 玻璃导航自己处理点击；长按在外层先看（Initial 阶段），按住超过系统长按时间且没挪动就打开设置，
 * 并吃掉这次抬起，不再触发点击。
 */
private fun Modifier.longPressToEdit(onLongPress: (() -> Unit)?): Modifier =
    if (onLongPress == null) this else pointerInput(onLongPress) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val released = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                }
                true
            }
            if (released == null) {
                onLongPress()
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        }
    }

/** 没有着色器时（本机测试、个别设备）的导航：同样的胶囊，实色玻璃底。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlainHubBar(
    labels: List<String>, icons: List<ImageVector>, counts: List<Int>, tabs: List<HubTab>, tab: HubTab, onTab: (HubTab) -> Unit,
    onLongPress: (() -> Unit)?, vertical: Boolean, modifier: Modifier,
) {
    val shape = RoundedCornerShape(percent = 50)
    val items: @Composable () -> Unit = {
        tabs.forEachIndexed { i, t ->
            val selected = t == tab
            val color = if (selected) EtaTheme.colors.accent else EtaTheme.colors.textPrimary
            Box(
                Modifier.clip(RoundedCornerShape(24.dp))
                    .then(if (selected) Modifier.background(EtaTheme.colors.textPrimary.copy(alpha = 0.08f)) else Modifier)
                    .combinedClickable(remember { MutableInteractionSource() }, null, role = Role.Tab,
                        onLongClick = onLongPress, onLongClickLabel = null) { onTab(t) }
                    .testTag("theme-tab-" + t.name).semantics { this.selected = selected }
                    .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp).padding(horizontal = 3.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(icons[i], null, Modifier.size(25.dp), tint = color)
                    Text(labels[i], maxLines = 1, style = EtaTheme.type.micro, color = color)
                }
                if (counts[i] > 0) Box(Modifier.align(Alignment.TopEnd)) { HubBadge(counts[i]) }
            }
        }
    }
    if (vertical) {
        Column(modifier.etaGlass(shape).padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { items() }
    } else {
        Row(modifier.fillMaxWidth().height(62.dp).etaGlass(shape).padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) { items() }
    }
}

/**
 * 20 号方案 20.2：底部导航换标签时只淡入新页（180ms），旧页立刻停画——同一时刻只画一页。
 * 四套主题共用（以前经典是两页交叉淡化，留白、看板、手记没有动画）。
 */
@Composable
internal fun HubTabFade(tab: HubTab, content: @Composable () -> Unit) {
    val motion = EtaTheme.motion
    val shown = remember { arrayOfNulls<HubTab>(1) }
    val alpha = remember(tab) { Animatable(if (shown[0] == null || shown[0] == tab) 1f else 0f) }
    SideEffect { shown[0] = tab }
    LaunchedEffect(alpha) { if (alpha.value < 1f) alpha.animateTo(1f, tween(motion.short, easing = motion.standard)) }
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha.value }) { content() }
}
