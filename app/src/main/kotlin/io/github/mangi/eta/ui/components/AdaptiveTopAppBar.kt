package io.github.mangi.eta.ui.components

import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.layout.rememberIsWideScreen
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text

/** Existing nested-scroll state owns collapse and fling; scrolling only invalidates layout/drawing. */
@Composable
fun AdaptiveTopAppBar(
    title: String, modifier: Modifier = Modifier, color: Color = EtaTheme.colors.canvas,
    scrollBehavior: ScrollBehavior? = null,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    bottomContent: @Composable () -> Unit = {},
    compact: Boolean = false,
) {
    // 宽屏和矮窗口（小折叠外屏、横屏）都不放大标题：标题固定在顶栏一行。
    val pinned = compact || rememberIsWideScreen() || io.github.mangi.eta.ui.layout.rememberIsShortWindow()
    val wasPinned = remember(scrollBehavior) { booleanArrayOf(false) }
    val state = scrollBehavior?.state
    val collapsed by remember(state, pinned) {
        derivedStateOf { pinned || (state?.collapsedFraction ?: 0f) >= 1f / 3f }
    }
    val outline = EtaTheme.colors.outline
    // 页面在顶部时顶栏与页面连成一片；内容滚到顶栏下面时，底部淡入一条细线。
    val scrolled by remember(state) { derivedStateOf { state == null || state.contentOffset < 0f || state.heightOffset < 0f } }
    val lineAlpha = androidx.compose.animation.core.animateFloatAsState(if (scrolled) 1f else 0f,
        androidx.compose.animation.core.tween(EtaTheme.motion.short), label = "topBarLine")
    Layout(
        modifier = modifier.fillMaxWidth().background(color)
            .drawWithContent {
                drawContent()
                val a = lineAlpha.value
                if (a > 0.01f) {
                    val y = size.height - 0.25.dp.toPx()
                    drawLine(outline.copy(alpha = outline.alpha * a), Offset(0f, y), Offset(size.width, y), 0.5.dp.toPx())
                }
            }
            // 玻璃窗口里不加状态栏内边距（窗口本身在状态栏下方 24dp）。
            .then(if (LocalEtaWindow.current == null) Modifier.windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top)) else Modifier)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
            .clipToBounds().pointerInput(Unit) { detectTapGestures { /* Preserve top-bar tap consumption. */ } },
        content = {
            Box(Modifier.padding(start = 8.dp), contentAlignment = Alignment.Center) { navigationIcon() }
            Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
            // 小标题始终在位，随折叠进度淡入并从下方滑入；大标题同时缩小、上移、淡出——
            // 两者跟手连续变化，往回滑则反向还原（不再在 1/3 处突然切换）。
            Box(Modifier.graphicsLayer {
                val f = if (pinned) 1f else (state?.collapsedFraction ?: 0f)
                val t = ((f - 0.3f) / 0.4f).coerceIn(0f, 1f)
                alpha = t
                translationY = (1f - t) * 10.dp.toPx()
            }.then(if (collapsed) Modifier else Modifier.clearAndSetSemantics {})) {
                Text(title, style = EtaTheme.type.topBarTitle, color = EtaTheme.colors.textPrimary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 16.dp)
                .then(if (collapsed) Modifier.clearAndSetSemantics {} else Modifier)) {
                if (!pinned) Text(title, style = EtaTheme.type.largeTitle, color = EtaTheme.colors.textPrimary,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
            }
            Box(Modifier.fillMaxWidth()) { bottomContent() }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val nav = measurables[0].measure(loose)
        val actionsPlaceable = measurables[1].measure(loose.copy(maxWidth = (constraints.maxWidth * 0.45f).toInt()))
        val small = measurables[2].measure(loose.copy(maxWidth = (constraints.maxWidth - nav.width - actionsPlaceable.width - 16.dp.roundToPx()).coerceAtLeast(0)))
        val large = measurables[3].measure(loose)
        val bottom = measurables[4].measure(loose)
        val expansion = if (pinned) 0 else large.height
        state?.let {
            val limit = -expansion.toFloat()
            if (it.heightOffsetLimit != limit) {
                it.heightOffsetLimit = limit
                if (!pinned && wasPinned[0]) it.heightOffset = if (it.contentOffset < 0f) limit else 0f
            }
            if (pinned) it.heightOffset = 0f
        }
        wasPinned[0] = pinned
        val offset = if (pinned) 0 else (state?.heightOffset ?: 0f).toInt().coerceIn(-expansion, 0)
        val toolbarHeight = maxOf(56.dp.roundToPx(), nav.height, actionsPlaceable.height, small.height)
        val titleHeight = expansion + offset
        layout(constraints.maxWidth, toolbarHeight + titleHeight + bottom.height) {
            nav.placeRelative(0, (toolbarHeight - nav.height) / 2)
            actionsPlaceable.placeRelative(constraints.maxWidth - actionsPlaceable.width, (toolbarHeight - actionsPlaceable.height) / 2)
            val titleX = ((constraints.maxWidth - small.width) / 2).coerceIn(nav.width, (constraints.maxWidth - actionsPlaceable.width - small.width).coerceAtLeast(nav.width))
            small.placeRelative(titleX, (toolbarHeight - small.height) / 2)
            if (!pinned) large.placeRelativeWithLayer(0, toolbarHeight + offset) {
                val f = (state?.collapsedFraction ?: 0f).coerceIn(0f, 1f)
                alpha = 1f - (f * 1.8f).coerceIn(0f, 1f)
                val scale = 1f - 0.14f * f
                scaleX = scale; scaleY = scale
                // 以左下角为原点缩小，看起来像大字「收」进顶栏。
                transformOrigin = TransformOrigin(0f, 1f)
            }
            bottom.placeRelative(0, toolbarHeight + titleHeight)
        }
    }
}
