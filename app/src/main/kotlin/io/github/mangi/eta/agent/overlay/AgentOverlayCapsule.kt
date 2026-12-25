package io.github.mangi.eta.agent.overlay

import io.github.mangi.eta.ui.theme.EtaShapes
import android.content.res.Resources
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.components.label
import io.github.mangi.eta.ui.model.TaskVisualStatus
import io.github.mangi.eta.ui.model.toTaskVisualStatus
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.EtaTypography
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

internal data class OverlayTaskItem(val id: String, val title: String)

/** IME、发送按钮和关闭手势都走主线程。一个编辑框只允许启动一次退出。 */
internal class SupplementExit {
    private var closing = false

    fun claim(): Boolean {
        if (closing) return false
        closing = true
        return true
    }
}

/** 药丸上写什么：一句话，和右边的小字（计划走到第几步）。窗口定宽和界面显示用同一份。 */
internal data class CapsuleCopy(val text: String, val trailing: String? = null)

internal fun AgentOverlayState.capsuleCopy(resources: Resources, taskCount: Int): CapsuleCopy {
    if (status.toTaskVisualStatus() == TaskVisualStatus.Attention) return CapsuleCopy(resources.getString(R.string.overlay_attention_prompt))
    val step = plan?.takeIf { phase == AgentOverlayPhase.RUNNING && it.total > 0 }
    val text = step?.text?.takeIf(String::isNotBlank) ?: status.localizedText(resources)
    return when {
        step != null -> CapsuleCopy(text, "${step.current}/${step.total}")
        taskCount > 1 -> CapsuleCopy(resources.getString(R.string.overlay_task_count, taskCount, text))
        else -> CapsuleCopy(text)
    }
}

/** 灵动岛上写什么：右边是第几步或几个任务，滴下来的是这一步在做什么（没有计划时是你说的那件事）。 */
internal fun AgentOverlayState.islandCopy(resources: Resources, taskCount: Int, title: String?): IslandCopy {
    val step = plan?.takeIf { phase == AgentOverlayPhase.RUNNING && it.total > 0 }
    val now = status.localizedText(resources)
    val attention = status.toTaskVisualStatus() == TaskVisualStatus.Attention
    val prompt = resources.getString(R.string.overlay_attention_prompt)
    return IslandCopy(
        tail = when {
            step != null -> "${step.current}/${step.total}"
            taskCount > 1 -> taskCount.toString()
            else -> null
        },
        line = if (attention) prompt else step?.text?.takeIf(String::isNotBlank) ?: title ?: now,
        title = title ?: now,
        detail = (if (attention) prompt else step?.text?.takeIf(String::isNotBlank) ?: now).takeIf { title != null },
    )
}

/**
 * 手机任务的悬浮胶囊（2026122205 重做，样子见 CapsuleShell.kt）。
 * 收起时是一枚圆环和当前步骤。展开后把这一步放大，下面留给进度、暂停和补充。
 * 点更多可以切任务或打开会话，停止前还要确认。
 * [island] 不为空时画成围着摄像头的灵动岛（[TaskIsland]），否则是状态栏下方居中的药丸；两种样子点开后内容一样。
 */
