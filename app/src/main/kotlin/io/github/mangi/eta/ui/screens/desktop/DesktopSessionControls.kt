package io.github.mangi.eta.ui.screens.desktop

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import io.github.mangi.eta.agent.remote.DesktopPlanState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.ensureActive
import io.github.mangi.eta.ui.components.etaAnimateItem

import io.github.mangi.eta.ui.components.EtaSymbols

import android.content.res.Resources
import android.widget.Toast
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.remote.DesktopAgentPreset
import io.github.mangi.eta.agent.remote.DesktopBridge
import io.github.mangi.eta.agent.remote.DesktopBridgeException
import io.github.mangi.eta.agent.remote.DesktopGoal
import io.github.mangi.eta.agent.remote.DesktopJob
import io.github.mangi.eta.agent.remote.DesktopPermissionCatalog
import io.github.mangi.eta.agent.remote.DesktopPermissionOption
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.components.EtaButtonSize
import io.github.mangi.eta.ui.components.EtaListGroup
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaCheckmarkRow
import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.components.EtaToastCenter
import io.github.mangi.eta.ui.components.EtaWindowDialog
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.StatusRing
import io.github.mangi.eta.ui.model.TaskVisualStatus
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import io.github.mangi.eta.ui.components.EtaTextField

/**
 * 电脑会话的控制项（21 号 D6–D9）：权限预设、计划模式、会话目标、后台任务和新建会话时的 Agent 预设。
 * 电脑是唯一真源：这里只发操作，状态以电脑推回的投影为准。
 */
internal object DesktopSessionControls {
    /** 完全访问一类的预设：沙箱关掉、不再询问，切换前要再确认一次。 */
    fun isDangerous(value: String): Boolean = value.contains("full-access") || value.startsWith("danger")

    /** DSH 内置预设的名字换成手机语言；自定义预设用电脑给的名字。 */
    fun permissionName(res: Resources, value: String, fallback: String? = null): String = when (value) {
        "read-only" -> res.getString(R.string.desktop_permission_read_only)
        "workspace-write" -> res.getString(R.string.desktop_permission_workspace)
        "danger-full-access" -> res.getString(R.string.desktop_permission_full)
        "auto" -> res.getString(R.string.desktop_permission_auto)
        "custom" -> res.getString(R.string.desktop_permission_custom)
        else -> fallback?.takeIf { it.isNotBlank() } ?: value
    }

    fun permissionSummary(res: Resources, option: DesktopPermissionOption): String? = when (option.value) {
        "read-only" -> res.getString(R.string.desktop_permission_read_only_summary)
        "workspace-write" -> res.getString(R.string.desktop_permission_workspace_summary)
        "danger-full-access" -> res.getString(R.string.desktop_permission_full_summary)
        "auto" -> res.getString(R.string.desktop_permission_auto_summary)
        else -> option.description
    }

    /** DSH 自带的四个 Agent 预设用和电脑上一样的名字；别的预设用它自己发布的名字。 */
    fun presetName(res: Resources, preset: DesktopAgentPreset): String = when (preset.id) {
        "standard" -> res.getString(R.string.desktop_preset_standard)
        "ptc" -> res.getString(R.string.desktop_preset_ptc)
        "minimal" -> res.getString(R.string.desktop_preset_minimal)
        "cordis" -> res.getString(R.string.desktop_preset_cordis)
        else -> preset.name
    }

    fun presetSummary(res: Resources, preset: DesktopAgentPreset): String? = when (preset.id) {
        "standard" -> res.getString(R.string.desktop_preset_standard_summary)
        "ptc" -> res.getString(R.string.desktop_preset_ptc_summary)
        "minimal" -> res.getString(R.string.desktop_preset_minimal_summary)
        "cordis" -> res.getString(R.string.desktop_preset_cordis_summary)
        else -> preset.description
    }

    /**
     * 计划模式要去的状态：`pending` 表示切换已申请、从下一步起生效，
     * 所以「开着 + 待定」是正在退出，「关着 + 待定」是正在进入。
     */
    fun planTarget(plan: DesktopPlanState?): Boolean = plan != null && plan.active != plan.pending

