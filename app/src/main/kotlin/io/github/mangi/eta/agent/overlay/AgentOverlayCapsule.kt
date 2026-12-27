package io.github.mangi.eta.agent.overlay

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntRect
import io.github.mangi.eta.ui.theme.EtaMotion
import io.github.mangi.eta.ui.theme.EtaShapes
import android.content.res.Resources
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.hub.homeTouchHeight
import io.github.mangi.eta.ui.components.EtaAnimatedContent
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
        hint = if (attention) prompt else step?.text?.takeIf(String::isNotBlank) ?: now,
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
    onIslandTouchable: (List<IntRect>) -> Unit = {},
    /** 应用全屏时胶囊收起来，状态栏回来再出现。 */
    fullscreen: Boolean = rememberFullscreen(),
    onTucked: (Boolean) -> Unit = {},
    /** 摄像头位置还没校正过时，卡片最下面给一个入口。 */
    onCalibrate: (() -> Unit)? = null,
    onHide: (() -> Unit)? = null,
) {
    var supplementMode by remember(selectedTaskId) { mutableStateOf(false) }
    var supplementText by remember(selectedTaskId) { mutableStateOf("") }
    val exit = remember(selectedTaskId, supplementMode) { SupplementExit() }
    val activeExit by rememberUpdatedState(exit)
    val modeChange by rememberUpdatedState(onSupplementModeChange)
    DisposableEffect(selectedTaskId) {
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
        animationSpec = if (motion.reduceMotion) motion.inkIn() else if (yielded) {
            motion.contentOut()
        } else {
            motion.follow()
        },
        label = "capsule_clearance",
    )
    val visualStatus = state.status.toTaskVisualStatus()
    val part = LocalCapsulePart.current
    val covered = part == CapsulePart.Covered
    val stale = rememberIdleCapsule(visualStatus == TaskVisualStatus.Running && !expanded && !covered && !yielded && !fullscreen,
        selectedTaskId, state)
    val dim = animateFloatAsState(if (stale) 1f else 0f, motion.calm(), label = "capsule_quiet")
    val attention = visualStatus == TaskVisualStatus.Attention
    val openChat = island?.covered == false && state.status == AgentOverlayStatus.ContinuationUnavailable
    val haptic = LocalHapticFeedback.current
    var previous by remember(selectedTaskId) { mutableStateOf(visualStatus) }
    LaunchedEffect(visualStatus, selectedTaskId) {
        val justFinished = previous != TaskVisualStatus.Success && visualStatus == TaskVisualStatus.Success
        val same = previous == visualStatus
        previous = visualStatus
        // 两个窗口只震一次：盖着的那个不出声，刚盖上来的卡片不重复提醒。
        if (covered || part == CapsulePart.Card && same) return@LaunchedEffect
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
    val spoken = if (plan != null && !openChat)
        stringResource(R.string.task_plan_step, plan.current, plan.total, plan.text) else copy.text
    val description = listOfNotNull(title, visualStatus.label(), stringResource(R.string.overlay_capsule_toggle, spoken)).joinToString(", ")

    val expansion = rememberCapsuleDrag(expanded, onIslandPress, onCollapsedSettled)
    val steady = rememberSteadyWindow()
    // 点开那一下和收完那一下各变一次，中间不变。
    val wantOpen by rememberUpdatedState(expanded)
    val live by remember { derivedStateOf { wantOpen || expansion.value > 0f } }
    val outerHeight = remember { mutableIntStateOf(0) }
    val margins = with(LocalDensity.current) { CapsuleMetrics.MARGIN_TOP_DP.dp.roundToPx() + CapsuleMetrics.MARGIN_BOTTOM_DP.dp.roundToPx() }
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
    var more by remember(selectedTaskId) { mutableStateOf(false) }
    var confirm by remember(selectedTaskId) { mutableStateOf(false) }
    // 收起时整张卡片原样缩回去，收完了才翻回第一页。
    LaunchedEffect(live) { if (!live) { more = false; confirm = false } }
    val page = heldUnless(expanded || !live, when {
        confirm -> CapsulePage.Confirm
        supplementMode -> CapsulePage.Supplement
        more -> CapsulePage.More
        else -> CapsulePage.Main
    })
    val turn = remember { CapsuleTurn() }
    val scroll = rememberScrollState()
    // 内容比屏幕还长时，翻页先吃掉滚动里看不见的那一截。
    val trim = remember(turn, scroll) { { (turn.trim - scroll.maxValue).coerceAtLeast(0f) } }
    val main = if (attention) copy.text else plan?.text?.takeIf(String::isNotBlank) ?: state.status.localizedText(resources)
    val detail = if (plan != null) stringResource(R.string.widget_step, plan.current, plan.total) else title?.takeUnless { it == main }
    val active = phase == AgentOverlayPhase.RUNNING || phase == AgentOverlayPhase.PAUSED
    val controls: @Composable () -> Unit = {
        LaunchedEffect(selectedTaskId, page) { scroll.scrollTo(0) }
        // 药丸主标题和步数先出来，任务名和思考尾句再跟上。岛有自己的标题和展开节奏。
        val secondary = if (island == null) Modifier.graphicsLayer {
            alpha = motion.capsuleInk(CapsuleGrowth.height(expansion.value))
        } else Modifier
        Column(
            Modifier.verticalScroll(scroll).padding(start = 16.dp, end = 16.dp, top = 0.dp, bottom = CARD_FOOT_DP.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (plan != null) PlanSteps(plan.current, plan.total)
            CapsulePages(turn, page, live) { shown ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (plan != null && tasks.size > 1 && title != null && title != main &&
                        (shown == CapsulePage.Main || shown == CapsulePage.Supplement)) Text(title,
                        secondary.revealRow(), color = EtaTheme.colors.textSecondary, style = EtaTypography.footnote,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    when (shown) {
                        CapsulePage.Confirm -> {
                            Text(stringResource(R.string.eta_task_stop_confirm), Modifier.revealRow(),
                                color = EtaTheme.colors.textPrimary, style = EtaTypography.headline)
                            Row(Modifier.revealLastActions().fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                CapsuleAction(R.string.action_cancel, Modifier.weight(1f)) { confirm = false }
                                CapsuleAction(R.string.overlay_stop_task, Modifier.weight(1f), primary = true) {
                                    more = false
                                    confirm = false
                                    onStop()
                                }
                            }
                        }
                        CapsulePage.Supplement -> Box(Modifier.revealRow()) { OverlaySupplementInput(
                            value = supplementText,
                            onValueChange = { supplementText = it },
                            onSend = {
                                val text = supplementText.trim()
                                if (text.isNotBlank()) leaveSupplementMode { onSupplement(text) }
                            },
                            paused = phase == AgentOverlayPhase.PAUSED,
                        ) }
                        CapsulePage.More -> {
                            CapsuleAction(R.string.overlay_open_conversation_short, Modifier.revealRow().fillMaxWidth()) {
                                more = false
                                onOpenConversation()
                            }
                            CapsuleAction(R.string.task_notice_view, Modifier.revealRow().fillMaxWidth()) {
                                more = false
                                onOpenPreview()
                            }
                            // 「更多」留着：取消停止时回到这一页，不是一下子退到最外面。
                            CapsuleAction(R.string.action_stop, Modifier.revealRow().fillMaxWidth()) { confirm = true }
                            if (onHide != null) CapsuleAction(R.string.capsule_hide_now, Modifier.revealRow().fillMaxWidth(), onClick = onHide)
                            if (onCalibrate != null) CalibrateHint(onCalibrate)
                            // 不让很长的任务列表把停止、预览和返回会话推到几屏以外。
                            if (tasks.size > 1) TaskSwitcher(tasks, selectedTaskId, { more = false; onSelectTask(it) }, taskInk)
                        }
                        CapsulePage.Main -> {
                            key(selectedTaskId) { ThoughtLine(thought, secondary) }
                            Row(Modifier.revealLastActions().fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (!openChat && active) {
                                    val pause = phase == AgentOverlayPhase.RUNNING
                                    CapsuleAction(if (pause) R.string.overlay_pause else R.string.overlay_resume,
                                        Modifier.weight(1f), onClick = if (pause) onPause else onResume)
                                }
                                // 这个入口已经拒绝过补充，再点同一个按钮只会绕回来。
                                if (openChat) CapsuleAction(R.string.overlay_open_conversation, Modifier.weight(1f),
                                    primary = true, onClick = onOpenConversation)
                                else CapsuleAction(R.string.overlay_supplement_short, Modifier.weight(1f), primary = true) {
                                    setSupplementMode(true)
                                }
                            }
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
    LaunchedEffect(visualStatus, expanded, covered, selectedTaskId, island) {
        if (visualStatus == TaskVisualStatus.Success && !expanded && !covered) {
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
                    CapsuleRing(visualStatus, plan?.let { it.current.toFloat() / it.total }, painterResource(R.drawable.ic_notification), moving = !stale && !expanded && !covered)
                }
            }
        }
    }
    // 三个点和里面几页的返回是同一个按钮，点开时原地变成叉。
    val links: @Composable () -> Unit = {
        val inside = page != CapsulePage.Main
        val label = stringResource(if (inside) R.string.action_back else R.string.action_more)
        val stop = stringResource(R.string.overlay_stop_task)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (active && state.status != AgentOverlayStatus.Stopping) {
                StopShortcut(stop, visible = !inside) { confirm = true }
            }
            Box(Modifier.size(homeTouchHeight()).clip(CircleShape)
                .combinedClickable(role = Role.Button, onLongClickLabel = stop.takeIf { !inside },
                    onLongClick = if (inside) null else ({ confirm = true }),
                    onClick = {
                        when (page) {
                            CapsulePage.Confirm -> confirm = false
                            CapsulePage.Supplement -> leaveSupplementMode()
                            else -> more = !more
                        }
                    })
                .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
                MoreGlyph(open = inside, tint = EtaTheme.colors.textSecondary)
            }
        }
    }
    if (island != null) {
        val words = remember(state, tasks.size, title, resources) { state.islandCopy(resources, tasks.size, title) }
        val view = LocalView.current
        val tail = key(selectedTaskId) { heldUnless(!completed, words.tail) }
        val heading = if (openChat) stringResource(R.string.island_open_chat_to_continue) else main
        TaskIsland(island, words.copy(tail = tail, title = heading, detail = detail), expanded, attention, description, TASK_CAPSULE_TAG, ring,
            onToggleExpanded = onToggleExpanded, onLineShown = onIslandLine, onCollapsedSettled = onCollapsedSettled,
            onExpandedHeight = onExpandedHeight, onPress = onIslandPress, clearance = { maxOf(clearance, .22f * dim.value) }, busy = visualStatus == TaskVisualStatus.Running && !yielded && !stale, tucked = fullscreen || retired, modifier = pageSwipe, taskInk = taskInk, pages = pages, links = links,
            taskKey = selectedTaskId, expansion = expansion, trim = trim, onTouchable = { areas -> view.limitTouches(areas, island); onIslandTouchable(areas) }, body = controls)
        return
    }

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        CapsuleReveal(
            progress = { expansion.value },
            birth = { birth.value },
            trim = trim,
            onFullHeight = { outerHeight.intValue = it + margins },
            modifier = Modifier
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
                CompositionLocalProvider(LocalCardCopy provides CardCopy(main, detail)) {
                    PageHeader(pages) { key(selectedTaskId) { CapsuleHeader(
                    ring = ring,
                    text = copy.text, trailing = trailing, title = title, attention = attention,
                    progress = { expansion.value }, description = description, opened = opened, links = links, modifier = Modifier.dragCapsule(expansion, expanded, onToggleExpanded, follow = expanded || !steady), titleModifier = taskInk, onClick = onToggleExpanded,
                    ) } }
                }
            },
            body = {
                if (live) controls()
            },
        )
    }
}

/** 翻到内页时保留标题旁的宽度，避免标题换行让卡片跳高。淡出开始就撤下点击和读屏入口。 */
@Composable
private fun StopShortcut(label: String, visible: Boolean, onClick: () -> Unit) {
    val touch = homeTouchHeight()
    val ink = animateFloatAsState(if (visible) 1f else 0f, EtaTheme.motion.morph(), label = "capsule_stop")
    val action = if (visible) Modifier.clickable(role = Role.Button, onClick = onClick)
        .semantics { contentDescription = label }
    else Modifier.clearAndSetSemantics { hideFromAccessibility() }
    Box(
        Modifier.widthIn(min = touch).heightIn(min = touch).graphicsLayer { alpha = ink.value }
            .clip(CircleShape).then(action).padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (LocalDensity.current.fontScale > 1.3f) stringResource(R.string.action_stop) else label,
            color = EtaTheme.colors.dangerText, style = EtaTypography.footnote,
            fontWeight = FontWeight.Medium, maxLines = 1,
        )
    }
}

@Composable
private fun Modifier.rememberTaskInk(
    selected: String?,
    tasks: List<OverlayTaskItem>,
    motion: EtaMotion,
): Modifier {
    val index = tasks.indexOfFirst { it.id == selected }
    val last = remember { mutableIntStateOf(index) }
    val slide = remember { Animatable(0f) }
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
        textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.revealRow().fillMaxWidth().clip(CircleShape).clickable(role = Role.Button, onClick = onClick).padding(vertical = 10.dp))
}

/** 只留一条连续的进度。 */
@Composable
private fun PlanSteps(current: Int, total: Int) {
    val colors = EtaTheme.colors
    val walked = animateFloatAsState((current.toFloat() / total).coerceIn(0f, 1f), EtaTheme.motion.morph(), label = "capsule_plan")
    Box(Modifier.revealRow().fillMaxWidth().height(4.dp).clip(CircleShape).background(colors.controlFill).drawBehind {
        val width = (size.width * walked.value).coerceIn(0f, size.width)
        if (width > 0f) drawRoundRect(colors.brand, size = size.copy(width = width.coerceAtLeast(size.height)), cornerRadius = CornerRadius(size.height / 2))
    })
}

/**
 * 思考尾句：单行、从左侧裁掉旧内容，让最新的字始终可见。
 * 出现过一次以后就一直占着这一行，内容空了只淡出，避免卡片上下跳动。
 */
@Composable
private fun ThoughtLine(thought: String, modifier: Modifier = Modifier) {
    val motion = EtaTheme.motion
    val shown = thought.isNotBlank()
    val alpha by animateFloatAsState(if (shown) 1f else 0f, motion.inkIn(), label = "thought_alpha")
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
    Box(modifier.heightIn(min = homeTouchHeight()).clip(CircleShape)
        .background(if (primary) colors.primaryButton else colors.controlFill)
        .clickable(role = Role.Button, onClick = onClick)
        .semantics { contentDescription = name }.padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center) {
        // 「暂停」换成「继续」时旧的先淡掉，新的再出来，按钮不动。
        val motion = EtaTheme.motion
        EtaAnimatedContent(name, transitionSpec = {
            fadeIn(tween(motion.short, motion.pageInkDelay, motion.standard)) togetherWith
                fadeOut(tween(motion.micro, easing = motion.accelerate)) using SizeTransform(clip = false) { _, _ -> motion.calm() }
        }, contentAlignment = Alignment.Center, label = "capsule_action") { shown ->
            Text(shown, style = EtaTypography.subhead, color = if (primary) colors.onPrimaryButton else colors.textPrimary,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

internal const val TASK_CAPSULE_TAG = "phone_task_capsule"
