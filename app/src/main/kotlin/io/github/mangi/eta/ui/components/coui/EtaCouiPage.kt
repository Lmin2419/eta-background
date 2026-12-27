package io.github.mangi.eta.ui.components.coui

import androidx.compose.runtime.Stable
import androidx.compose.ui.unit.LayoutDirection
import io.github.mangi.eta.ui.app.LocalBlurEnabled
import io.github.mangi.eta.ui.app.hub.LocalHubTabPage
import io.github.mangi.eta.ui.components.EtaIconButton
import io.github.mangi.eta.ui.components.LocalEtaWindow
import io.github.mangi.eta.ui.components.MiuixPageBottomSpacer
import io.github.mangi.eta.ui.layout.WidePageContent
import io.github.mangi.eta.ui.theme.EtaFixedWeight
import io.github.mangi.eta.ui.components.EtaSymbols

import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaCouiSupport
import io.github.mangi.eta.ui.components.glass.EtaDemandSceneBackdrop
import io.github.mangi.eta.ui.layout.horizontalCutoutPadding
import io.github.mangi.eta.ui.layout.rememberIsWideScreen
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import io.github.mangi.eta.ui.components.etaBarFog
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/*
 * 15 号方案第 1 期：二级页骨架换成 Miuix 玻璃（与上游 4.0 `PageScaffold` / `ScaffoldPage` 同一结构）。
 * - 顶栏是 `GlassTopAppBar`：手机上大标题随滚动收缩，宽屏或 [compact] 时固定小标题；
 *   内容从顶栏下面滚过时顶栏透出背后的内容（渐进模糊），在顶部时与页面连成一片。
 * - 返回键、右侧按钮是玻璃圆钮（`GlassIconButton`）。
 * - 页面内容只在顶栏需要透出时才被录制（滚到顶部就停），对话框、菜单另用根上的采样源。
 */


/** Miuix 大标题内缩 26，苹果对齐卡片边 16：差 10。见 [EtaCouiScaffold] 的顶栏。 */
private val TopBarTitleShift = 10.dp

/**
 * The collapsed Miuix bar has a fixed 52dp slot. Narrow covers scale the rest of
 * the page down to 320 layout dp. Avoid clipping a physical 44dp back button at
 * the top edge. Preserve the original text scale, page constraints and insets.
 */
@Composable
private fun CoverBarMetrics(content: @Composable () -> Unit) {
    val page = LocalDensity.current
    val platform = LocalResources.current.displayMetrics.density
    val header = remember(page, platform) {
        val density = maxOf(page.density, platform * .875f)
        if (density == page.density) page else Density(density, page.fontScale * page.density / density)
    }
    CompositionLocalProvider(LocalDensity provides header, content = content)
}

/** 历史接口：COUI 主题会改按压效果、滚动回弹和选字颜色，页面内容要换回 PANG 的。换成 Miuix 后不再需要，保留名字。 */
internal class EtaContentLocals

@Composable
internal fun rememberEtaContentLocals(): EtaContentLocals = remember { EtaContentLocals() }

@Composable
internal fun ProvideEtaContentLocals(@Suppress("UNUSED_PARAMETER") locals: EtaContentLocals, content: @Composable () -> Unit) = content()

/** 二级页内容的记录（玻璃顶栏的采样源）；关闭模糊或没有着色器时为 null。 */
@Composable
private fun rememberEtaPageBackdrop(base: Color): LayerBackdrop? {
    val blur = LocalBlurEnabled.current && EtaCouiSupport.shaders && isRuntimeShaderSupported()
    val backdrop = if (blur) rememberLayerBackdrop(backgroundColor = base) else null
    return io.github.mangi.eta.ui.components.trackRenderSource("二级页顶栏(玻璃)", backdrop)
}

