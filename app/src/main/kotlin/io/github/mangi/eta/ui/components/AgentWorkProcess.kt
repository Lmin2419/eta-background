package io.github.mangi.eta.ui.components


import io.github.mangi.eta.ui.components.EtaAnimatedVisibility as AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.model.TaskVisualStatus
import io.github.mangi.eta.agent.overlay.toolDisplayName
import io.github.mangi.eta.agent.terminal.FileActivityPayload
import io.github.mangi.eta.ui.markdown.StreamingMarkdownState
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.ToolActivityStatusUi
import io.github.mangi.eta.ui.model.ToolSummaryMessageUi
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 把连续的思考与工具调用收束为一条可展开的工作过程：折叠时只是一行摘要，展开后是
 * 左侧带连线的时间线。工作过程与正文同样不加卡片外壳，让最终回答保持视觉主角。
 */
@Composable
internal fun AgentWorkProcess(
    id: String,
    messages: List<AgentChatMessageUi>,
    assistantOverlay: Boolean = false,
    onOpenBrowser: () -> Unit,
    currentBrowserMessageId: String?,
    retainedStreamingStates: Map<String, StreamingMarkdownState>,
    modifier: Modifier = Modifier,
    active: Boolean = false,
) {
    val uiMotion = EtaTheme.motion
    val running = messages.any { message ->
        (message is ThinkingMessageUi && message.isStreaming) ||
            (message is ToolActivityMessageUi && message.status == ToolActivityStatusUi.Running)
    }
    val steps = remember(messages) { messages.toWorkSteps() }
    // null 表示自动模式；用户点过之后只认手动选择。
    var manualExpanded by rememberSaveable(id) { mutableStateOf<Boolean?>(null) }

    // 以“是否仍是本轮末尾的工作过程”判定收起，而不是 running：思考结束到工具开始之间
    // running 会短暂为 false，按它收起会造成反复开合。展开态在组合期同步推导，与正文
    // 条目插入落在同一帧，不经 LaunchedEffect 晚一帧收起。语音浮层空间有限，自动模式不展开。
    val bodyVisible = manualExpanded ?: (active && !assistantOverlay)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (assistantOverlay) 12.dp else 16.dp, vertical = if (assistantOverlay) 2.dp else 0.dp),
    ) {
        AgentWorkHeader(
            messages = messages,
            working = active || running,
            expanded = bodyVisible,
            onClick = { manualExpanded = !bodyVisible },
        )
        AnimatedVisibility(
            visible = bodyVisible,
            // 先让出高度，内容晚 60ms 再淡入，展开时不会和高度变化挤在一起。
            enter = fadeIn(tween(uiMotion.short, delayMillis = 60, easing = uiMotion.standard)) + expandVertically(
                animationSpec = spring(
                    dampingRatio = 0.92f,
                    stiffness = 320f,
                ),
            ),
            exit = fadeOut(tween(uiMotion.exitDuration(260), easing = uiMotion.accelerate)) + shrinkVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ),
        ) {
            Column(modifier = Modifier.padding(bottom = 6.dp)) {
                steps.forEachIndexed { index, step ->
                    key(step.key) {
                        AgentWorkStepNode(
                            step = step,
                            isLast = index == steps.lastIndex,
                            onOpenBrowser = onOpenBrowser,
                            currentBrowserMessageId = currentBrowserMessageId,
                            retainedStreamingStates = retainedStreamingStates,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentWorkHeader(
    messages: List<AgentChatMessageUi>,
    working: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val runningTool = messages.lastOrNull { message ->
        message is ToolActivityMessageUi && message.status == ToolActivityStatusUi.Running
    } as? ToolActivityMessageUi
    val summary = remember(messages) { messages.workSummary() }
    val text = when {
        runningTool != null -> {
            val runningPayload = remember(runningTool.command) {
                FileActivityPayload.decode(runningTool.command)
            }
            val actionLabel = if (runningPayload != null) {
                rememberFileActivityRowPresentation(
                    payload = runningPayload,
                    argumentsSummary = runningTool.argumentsSummary,
                    outcome = null,
                    running = true,
                    failed = false,
                ).title
            } else if (runningTool.isTerminalTool()) {
                extractTerminalFirstCommand(runningTool.command)?.let { cmd ->
                    "${toolDisplayName(runningTool.toolName)} · $cmd"
                } ?: runningTool.argumentsSummary.ifBlank { toolDisplayName(runningTool.toolName) }
            } else {
                runningTool.argumentsSummary.ifBlank { toolDisplayName(runningTool.toolName) }
            }
            pluralStringResource(
                R.plurals.work_processing_step,
                summary.toolCount,
                summary.toolCount,
            ) + " · " + actionLabel
        }
        working -> stringResource(R.string.work_analyzing)
        else -> workSummaryText(summary)
    }
    // 与上游 3.4.2 一致的轻量摘要行：不再用绿色对勾圆圈，换成一枚小号灰色图标和更淡、更小的字，
    // 让「已完成 · N 步」退到正文后面。进行中用强调色，失败用警示色。
    val failed = !working && summary.failedCount > 0
    val iconTint = when {
        working -> EtaTheme.colors.accent
        failed -> EtaTheme.colors.danger
        else -> EtaTheme.colors.textTertiary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = WorkHeaderHeight)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(WorkGutterWidth), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = when {
                    runningTool != null -> iconForTool(runningTool.toolName)
                    working -> EtaSymbols.Lightbulb
                    failed -> EtaSymbols.Error
                    else -> EtaSymbols.Checklist
                },
                contentDescription = null,
                modifier = Modifier.size(14.5.dp),
                tint = iconTint,
            )
        }
        Spacer(modifier = Modifier.width(WorkGutterGap))
        ShimmerText(
            text = text,
            active = working,
            style = EtaTheme.type.footnote,
            color = if (failed) EtaTheme.colors.textSecondary else EtaTheme.colors.textTertiary,
            modifier = Modifier.weight(1f, fill = false),
        )
        ExpandChevron(
            expanded = expanded,
            contentDescription = stringResource(
                if (expanded) R.string.work_collapse else R.string.work_expand,
            ),
            modifier = Modifier.padding(start = 4.dp, end = 8.dp),
        )
    }
}

/**
 * 已完成一轮的过程摘要行（09 第二期 2.1）：「过程 · 思考 2 次 · 12 步 · 2 分 14 秒」；有失败时「过程」后面先写「1 个失败」，用警示色。
 * 样式与「已完成 · N 步」同一套（小号灰色图标、淡色小字、30dp 高），点一下展开或收起这一轮的全部过程。
 */
@Composable
internal fun TurnProcessRow(summary: TurnProcessSummary, expanded: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val parts = buildList {
        if (summary.thinking > 0) add(pluralStringResource(R.plurals.work_summary_thinking, summary.thinking, summary.thinking))
        if (summary.steps > 0) add(pluralStringResource(R.plurals.work_summary_steps, summary.steps, summary.steps))
        summary.seconds?.takeIf { it > 0 }?.let { add(turnDurationText(it)) }
    }
    val failed = summary.failed > 0
    val failedText = if (failed) pluralStringResource(R.plurals.work_summary_failed, summary.failed, summary.failed) else ""
    val danger = EtaTheme.colors.danger
    // 失败数紧跟「过程」放在前面：大字体或窄屏一行放不下时，被省略的是用时而不是失败。
    val label = stringResource(R.string.eta_turn_process)
    val text = androidx.compose.ui.text.buildAnnotatedString {
        append(label)
        if (failed) {
            append(" · ")
            pushStyle(androidx.compose.ui.text.SpanStyle(color = danger))
            append(failedText)
            pop()
        }
        parts.forEach { append(" · "); append(it) }
    }
    Row(
        // 与 AgentWorkProcess 同样的左右留白，图标和「已完成 · N 步」对齐。
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = WorkHeaderHeight)
            .clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(WorkGutterWidth), contentAlignment = Alignment.Center) {
            Icon(if (failed) EtaSymbols.Error else EtaSymbols.Checklist, contentDescription = null,
                modifier = Modifier.size(14.5.dp), tint = if (failed) EtaTheme.colors.danger else EtaTheme.colors.textTertiary)
        }
        Spacer(modifier = Modifier.width(WorkGutterGap))
        Text(text, style = EtaTheme.type.footnote,
            color = EtaTheme.colors.textTertiary,
            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        ExpandChevron(expanded = expanded,
            contentDescription = stringResource(if (expanded) R.string.work_collapse else R.string.work_expand),
            modifier = Modifier.padding(start = 4.dp, end = 8.dp))
    }
}

@Composable
private fun turnDurationText(seconds: Int): String =
    if (seconds >= 60) stringResource(R.string.eta_turn_duration_min_sec, seconds / 60, seconds % 60)
    else stringResource(R.string.eta_turn_duration_sec, seconds)

/** 一句话结果：「已完成 · 3 步」；有失败时「3 步 · 1 个失败」。 */
@Composable
private fun workSummaryText(summary: AgentWorkSummary): String {
    val steps = summary.thinkingCount + summary.toolCount
    if (steps == 0) return stringResource(R.string.work_completed)
    return if (summary.failedCount > 0) {
        pluralStringResource(R.plurals.work_summary_steps, steps, steps) + " · " +
            pluralStringResource(R.plurals.work_summary_failed, summary.failedCount, summary.failedCount)
    } else {
        pluralStringResource(R.plurals.work_summary_done, steps, steps)
    }
}

@Composable
private fun AgentWorkStepNode(
    step: AgentWorkStep,
    isLast: Boolean,
    onOpenBrowser: () -> Unit,
    currentBrowserMessageId: String?,
    retainedStreamingStates: Map<String, StreamingMarkdownState>,
) {
    // 17.3 计划清单：update_plan 不当普通工具行画，只画最新一版清单。
    val plan = when (step) {
        is AgentWorkStep.ToolGroup -> step.calls.last().takeIf { step.toolName == io.github.mangi.eta.agent.tool.PlanTool.NAME }
        is AgentWorkStep.Single -> (step.message as? ToolActivityMessageUi)?.takeIf { it.toolName == io.github.mangi.eta.agent.tool.PlanTool.NAME }
        else -> null
    }
    if (plan != null) {
        WorkTimelineNode(icon = iconForTool(plan.toolName), tone = WorkNodeTone.Done, isLast = isLast) {
            PlanChecklist(io.github.mangi.eta.agent.tool.PlanTool.fromSummary(plan.argumentsSummary))
        }
        return
    }
    when (step) {
        is AgentWorkStep.ToolGroup -> WorkTimelineNode(
            icon = iconForTool(step.toolName),
            tone = when {
                step.running -> WorkNodeTone.Running
                step.failedCount > 0 -> WorkNodeTone.Failed
                else -> WorkNodeTone.Done
            },
            isLast = isLast,
        ) {
            ToolGroupRow(group = step, onOpenBrowser = onOpenBrowser)
        }

        is AgentWorkStep.Single -> when (val message = step.message) {
            is ToolActivityMessageUi -> WorkTimelineNode(
                icon = iconForTool(message.toolName),
                tone = message.status.nodeTone(),
                isLast = isLast,
            ) {
                ToolActivityRow(
                    message = message,
                    onOpenBrowser = onOpenBrowser,
                    showBrowserShortcut = message.id == currentBrowserMessageId,
                )
            }

            is ThinkingMessageUi -> WorkTimelineNode(
                icon = EtaSymbols.Lightbulb,
                tone = if (message.isStreaming) WorkNodeTone.Running else WorkNodeTone.Done,
                isLast = isLast,
            ) {
                ThinkingRow(
                    message = message,
                    retainedStreamingState = retainedStreamingStates[message.id],
                    compact = true,
                )
            }

            is ToolSummaryMessageUi -> WorkTimelineNode(
                icon = EtaSymbols.Build,
                tone = WorkNodeTone.Done,
                isLast = isLast,
            ) {
                ChatMessageItem(
                    message = message,
                    onSuggestionClick = {},
                    onRunTraceClick = {},
                    onOpenBrowser = onOpenBrowser,
                    showBrowserShortcut = false,
                    compact = true,
                )
            }

            else -> Unit
        }
    }
}

internal enum class WorkNodeTone { Running, Done, Failed }

internal fun ToolActivityStatusUi.nodeTone(): WorkNodeTone = when (this) {
    ToolActivityStatusUi.Running -> WorkNodeTone.Running
    ToolActivityStatusUi.Failed -> WorkNodeTone.Failed
    ToolActivityStatusUi.Success, ToolActivityStatusUi.Unknown -> WorkNodeTone.Done
}

/**
 * 时间线节点：左侧固定宽度的槽位放图标徽章，连线在绘制阶段画出，不参与测量。
 * 节点默认向上接到工作过程标题图标，最后一个节点不向下延伸。
 */
@Composable
internal fun WorkTimelineNode(
    icon: ImageVector,
    tone: WorkNodeTone,
    isLast: Boolean,
    connectTop: Boolean = true,
    content: @Composable () -> Unit,
) {
    val lineColor = EtaTheme.colors.outline
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val x = WorkGutterWidth.toPx() / 2f
                val stroke = 1.dp.toPx()
                val gap = 3.dp.toPx()
                val nodeTop = (WorkRowHeight - WorkNodeSize).toPx() / 2f
                val nodeBottom = nodeTop + WorkNodeSize.toPx()
                if (connectTop) {
                    drawLine(lineColor, Offset(x, 0f), Offset(x, nodeTop - gap), stroke)
                }
                if (!isLast) {
                    drawLine(lineColor, Offset(x, nodeBottom + gap), Offset(x, size.height), stroke)
                }
            },
    ) {
        Box(
            modifier = Modifier
                .width(WorkGutterWidth)
                .height(WorkRowHeight),
            contentAlignment = Alignment.Center,
        ) {
            WorkNodeBadge(icon = icon, tone = tone)
        }
        Spacer(modifier = Modifier.width(WorkGutterGap))
        Box(modifier = Modifier.weight(1f)) {
            content()
        }
    }
}

