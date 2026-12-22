package io.github.mangi.eta.agent.overlay

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaAnimatedVisibility as AnimatedVisibility
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.components.StatusRing
import io.github.mangi.eta.ui.model.TaskVisualStatus
import io.github.mangi.eta.ui.theme.EtaElevation
import io.github.mangi.eta.ui.theme.EtaMotion
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.EtaTypography
import io.github.mangi.eta.ui.theme.darkEtaColors
import io.github.mangi.eta.ui.theme.etaElevation
import io.github.mangi.eta.ui.theme.toMiuixColors
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme

/** 电脑上在跑的一个任务（会话）。 */
internal data class DesktopCapsuleTask(val id: String, val title: String)

/**
 * 电脑任务的悬浮胶囊（外观 › 运行提示 › 电脑任务选「悬浮胶囊」时，2026122105）。
 * 和手机任务的胶囊同一副样子、同一个位置（状态栏下方居中）；收起时一句「电脑：标题」或「电脑上 N 个任务」，
 * 点开列出在跑的任务，点哪个就打开哪个会话。手机任务在跑时由服务把它收起，让给手机任务。
 *
 * 展开和收起由一个进度带着宽、高、列表透明度一起走，全在窗口里面画（2026122203）：
 * 列表按展开后的宽度只量一次、停在最终位置不动，胶囊像拉开一样把它露出来，字不会跟着挪。
 * 窗口的大小由 [DesktopCapsuleWindow] 分两档管：展开前先放大，[onCollapsedSettled] 时再缩回。
 *
 * [collapsedWidthPx] 是收起时的宽度；不传就占满（预览和截图用）。
 */
@Composable
internal fun DesktopTaskCapsule(
    tasks: List<DesktopCapsuleTask>,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onOpenTask: (String) -> Unit,
    onOpenList: () -> Unit,
    collapsedWidthPx: Int = Int.MAX_VALUE,
    onCollapsedSettled: () -> Unit = {},
) {
    val palette = remember { darkEtaColors() }
    MiuixTheme(colors = palette.toMiuixColors(darkColorScheme())) {
        EtaTheme(palette) {
            var visible by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { visible = true }
            val enter = EtaMotion.Default
            val expansion = animateFloatAsState(
                targetValue = if (expanded) 1f else 0f,
                animationSpec = EtaTheme.motion.calm(),
                label = "desktop_capsule_expansion",
                finishedListener = { value -> if (value == 0f) onCollapsedSettled() },
            )
            val opening by remember { derivedStateOf { expansion.value > 0f } }
            // 圆角固定为那一行高度的一半：收起时正好是药丸，展开时也不用跳一下圆角。
            val shape = RoundedCornerShape((DesktopCapsuleWindow.headerHeightDp(LocalDensity.current.fontScale) / 2).dp)
            AnimatedVisibility(
                visible = visible,
                enter = slideInVertically(spring(enter.dampingRatio, enter.stiffness)) { -it } +
                    fadeIn(tween(enter.short, easing = enter.standard)),
                exit = slideOutVertically(tween(enter.exitDuration(260), easing = enter.accelerate)) { -it } +
                    fadeOut(tween(enter.exitDuration(260), easing = enter.accelerate)),
            ) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    CapsuleReveal(
                        progress = { expansion.value },
                        collapsedWidthPx = collapsedWidthPx,
                        modifier = Modifier
                            .padding(vertical = 6.dp)
                            .testTag(DESKTOP_CAPSULE_TAG)
                            .etaElevation(EtaElevation.E3, shape)
                            .clip(shape)
                            .background(palette.surface.copy(alpha = 0.92f))
                            .border(1.dp, palette.outline, shape),
                        header = { CapsuleHeader(desktopCapsuleLabel(tasks), { expansion.value }, onToggleExpanded) },
                        body = { if (expanded || opening) CapsuleTaskList(tasks, onOpenTask, onOpenList) },
                    )
                }
            }
        }
    }
}

