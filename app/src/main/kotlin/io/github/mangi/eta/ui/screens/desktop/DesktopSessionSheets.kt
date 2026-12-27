package io.github.mangi.eta.ui.screens.desktop

import io.github.mangi.eta.ui.components.etaAnimateItem

import io.github.mangi.eta.ui.components.EtaSegmented
import io.github.mangi.eta.ui.components.EtaOverlayDropdownPreference
import android.content.res.Resources
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.remote.DesktopSessionState
import io.github.mangi.eta.agent.remote.DesktopSubagent
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.ui.components.EtaListGroup
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaSwitchPreference
import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.components.ModelPickerRow
import io.github.mangi.eta.ui.components.StatusIdle
import io.github.mangi.eta.ui.components.StatusRunning
import io.github.mangi.eta.ui.components.StatusSuccess
import io.github.mangi.eta.ui.model.AgentModelPickerUiState
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 用资源字符串构造投影文案，随语言切换。 */
@Composable
internal fun rememberDesktopLabels(): DesktopChatProjector.Labels {
    val res = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    return remember(res, locale) {
        val duration: (Long) -> String = { ms -> formatDuration(res, ms) }
        DesktopChatProjector.Labels(
            retryPrompt = res.getString(R.string.desktop_retry_prompt),
            attachment = res.getString(R.string.desktop_attachment),
            image = res.getString(R.string.desktop_image),
            turnTitle = { d, tokens, hit ->
                listOfNotNull(res.getString(R.string.desktop_turn), d, tokens, hit?.let { res.getString(R.string.desktop_cache_hit, it) })
                    .joinToString(" · ")
            },
            modelLine = { res.getString(R.string.desktop_model_line, it) },
            usageLine = { input, read, write, output, reasoning ->
                buildString {
                    append(res.getString(R.string.desktop_usage_input, input))
                    append(" · ").append(res.getString(R.string.desktop_usage_cache_read, read))
                    if (write != null) append(" · ").append(res.getString(R.string.desktop_usage_cache_write, write))
                    append(" · ").append(res.getString(R.string.desktop_usage_output, output))
                    if (reasoning != null) append(res.getString(R.string.desktop_usage_reasoning, reasoning))
                }
            },
            speedLine = { ttft, tps, tools ->
                listOfNotNull(
                    ttft?.let { res.getString(R.string.desktop_speed_ttft, it) },
                    tps?.let { "$it tok/s" },
                    tools?.let { res.getString(R.string.desktop_speed_tools, it) },
                ).joinToString(" · ")
            },
            timeLine = { start, steps -> res.getString(R.string.desktop_time_line, start, steps) },
            trigger = { kind, summary ->
                val base = res.getString(when (kind) {
                    "subagent-settled" -> R.string.desktop_trigger_subagent_settled
                    "agent-message" -> R.string.desktop_trigger_agent_message
                    "schedule" -> R.string.desktop_trigger_schedule
                    "goal" -> R.string.desktop_trigger_goal
                    "team" -> R.string.desktop_trigger_team
                    "webhook" -> R.string.desktop_trigger_webhook
                    "skill-catalog" -> R.string.desktop_trigger_skill_catalog
                    "plan-mode" -> R.string.desktop_trigger_plan_mode
                    "tool-jobs" -> R.string.desktop_trigger_jobs
                    "tool-goal" -> R.string.desktop_trigger_goal
                    "team-message" -> R.string.desktop_trigger_team
                    "user-approval" -> R.string.desktop_trigger_approval
                    "user-question-reply" -> R.string.desktop_trigger_question_reply
                    "model-selection" -> R.string.desktop_trigger_model
                    "working-directory" -> R.string.desktop_trigger_cwd
                    "skill-invocation" -> R.string.desktop_trigger_skill
                    "agent-instructions" -> R.string.desktop_trigger_instructions
                    "session-reference" -> R.string.desktop_trigger_session_reference
                    "plugin-reference" -> R.string.desktop_trigger_plugin_reference
                    "session-auto-resume" -> R.string.desktop_trigger_auto_resume
                    "im" -> R.string.desktop_trigger_im
                    "hooks-claude-code", "hooks-codex" -> R.string.desktop_trigger_hook
                    else -> R.string.desktop_trigger_other
                })
                if (summary.isNullOrBlank()) base else "$base · $summary"
            },
            duration = duration,
            toolTitle = { title -> desktopToolTitle(res, title) },
            workflowTool = { name -> res.getString(R.string.desktop_workflow_tool, name) },
            workflowTitle = { name, members ->
                name + " · " + if (members == 1) res.getString(R.string.desktop_workflow_members_one)
                else res.getString(R.string.desktop_workflow_members, members)
            },
            command = { line, outcome ->
                res.getString(when (outcome) {
                    null -> R.string.desktop_command_running
                    true -> R.string.desktop_command_done
                    false -> R.string.desktop_command_error
                }, line)
            },
            clock = { epoch ->
                val zone = ZoneId.systemDefault()
                val time = Instant.ofEpochMilli(epoch).atZone(zone)
                val skeleton = if (time.toLocalDate() == LocalDate.now(zone)) "HHmm" else "MMMdHHmm"
                time.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale))
            },
        )
    }
}

