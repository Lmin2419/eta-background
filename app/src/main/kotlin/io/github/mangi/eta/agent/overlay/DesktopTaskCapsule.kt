package io.github.mangi.eta.agent.overlay

import android.content.res.Resources
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntRect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.remote.DesktopApproval
import io.github.mangi.eta.agent.remote.DesktopLinkPrefs
import io.github.mangi.eta.agent.remote.DesktopQuestion
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.model.TaskVisualStatus
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.EtaTypography
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/** 电脑上在跑的一个任务（会话）。 */
internal data class DesktopCapsuleTask(val id: String, val title: String)

internal data class DesktopIslandPrompt(val requestId: String, val task: DesktopCapsuleTask, val action: Int)

/** 提醒范围与电脑通知一致。这里只提示打开会话，审批和回答仍由会话处理。 */
internal fun desktopIslandPrompt(
    tasks: List<DesktopCapsuleTask>,
    approvals: List<DesktopApproval>,
    questions: List<DesktopQuestion>,
    prefs: DesktopLinkPrefs,
): DesktopIslandPrompt? {
    if (!prefs.enabled) return null
    fun task(id: String) = tasks.firstOrNull { it.id == id && prefs.reminds(id) }
    if (prefs.remindApproval) for (approval in approvals) {
        val target = task(approval.sessionId) ?: continue
        return DesktopIslandPrompt(approval.id, target, R.string.island_review_action)
    }
    if (prefs.remindQuestion) for (question in questions) {
        val target = task(question.sessionId) ?: continue
        return DesktopIslandPrompt(question.id, target,
            if (question.isPlanReview) R.string.island_review_plan else R.string.island_answer_question)
    }
    return null
}

/**
 * 电脑任务的悬浮胶囊（外观 › 运行提示 › 电脑任务选「悬浮胶囊」时，2026122105；2026122205 换成 CapsuleShell 的新样子）。
 * 和手机任务的胶囊同一副壳、同一个位置（状态栏下方居中），圆环中间是电脑图标。收起时一个任务写标题、多个写「电脑上 N 个任务」，
 * 点开列出在跑的任务，点哪个就打开哪个会话。手机任务在跑时由服务把它收起，让给手机任务。
 *
 * [island] 不为空时画成围着摄像头的灵动岛。窗口的大小由 [DesktopCapsuleWindow] 分档管：展开前先放大，
 * [onCollapsedSettled] 时再缩回。
 */
@Composable
internal fun DesktopTaskCapsule(
    tasks: List<DesktopCapsuleTask>,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onOpenTask: (String) -> Unit,
    onOpenList: () -> Unit,
    onCollapsedSettled: () -> Unit = {},
    island: IslandPlan? = null,
    onIslandLine: (Boolean) -> Unit = {},
    onIslandPress: () -> Unit = {},
    onExpandedHeight: (Int) -> Unit = {},
    onCalibrate: (() -> Unit)? = null,
    fullscreen: Boolean = rememberFullscreen(),
    onTucked: (Boolean) -> Unit = {},
    /** 岛的窗口里看得见的几块。 */
    onIslandTouchable: (List<IntRect>) -> Unit = {},
    pending: DesktopIslandPrompt? = null,
    onHide: (() -> Unit)? = null,
) {
    val tuck by rememberUpdatedState(onTucked)
    LaunchedEffect(fullscreen) { tuck(fullscreen) }
    if (tasks.isEmpty()) return
    val part = LocalCapsulePart.current
    val covered = part == CapsulePart.Covered
    val prompt = pending?.takeIf { island?.covered == false }
    val stale = rememberIdleCapsule(prompt == null && !expanded && !covered && !fullscreen, tasks.first().id, tasks)
    val dim = animateFloatAsState(if (stale) 1f else 0f, EtaTheme.motion.calm(), label = "desktop_quiet")
    val reduce = EtaTheme.motion.reduceMotion
    val glyph = rememberVectorPainter(EtaSymbols.ComputerFilled)
    val label = desktopCapsuleLabel(tasks)
    if (island != null) {
        val host = LocalView.current
        val resources = LocalResources.current
        val haptic = LocalHapticFeedback.current
        LaunchedEffect(prompt?.requestId) {
            if (prompt != null && part != CapsulePart.Card) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        val words = remember(tasks, resources, prompt) {
            val usual = desktopIslandCopy(resources, tasks)
            if (prompt == null) usual else {
                val action = resources.getString(prompt.action)
                usual.copy(title = action, line = "$action, ${prompt.task.title}", detail = prompt.task.title.takeIf { tasks.size == 1 })
            }
        }
        // 只显示前四条，等处理的会话要能直接点进。
        val rows = remember(tasks, prompt) {
            if (prompt == null) tasks else listOf(prompt.task) + tasks.filterNot { it.id == prompt.task.id }
        }
        val status = if (prompt != null) TaskVisualStatus.Attention else TaskVisualStatus.Running
        TaskIsland(island, words, expanded, attention = prompt != null,
            description = stringResource(R.string.overlay_capsule_toggle, if (prompt == null) label else words.line), tag = DESKTOP_CAPSULE_TAG,
            ring = { if (!fullscreen) CapsuleRing(status, null, glyph, moving = !stale && !expanded && !covered) },
            onToggleExpanded = onToggleExpanded, onLineShown = onIslandLine, onCollapsedSettled = onCollapsedSettled,
            onExpandedHeight = onExpandedHeight, onPress = onIslandPress, tucked = fullscreen, clearance = { .22f * dim.value }, taskInk = Modifier, onTouchable = { areas -> host.limitTouches(areas, island); onIslandTouchable(areas) }) {
            Column {
                CapsuleTaskList(rows, onOpenTask, onOpenList, onHide, side = 16)
                if (onCalibrate != null) Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) { CalibrateHint(onCalibrate) }
            }
        }
        return
    }
    val expansion = rememberCapsuleDrag(expanded, onIslandPress) { onCollapsedSettled() }
    val steady = rememberSteadyWindow()
    val opening by remember { derivedStateOf { expansion.value > 0f } }
    val (birth, drop) = rememberCapsuleBirth()
    val gone = animateFloatAsState(if (fullscreen) 1f else 0f, EtaTheme.motion.calm(), label = "desktop_capsule_fullscreen")
    val text = tasks.singleOrNull()?.title ?: label
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        CapsuleReveal(
            anchorBody = true,
            progress = { expansion.value },
            birth = { birth.value },
            modifier = Modifier
                .graphicsLayer {
                    alpha = (1f - gone.value) * (1f - .22f * dim.value)
                    if (!reduce) {
                        scaleX = 1f - .08f * dim.value
                        scaleY = scaleX
                        translationY = -12.dp.toPx() * gone.value
                    }
                }
                .capsuleDrop { drop.value }
                .capsuleMargin()
                .testTag(DESKTOP_CAPSULE_TAG)
                .pillTouches()
                .capsuleSurface(attention = false) { expansion.value },
            header = { opened ->
                CapsuleHeader(
                    ring = { if (!fullscreen) CapsuleRing(TaskVisualStatus.Running, null, glyph, moving = !stale && !expanded && !covered) },
                    text = text, trailing = null, title = null, attention = false,
                    progress = { expansion.value },
                    description = stringResource(R.string.overlay_capsule_toggle, label),
                    opened = opened, modifier = Modifier.dragCapsule(expansion, expanded, onToggleExpanded, follow = expanded || !steady), onClick = onToggleExpanded,
                )
            },
            body = { if (expanded || opening) CapsuleTaskList(tasks, onOpenTask, onOpenList, onHide) },
        )
    }
}