@Composable
internal fun AgentOverlayCapsule(
    state: AgentOverlayState,
    expanded: Boolean,
    yielded: Boolean,
    onToggleExpanded: () -> Unit,
    onCollapsedSettled: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onSupplementModeChange: (Boolean) -> Unit,
    onSupplement: (String) -> Unit,
    tasks: List<OverlayTaskItem> = emptyList(),
    selectedTaskId: String? = null,
    onSelectTask: (String) -> Unit = {},
    onOpenConversation: () -> Unit = {},
    onOpenPreview: () -> Unit = onOpenConversation,
    /** 展开并停稳以后，卡片（含四周留白）实际多高：窗口按它收紧，不多挡下面的应用。 */
    onExpandedHeight: (Int) -> Unit = {},
    island: IslandPlan? = null,
    onIslandLine: (Boolean) -> Unit = {},
    onIslandPress: () -> Unit = {},
    /** 岛的窗口里哪几块接触摸（已经告诉系统了，这里再知会一声）。 */
    onIslandTouchable: (List<androidx.compose.ui.unit.IntRect>) -> Unit = {},
    /** 应用全屏时胶囊收起来，状态栏回来再出现。 */
    fullscreen: Boolean = rememberFullscreen(),
    onTucked: (Boolean) -> Unit = {},
    /** 摄像头位置还没校正过时，卡片最下面给一个入口。 */
    onCalibrate: (() -> Unit)? = null,
) {
    var supplementMode by remember(selectedTaskId) { mutableStateOf(false) }
    var supplementText by remember(selectedTaskId) { mutableStateOf("") }
    val exit = remember(selectedTaskId, supplementMode) { SupplementExit() }
    val activeExit by rememberUpdatedState(exit)
    val modeChange by rememberUpdatedState(onSupplementModeChange)
    androidx.compose.runtime.DisposableEffect(selectedTaskId) {
        onDispose { if (supplementMode) modeChange(false) }
    }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    fun setSupplementMode(enabled: Boolean) {
        onSupplementModeChange(enabled)
        supplementMode = enabled
        if (!enabled) supplementText = ""
    }

    // 收起键盘后再切换窗口焦点，避免输入法在窗口失焦瞬间闪退或残留。
    fun leaveSupplementMode(then: () -> Unit = {}) {
        if (!supplementMode || !exit.claim()) return
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        scope.launch {
            delay(80)
            // 不关闭新任务的输入框。已确认的一句只交给按下发送时捕获的任务。
            if (exit === activeExit) setSupplementMode(false)
            then()
        }
    }

    LaunchedEffect(expanded) {
        if (!expanded && supplementMode) leaveSupplementMode()
    }

    val tuck by rememberUpdatedState(onTucked)
    LaunchedEffect(fullscreen) { tuck(fullscreen) }

    // 为 Agent 手势让路：离开时快速上移收小淡出，回来时用弹簧落回，只改绘制层不触发重排。
    val motion = EtaTheme.motion
    val clearance by animateFloatAsState(
        targetValue = if (yielded || (fullscreen && island == null)) 1f else 0f,
        animationSpec = if (motion.reduceMotion) tween(motion.short, easing = motion.standard) else if (yielded) {
            tween(motion.exitDuration(260), easing = motion.accelerate)
        } else {
            spring(dampingRatio = motion.dampingRatio, stiffness = motion.stiffness)
        },
        label = "capsule_clearance",
    )
    val visualStatus = state.status.toTaskVisualStatus()
    val stale = rememberIdleCapsule(visualStatus == TaskVisualStatus.Running && !expanded && !yielded && !fullscreen,
        selectedTaskId, state)
    val dim = animateFloatAsState(if (stale) 1f else 0f, motion.calm(), label = "capsule_quiet")
    val attention = visualStatus == TaskVisualStatus.Attention
    val haptic = LocalHapticFeedback.current
    var previous by remember(selectedTaskId) { mutableStateOf(visualStatus) }
    LaunchedEffect(visualStatus, selectedTaskId) {
        val justFinished = previous != TaskVisualStatus.Success && visualStatus == TaskVisualStatus.Success
        previous = visualStatus
        if (attention) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (justFinished && !fullscreen && !yielded) {
            if (!motion.reduceMotion) delay((motion.micro + motion.short).toLong())
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        }
    }
    val resources = LocalResources.current
    val copy = remember(state, tasks.size, resources) { state.capsuleCopy(resources, tasks.size) }
    val completed = visualStatus == TaskVisualStatus.Success
    val trailing = key(selectedTaskId) { heldUnless(!completed, copy.trailing) }
    val plan = state.plan?.takeIf { state.phase == AgentOverlayPhase.RUNNING && it.total > 0 }
    val title = tasks.firstOrNull { it.id == selectedTaskId }?.title
    val spoken = if (plan != null) stringResource(R.string.task_plan_step, plan.current, plan.total, plan.text) else copy.text
    val description = listOfNotNull(title, visualStatus.label(), stringResource(R.string.overlay_capsule_toggle, spoken)).joinToString(", ")

    val expansion = rememberCapsuleDrag(expanded, onIslandPress, onCollapsedSettled)
    // 点开那一下和收完那一下各变一次，中间不变。
    val wantOpen by rememberUpdatedState(expanded)
    val live by remember { derivedStateOf { wantOpen || expansion.value > 0f } }
    val outerHeight = remember { mutableIntStateOf(0) }
    val reportHeight by rememberUpdatedState(onExpandedHeight)
    LaunchedEffect(Unit) {
        snapshotFlow { if (expansion.value == 1f) outerHeight.intValue else 0 }.filter { it > 0 }.collect { reportHeight(it) }
    }
    val (birth, drop) = rememberCapsuleBirth()

    // 卡片收着的时候也排好放在那儿，但不跟着每一句思考刷新；点开那一刻换成最新的。
    val thought = heldUnless(live, (if (state.status == AgentOverlayStatus.GeneratingAnswer) state.detailText.takeLast(96) else state.thought)
        .takeIf { state.phase == AgentOverlayPhase.RUNNING }.orEmpty())
    val phase = heldUnless(live, state.phase)
    val taskInk = Modifier.rememberTaskInk(selectedTaskId, tasks, motion)
    var more by remember(selectedTaskId, expanded) { mutableStateOf(false) }
    var confirm by remember(selectedTaskId, expanded) { mutableStateOf(false) }
    val main = if (attention) copy.text else plan?.text?.takeIf(String::isNotBlank) ?: state.status.localizedText(resources)
    val detail = if (plan != null) stringResource(R.string.widget_step, plan.current, plan.total) else title?.takeUnless { it == main }
    val controls: @Composable () -> Unit = {
        val scroll = rememberScrollState()
        LaunchedEffect(selectedTaskId, more, confirm, supplementMode) { scroll.scrollTo(0) }
        // 药丸主标题和步数先出来，任务名和思考尾句再跟上。岛有自己的标题和展开节奏。
        val secondary = if (island == null) Modifier.graphicsLayer {
            alpha = motion.capsuleInk(CapsuleGrowth.height(expansion.value))
        } else Modifier
        Column(
            Modifier.verticalScroll(scroll).padding(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (plan != null) {
                PlanSteps(plan.current, plan.total)
                if (tasks.size > 1 && title != null && !more && !confirm && title != main) Text(title,
                    secondary.revealRow(), color = EtaTheme.colors.textSecondary, style = EtaTypography.footnote,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!more && !confirm && !supplementMode) key(selectedTaskId) { ThoughtLine(thought, secondary) }
            if (confirm) {
                Text(stringResource(R.string.eta_task_stop_confirm), Modifier.revealRow(),
                    color = EtaTheme.colors.textPrimary, style = EtaTypography.headline)
                Row(Modifier.revealLastActions().fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CapsuleAction(R.string.action_cancel, Modifier.weight(1f)) { confirm = false }
                    CapsuleAction(R.string.overlay_stop_task, Modifier.weight(1f), primary = true) {
                        confirm = false
                        onStop()
                    }
                }
            } else if (supplementMode) {
                Box(Modifier.revealRow()) { OverlaySupplementInput(
                    value = supplementText,
                    onValueChange = { supplementText = it },
                    onCancel = { leaveSupplementMode() },
                    onSend = {
                        val text = supplementText.trim()
                        if (text.isNotBlank()) leaveSupplementMode { onSupplement(text) }
                    },
                    paused = phase == AgentOverlayPhase.PAUSED,
                ) }
            } else {
                if (more) {
                    CapsuleAction(R.string.overlay_open_conversation_short, Modifier.revealRow().fillMaxWidth()) {
                        more = false
                        onOpenConversation()
                    }
                    CapsuleAction(R.string.task_notice_view, Modifier.revealRow().fillMaxWidth()) {
                        more = false
                        onOpenPreview()
                    }
                    CapsuleAction(R.string.action_stop, Modifier.revealRow().fillMaxWidth()) {
                        more = false
                        confirm = true
                    }
                    if (onCalibrate != null) CalibrateHint(onCalibrate)
                    // 不让很长的任务列表把停止、预览和返回会话推到几屏以外。
                    if (tasks.size > 1) TaskSwitcher(tasks, selectedTaskId, onSelectTask, taskInk)
                } else {
                    Row(Modifier.revealLastActions().fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (phase == AgentOverlayPhase.RUNNING || phase == AgentOverlayPhase.PAUSED) {
                            val pause = phase == AgentOverlayPhase.RUNNING
                            CapsuleAction(if (pause) R.string.overlay_pause else R.string.overlay_resume,
                                Modifier.weight(1f), onClick = if (pause) onPause else onResume)
                        }
                        CapsuleAction(R.string.overlay_supplement_short, Modifier.weight(1f), primary = true) {
                            setSupplementMode(true)
                        }
                    }
                }
            }
        }
    }
    val pages = remember(tasks, selectedTaskId, supplementMode) {
        if (tasks.size < 2 || supplementMode) null else
            CapsulePager(tasks, tasks.indexOfFirst { it.id == selectedTaskId }.coerceAtLeast(0))
    }
    pages?.expanded = expanded
    val pageSwipe = Modifier.pageCapsule(pages, onSelectTask)
    var retired by androidx.compose.runtime.remember(selectedTaskId, visualStatus, island) { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(visualStatus, expanded, selectedTaskId, island) {
        if (visualStatus == TaskVisualStatus.Success && !expanded) {
            kotlinx.coroutines.delay(motion.islandHoldMillis)
            retired = true
        } else retired = false
    }
    val hide = animateFloatAsState(if (retired) 1f else 0f, tween(motion.toastExit, easing = motion.accelerate),
        label = "completed_capsule_exit")
    // 标题、环和右侧选中记号共用一次短促的入场，不重建按钮或旧任务的数据副本。
    val ring: @Composable () -> Unit = {
        if (!fullscreen && !yielded) {
            Box(Modifier.size((if (island == null) CapsuleMetrics.RING_DP else IslandPlan.RING_DP).dp), contentAlignment = Alignment.Center) {
                key(selectedTaskId) {
                    CapsuleRing(visualStatus, plan?.let { it.current.toFloat() / it.total }, painterResource(R.drawable.ic_notification), moving = !stale && !expanded)
                }
            }
        }
    }
    val links: (@Composable () -> Unit)? = if (!supplementMode) {
        {
            val label = stringResource(R.string.action_more)
            val stop = stringResource(R.string.overlay_stop_task)
            Box(Modifier.size(48.dp).clip(CircleShape)
                .combinedClickable(role = Role.Button, onLongClickLabel = stop,
                    onLongClick = { more = false; confirm = true },
                    onClick = { if (confirm) confirm = false else more = !more })
                .semantics {
                    this[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription] =
                        if (confirm || more) listOf(label) else listOf(label, stop)
                }, contentAlignment = Alignment.Center) {
                Icon(EtaSymbols.MoreHoriz, null, Modifier.size(24.dp), tint = EtaTheme.colors.textSecondary)
            }
        }
    } else null
    if (island != null) {
        val words = remember(state, tasks.size, title, resources) { state.islandCopy(resources, tasks.size, title) }
        val view = LocalView.current
        val tail = key(selectedTaskId) { heldUnless(!completed, words.tail) }
        TaskIsland(island, words.copy(tail = tail, title = main, detail = detail), expanded, attention, description, TASK_CAPSULE_TAG, ring,
            onToggleExpanded = onToggleExpanded, onLineShown = onIslandLine, onCollapsedSettled = onCollapsedSettled,
            onExpandedHeight = onExpandedHeight, onPress = onIslandPress, clearance = { maxOf(clearance, .22f * dim.value) }, busy = visualStatus == TaskVisualStatus.Running && !yielded && !stale, tucked = fullscreen || retired, modifier = pageSwipe, taskInk = taskInk, pages = pages, links = links,
            taskKey = selectedTaskId, expansion = expansion, onTouchable = { areas -> view.limitTouches(areas); onIslandTouchable(areas) }, body = controls)
        return
    }

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        CapsuleReveal(
            progress = { expansion.value },
            birth = { birth.value },
            modifier = Modifier
                .onSizeChanged { outerHeight.intValue = it.height }
                .capsuleDrop { drop.value }
                .graphicsLayer {
                    alpha = (1f - clearance) * (1f - hide.value) * (1f - .22f * dim.value)
                    if (!motion.reduceMotion) {
                        val shrink = 1f - 0.08f * maxOf(clearance, hide.value, dim.value)
                        scaleX = shrink
                        scaleY = shrink
                        translationY = -12.dp.toPx() * clearance
                    }
                    transformOrigin = TransformOrigin(0.5f, 0f)
                }
                .capsuleMargin().then(pageSwipe)
                .testTag(TASK_CAPSULE_TAG)
                .pillTouches()
                .capsuleSurface(attention) { expansion.value },
            header = { opened ->
                // 同一任务的步骤照常过渡。换任务时不把上一条状态画在新标题下。
                androidx.compose.runtime.CompositionLocalProvider(LocalCardCopy provides CardCopy(main, detail)) {
                    PageHeader(pages) { key(selectedTaskId) { CapsuleHeader(
                    ring = ring,
                    text = copy.text, trailing = trailing, title = title, attention = attention,
                    progress = { expansion.value }, description = description, opened = opened, links = links, modifier = Modifier.dragCapsule(expansion, expanded, onToggleExpanded), titleModifier = taskInk, onClick = onToggleExpanded,
                    ) } }
                }
            },
            body = {
                if (live) controls()
            },
        )
    }
}

@Composable
private fun Modifier.rememberTaskInk(
    selected: String?,
    tasks: List<OverlayTaskItem>,
    motion: io.github.mangi.eta.ui.theme.EtaMotion,
): Modifier {
    val index = tasks.indexOfFirst { it.id == selected }
    val last = remember { mutableIntStateOf(index) }
    val slide = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(selected, index, motion) {
        val before = last.intValue
        last.intValue = index
        if (before == index || before < 0 || index < 0 || motion.reduceMotion) {
            slide.snapTo(0f)
        } else {
            val velocity = slide.velocity
            if (!slide.isRunning && slide.value == 0f) slide.snapTo(if (index > before) 1f else -1f)
            slide.animateTo(0f, motion.calm(), initialVelocity = velocity)
        }
    }
    return graphicsLayer {
        val p = slide.value
        translationX = if (motion.reduceMotion) 0f else 8.dp.toPx() * p
        alpha = motion.taskInkAlpha(p)
    }
}

/** [live] 时跟着 [value] 走，不然停在最后一次的样子：看不见的内容不用跟着刷新。 */
@Composable
private fun <T> heldUnless(live: Boolean, value: T): T {
    val held = remember { arrayOf<Any?>(value) }
    if (live) held[0] = value
    @Suppress("UNCHECKED_CAST")
    return held[0] as T
}

/** 岛没对准摄像头时从这里去校正；校正过一次就不再出现。 */
@Composable
internal fun CalibrateHint(onClick: () -> Unit) {
    Text(stringResource(R.string.island_calibrate_hint), color = EtaTheme.colors.textSecondary, style = EtaTypography.footnote,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.revealRow().fillMaxWidth().clip(CircleShape).clickable(role = Role.Button, onClick = onClick).padding(vertical = 10.dp))
}

/** 只留一条连续的进度。 */
@Composable
private fun PlanSteps(current: Int, total: Int) {
    val colors = EtaTheme.colors
    val fraction = (current.toFloat() / total).coerceIn(0f, 1f)
    Box(Modifier.revealRow().fillMaxWidth().height(4.dp).clip(CircleShape).background(colors.controlFill)) {
        Box(Modifier.fillMaxWidth(fraction).height(4.dp).clip(CircleShape).background(colors.brand))
    }
}

/**
 * 思考尾句：单行、从左侧裁掉旧内容，让最新的字始终可见。
 * 出现过一次以后就一直占着这一行，内容空了只淡出，避免卡片上下跳动。
 */
@Composable
private fun ThoughtLine(thought: String, modifier: Modifier = Modifier) {
    val motion = EtaTheme.motion
    val shown = thought.isNotBlank()
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(motion.short, easing = motion.standard), label = "thought_alpha")
    var lastThought by remember { mutableStateOf("") }
    if (shown) lastThought = thought
    if (lastThought.isEmpty()) return
    Text(
        text = lastThought,
        color = EtaTheme.colors.textSecondary,
        style = EtaTypography.footnote,
        maxLines = 1,
        // 起始端省略：保留尾部最新的推理，像滚动字幕一样向前推进。
        overflow = TextOverflow.StartEllipsis,
        modifier = modifier.revealRow().graphicsLayer { this.alpha = alpha },
    )
}

/** 同时有几件事在做时，点一行换成控制那一件。 */
@Composable
private fun TaskSwitcher(tasks: List<OverlayTaskItem>, selectedTaskId: String?, onSelectTask: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = EtaTheme.colors
    Column(Modifier.fillMaxWidth().clip(EtaTheme.shapes.radiusMd).background(colors.controlFill)) {
        tasks.forEach { task ->
            val chosen = task.id == selectedTaskId
            Row(
                Modifier.revealRow().fillMaxWidth().clickable(role = Role.RadioButton) { onSelectTask(task.id) }
                    .semantics { selected = chosen }
                    .heightIn(min = 48.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(task.title, Modifier.weight(1f), color = if (chosen) colors.textPrimary else colors.textSecondary,
                    style = EtaTypography.subhead, fontWeight = if (chosen) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (chosen) Icon(EtaSymbols.Check, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(18.dp).then(modifier))
            }
        }
    }
}

@Composable
private fun CapsuleAction(label: Int, modifier: Modifier, primary: Boolean = false, onClick: () -> Unit) {
    val colors = EtaTheme.colors
    val name = stringResource(label)
    Box(modifier.heightIn(min = 48.dp).clip(CircleShape)
        .background(if (primary) colors.primaryButton else colors.controlFill)
        .clickable(role = Role.Button, onClick = onClick)
        .semantics { contentDescription = name }.padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center) {
        Text(name, style = EtaTypography.subhead, color = if (primary) colors.onPrimaryButton else colors.textPrimary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

internal const val TASK_CAPSULE_TAG = "phone_task_capsule"