/** DSH 工具卡标题的三语模板；[DesktopToolPresentation.TitleKind.Plain] 原样用目标（命令说明等）。 */
internal fun desktopToolTitle(res: Resources, title: DesktopToolPresentation.Title): String {
    val t = title.target
    return when (title.kind) {
        DesktopToolPresentation.TitleKind.Plain -> t
        DesktopToolPresentation.TitleKind.Read -> res.getString(R.string.desktop_tool_read, t)
        DesktopToolPresentation.TitleKind.Edit -> res.getString(R.string.desktop_tool_edit, t)
        DesktopToolPresentation.TitleKind.Write -> res.getString(R.string.desktop_tool_write, t)
        DesktopToolPresentation.TitleKind.Create -> res.getString(R.string.desktop_tool_create, t)
        DesktopToolPresentation.TitleKind.Patch -> res.getString(R.string.desktop_tool_patch, t)
        DesktopToolPresentation.TitleKind.PatchFiles -> res.getQuantityString(R.plurals.desktop_changes_files, title.count, title.count)
        DesktopToolPresentation.TitleKind.Grep -> res.getString(R.string.desktop_tool_grep, t)
        DesktopToolPresentation.TitleKind.Glob -> res.getString(R.string.desktop_tool_glob, t)
        DesktopToolPresentation.TitleKind.Fetch -> res.getString(R.string.desktop_tool_fetch, t)
        DesktopToolPresentation.TitleKind.Search -> res.getString(R.string.desktop_tool_search, t)
        DesktopToolPresentation.TitleKind.Skill -> res.getString(R.string.desktop_tool_skill, t)
        DesktopToolPresentation.TitleKind.Todo -> res.getString(R.string.desktop_tool_todo, title.done, title.count)
        DesktopToolPresentation.TitleKind.Job -> res.getString(R.string.desktop_tool_job, t).trim()
        DesktopToolPresentation.TitleKind.Schedule -> res.getString(R.string.desktop_tool_schedule, t).trim()
        DesktopToolPresentation.TitleKind.Terminal -> res.getString(R.string.desktop_tool_terminal, t).trim()
        DesktopToolPresentation.TitleKind.Present -> res.getString(R.string.desktop_tool_present, t)
    }
}

internal fun formatDuration(res: Resources, ms: Long): String = when {
    ms < 1_000 -> res.getString(R.string.desktop_duration_ms, ms.toInt())
    ms < 60_000 -> res.getString(R.string.desktop_duration_s, DesktopChatProjector.formatRate(ms / 1000.0))
    ms < 3_600_000 -> res.getString(R.string.desktop_duration_m, (ms / 60_000).toInt(), ((ms / 1000) % 60).toInt())
    else -> res.getString(R.string.desktop_duration_h, (ms / 3_600_000).toInt(), ((ms / 60_000) % 60).toInt())
}