@Composable
private fun WorkNodeBadge(icon: ImageVector, tone: WorkNodeTone) {
    val (background, tint) = when (tone) {
        WorkNodeTone.Running -> EtaTheme.colors.runningSoft to
            EtaTheme.colors.running
        WorkNodeTone.Failed -> EtaTheme.colors.dangerSoft to EtaTheme.colors.danger
        WorkNodeTone.Done -> EtaTheme.colors.surfaceSunken to
            EtaTheme.colors.textSecondary
    }
    val pulse = rememberDrawPhasePulse(active = tone == WorkNodeTone.Running)
    Box(
        modifier = Modifier
            .size(WorkNodeSize)
            .graphicsLayer { alpha = pulse?.value ?: 1f }
            .clip(CircleShape)
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(12.dp),
            tint = tint,
        )
    }
}

/** 呼吸动画只返回 State，由调用方在 graphicsLayer 中读取，帧间不触发重组。 */
@Composable
internal fun rememberDrawPhasePulse(active: Boolean): State<Float>? {
    if (!active || EtaTheme.motion.reduceMotion) return null
    val transition = rememberInfiniteTransition(label = "work_node_pulse")
    return transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(EtaTheme.motion.activityPulse, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "work_node_pulse_alpha",
    )
}

/**
 * 进行中的标题用一道扫过的高光提示“正在发生”。高光在绘制阶段以 SrcAtop 叠在字形上，
 * 动画只使绘制失效；离屏层限定在这一行文字范围内。
 */
