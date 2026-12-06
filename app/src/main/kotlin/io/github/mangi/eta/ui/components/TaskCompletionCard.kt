package io.github.mangi.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import io.github.mangi.eta.ui.components.coui.etaMenuAnchor
import io.github.mangi.eta.ui.components.coui.rememberEtaMenuAnchor
import top.yukonga.miuix.kmp.basic.Icon
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.RunPerformanceSummary
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun TaskCompletionCard(
    summary: RunPerformanceSummary,
    answer: AgentChatMessageUi?,
    actionsEnabled: Boolean,
    modifier: Modifier = Modifier,
    runId: String? = null,
) {
    val title = when (summary.outcome) {
        RunPerformanceSummary.Outcome.SUCCESS -> R.string.task_card_completed
        RunPerformanceSummary.Outcome.FAILED -> R.string.task_card_failed
        RunPerformanceSummary.Outcome.STOPPED -> R.string.system_notice_stopped
        null -> return
    }
    val reply = answer as? AgentMessageUi
    val text = reply?.content ?: (answer as? SystemNoticeMessageUi)?.detail
    val sources = reply?.sources.orEmpty().filter { item ->
        runCatching { java.net.URI(item.url) }.getOrNull()?.let {
            it.scheme in setOf("http", "https") && !it.host.isNullOrBlank() && it.rawUserInfo == null
        } == true
    }
    var expanded by rememberSaveable(answer?.id) { mutableStateOf(false) }
    var showFailure by rememberSaveable(answer?.id) { mutableStateOf(false) }
    val chinese = stringResource(R.string.system_notice_run_performance).any { it.code in 0x4e00..0x9fff }
    Column(
        modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
            .background(EtaTheme.colors.surfaceSunken, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // 回答就在卡片上面，这里不再复述一遍（21 号 B2）：只放结果、耗时和附件。
        Text(stringResource(title), style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary)
        val elapsed = stringResource(R.string.task_card_time, summary.elapsedMs / 1000.0)
        val stats = summary.reportedTokens?.let { stringResource(R.string.run_performance_tokens, elapsed, it) } ?: elapsed
        Text(stats, style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
        if (sources.isNotEmpty() && reply != null) {
            MessageSourcesPill(reply.id, sources)
        }
        if (runId != null) TaskEvidenceContent(runId, sources.isNotEmpty())
        else if (sources.isEmpty()) {
            Text(stringResource(R.string.task_card_no_evidence), style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
        }
        // 动作只留两个主要的，其余收进「⋯」（21 号 B2）。
        val reuse = LocalTurnReuse.current
        val success = summary.outcome == RunPerformanceSummary.Outcome.SUCCESS && reply != null
        val failed = summary.outcome == RunPerformanceSummary.Outcome.FAILED && !text.isNullOrBlank()
        val more = rememberEtaMenuAnchor()
        var menu by remember(answer?.id) { mutableStateOf(false) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            when {
                success && reuse != null -> {
                    CardAction(R.string.turn_save_common, actionsEnabled) { reuse.onSaveAsCommon(reply!!.id) }
                    CardAction(R.string.turn_repeat_daily, actionsEnabled, primary = false) { reuse.onRepeatDaily(reply!!.id) }
                }
                failed -> CardAction(R.string.task_card_failure_details, true) { showFailure = !showFailure }
                else -> CardAction(R.string.system_notice_run_performance, true, primary = false) { expanded = !expanded }
            }
            val hasMore = (success && reuse != null) || failed
            if (hasMore) {
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.etaMenuAnchor(more).clip(CircleShape)
                        .clickable(role = androidx.compose.ui.semantics.Role.Button) { more.open { menu = true } }
                        .size(40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.MoreHoriz, stringResource(R.string.task_card_more), Modifier.size(20.dp),
                        tint = EtaTheme.colors.textSecondary)
                }
            }
        }
        EtaContextMenu(show = menu, onDismiss = { menu = false }, couiAnchor = more) {
            if (success && reuse != null) {
                EtaMenuItem(stringResource(R.string.turn_remember), enabled = actionsEnabled,
                    onClick = { menu = false; reuse.onRemember(reply!!.id) })
            }
            EtaMenuItem(stringResource(R.string.system_notice_run_performance), onClick = { menu = false; expanded = !expanded })
        }
        if (showFailure && !text.isNullOrBlank()) Text(text, style = EtaTheme.type.body, color = EtaTheme.colors.textSecondary)
        if (expanded) Text(summary.details(chinese), style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
    }
}

/** 卡片上的文字按钮：主要的用强调色，次要的用正文灰。 */
@Composable
internal fun CardAction(label: Int, enabled: Boolean, primary: Boolean = true, onClick: () -> Unit) {
    Text(stringResource(label), style = EtaTheme.type.caption,
        color = if (primary) EtaTheme.colors.accent else EtaTheme.colors.textSecondary,
        modifier = Modifier.clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).padding(vertical = 12.dp))
}