@Composable
private fun CapsuleTaskList(tasks: List<DesktopCapsuleTask>, onOpenTask: (String) -> Unit, onOpenList: () -> Unit, onHide: (() -> Unit)?, side: Int = 12) {
    val colors = EtaTheme.colors
    Column(Modifier.padding(start = side.dp, end = side.dp, bottom = 8.dp)) {
        Column(Modifier.fillMaxWidth().clip(EtaTheme.shapes.radiusMd).background(colors.controlFill)) {
            tasks.take(DESKTOP_CAPSULE_MAX_ROWS).forEach { task ->
                // 排队时会话可能插队。按下和抬起之间行被替换，不能把点击送给新会话。
                key(task.id) {
                    val motion = EtaTheme.motion
                    val arrival = remember { Animatable(if (motion.reduceMotion) 1f else 0f) }
                    LaunchedEffect(motion) { arrival.animateTo(1f, motion.beat()) }
                    Row(
                        Modifier.revealRow().graphicsLayer { alpha = arrival.value }.fillMaxWidth().clickable(role = Role.Button) { onOpenTask(task.id) }
                            .heightIn(min = CAPSULE_ROW_DP.dp).padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // 只有一个任务时标题已经在上面那一行，这里不再重复一遍。
                        Text(if (tasks.size == 1) stringResource(R.string.desktop_capsule_open_one) else task.title,
                            Modifier.weight(1f), color = colors.textPrimary, style = EtaTypography.subhead,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Icon(EtaSymbols.ChevronRight, contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
        var more by remember(tasks.first().id) { mutableStateOf(false) }
        val turn = remember { CapsuleTurn() }
        Row(Modifier.revealRow(anchored = true).padding(top = 4.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                CapsulePages(turn, if (more) CapsulePage.More else CapsulePage.Main, live = true) { page ->
                    val hide = page == CapsulePage.More
                    Box(
                        Modifier.fillMaxWidth().clip(CircleShape).clickable(role = Role.Button) {
                            if (hide) onHide?.invoke() else onOpenList()
                        }.heightIn(min = CAPSULE_ROW_DP.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(stringResource(if (hide) R.string.capsule_hide_now else R.string.desktop_capsule_open_all),
                            color = colors.textSecondary, style = EtaTypography.footnote, fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (onHide != null) {
                val description = stringResource(if (more) R.string.action_back else R.string.action_more)
                Box(Modifier.size(CAPSULE_ROW_DP.dp).clip(CircleShape).semantics { contentDescription = description }
                    .clickable(role = Role.Button) { more = !more }, contentAlignment = Alignment.Center) {
                    MoreGlyph(open = more, tint = colors.textSecondary)
                }
            }
        }
    }
}

/** 灵动岛上写什么：右边是几个任务（只有一个就不写），滴下来的是会话标题。 */
internal fun desktopIslandCopy(resources: Resources, tasks: List<DesktopCapsuleTask>): IslandCopy {
    val one = tasks.singleOrNull()?.title
    val many = resources.getString(R.string.desktop_capsule_many, tasks.size)
    return IslandCopy(
        tail = if (one != null) null else tasks.size.toString(),
        line = one ?: many, title = one ?: many, detail = if (one != null) many else null)
}

@Composable
internal fun desktopCapsuleLabel(tasks: List<DesktopCapsuleTask>): String = when (tasks.size) {
    1 -> stringResource(R.string.desktop_capsule_one, tasks.first().title)
    else -> stringResource(R.string.desktop_capsule_many, tasks.size)
}

/** 展开时最多列几个任务，其余从「打开电脑会话列表」进。 */
internal const val DESKTOP_CAPSULE_MAX_ROWS = 4
internal const val CAPSULE_ROW_DP = 46
internal const val DESKTOP_CAPSULE_TAG = "desktop_task_capsule"