/** 顶栏左侧的返回键：玻璃圆钮。 */
@Composable
internal fun EtaCouiPageBackButton(onClick: () -> Unit) {
    val back = io.github.mangi.eta.ui.components.rememberSinglePress(onClick)
    val icon: @Composable () -> Unit = {
        Icon(
            imageVector = EtaSymbols.ChevronLeft,
            contentDescription = stringResource(R.string.action_back),
            modifier = Modifier.size(28.dp),
            tint = EtaTheme.colors.textPrimary,
        )
    }
    val touch = io.github.mangi.eta.ui.app.hub.homeTouchHeight()
    if (touch > 48.dp) {
        // Give the control real space in the bar instead of overlapping adjacent actions.
        EtaIconButton(onClick = back, content = icon)
    } else if (EtaCouiSupport.liquidControls) GlassIconButton(onClick = back, content = icon)
    else top.yukonga.miuix.kmp.basic.IconButton(onClick = back, content = icon)
}

/**
 * 玻璃二级页骨架。[content] 收到：内容边距（含顶栏高度）、给滚动容器挂的嵌套滚动（让大标题跟着收缩）、
 * 宽屏两侧留白。[compact] 为真时用不收缩的小标题。
 */
@Composable
internal fun EtaCouiScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier,
    containerColor: Color,
    compact: Boolean,
    canScroll: () -> Boolean,
    actions: @Composable RowScope.() -> Unit,
    overlay: @Composable BoxScope.(PaddingValues) -> Unit = {},
    scrolledUnderBar: (() -> Boolean)? = null,
    content: @Composable (padding: PaddingValues, nestedScroll: NestedScrollConnection, sidePadding: Dp) -> Unit,
) {
    val inWindow = LocalEtaWindow.current != null
    val pageBackdrop = rememberEtaPageBackdrop(containerColor)
    val demand = remember(pageBackdrop, containerColor) { pageBackdrop?.let { EtaDemandSceneBackdrop(it, fallbackColor = containerColor) } }
    if (demand != null) {
        LaunchedEffect(demand, demand.isActive) {
            while (demand.isActive) {
                delay(250L)
                demand.refreshIdleState()
            }
        }
    }
    val behavior = MiuixScrollBehavior(state = rememberTopAppBarState(), canScroll = canScroll)
    val barState = behavior.state
    val glassActive by remember(barState, scrolledUnderBar) {
        derivedStateOf { scrolledUnderBar?.invoke() == true || barState.contentOffset < -1f || barState.overscrollOffset < -1f }
    }
    // 没有玻璃时不去读「滚没滚到顶栏下面」：读了，每次开始滑和滑回顶部整页都要重来一遍。
    val capture = pageBackdrop != null && (glassActive || demand?.isActive == true)
    if (demand != null) SideEffect { demand.setDelegateAttached(capture) }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = if (inWindow) Color.Transparent else containerColor,
        topBar = { CoverBarMetrics {
            // GlassTopAppBar takes its large size from title1 and its typeface from main.
            val styles = top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles
            top.yukonga.miuix.kmp.theme.MiuixTheme(colors = top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme,
                textStyles = styles.copy(title1 = EtaTheme.type.largeTitle, main = styles.main.copy(fontFamily = EtaFixedWeight.SemiBold))) {
            GlassTopAppBar(
                // 状态栏可能矮于挖孔；横屏的缺口还可能贴着返回键。整窗只在这里消费一次。
                modifier = Modifier.etaBarFog(containerColor, top = true) { glassActive }
                    .then(if (inWindow) Modifier else Modifier.windowInsetsPadding(
                        WindowInsets.statusBars.union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)))
                    .semantics { heading() },
                // 苹果的大标题和卡片左边对齐（离屏幕边 16）。Miuix 把大标题固定内缩 26 且不开放参数：
                // 这里把顶栏内容层左右各放宽 10，再把返回钮、右侧按钮各往里推 10，按钮仍在原位，
                // 大标题落到 16；收起后的小标题居中，两边对称放宽不影响。
                contentModifier = Modifier.layout { measurable, constraints ->
                    val extra = TopBarTitleShift.roundToPx()
                    if (!constraints.hasBoundedWidth) {
                        val placeable = measurable.measure(constraints)
                        return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    }
                    val placeable = measurable.measure(constraints.copy(
                        minWidth = constraints.minWidth + 2 * extra, maxWidth = constraints.maxWidth + 2 * extra))
                    layout((placeable.width - 2 * extra).coerceAtLeast(0), placeable.height) { placeable.place(-extra, 0) }
                },
                title = title,
                buttonSize = io.github.mangi.eta.ui.app.hub.homeTouchHeight(44.dp),
                // 宽屏、矮窗口（小折叠外屏、横屏）不放大标题，标题固定在顶栏一行。
                expandable = !compact && !rememberIsWideScreen() && !io.github.mangi.eta.ui.layout.rememberIsShortWindow(),
                progressiveBlur = pageBackdrop != null,
                backdrop = if (pageBackdrop != null && glassActive) pageBackdrop else null,
                scrollBehavior = behavior,
                backgroundAlpha = { 0f },
                defaultWindowInsetsPadding = false,
                // 放在主页标签里时（16 号方案）没有上一页，不显示返回键。
                navigationIcon = {
                    if (LocalHubTabPage.current == null) {
                        Box(Modifier.padding(start = TopBarTitleShift)) { EtaCouiPageBackButton(onBack) }
                    }
                },
                actions = {
                    Row(Modifier.padding(end = TopBarTitleShift), verticalAlignment = Alignment.CenterVertically, content = actions)
                },
            )
            }
        } },
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().then(if (pageBackdrop != null && capture) Modifier.layerBackdrop(pageBackdrop) else Modifier)) {
                WidePageContent { sidePadding ->
                    content(padding, behavior.nestedScrollConnection, sidePadding)
                }
            }
            overlay(padding)
        }
    }
}

