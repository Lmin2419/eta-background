package io.github.mangi.eta.ui.app.hub

import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import io.github.mangi.eta.ui.components.LocalHomeDraft
import io.github.mangi.eta.ui.components.LocalReturningDraft
import io.github.mangi.eta.ui.layout.LocalWorkspaceRail
import androidx.compose.foundation.layout.width

import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.components.etaBottomFog

import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.defaultMinSize
import io.github.mangi.eta.ui.theme.EtaTypography
import androidx.compose.animation.core.Animatable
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

/** 手机上底栏占的高度（不含系统导航栏），各标签页底部要让出这么多（另加系统导航栏）。 */
internal val HubBarReserve = PangTabBarHeight

/** 标签名（读屏、滑动时弹出的标签名、底栏设置里用）。 */
@Composable
internal fun hubTabLabel(tab: HubTab): String = stringResource(when (tab) {
    HubTab.Chat -> R.string.hub_tab_chat
    HubTab.Projects -> R.string.hub_tab_projects
    HubTab.Tasks -> R.string.hub_tab_tasks
    HubTab.Desktop -> R.string.hub_tab_desktop
    HubTab.Scheduled -> R.string.hub_tab_scheduled
    HubTab.Terminal -> R.string.hub_tab_terminal
    HubTab.Characters -> R.string.hub_tab_characters
    HubTab.Skills -> R.string.hub_tab_skills
    HubTab.Memory -> R.string.hub_tab_memory
    HubTab.Images -> R.string.hub_tab_images
})

internal fun hubTabIcon(tab: HubTab): ImageVector = when (tab) {
    HubTab.Chat -> EtaSymbols.Chat
    HubTab.Projects -> EtaSymbols.Folder
    HubTab.Tasks -> EtaSymbols.TaskAlt
    HubTab.Desktop -> EtaSymbols.Computer
    HubTab.Scheduled -> EtaSymbols.Schedule
    HubTab.Terminal -> EtaSymbols.Terminal
    HubTab.Characters -> EtaSymbols.Contacts
    HubTab.Skills -> EtaSymbols.MenuBook
    HubTab.Memory -> EtaSymbols.Neurology
    HubTab.Images -> EtaSymbols.Image
}

/** 选中的标签用同一个图标的实心版，没选中的是线条版（32 号方案第 3 节）。 */
internal fun hubTabSelectedIcon(tab: HubTab): ImageVector = when (tab) {
    HubTab.Chat -> EtaSymbols.ChatFilled
    HubTab.Projects -> EtaSymbols.FolderFilled
    HubTab.Tasks -> EtaSymbols.TaskAltFilled
    HubTab.Desktop -> EtaSymbols.ComputerFilled
    HubTab.Scheduled -> EtaSymbols.ScheduleFilled
    HubTab.Terminal -> EtaSymbols.TerminalFilled
    HubTab.Characters -> EtaSymbols.ContactsFilled
    HubTab.Skills -> EtaSymbols.MenuBookFilled
    HubTab.Memory -> EtaSymbols.NeurologyFilled
    HubTab.Images -> EtaSymbols.ImageFilled
}

/**
 * 主页：几个标签 + 底栏（30 号第 3 节：手机在底部、只有图标；宽屏在左侧竖栏）。每个标签的滚动位置等状态各自保留。
 * [tabs] 是底部从左到右的标签（第一个固定「对话」，后三格可换）；[onEditBar] 不为空时长按底栏打开「底部导航」设置。
 * 打字时（键盘弹出）底栏让开。读屏可以用自定义操作直接跳到别的标签。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MainHub(
    tab: HubTab,
    onTab: (HubTab) -> Unit,
    badges: HubBadges,
    tabs: List<HubTab> = HubBar.tabs(HubBar.defaults()),
    onEditBar: (() -> Unit)? = null,
    keyboardVisible: Boolean = WindowInsets.isImeVisible,
    content: @Composable (HubTab) -> Unit,
) {
    val holder = rememberSaveableStateHolder()
    val selected = tabs.indexOf(tab).coerceAtLeast(0)
    val travel = rememberHubTravel(selected, tabs.size)
    val reduced = EtaTheme.motion.reduceMotion
    val direction = LocalLayoutDirection.current
    val shortcuts = tabs.filter { it != tab }.map { dest ->
        CustomAccessibilityAction(hubTabLabel(dest)) { onTab(dest); true }
    }
    val pageBackground = if (tab == HubTab.Chat) EtaTheme.colors.canvas else EtaTheme.colors.groupedCanvas
    BoxWithConstraints(Modifier.fillMaxSize().background(pageBackground).semantics { customActions = shortcuts }) {
        val externalRail = LocalWorkspaceRail.current
        val wide = !externalRail && maxWidth >= 840.dp
        val page = HubTabPage(bottomInset = if (wide || externalRail) 0.dp else HubBarReserve)
        Box(Modifier.fillMaxSize().padding(start = if (wide) 80.dp else 0.dp)) {
            CompositionLocalProvider(LocalHubTabPage provides page) {
                Box(Modifier.fillMaxSize().graphicsLayer {
                    val offset = if (reduced) 0f else (selected - travel.value).coerceIn(-1f, 1f)
                    val sign = if (direction == LayoutDirection.Rtl) -1f else 1f
                    translationX = sign * offset * 16.dp.toPx()
                    alpha = 1f - .24f * kotlin.math.abs(offset)
                }) { holder.SaveableStateProvider(tab.name) { content(tab) } }
            }
        }
        // 底栏图标不跟着系统字号放大（只有读屏和滑动标签名用文字）；标签名最多放大到 1.3 倍。
        val density = LocalDensity.current
        val barDensity = remember(density) {
            Density(density.density, minOf(density.fontScale, HubBarMaxFontScale))
        }
        CompositionLocalProvider(LocalDensity provides barDensity, LocalHubTravel provides travel) {
            if (wide) {
                PangTabRail(tabs, tab, onTab, badges, Modifier.align(Alignment.CenterStart).width(80.dp).fillMaxHeight()
                    .statusBarsPadding().navigationBarsPadding())
            } else if (!externalRail && !keyboardVisible) {
                val departure = LocalHomeDraft.current?.trip
                val returning = LocalReturningDraft.current
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .graphicsLayer { translationY = (returning?.let { 1f - it.move.value } ?: departure?.bar?.value ?: 0f) * size.height }
                    .etaBottomFog(pageBackground).navigationBarsPadding()
                    .padding(horizontal = 8.dp)) {
                    PangTabBar(tabs, tab, onTab, badges, onEditBar, Modifier.widthIn(max = 480.dp).align(Alignment.Center))
                }
            }
        }
    }
}

/** 底栏标签名跟随系统字号的上限。 */
internal const val HubBarMaxFontScale = 1.3f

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
    LaunchedEffect(alpha) { if (alpha.value < 1f) alpha.animateTo(1f, motion.beat()) }
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha.value }) { content() }
}