/** 页头下方的一行统计：轮/步、缓存命中、总 token、输出速度，运行中附带已用时长。 */
/** 会话设置：选模型、推理强度和完整的会话统计（对应桌面输入区的统计胶囊与弹窗）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DesktopSessionSheet(
    show: Boolean,
    state: DesktopSessionState,
    picker: AgentModelPickerUiState,
    efforts: List<ReasoningEffort>,
    effort: ReasoningEffort,
    allowModelChange: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    remindOn: Boolean? = null,
    onRemind: (Boolean) -> Unit = {},
    onModel: (String) -> Unit,
    onEffort: (ReasoningEffort) -> Unit,
    /** 会话操作；为空的不显示（插件太旧或子代理）。 */
    onBranch: (() -> Unit)? = null,
    onCompact: (() -> Unit)? = null,
    onExport: (() -> Unit)? = null,
    /** 会话控制（插件 0.9.0 起）；为空的不显示。 */
    controls: DesktopControlRows = DesktopControlRows(),
) {
    val res = LocalResources.current
    val maxHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() * 0.8f }
    EtaSheet(show, title = stringResource(R.string.desktop_session_settings), onDismissRequest = onDismiss) {
        var showDetails by remember { mutableStateOf(false) }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = maxHeight), contentPadding = PaddingValues(bottom = 16.dp)) {
            // 先看三个数字：耗时、Token、缓存命中；明细收在「更多数据」里。
            item(key = "summary") {
                val stats = state.stats
                val usage = state.usage
                val elapsed = stats?.let { it.llmMs + it.toolMs }?.takeIf { it > 0 }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(stringResource(R.string.desktop_stat_time), elapsed?.let { formatDuration(res, it) } ?: "—", Modifier.weight(1f))
                    StatTile("Token", usage?.total?.takeIf { it > 0 }?.let { DesktopChatProjector.compactTokens(it) } ?: "—", Modifier.weight(1f))
                    StatTile(stringResource(R.string.desktop_stats_cache_hit_label), usage?.cacheHitPercent?.let { "$it%" } ?: "—", Modifier.weight(1f))
                }
            }
            if (allowModelChange && picker.providerGroups.isNotEmpty()) {
                item(key = "models") {
                    EtaPreferenceGroupTitle(stringResource(R.string.desktop_models), Modifier.padding(top = 8.dp))
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        picker.providerGroups.forEach { group ->
                            if (picker.providerGroups.size > 1) {
                                Text(group.providerName, style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary)
                            }
                            EtaOverlayDropdownPreference(title = group.providerName,
                                items = group.models.map { it.displayName }, selectedIndex = group.models.indexOfFirst { it.id == picker.selectedModel?.id },
                                enabled = !busy, onSelectedIndexChange = { onModel(group.models[it].id) })
                        }
                    }
                }
            }
            if (allowModelChange && picker.providerGroups.isEmpty()) {
                item(key = "emptyModels") {
                    Text(stringResource(R.string.desktop_model_empty_catalog), Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
                }
            }
            if (allowModelChange && efforts.any { it != ReasoningEffort.OFF } ) {
                item(key = "effort") {
                    io.github.mangi.eta.ui.components.EtaEffortSlider(efforts, effort, onEffort,
                        Modifier.padding(horizontal = 16.dp).padding(top = 12.dp), enabled = !busy)
                }
            }
            if (controls.any) {
                item(key = "controls") {
                    EtaPreferenceGroup(modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)) {
                        controls.permission?.let { label ->
                            io.github.mangi.eta.ui.components.EtaArrowPreference(
                                title = stringResource(R.string.desktop_permission_title),
                                summary = label,
                                titleColor = if (controls.permissionDangerous) {
                                    top.yukonga.miuix.kmp.basic.BasicComponentDefaults.titleColor(color = EtaTheme.colors.danger)
                                } else top.yukonga.miuix.kmp.basic.BasicComponentDefaults.titleColor(),
                                onClick = controls.onPermission,
                            )
                        }
                        controls.planOn?.let { on ->
                            EtaSwitchPreference(
                                title = stringResource(R.string.desktop_plan_mode),
                                summary = stringResource(if (controls.planPending) R.string.desktop_plan_pending else R.string.desktop_plan_mode_summary),
                                checked = on,
                                onCheckedChange = controls.onPlan,
                            )
                        }
                        controls.goal?.let { summary ->
                            io.github.mangi.eta.ui.components.EtaArrowPreference(
                                title = stringResource(R.string.desktop_goal_title),
                                summary = summary,
                                onClick = controls.onGoal,
                            )
                        }
                        controls.jobs?.let { summary ->
                            io.github.mangi.eta.ui.components.EtaArrowPreference(
                                title = stringResource(R.string.desktop_jobs_title),
                                summary = summary,
                                onClick = controls.onJobs,
                            )
                        }
                    }
                }
            }
            if (controls.anyDesk) {
                item(key = "desk") {
                    EtaPreferenceGroup(modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)) {
                        controls.team?.let { summary ->
                            io.github.mangi.eta.ui.components.EtaArrowPreference(
                                title = stringResource(R.string.desktop_team_title), summary = summary, onClick = controls.onTeam,
                            )
                        }
                        controls.context?.let { summary ->
                            io.github.mangi.eta.ui.components.EtaArrowPreference(
                                title = stringResource(R.string.desktop_context_title), summary = summary, onClick = controls.onContext,
                            )
                        }
                        controls.ledger?.let { summary ->
                            io.github.mangi.eta.ui.components.EtaArrowPreference(
                                title = stringResource(R.string.desktop_ledger_title), summary = summary, enabled = !controls.upgradeLedger, onClick = controls.onLedger,
                            )
                        }
                        controls.files?.let { summary ->
                            io.github.mangi.eta.ui.components.EtaArrowPreference(
                                title = stringResource(R.string.desktop_files_title), summary = summary, enabled = !controls.upgradeFiles, onClick = controls.onFiles,
                            )
                        }
                    }
                }
            }
            if (remindOn != null) {
                item(key = "remind") {
                    EtaPreferenceGroup(modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)) {
                        EtaSwitchPreference(
                            title = stringResource(R.string.desktop_session_remind),
                            summary = stringResource(R.string.desktop_session_remind_summary),
                            checked = remindOn,
                            onCheckedChange = onRemind,
                        )
                    }
                }
            }
            if (onBranch != null || onCompact != null || onExport != null) {
                item(key = "actions") {
                    io.github.mangi.eta.ui.components.EtaPreferenceGroup(modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)) {
                        onBranch?.let { action ->
                            io.github.mangi.eta.ui.components.EtaArrowPreference(
                                title = stringResource(R.string.desktop_action_branch_latest),
                                summary = stringResource(R.string.desktop_action_branch_latest_summary),
                                enabled = !busy, onClick = action,
                            )
                        }
                        onCompact?.let { action ->
                            io.github.mangi.eta.ui.components.EtaArrowPreference(
                                title = stringResource(R.string.desktop_action_compact),
                                summary = stringResource(R.string.desktop_action_compact_summary),
                                enabled = !busy, onClick = action,
                            )
                        }
                        onExport?.let { action ->
                            io.github.mangi.eta.ui.components.EtaArrowPreference(
                                title = stringResource(R.string.desktop_action_export),
                                summary = stringResource(R.string.desktop_action_export_summary),
                                onClick = action,
                            )
                        }
                    }
                }
            }
            item(key = "details-toggle") {
                EtaButton(
                    text = stringResource(if (showDetails) R.string.desktop_stats_less else R.string.desktop_stats_more),
                    onClick = { showDetails = !showDetails },
                    kind = EtaButtonKind.Ghost,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            if (showDetails) item(key = "stats") {
                val rows = buildList {
                    state.stats?.takeIf { it.turns > 0 || it.steps > 0 }?.let { add(res.getString(R.string.desktop_stats_rounds) to res.getString(R.string.desktop_stats_counts, it.turns, it.steps)) }
                    state.usage?.let { usage ->
                        add(res.getString(R.string.desktop_stats_total) to DesktopChatProjector.exactTokens(usage.total))
                        usage.cacheHitPercent?.let { add(res.getString(R.string.desktop_stats_cache_hit_label) to "$it%") }
                        add(res.getString(R.string.desktop_stats_input) to DesktopChatProjector.exactTokens(usage.uncachedInput))
                        add(res.getString(R.string.desktop_stats_cache_read) to DesktopChatProjector.exactTokens(usage.cacheRead))
                        if (usage.cacheWrite > 0) add(res.getString(R.string.desktop_stats_cache_write) to DesktopChatProjector.exactTokens(usage.cacheWrite))
                        add(res.getString(R.string.desktop_stats_output) to DesktopChatProjector.exactTokens(usage.output))
                    }
                    state.pressure?.let { p ->
                        val used = p.pressureTokens
                        val window = p.contextWindow
                        if (used != null) add(res.getString(R.string.desktop_stats_context) to buildString {
                            append(DesktopChatProjector.compactTokens(used))
                            if (window != null && window > 0) append(" / ${DesktopChatProjector.compactTokens(window)}（${(used * 100 / window)}%）")
                        })
                    }
                    state.stats?.let { s ->
                        if (s.llmMs > 0) add(res.getString(R.string.desktop_stats_llm) to formatDuration(res, s.llmMs))
                        if (s.toolMs > 0) add(res.getString(R.string.desktop_stats_tool) to formatDuration(res, s.toolMs))
                        s.averageTtftMs?.let { add(res.getString(R.string.desktop_stats_ttft) to formatDuration(res, it)) }
                        s.tokensPerSecond?.let { add(res.getString(R.string.desktop_stats_tps) to "${DesktopChatProjector.formatRate(it)} tok/s") }
                    }
                }
                EtaListGroup(modifier = Modifier.fillMaxWidth()) {
                    rows.forEachIndexed { index, (label, value) ->
                        if (index > 0) EtaPreferenceDivider(false)
                        EtaPreference(title = label, endActions = { Text(value, style = EtaTheme.type.subhead, color = EtaTheme.colors.textSecondary) })
                    }
                }
            }
        }
    }
}