    fun goalPhase(res: Resources, goal: DesktopGoal): String = when (goal.phase) {
        "active" -> res.getString(R.string.desktop_goal_active)
        "paused" -> res.getString(R.string.desktop_goal_paused)
        "blocked" -> res.getString(R.string.desktop_goal_blocked)
        "complete" -> res.getString(R.string.desktop_goal_complete)
        else -> goal.phase
    }

    fun goalProgress(res: Resources, goal: DesktopGoal): String =
        if (goal.maxRounds > 0) res.getString(R.string.desktop_goal_rounds, goal.rounds, goal.maxRounds) else goalPhase(res, goal)

    fun jobsSummary(res: Resources, jobs: List<DesktopJob>): String {
        val live = jobs.count { it.live }
        return if (live > 0) res.getString(R.string.desktop_jobs_running, live)
        else res.getString(R.string.desktop_jobs_finished, jobs.size)
    }

    fun jobStatus(res: Resources, job: DesktopJob): String = when (job.status) {
        "running" -> job.progress?.takeIf { it.isNotBlank() } ?: res.getString(R.string.desktop_job_running)
        "stopping" -> res.getString(R.string.desktop_job_stopping)
        "completed" -> job.exitCode?.let { res.getString(R.string.desktop_job_exit, it) } ?: res.getString(R.string.desktop_job_completed)
        "killed" -> res.getString(R.string.desktop_job_killed)
        "failed" -> job.detail?.takeIf { it.isNotBlank() } ?: res.getString(R.string.desktop_job_failed)
        else -> job.status
    }

    fun jobVisual(job: DesktopJob): TaskVisualStatus = when (job.status) {
        "running", "stopping" -> TaskVisualStatus.Running
        "completed" -> if ((job.exitCode ?: 0) == 0) TaskVisualStatus.Success else TaskVisualStatus.Failed
        "failed" -> TaskVisualStatus.Failed
        else -> TaskVisualStatus.Paused
    }
}

/**
 * 输入框上方的模式条：计划模式、还在跑的后台任务、会话目标。点一下打开对应的设置；都没有时不显示。
 */
@Composable
internal fun DesktopModeStrip(
    plan: Boolean,
    goal: DesktopGoal?,
    onPlan: () -> Unit,
    onGoal: () -> Unit,
    liveJobs: Int = 0,
    onJobs: () -> Unit = {},
) {
    val res = LocalResources.current
    val showGoal = goal != null && !goal.complete
    if (!plan && !showGoal && liveJobs == 0) return
    // 计划模式、后台任务在一行；目标单独一行，长目标也能看到开头。
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (plan || liveJobs > 0) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (plan) ModePill(EtaSymbols.Map, stringResource(R.string.desktop_plan_mode), null, onPlan)
            if (liveJobs > 0) ModePill(EtaSymbols.Terminal, res.getString(R.string.desktop_jobs_running, liveJobs), null, onJobs)
        }
        if (showGoal && goal != null) {
            val progress = DesktopSessionControls.goalProgress(res, goal)
            ModePill(EtaSymbols.Flag, goal.objective,
                if (goal.active) progress else listOf(DesktopSessionControls.goalPhase(res, goal), progress).distinct().joinToString(" · "),
                onGoal, warn = goal.paused)
        }
    }
}

@Composable
private fun ModePill(
    icon: ImageVector,
    text: String,
    trailing: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    warn: Boolean = false,
) {
    Row(
        modifier
            .clip(EtaTheme.shapes.radiusFull)
            .background(EtaTheme.colors.controlFill, EtaTheme.shapes.radiusFull)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 32.dp)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, Modifier.size(14.dp), tint = EtaTheme.colors.textSecondary)
        Text(text, style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        trailing?.let {
            Text(it, style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary, maxLines = 1)
        }
    }
}

