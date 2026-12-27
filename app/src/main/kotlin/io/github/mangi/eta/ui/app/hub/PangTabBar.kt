package io.github.mangi.eta.ui.app.hub

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import io.github.mangi.eta.ui.theme.EtaMotion
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.components.rememberEtaHaptics
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.EtaTypography
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import top.yukonga.miuix.kmp.basic.Text
import kotlin.math.abs

/** 底栏本身的高度（不含系统导航栏）。 */
internal val PangTabBarHeight = 64.dp
private val PillWidth = 56.dp
private val PillHeight = 36.dp

private enum class BarGesture { Tap, Scrub, Hold, Cancel }

/**
 * 30 号第 3 节的底栏：只有图标，选中项垫一块浅灰胶囊（56×36dp）。
 *
 * - 点：换页。
 * - 按住在底栏上左右滑：胶囊和页面共用同一个位置，
 *   当前格上方弹出黑色标签名；松手进入那一页。
 * - 按住不动到长按时间：打开「底部导航」设置（[onLongPress] 为空时按住也算滑动，只弹标签名）。
 * - 读屏：每格是一个标签，有名字、选中状态，点按就是换页；长按动作是打开设置。
 */
@Composable
internal fun PangTabBar(
    tabs: List<HubTab>,
    selected: HubTab,
    onTab: (HubTab) -> Unit,
    badges: HubBadges,
    onLongPress: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val motion = EtaTheme.motion
    val colors = EtaTheme.colors
    val count = tabs.size.coerceAtLeast(1)
    val selectedIndex = tabs.indexOf(selected).coerceAtLeast(0)
    val labels = tabs.map { hubTabLabel(it) }
    val haptics = rememberEtaHaptics()
    val travel = LocalHubTravel.current ?: rememberHubTravel(selectedIndex, count)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var target by remember { mutableIntStateOf(selectedIndex) }
    val scrubbing by remember(travel) { androidx.compose.runtime.derivedStateOf { travel.finger != null } }
    LaunchedEffect(travel, selectedIndex, travel.tapped) {
        val destination = travel.tapped ?: return@LaunchedEffect
        if (destination == selectedIndex) {
            androidx.compose.runtime.snapshotFlow { travel.value }.first { abs(it - destination) <= .001f }
            if (travel.finger == null && travel.tapped == destination) haptics.tick()
            travel.tapped = null
        }
    }
    val currentTabs by rememberUpdatedState(tabs)
    val currentOnTab by rememberUpdatedState(onTab)
    val currentLongPress by rememberUpdatedState(onLongPress)
    val pill = colors.surfaceSunken
    BoxWithConstraints(modifier.fillMaxWidth().height(PangTabBarHeight)) {
        val cell = maxWidth / count
        Row(
            Modifier.fillMaxWidth().fillMaxHeight()
                .drawBehind {
                    val cellPx = size.width / count
                    val w = minOf(PillWidth.toPx(), cellPx)
                    val h = PillHeight.toPx()
                    val pos = if (rtl) count - 1f - travel.value else travel.value
                    val x0 = cellPx * (pos + 0.5f) - w / 2f
                    val x1 = x0 + w
                    drawRoundRect(pill, Offset(x0, (size.height - h) / 2f), Size(x1 - x0, h), CornerRadius(h / 2f))
                }
                .pointerInput(count, travel, rtl) {
                    fun position(x: Float) = hubPosition(x, size.width, count, rtl)
                    fun cellAt(x: Float) = (position(x) + .5f).toInt()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val start = down.position
                        val gesture = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            var result = BarGesture.Cancel
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) { change.consume(); result = BarGesture.Tap; break }
                                if (abs(change.position.x - start.x) > viewConfiguration.touchSlop) { result = BarGesture.Scrub; break }
                            }
                            result
                        } ?: if (currentLongPress != null) BarGesture.Hold else BarGesture.Scrub
                        when (gesture) {
                            BarGesture.Tap -> {
                                val index = cellAt(start.x)
                                travel.tapped = index.takeUnless { abs(travel.value - it) <= .001f }
                                currentTabs.getOrNull(index)?.let(currentOnTab)
                            }
                            BarGesture.Hold -> {
                                haptics.longPress()
                                currentLongPress?.invoke()
                                do { val e = awaitPointerEvent(); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed })
                            }
                            BarGesture.Scrub -> {
                                travel.tapped = null
                                travel.finger = position(start.x)
                                var at = cellAt(start.x)
                                target = at
                                try {
                                    while (true) {
                                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                        change.consume()
                                        if (!change.pressed) {
                                            currentTabs.getOrNull(at)?.let(currentOnTab)
                                            break
                                        }
                                        travel.finger = position(change.position.x)
                                        val now = cellAt(change.position.x)
                                        if (now != at) { at = now; target = now; haptics.tick() }
                                    }
                                } finally {
                                    travel.release()
                                }
                            }
                            BarGesture.Cancel -> Unit
                        }
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { i, tab ->
                val isSelected = tab == selected
                val label = labels[i]
                val badge = when (tab) { HubTab.Tasks -> badges.tasks; HubTab.Desktop -> badges.desktop; else -> 0 }
                Box(
                    Modifier.weight(1f).fillMaxHeight().testTag("theme-tab-" + tab.name)
                        .semantics(mergeDescendants = true) {
                            role = Role.Tab
                            contentDescription = if (badge > 0) "$label, $badge" else label
                            this.selected = isSelected
                            onClick { currentOnTab(tab); true }
                            currentLongPress?.let { edit -> onLongClick { edit(); true } }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    // 图标和计数各自对齐固定的标签格。大字的 9+ 比图标宽也不会把图标推开。
                    TabInk(tab, Modifier.size(24.dp).testTag("tab-ink-" + tab.name)) {
                        1f - abs(travel.value - i).coerceAtMost(1f)
                    }
                    if (badge > 0) PangBadge(badge, Modifier.offset(x = 12.dp, y = (-10).dp))
                }
            }
        }
        // 滑动时当前格上方的黑色标签名（`pop` 冒出来）。
        val shownAt = target.coerceIn(0, count - 1)
        AnimatedVisibility(
            visible = scrubbing,
            modifier = Modifier.align(Alignment.TopStart).offset(x = cell * shownAt, y = (-40).dp).width(cell),
            enter = fadeIn(motion.beat(EtaMotion.Beat.Finish)) + scaleIn(motion.settle(), initialScale = 0.92f),
            exit = fadeOut(motion.beat(EtaMotion.Beat.Finish)) + scaleOut(motion.beat(EtaMotion.Beat.Finish), targetScale = 0.8f),
            label = "tab-scrub-label",
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(labels.getOrElse(shownAt) { "" }, Modifier.clip(RoundedCornerShape(50)).background(colors.primaryButton)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                    style = EtaTheme.type.footnote.copy(fontWeight = FontWeight.Medium), color = colors.onPrimaryButton, maxLines = 1)
            }
        }
    }
}