/** 一行标题加一块从下面露出来的内容；[progress] 只在测量和绘制阶段读，动画过程中不重组。 */
@Composable
private fun CapsuleReveal(
    progress: () -> Float,
    collapsedWidthPx: Int,
    modifier: Modifier,
    header: @Composable () -> Unit,
    body: @Composable () -> Unit,
) {
    Layout(contents = listOf(header, body), modifier = modifier) { (headerSlot, bodySlot), constraints ->
        val open = progress().coerceIn(0f, 1f)
        val full = constraints.maxWidth
        // 和窗口宽度差成偶数：居中时两边一样多，不会因为取整左右抖 1 像素。
        val width = lerp(collapsedWidthPx.coerceAtMost(full), full, open).let { it + (full - it) % 2 }
        val top = headerSlot.first().measure(Constraints.fixedWidth(width))
        val list = bodySlot.firstOrNull()?.measure(Constraints.fixedWidth(full))
        val height = top.height + ((list?.height ?: 0) * open).roundToInt()
        layout(width, height) {
            top.place(0, 0)
            // 以窗口为准居中，宽度变化时列表在屏幕上不动；胶囊拉开大半再淡入，不露出被左右边缘切掉半截的字。
            list?.placeWithLayer((width - full) / 2, top.height) {
                alpha = ((progress() - 0.55f) / 0.4f).coerceIn(0f, 1f)
            }
        }
    }
}

@Composable
private fun CapsuleHeader(label: String, progress: () -> Float, onToggle: () -> Unit) {
    val colors = EtaTheme.colors
    val description = stringResource(R.string.overlay_capsule_toggle, label)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics { contentDescription = description }
            .heightIn(min = 40.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(EtaSymbols.Computer, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        StatusRing(status = TaskVisualStatus.Running, size = 14.dp)
        Spacer(Modifier.width(8.dp))
        Text(label, Modifier.weight(1f), color = colors.textPrimary, style = EtaTypography.footnote,
            fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(EtaSymbols.KeyboardArrowDown, contentDescription = null, tint = colors.textPrimary,
            modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = 180f * progress() })
    }
}

@Composable
private fun CapsuleTaskList(tasks: List<DesktopCapsuleTask>, onOpenTask: (String) -> Unit, onOpenList: () -> Unit) {
    val colors = EtaTheme.colors
    Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        tasks.take(DESKTOP_CAPSULE_MAX_ROWS).forEach { task ->
            CapsuleRow({ onOpenTask(task.id) }) {
                // 只有一个任务时标题已经在上面那一行，这里不再重复一遍。
                Text(if (tasks.size == 1) stringResource(R.string.desktop_capsule_open_one) else task.title,
                    Modifier.weight(1f), color = colors.textPrimary, style = EtaTypography.subhead,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(EtaSymbols.ChevronRight, contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(16.dp))
            }
        }
        CapsuleRow(onOpenList) {
            Text(stringResource(R.string.desktop_capsule_open_all), color = colors.accent, style = EtaTypography.subhead,
                fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun CapsuleRow(onClick: () -> Unit, content: @Composable RowScope.() -> Unit) = Row(
    Modifier
        .fillMaxWidth()
        .clip(EtaTheme.shapes.radiusMd)
        .clickable(role = Role.Button, onClick = onClick)
        .heightIn(min = 44.dp)
        .padding(horizontal = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    content = content,
)

@Composable
internal fun desktopCapsuleLabel(tasks: List<DesktopCapsuleTask>): String = when (tasks.size) {
    1 -> stringResource(R.string.desktop_capsule_one, tasks.first().title)
    else -> stringResource(R.string.desktop_capsule_many, tasks.size)
}

/** 展开时最多列几个任务，其余从「打开电脑会话列表」进。 */
internal const val DESKTOP_CAPSULE_MAX_ROWS = 4
internal const val DESKTOP_CAPSULE_TAG = "desktop_task_capsule"