@Composable
internal fun ShimmerText(
    text: String,
    active: Boolean,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val shimmerModifier = if (active && !EtaTheme.motion.reduceMotion) {
        val highlight = MiuixTheme.colorScheme.onSurface
        val transition = rememberInfiniteTransition(label = "work_shimmer")
        val progress = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(EtaTheme.motion.auroraMillis, easing = LinearEasing),
            ),
            label = "work_shimmer_progress",
        )
        Modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val band = maxOf(size.width * 0.35f, 72.dp.toPx())
                val center = -band + (size.width + band * 2f) * progress.value
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, highlight, Color.Transparent),
                        startX = center - band,
                        endX = center + band,
                    ),
                    blendMode = BlendMode.SrcAtop,
                )
            }
    } else {
        Modifier
    }
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.then(shimmerModifier),
    )
}

@Composable
internal fun ExpandChevron(
    expanded: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (EtaTheme.motion.reduceMotion) androidx.compose.animation.core.snap() else tween(EtaTheme.motion.micro, easing = EtaTheme.motion.standard),
        label = "expand_chevron",
    )
    Icon(
        imageVector = EtaSymbols.KeyboardArrowDown,
        contentDescription = contentDescription,
        modifier = modifier
            .size(16.dp)
            .graphicsLayer { rotationZ = rotation },
        tint = EtaTheme.colors.textSecondary.copy(alpha = 0.6f),
    )
}