/**
 * 大标题收起时顶栏高度每帧都在变。边距留到排版时再读，这几帧只重排，不把整个列表重新组合一遍。
 */
@Stable
private class LazyPagePadding(private val page: PaddingValues, private val side: Dp) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection) = side
    override fun calculateRightPadding(layoutDirection: LayoutDirection) = side
    override fun calculateTopPadding() = page.calculateTopPadding()
    override fun calculateBottomPadding() = page.calculateBottomPadding()
}

/** 列表二级页：[EtaCouiScaffold] 里放一个 LazyColumn（Miuix 的越界回弹和到边触感）。 */
@Composable
internal fun EtaCouiLazyPage(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier,
    containerColor: Color,
    compact: Boolean,
    listState: LazyListState,
    actions: @Composable RowScope.() -> Unit,
    extraNestedScroll: NestedScrollConnection?,
    overlay: @Composable BoxScope.(PaddingValues) -> Unit,
    content: LazyListScope.() -> Unit,
) {
    EtaCouiScaffold(
        title = title, onBack = onBack, modifier = modifier, containerColor = containerColor, compact = compact,
        canScroll = { listState.canScrollForward || listState.canScrollBackward },
        actions = actions, overlay = overlay,
        scrolledUnderBar = { listState.canScrollBackward },
    ) { padding, nestedScroll, sidePadding ->
        androidx.compose.foundation.lazy.LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .horizontalCutoutPadding()
                .navigationBarsPadding()
                .then(if (extraNestedScroll != null) Modifier.nestedScroll(extraNestedScroll) else Modifier)
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(nestedScroll),
            contentPadding = remember(padding, sidePadding) { LazyPagePadding(padding, sidePadding) },
        ) {
            content()
            // 底部留白不给 key：数据异步到达时（用量页等）新行插在它前面，带 key 的话 LazyColumn 会把
            // 「第一个可见项」钉在留白上，列表自己往上滚一截，第一张卡滑到展开的大标题下面。
            item(contentType = "bottom_spacer") { MiuixPageBottomSpacer() }
        }
    }
}