/** 宽屏（≥ 840dp）左侧竖栏：同样只有图标，选中项垫浅灰胶囊。 */
@Composable
internal fun PangTabRail(tabs: List<HubTab>, selected: HubTab, onTab: (HubTab) -> Unit, badges: HubBadges, modifier: Modifier = Modifier) {
    val colors = EtaTheme.colors
    Column(modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        tabs.forEach { tab ->
            val isSelected = tab == selected
            val label = hubTabLabel(tab)
            val badge = when (tab) { HubTab.Tasks -> badges.tasks; HubTab.Desktop -> badges.desktop; else -> 0 }
            Box(
                Modifier.size(PillWidth, 48.dp).clip(RoundedCornerShape(50))
                    .then(if (isSelected) Modifier.background(colors.surfaceSunken) else Modifier)
                    .clickable(remember { MutableInteractionSource() }, null, role = Role.Tab) { onTab(tab) }
                    .testTag("theme-tab-" + tab.name)
                    .semantics { contentDescription = label; this.selected = isSelected },
                contentAlignment = Alignment.Center,
            ) {
                AnimatedTabInk(tab, isSelected)
                if (badge > 0) PangBadge(badge, Modifier.align(Alignment.TopEnd))
            }
        }
    }
}

@Composable
private fun AnimatedTabInk(tab: HubTab, selected: Boolean) {
    val motion = EtaTheme.motion
    val goal = if (selected) 1f else 0f
    val fill = animateFloatAsState(goal, animationSpec = motion.calm(), label = "tab-ink")
    TabInk(tab, Modifier.size(24.dp)) { if (motion.reduceMotion) goal else fill.value }
}

/** 线稿从底部填实。两段共用一条整数像素边界，选中途反向滑回也不会叠影。 */
@Composable
internal fun TabInk(tab: HubTab, modifier: Modifier, progress: () -> Float) {
    val outline = rememberVectorPainter(hubTabIcon(tab))
    val solid = rememberVectorPainter(hubTabSelectedIcon(tab))
    val colors = EtaTheme.colors
    Canvas(modifier) {
        val t = progress().coerceIn(0f, 1f)
        val split = kotlin.math.round(size.height * (1f - t))
        val ink = ColorFilter.tint(lerp(colors.textSecondary, colors.textPrimary, t))
        if (split > 0f) clipRect(bottom = split) {
            with(outline) { draw(size, colorFilter = ink) }
        }
        if (split < size.height) clipRect(top = split) {
            with(solid) { draw(size, colorFilter = ink) }
        }
    }
}

@Composable
private fun PangBadge(count: Int, modifier: Modifier) {
    val diameter = with(LocalDensity.current) {
        EtaTypography.micro.lineHeight.toDp().coerceAtLeast(16.dp)
    }
    Box(modifier.defaultMinSize(minWidth = diameter, minHeight = diameter).clip(RoundedCornerShape(50))
        .background(EtaTheme.colors.danger).padding(horizontal = 3.dp), contentAlignment = Alignment.Center) {
        Text(if (count > 9) "9+" else count.toString(), Modifier.width(IntrinsicSize.Max), maxLines = 1,
            style = EtaTypography.tabular(EtaTypography.micro).copy(fontWeight = FontWeight.Bold),
            color = Color.White)
    }
}