/** 权限预设选择：列出电脑上可选的预设；选完全访问时再确认一次。 */
@Composable
internal fun DesktopPermissionDialog(show: Boolean, current: String?, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    if (!show) return
    val res = LocalResources.current
    var catalog by remember { mutableStateOf<DesktopPermissionCatalog?>(null) }
    var failed by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try {
            catalog = DesktopBridge.permissionCatalog() ?: DesktopPermissionCatalog(emptyList(), null)
        } catch (_: DesktopBridgeException) {
            failed = true
        }
    }
    EtaSheet(show = confirm == null, title = stringResource(R.string.desktop_permission_title),
        summary = stringResource(R.string.desktop_permission_dialog_summary), onDismissRequest = onDismiss, scrollContent = true) {
        val options = catalog?.options
        when {
            options != null && options.isNotEmpty() -> EtaListGroup(modifier = Modifier.fillMaxWidth()) {
                options.forEachIndexed { index, option ->
                    if (index > 0) EtaPreferenceDivider(false)
                    EtaCheckmarkRow(
                        title = DesktopSessionControls.permissionName(res, option.value, option.name),
                        summary = DesktopSessionControls.permissionSummary(res, option),
                        selected = option.value == current,
                        onClick = {
                            if (option.value == current) onDismiss()
                            else if (DesktopSessionControls.isDangerous(option.value)) confirm = option.value
                            else onPick(option.value)
                        },
                    )
                }
            }
            failed || options != null -> Text(stringResource(R.string.desktop_permission_unavailable), style = EtaTheme.type.footnote,
                color = EtaTheme.colors.textTertiary, modifier = Modifier.padding(vertical = 12.dp))
            else -> Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator(size = 24.dp)
            }
        }
    }
    confirm?.let { value ->
        EtaWindowDialog(
            show = true,
            title = stringResource(R.string.desktop_permission_full_confirm_title),
            summary = stringResource(R.string.desktop_permission_full_confirm_body),
            onDismissRequest = { confirm = null },
        ) {
            MiuixDialogActions(
                confirmText = stringResource(R.string.desktop_permission_full_confirm),
                destructive = true,
                onCancel = { confirm = null },
                onConfirm = { confirm = null; onPick(value) },
            )
        }
    }
}

/**
 * 会话目标：没有目标时写一个；有目标时看进度，暂停 / 继续 / 标记完成 / 修改 / 清除。
 * 清除前确认一次（目标和轮数都会丢掉）。
 */