/** 会话设置里的控制行：文字为空的那一行不显示。 */
internal data class DesktopControlRows(
    val permission: String? = null,
    val permissionDangerous: Boolean = false,
    val onPermission: () -> Unit = {},
    val planOn: Boolean? = null,
    val planPending: Boolean = false,
    val onPlan: (Boolean) -> Unit = {},
    val goal: String? = null,
    val onGoal: () -> Unit = {},
    val jobs: String? = null,
    val onJobs: () -> Unit = {},
    /** 电脑工作台（插件 1.0.0）：团队看板、上下文占用、每轮耗时、工作区文件。 */
    val team: String? = null,
    val onTeam: () -> Unit = {},
    val context: String? = null,
    val onContext: () -> Unit = {},
    val ledger: String? = null,
    val onLedger: () -> Unit = {},
    val files: String? = null,
    val onFiles: () -> Unit = {},
    val upgradeFiles: Boolean = false,
    val upgradeLedger: Boolean = false,
) {
    val any: Boolean get() = permission != null || planOn != null || goal != null || jobs != null
    val anyDesk: Boolean get() = team != null || context != null || ledger != null || files != null
}

/** 设置面板顶部的一个数字卡：大号数值 + 小字标签。 */
@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier.background(EtaTheme.colors.surfaceSunken, EtaTheme.shapes.radiusMd).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(value, style = EtaTheme.type.headline, color = EtaTheme.colors.textPrimary, maxLines = 1)
        Text(label, style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary, maxLines = 1)
    }
}

