package io.github.mangi.eta.ui.app.hub

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import top.yukonga.miuix.kmp.basic.Icon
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
 * - 按住在底栏上左右滑：胶囊**前沿先冲过去**（`lively`，回弹约 3%），**后沿晚 70ms 再跟上**（`livelyTrail`），
 *   中间被拉长；当前格上方弹出黑色标签名；松手进入那一页。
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
    // 胶囊的左右两条边，单位是「第几格」：相等时是一块普通胶囊，不等时被拉长横跨几格。
    val left = remember { Animatable(selectedIndex.toFloat()) }
    val right = remember { Animatable(selectedIndex.toFloat()) }
    var target by remember { mutableIntStateOf(selectedIndex) }
    var scrubbing by remember { mutableStateOf(false) }
    LaunchedEffect(selectedIndex) { if (!scrubbing) target = selectedIndex }
    LaunchedEffect(target, count) {
        val goal = target.coerceIn(0, count - 1).toFloat()
        // 往右走右边先动，往左走左边先动；后沿晚一点、不回弹地跟上。
        val towardRight = goal >= (left.value + right.value) / 2f
        val lead = if (towardRight) right else left
        val trail = if (towardRight) left else right
        coroutineScope {
            launch { lead.animateTo(goal, motion.lively()) }
            launch { delay(motion.livelyTrailLag); trail.animateTo(goal, motion.livelyTrail()) }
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
                    val w = PillWidth.toPx()
                    val h = PillHeight.toPx()
                    val x0 = cellPx * (minOf(left.value, right.value) + 0.5f) - w / 2f
                    val x1 = cellPx * (maxOf(left.value, right.value) + 0.5f) + w / 2f
                    drawRoundRect(pill, Offset(x0, (size.height - h) / 2f), Size(x1 - x0, h), CornerRadius(h / 2f))
                }
                .pointerInput(count) {
                    fun cellAt(x: Float) = (x / (size.width.toFloat() / count)).toInt().coerceIn(0, count - 1)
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
                            BarGesture.Tap -> currentTabs.getOrNull(cellAt(start.x))?.let(currentOnTab)
                            BarGesture.Hold -> {
                                haptics.longPress()
                                currentLongPress?.invoke()
                                do { val e = awaitPointerEvent(); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed })
                            }
                            BarGesture.Scrub -> {
                                scrubbing = true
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
                                        val now = cellAt(change.position.x)
                                        if (now != at) { at = now; target = now; haptics.tick() }
                                    }
                                } finally {
                                    scrubbing = false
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
                    Box {
                        Icon(if (isSelected) hubTabSelectedIcon(tab) else hubTabIcon(tab), null, Modifier.size(24.dp),
                            tint = if (isSelected) colors.textPrimary else colors.textSecondary)
                        if (badge > 0) Box(Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-6).dp)) { PangBadge(badge) }
                    }
                }
            }
        }
        // 滑动时当前格上方的黑色标签名（`pop` 冒出来）。
        val shownAt = target.coerceIn(0, count - 1)
        AnimatedVisibility(
            visible = scrubbing,
            modifier = Modifier.align(Alignment.TopStart).offset(x = cell * shownAt, y = (-40).dp).width(cell),
            enter = fadeIn(tween(motion.micro)) + scaleIn(motion.pop(), initialScale = 0.6f),
            exit = fadeOut(tween(motion.micro)) + scaleOut(tween(motion.micro), targetScale = 0.8f),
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
                Icon(if (isSelected) hubTabSelectedIcon(tab) else hubTabIcon(tab), null, Modifier.size(24.dp), tint = if (isSelected) colors.textPrimary else colors.textSecondary)
                if (badge > 0) Box(Modifier.align(Alignment.TopEnd)) { PangBadge(badge) }
            }
        }
    }
}

@Composable
private fun PangBadge(count: Int) {
    Box(Modifier.defaultMinSize(minWidth = 16.dp, minHeight = 16.dp).clip(RoundedCornerShape(50))
        .background(EtaTheme.colors.danger).padding(horizontal = 3.dp), contentAlignment = Alignment.Center) {
        Text(if (count > 9) "9+" else count.toString(), style = EtaTypography.micro.copy(fontWeight = FontWeight.Bold),
            color = androidx.compose.ui.graphics.Color.White)
    }
}