@Composable
internal fun DesktopGoalDialog(show: Boolean, sessionId: String, goal: DesktopGoal?, onDismiss: () -> Unit) {
    if (!show) return
    val res = LocalResources.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf(goal == null) }
    var text by remember { mutableStateOf(goal?.objective.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    fun act(action: String, objective: String? = null, close: Boolean = false) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                DesktopBridge.actOnGoal(sessionId, action, objective)
                editing = false
                if (close) onDismiss()
            } catch (error: DesktopBridgeException) {
                EtaToastCenter.show(context, error.display(res), Toast.LENGTH_SHORT)
            } finally {
                busy = false
            }
        }
    }

    EtaSheet(show = !confirmClear, title = stringResource(R.string.desktop_goal_title),
        summary = if (goal == null) stringResource(R.string.desktop_goal_summary) else null, onDismissRequest = onDismiss, scrollContent = true) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (goal != null && !editing) {
                Column(
                    Modifier.fillMaxWidth().background(EtaTheme.colors.surfaceSunken, EtaTheme.shapes.radiusMd).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(goal.objective, style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary)
                    Text(listOf(DesktopSessionControls.goalPhase(res, goal), DesktopSessionControls.goalProgress(res, goal)).distinct().joinToString(" · "),
                        style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary)
                    goal.blockedReason?.let { Text(it, style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        goal.active -> EtaButton(stringResource(R.string.desktop_goal_pause), { act("pause") }, kind = EtaButtonKind.Tonal,
                            size = EtaButtonSize.Small, enabled = !busy, modifier = Modifier.weight(1f))
                        goal.paused -> EtaButton(stringResource(R.string.desktop_goal_resume), { act("resume") }, kind = EtaButtonKind.Tonal,
                            size = EtaButtonSize.Small, enabled = !busy, modifier = Modifier.weight(1f))
                    }
                    if (!goal.complete) EtaButton(stringResource(R.string.desktop_goal_mark_complete), { act("complete") }, kind = EtaButtonKind.Tonal,
                        size = EtaButtonSize.Small, enabled = !busy, modifier = Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EtaButton(stringResource(R.string.desktop_goal_edit), { text = goal.objective; editing = true }, kind = EtaButtonKind.Ghost,
                        size = EtaButtonSize.Small, enabled = !busy, modifier = Modifier.weight(1f))
                    EtaButton(stringResource(R.string.desktop_goal_clear), { confirmClear = true }, kind = EtaButtonKind.Ghost,
                        size = EtaButtonSize.Small, enabled = !busy, modifier = Modifier.weight(1f))
                }
            } else {
                EtaTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = stringResource(R.string.desktop_goal_hint),
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 6,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Default)
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (goal != null) EtaButton(stringResource(R.string.action_cancel), { editing = false }, kind = EtaButtonKind.Ghost,
                        enabled = !busy, modifier = Modifier.weight(1f))
                    EtaButton(
                        stringResource(if (goal == null || goal.complete) R.string.desktop_goal_set else R.string.action_save),
                        { act(if (goal == null || goal.complete) "create" else "edit", text.trim(), close = goal == null) },
                        kind = EtaButtonKind.Primary,
                        enabled = !busy && text.isNotBlank(),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
    if (confirmClear) {
        EtaWindowDialog(show = true, title = stringResource(R.string.desktop_goal_clear_confirm_title),
            summary = stringResource(R.string.desktop_goal_clear_confirm_body), onDismissRequest = { confirmClear = false }) {
            MiuixDialogActions(
                confirmText = stringResource(R.string.desktop_goal_clear),
                destructive = true,
                onCancel = { confirmClear = false },
                onConfirm = { confirmClear = false; act("clear", close = true) },
            )
        }
    }
}

/** 后台任务面板：电脑上这个会话起的开发服务器、长命令等；点开看输出（运行中每秒刷新），可以停止。 */
@Composable
internal fun DesktopJobsSheet(show: Boolean, sessionId: String, jobs: List<DesktopJob>, onDismiss: () -> Unit) {
    val res = LocalResources.current
    var open by remember(sessionId) { mutableStateOf<String?>(null) }
    EtaSheet(show, title = stringResource(R.string.desktop_jobs_title), onDismissRequest = { open = null; onDismiss() }) {
        val openJob = open?.let { id -> jobs.firstOrNull { it.id == id } }
        if (openJob != null) {
            DesktopJobOutput(sessionId, openJob, onBack = { open = null })
        } else if (jobs.isEmpty()) {
            Text(stringResource(R.string.desktop_jobs_empty), style = EtaTheme.type.footnote, color = EtaTheme.colors.textTertiary,
                modifier = Modifier.padding(16.dp))
        } else {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
                items(jobs.asReversed(), key = { it.id }) { job ->
                    Row(
                        etaAnimateItem().fillMaxWidth().clip(EtaTheme.shapes.radiusMd).clickable { open = job.id }
                            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        StatusRing(DesktopSessionControls.jobVisual(job), size = 16.dp, contentDescription = null)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(job.label, style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(DesktopSessionControls.jobStatus(res, job), style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopJobOutput(sessionId: String, job: DesktopJob, onBack: () -> Unit) {
    val res = LocalResources.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember(job.id) { mutableStateOf<String?>(null) }
    var gap by remember(job.id) { mutableStateOf(false) }
    var stopping by remember(job.id) { mutableStateOf(false) }
    // 先取最后一段，之后从上次读到的位置接着取；任务结束后再取一次收尾就停。
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, job.id, job.live) {
        var next: Long? = null
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val read = runCatching { DesktopBridge.jobOutput(sessionId, job.id, next) }.getOrNull()
                ensureActive()
                if (read != null) {
                    val joined = if (next == null) read.text else (text.orEmpty() + read.text)
                    text = if (joined.length > OUTPUT_KEEP) joined.takeLast(OUTPUT_KEEP) else joined
                    if (next == null) gap = read.gap else if (read.gap || joined.length > OUTPUT_KEEP) gap = true
                    next = read.next
                } else if (text == null) {
                    text = ""
                }
                if (!job.live) break
                delay(1_000)
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatusRing(DesktopSessionControls.jobVisual(job), size = 16.dp, contentDescription = null)
            Column(Modifier.weight(1f)) {
                Text(job.label, style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(DesktopSessionControls.jobStatus(res, job), style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary, maxLines = 1)
            }
        }
        Box(
            Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 380.dp)
                .background(EtaTheme.colors.surfaceSunken, EtaTheme.shapes.radiusMd).padding(10.dp),
        ) {
            val body = text
            if (body == null) {
                top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator(size = 20.dp, modifier = Modifier.align(Alignment.Center))
            } else {
                val scroll = rememberLazyListState()
                val blocks = remember(body, gap, res) {
                    desktopOutputBlocks((if (gap) res.getString(R.string.desktop_job_output_gap) + "\n" else "") +
                        body.ifEmpty { res.getString(R.string.desktop_job_output_empty) })
                }
                // The retained window may keep the same length for hours. Follow the tail only if
                // the user was already at the bottom; never pull a reader out of the history.
                val follow = remember(blocks) { !scroll.canScrollForward }
                LaunchedEffect(blocks) {
                    if (follow) scroll.scrollToItem(blocks.lastIndex, Int.MAX_VALUE / 4)
                }
                LazyColumn(state = scroll, modifier = Modifier.fillMaxWidth()) {
                    items(blocks.size) { i ->
                        SelectionContainer {
                            Text(if (i < blocks.lastIndex) blocks[i].removeSuffix("\n") else blocks[i], style = EtaTheme.type.mono, color = EtaTheme.colors.textSecondary)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EtaButton(stringResource(R.string.desktop_jobs_back), onBack, kind = EtaButtonKind.Ghost, modifier = Modifier.weight(1f))
            if (job.live) EtaButton(
                stringResource(R.string.action_stop),
                {
                    stopping = true
                    scope.launch {
                        try {
                            DesktopBridge.killJob(sessionId, job.id)
                        } catch (error: DesktopBridgeException) {
                            EtaToastCenter.show(context, error.display(res), Toast.LENGTH_SHORT)
                            stopping = false
                        }
                    }
                },
                kind = EtaButtonKind.Destructive,
                enabled = !stopping && job.status == "running",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** 新建会话前选 Agent 预设（电脑上有多个可用预设时）；默认预设排第一并预选。 */
@Composable
internal fun DesktopPresetDialog(presets: List<DesktopAgentPreset>?, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    if (presets == null) return
    val res = LocalResources.current
    val usable = presets.filter { it.broken == null }.sortedByDescending { it.isDefault }
    var picked by remember(presets) { mutableStateOf(usable.firstOrNull { it.isDefault }?.id ?: usable.firstOrNull()?.id) }
    EtaSheet(show = true, title = stringResource(R.string.desktop_preset_title),
        summary = stringResource(R.string.desktop_preset_summary), onDismissRequest = onDismiss, scrollContent = true) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // 不再限高：限高又不滚动时，第四个以后的工作模式看不到；面板自己滚动。
            EtaListGroup(modifier = Modifier.fillMaxWidth()) {
                usable.forEachIndexed { index, preset ->
                    if (index > 0) EtaPreferenceDivider(false)
                    EtaCheckmarkRow(
                        title = DesktopSessionControls.presetName(res, preset).let {
                            if (preset.isDefault) stringResource(R.string.desktop_preset_default, it) else it
                        },
                        summary = DesktopSessionControls.presetSummary(res, preset),
                        selected = preset.id == picked,
                        onClick = { picked = preset.id },
                    )
                }
            }
            MiuixDialogActions(
                confirmText = stringResource(R.string.desktop_preset_create),
                onCancel = onDismiss,
                onConfirm = { onPick(picked) },
                confirmEnabled = picked != null,
            )
        }
    }
}

private const val OUTPUT_KEEP = 96 * 1024