/** 子代理目录：对应桌面主会话页头的子代理菜单，点开进入子代理对话。 */
@Composable
internal fun DesktopSubagentSheet(
    show: Boolean,
    children: List<DesktopSubagent>?,
    onDismiss: () -> Unit,
    onOpen: (DesktopSubagent) -> Unit,
) {
    val res = LocalResources.current
    val maxHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() * 0.75f }
    EtaSheet(show, title = stringResource(R.string.desktop_subagents), onDismissRequest = onDismiss) {
        when {
            children == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { InfiniteProgressIndicator() }
            children.isEmpty() -> Text(
                stringResource(R.string.desktop_subagents_empty),
                style = EtaTheme.type.subhead,
                color = EtaTheme.colors.textSecondary,
                modifier = Modifier.padding(16.dp),
            )
            else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = maxHeight), contentPadding = PaddingValues(bottom = 16.dp)) {
                items(children, key = { it.id }) { child ->
                    val status = when {
                        child.mode == "external" -> res.getString(R.string.desktop_subagent_external)
                        child.running -> res.getString(R.string.desktop_subagent_running)
                        child.timing?.lastTurnCompleted == true -> res.getString(R.string.desktop_subagent_done)
                        else -> res.getString(R.string.desktop_subagent_idle)
                    }
                    val color = when {
                        child.running -> StatusRunning
                        child.timing?.lastTurnCompleted == true -> StatusSuccess
                        else -> StatusIdle
                    }
                    val facts = listOfNotNull(
                        status,
                        child.name?.takeIf { it != child.displayTitle },
                        child.usage?.total?.takeIf { it > 0 }?.let { "${DesktopChatProjector.compactTokens(it)} tok" },
                        child.timing?.settledMs?.takeIf { it > 0 }?.let { formatDuration(res, it) },
                    ).joinToString(" · ")
                    Row(
                        modifier = etaAnimateItem()
                            .fillMaxWidth()
                            .clickable(enabled = child.openable) { onOpen(child) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(8.dp).background(color, CircleShape))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(child.displayTitle, style = EtaTheme.type.rowTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(facts, style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
