package io.github.mangi.eta.ui.screens.desktop

import io.github.mangi.eta.ui.components.etaAnimateItem

import io.github.mangi.eta.ui.theme.EtaColors
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import io.github.mangi.eta.ui.components.EtaSegmented
import android.content.res.Resources
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.remote.DesktopBridge
import io.github.mangi.eta.agent.remote.DesktopBridgeException
import io.github.mangi.eta.agent.remote.DesktopContextBreakdown
import io.github.mangi.eta.agent.remote.DesktopSessionState
import io.github.mangi.eta.agent.remote.DesktopTeamBoard
import io.github.mangi.eta.agent.remote.DesktopTeamTask
import io.github.mangi.eta.agent.remote.DesktopTurnLedger
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.components.EtaListGroup
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.components.EtaSwitchPreference
import io.github.mangi.eta.ui.components.EtaToastCenter
import io.github.mangi.eta.ui.components.StatusRing
import io.github.mangi.eta.ui.model.TaskVisualStatus
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text

/**
 * 电脑会话的三块工作台面板（21 号 D12）：团队看板、上下文占用、每轮耗时。
 * 数据来自电脑推来的投影（看板、上下文）或按需翻日志（耗时账本）。
 */
internal object DesktopDeskText {
    fun teamSummary(res: Resources, team: DesktopTeamBoard): String = when {
        !team.enabled -> res.getString(R.string.desktop_team_off)
        team.tasks.isEmpty() -> res.getString(R.string.desktop_team_on_empty)
        else -> res.getString(R.string.desktop_team_counts,
            team.tasks.count { it.status == "completed" }, team.tasks.size)
    }

    /** 「已用 42k / 128k（33%）」；没有窗口大小时只给用量。 */
    fun contextSummary(res: Resources, used: Long?, window: Long?): String? {
        if (used == null || used <= 0) return null
        val head = DesktopChatProjector.compactTokens(used)
        return if (window != null && window > 0) res.getString(R.string.desktop_context_used_of, head, DesktopChatProjector.compactTokens(window), (used * 100 / window).toInt())
        else head
    }

    /** 一轮的说明：总用时、模型、工具、首字、速度、输入与命中。 */
    fun turnFacts(res: Resources, turn: DesktopTurnLedger): String = listOfNotNull(
        turn.wallMs?.let { res.getString(R.string.desktop_ledger_wall, formatDuration(res, it)) },
        turn.llmMs.takeIf { it > 0 }?.let { res.getString(R.string.desktop_ledger_model, formatDuration(res, it)) },
        turn.toolMs.takeIf { it > 0 || turn.toolCalls > 0 }?.let {
            res.getQuantityString(R.plurals.desktop_ledger_tools, turn.toolCalls, formatDuration(res, it), turn.toolCalls)
        },
        turn.averageTtftMs?.let { res.getString(R.string.desktop_ledger_ttft, formatDuration(res, it)) },
        turn.tokensPerSecond?.let { "${DesktopChatProjector.formatRate(it)} tok/s" },
        turn.inputTokens.takeIf { it > 0 }?.let { input ->
            res.getString(R.string.desktop_ledger_input, DesktopChatProjector.compactTokens(input)) +
                (turn.cacheHitPercent?.let { " · " + res.getString(R.string.desktop_ledger_hit, it) } ?: "")
        },
    ).joinToString(" · ")

    fun teamVisual(task: DesktopTeamTask): TaskVisualStatus = when (task.status) {
        "completed" -> TaskVisualStatus.Success
        "in_progress" -> TaskVisualStatus.Running
        else -> if (task.ready) TaskVisualStatus.Queued else TaskVisualStatus.Paused
    }
}

internal enum class DesktopDeskPart(val label: Int) {
    Team(R.string.hig_desk_team), Context(R.string.hig_desk_context), Timing(R.string.hig_desk_timing)
}