/** 时间线标题行与节点徽章共用的几何尺寸，保证图标中心与首行文字中线对齐。 */
internal val WorkRowHeight: Dp = 32.dp
/** 摘要行比步骤行矮一点（上游 30dp）。 */
internal val WorkHeaderHeight: Dp = 30.dp
internal val WorkGutterWidth: Dp = 24.dp
internal val WorkGutterGap: Dp = 8.dp
private val WorkNodeSize: Dp = 20.dp


/** 17.3 计划清单：每步一行，完成打勾（划掉变淡）、进行中用强调色、跳过的划掉；顶上一行「计划 · 已完成 k / n」。 */
@Composable
internal fun PlanChecklist(steps: List<io.github.mangi.eta.agent.tool.PlanTool.Step>, modifier: Modifier = Modifier) {
    if (steps.isEmpty()) return
    val done = steps.count { it.status == io.github.mangi.eta.agent.tool.PlanTool.Status.DONE ||
        it.status == io.github.mangi.eta.agent.tool.PlanTool.Status.SKIPPED }
    Column(modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.plan_header, done, steps.size), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        steps.forEach { step ->
            val status = step.status
            val accent = status == io.github.mangi.eta.agent.tool.PlanTool.Status.DOING
            val finished = status == io.github.mangi.eta.agent.tool.PlanTool.Status.DONE ||
                status == io.github.mangi.eta.agent.tool.PlanTool.Status.SKIPPED
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    when (status) {
                        io.github.mangi.eta.agent.tool.PlanTool.Status.DONE -> EtaSymbols.CheckCircle
                        io.github.mangi.eta.agent.tool.PlanTool.Status.DOING -> EtaSymbols.PlayCircle
                        io.github.mangi.eta.agent.tool.PlanTool.Status.SKIPPED -> EtaSymbols.DoNotDisturbOn
                        io.github.mangi.eta.agent.tool.PlanTool.Status.TODO -> EtaSymbols.RadioButtonUnchecked
                    },
                    contentDescription = stringResource(when (status) {
                        io.github.mangi.eta.agent.tool.PlanTool.Status.DONE -> R.string.plan_status_done
                        io.github.mangi.eta.agent.tool.PlanTool.Status.DOING -> R.string.plan_status_doing
                        io.github.mangi.eta.agent.tool.PlanTool.Status.SKIPPED -> R.string.plan_status_skipped
                        io.github.mangi.eta.agent.tool.PlanTool.Status.TODO -> R.string.plan_status_todo
                    }),
                    modifier = Modifier.size(16.dp),
                    tint = if (accent) EtaTheme.colors.accent else EtaTheme.colors.textSecondary,
                )
                Text(step.text, style = EtaTheme.type.subhead,
                    color = when { accent -> EtaTheme.colors.textPrimary; finished -> EtaTheme.colors.textSecondary; else -> EtaTheme.colors.textPrimary },
                    textDecoration = if (status == io.github.mangi.eta.agent.tool.PlanTool.Status.SKIPPED)
                        androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
            }
        }
    }
}
