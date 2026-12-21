package io.github.mangi.eta.agent.overlay

import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme

/** 电脑上在跑的一个任务（会话）。 */
internal data class DesktopCapsuleTask(val id: String, val title: String)

/**
 * 电脑任务的悬浮胶囊（外观 › 运行提示 › 电脑任务选「悬浮胶囊」时，2026122105）。
 * 和手机任务的胶囊同一副样子、同一个位置（状态栏下方居中）；收起时一句「电脑：标题」或「电脑上 N 个任务运行中」，
 * 点开列出在跑的任务，点哪个就打开哪个会话。手机任务在跑时由服务把它收起，让给手机任务。
 */
@Composable
internal fun DesktopTaskCapsule(
    tasks: List<DesktopCapsuleTask>,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onOpenTask: (String) -> Unit,
    onOpenList: () -> Unit,
) {
    val palette = remember { darkEtaColors() }
    MiuixTheme(colors = palette.toMiuixColors(darkColorScheme())) {
        EtaTheme(palette) {
            var visible by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { visible = true }
            val motion = EtaMotion.Default
            val shape = if (expanded) EtaTheme.shapes.radiusLg else EtaTheme.shapes.radiusFull
            val label = desktopCapsuleLabel(tasks)
            val toggleDescription = stringResource(R.string.overlay_capsule_toggle, label)
            AnimatedVisibility(
                visible = visible,
                enter = slideInVertically(spring(motion.dampingRatio, motion.stiffness)) { -it } +
                    fadeIn(tween(motion.short, easing = motion.standard)),
                exit = slideOutVertically(tween(motion.exitDuration(260), easing = motion.accelerate)) { -it } +
                    fadeOut(tween(motion.exitDuration(260), easing = motion.accelerate)),
            ) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    Column(
                        Modifier
                            .padding(vertical = 6.dp)
                            .fillMaxWidth()
                            .etaElevation(EtaElevation.E3, shape)
                            .clip(shape)
                            .background(palette.surface.copy(alpha = 0.92f))
                            .border(1.dp, palette.outline, shape),
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button, onClick = onToggleExpanded)
                                .semantics { contentDescription = toggleDescription }
                                .heightIn(min = 40.dp)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(EtaSymbols.Computer, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            StatusRing(status = TaskVisualStatus.Running, size = 14.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(label, Modifier.weight(1f), color = palette.textPrimary, style = EtaTypography.footnote,
                                fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Icon(if (expanded) EtaSymbols.KeyboardArrowUp else EtaSymbols.KeyboardArrowDown,
                                contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(18.dp))
                        }
                        AnimatedVisibility(
                            visible = expanded,
                            enter = expandVertically(spring(motion.dampingRatio, motion.stiffness), clip = true) +
                                fadeIn(tween(motion.short, delayMillis = 40, easing = motion.standard)),
                            exit = shrinkVertically(spring(motion.dampingRatio, motion.stiffness), clip = true) +
                                fadeOut(tween(motion.exitDuration(260), easing = motion.accelerate)),
                        ) {
                            Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                tasks.take(MAX_ROWS).forEach { task ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(EtaTheme.shapes.radiusMd)
                                            .clickable(role = Role.Button) { onOpenTask(task.id) }
                                            .heightIn(min = 44.dp)
                                            .padding(horizontal = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(task.title, Modifier.weight(1f), color = palette.textPrimary, style = EtaTypography.subhead,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Icon(EtaSymbols.ChevronRight, contentDescription = null, tint = palette.textTertiary, modifier = Modifier.size(16.dp))
                                    }
                                }
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(EtaTheme.shapes.radiusMd)
                                        .clickable(role = Role.Button, onClick = onOpenList)
                                        .heightIn(min = 44.dp)
                                        .padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(stringResource(R.string.desktop_capsule_open_all), color = palette.accent,
                                        style = EtaTypography.subhead, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun desktopCapsuleLabel(tasks: List<DesktopCapsuleTask>): String = when (tasks.size) {
    1 -> stringResource(R.string.desktop_capsule_one, tasks.first().title)
    else -> stringResource(R.string.desktop_capsule_many, tasks.size)
}

private const val MAX_ROWS = 4