@Composable
internal fun DesktopDeskSheet(
    selection: DesktopDeskPart?, available: List<DesktopDeskPart>, state: DesktopSessionState,
    canToggle: Boolean, onSelect: (DesktopDeskPart) -> Unit, onDismiss: () -> Unit,
) {
    val active = selection?.takeIf { it in available } ?: available.firstOrNull()
    EtaSheet(selection != null && active != null, title = stringResource(R.string.hig_desktop_workbench), onDismissRequest = onDismiss) {
        if (active != null) {
            if (available.size > 1) {
                EtaSegmented(available.map { stringResource(it.label) }, available.indexOf(active),
                    { onSelect(available[it]) }, Modifier.padding(bottom = 8.dp))
            }
            when (active) {
                DesktopDeskPart.Team -> DesktopTeamPanel(state.sessionId, state.team, canToggle)
                DesktopDeskPart.Context -> DesktopContextPanel(state)
                DesktopDeskPart.Timing -> DesktopLedgerPanel(state.sessionId, state)
            }
        }
    }
}

/** Agent Team 看板：开关团队，看成员认领、进行中、完成的任务和依赖。 */
@Composable
private fun DesktopTeamPanel(sessionId: String, team: DesktopTeamBoard?, canToggle: Boolean) {
    val res = LocalResources.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
        if (canToggle) item(key = "switch") {
            EtaListGroup(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                EtaSwitchPreference(
                    title = stringResource(R.string.desktop_team_enable),
                    summary = stringResource(R.string.desktop_team_enable_summary),
                    checked = team?.enabled == true,
                    enabled = !busy,
                    onCheckedChange = { on ->
                        busy = true
                        scope.launch {
                            try {
                                DesktopBridge.setTeam(sessionId, on)
                            } catch (error: DesktopBridgeException) {
                                EtaToastCenter.show(context, error.display(res), Toast.LENGTH_SHORT)
                            } finally {
                                busy = false
                            }
                        }
                    },
                )
            }
        }
        team?.failure?.let { failure ->
            item(key = "failure") { Text(failure, style = EtaTheme.type.footnote, color = EtaTheme.colors.dangerText, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
        }
        val tasks = team?.tasks.orEmpty()
        if (tasks.isEmpty()) {
            item(key = "empty") {
                Text(stringResource(if (team?.enabled == true) R.string.desktop_team_empty else R.string.desktop_team_off_summary),
                    style = EtaTheme.type.footnote, color = EtaTheme.colors.textTertiary, modifier = Modifier.padding(16.dp))
            }
        } else {
            val order = listOf("in_progress", "pending", "completed")
            tasks.groupBy { if (it.status in order) it.status else "pending" }.toSortedMap(compareBy { order.indexOf(it) }).forEach { (status, rows) ->
                item(key = "title-$status") {
                    EtaPreferenceGroupTitle(res.getString(when (status) {
                        "in_progress" -> R.string.desktop_team_in_progress
                        "completed" -> R.string.desktop_team_completed
                        else -> R.string.desktop_team_pending
                    }) + " · ${rows.size}", Modifier.padding(top = 6.dp))
                }
                items(rows, key = { "task-${it.id}" }) { task -> Box(etaAnimateItem()) { TeamTaskRow(task) } }
            }
        }
    }
}

@Composable
private fun TeamTaskRow(task: DesktopTeamTask) {
    val res = LocalResources.current
    val facts = listOfNotNull(
        "#${task.id}",
        task.owner?.let { res.getString(R.string.desktop_team_owner, it) },
        task.blockedBy.takeIf { it.isNotEmpty() && task.status != "completed" }?.let { ids -> res.getString(R.string.desktop_team_blocked, ids.joinToString(" ") { "#$it" }) },
    ).joinToString(" · ")
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatusRing(DesktopDeskText.teamVisual(task), size = 16.dp, contentDescription = null, modifier = Modifier.padding(top = 2.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(task.subject.ifBlank { task.description }, style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (task.description.isNotBlank() && task.subject.isNotBlank()) {
                Text(task.description, style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Text(facts, style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** 上下文占用：一条分段条（系统提示 / 工具 / 消息 / 剩余），下面逐项列出 token 和占比。 */
@Composable
private fun DesktopContextPanel(state: DesktopSessionState) {
    val res = LocalResources.current
    val breakdown = state.breakdown
    val window = state.pressure?.contextWindow?.takeIf { it > 0 }
    val used = state.pressure?.pressureTokens ?: breakdown?.total
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(DesktopDeskText.contextSummary(res, used, window) ?: stringResource(R.string.desktop_context_none),
            style = EtaTheme.type.headline, color = EtaTheme.colors.textPrimary)
        if (breakdown != null && breakdown.total > 0) {
            val parts = contextParts(res, breakdown, EtaTheme.colors)
            ContextBar(parts, capacity = maxOf(window ?: 0, breakdown.total))
            EtaListGroup(modifier = Modifier.fillMaxWidth()) {
                parts.forEachIndexed { index, part ->
                    if (index > 0) EtaPreferenceDivider(false)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(part.color, CircleShape))
                        Spacer(Modifier.width(10.dp))
                        Text(part.label, style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary, modifier = Modifier.weight(1f))
                        Text(DesktopChatProjector.exactTokens(part.tokens) + "  " + percent(part.tokens, window ?: breakdown.total),
                            style = EtaTheme.type.subhead, color = EtaTheme.colors.textSecondary)
                    }
                }
                if (window != null) {
                    EtaPreferenceDivider(false)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(EtaTheme.colors.surfaceSunken, CircleShape).border(1.dp, EtaTheme.colors.textTertiary.copy(alpha = 0.5f), CircleShape))
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.desktop_context_free), style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary, modifier = Modifier.weight(1f))
                        Text(DesktopChatProjector.exactTokens((window - breakdown.total).coerceAtLeast(0)), style = EtaTheme.type.subhead, color = EtaTheme.colors.textSecondary)
                    }
                }
            }
        } else {
            Text(stringResource(R.string.desktop_context_breakdown_missing), style = EtaTheme.type.footnote, color = EtaTheme.colors.textTertiary)
        }
        state.usage?.let { usage ->
            Text(stringResource(R.string.desktop_context_session_total), style = EtaTheme.type.footnote, color = EtaTheme.colors.textTertiary,
                modifier = Modifier.padding(top = 4.dp))
            Text(listOfNotNull(
                res.getString(R.string.desktop_ledger_input, DesktopChatProjector.compactTokens(usage.uncachedInput + usage.cacheRead)),
                usage.cacheHitPercent?.let { res.getString(R.string.desktop_ledger_hit, it) },
                res.getString(R.string.desktop_context_output, DesktopChatProjector.compactTokens(usage.output)),
            ).joinToString(" · "), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        }
        Text(stringResource(R.string.desktop_context_note), style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary, modifier = Modifier.padding(bottom = 8.dp))
    }
}

private data class ContextPart(val label: String, val tokens: Long, val color: Color)

/** 三类固定顺序、固定颜色（蓝、焦糖、青，色盲安全已校验），颜色跟着类别走，不跟着大小走。 */
private fun contextParts(res: Resources, breakdown: DesktopContextBreakdown, colors: EtaColors): List<ContextPart> = listOf(
    ContextPart(res.getString(R.string.desktop_context_system), breakdown.system, colors.tileBlue),
    ContextPart(res.getString(R.string.desktop_context_tools), breakdown.tools, colors.tileCaramel),
    ContextPart(res.getString(R.string.desktop_context_messages), breakdown.messages, colors.tileTeal),
)

private fun percent(part: Long, whole: Long): String = if (whole > 0) {
    val value = part * 1000 / whole
    if (value in 1..9) "<1%" else "${value / 10}%"
} else ""

@Composable
private fun ContextBar(parts: List<ContextPart>, capacity: Long) {
    Row(
        Modifier.fillMaxWidth().height(14.dp).clip(EtaTheme.shapes.radiusFull).background(EtaTheme.colors.surfaceSunken),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        parts.filter { it.tokens > 0 }.forEach { part ->
            Box(Modifier.weight(part.tokens.toFloat().coerceAtLeast(capacity * 0.004f)).height(14.dp).background(part.color))
        }
        val rest = capacity - parts.sumOf { it.tokens }
        if (rest > 0) Spacer(Modifier.weight(rest.toFloat()))
    }
}

/**
 * 耗时统计：上面是整个会话的合计（和设置里的统计同源），下面是每一轮的账本，
 * 新的在前，往下翻可以取更早的轮次。
 */
@Composable
private fun DesktopLedgerPanel(sessionId: String, state: DesktopSessionState) {
    val res = LocalResources.current
    val scope = rememberCoroutineScope()
    var turns by remember(sessionId) { mutableStateOf<List<DesktopTurnLedger>?>(null) }
    var next by remember(sessionId) { mutableStateOf<Long?>(null) }
    var hasMore by remember(sessionId) { mutableStateOf(false) }
    var loading by remember(sessionId) { mutableStateOf(false) }
    var failure by remember(sessionId) { mutableStateOf<String?>(null) }

    suspend fun load(before: Long?) {
        loading = true
        try {
            val page = DesktopBridge.ledger(sessionId, before)
            turns = if (before == null) page.turns else turns.orEmpty().let { kept -> kept + page.turns.filter { turn -> kept.none { it.turn == turn.turn } } }
            hasMore = page.hasMore
            next = page.nextBefore
            failure = null
        } catch (error: DesktopBridgeException) {
            failure = error.display(res)
            if (turns == null) turns = emptyList()
        } finally {
            loading = false
        }
    }
    // 打开时取最近一页；跑完一轮后重新取，新的一轮会出现在最上面。
    LaunchedEffect(sessionId, state.running) { if (!state.running) load(null) }

    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
        item(key = "totals") {
            val stats = state.stats
            val usage = state.usage
            val totals = listOfNotNull(
                stats?.let { it.llmMs + it.toolMs }?.takeIf { it > 0 }?.let { res.getString(R.string.desktop_ledger_total_time, formatDuration(res, it)) },
                stats?.takeIf { it.turns > 0 }?.let { res.getString(R.string.desktop_stats_counts, it.turns, it.steps) },
                stats?.averageTtftMs?.let { res.getString(R.string.desktop_ledger_ttft, formatDuration(res, it)) },
                stats?.tokensPerSecond?.let { "${DesktopChatProjector.formatRate(it)} tok/s" },
                usage?.cacheHitPercent?.let { res.getString(R.string.desktop_ledger_hit, it) },
            )
            if (totals.isNotEmpty()) Text(totals.joinToString(" · "), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary,
                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp))
        }
        val list = turns
        when {
            list == null -> item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { InfiniteProgressIndicator() }
            }
            list.isEmpty() -> item(key = "empty") {
                Text(failure ?: stringResource(if (state.running) R.string.desktop_ledger_running else R.string.desktop_ledger_empty),
                    style = EtaTheme.type.footnote, color = EtaTheme.colors.textTertiary, modifier = Modifier.padding(16.dp))
            }
            else -> items(list, key = { "turn-${it.turn}-${it.seq}" }) { turn -> Box(etaAnimateItem()) { LedgerTurnRow(turn) } }
        }
        if (hasMore && next != null && !list.isNullOrEmpty()) item(key = "more") {
            EtaButton(stringResource(R.string.desktop_load_older), { scope.launch { load(next) } }, kind = EtaButtonKind.Ghost,
                enabled = !loading, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
        }
    }
}

/** 账本里的一轮：第几轮、是不是定时任务开的、提示词开头和各项耗时。 */
@Composable
internal fun LedgerTurnRow(turn: DesktopTurnLedger) {
    val res = LocalResources.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.desktop_ledger_turn, turn.turn), style = EtaTheme.type.rowTitle, color = EtaTheme.colors.textPrimary)
            if (turn.scheduled) Text(stringResource(R.string.desktop_ledger_scheduled), style = EtaTheme.type.caption,
                color = EtaTheme.colors.textSecondary,
                modifier = Modifier.background(EtaTheme.colors.controlFill, EtaTheme.shapes.radiusFull).padding(horizontal = 6.dp, vertical = 1.dp))
            if (turn.endedAt == null) Text(stringResource(R.string.desktop_ledger_unfinished), style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary)
        }
        if (turn.prompt.isNotBlank()) Text(turn.prompt, style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(DesktopDeskText.turnFacts(res, turn), style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary)
    }
}
