package io.github.mangi.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
    previewProgress: (() -> Float)? = null,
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
            .background(EtaTheme.colors.surfaceRaised, EtaTheme.shapes.radiusLg)
            .border(0.5.dp, EtaTheme.colors.outline, EtaTheme.shapes.radiusLg).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 回答就在卡片上面，这里不再复述一遍（21 号 B2）：只放结果、耗时和附件。
        // 34 号第 5 节：白底细边的小卡，结果前面一个状态图标；动作是灰底小胶囊，不用主题色写字。
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val motion = EtaTheme.motion
            val outcome = summary.outcome
            val tint = when (outcome) {
                RunPerformanceSummary.Outcome.SUCCESS -> EtaTheme.colors.success
                RunPerformanceSummary.Outcome.FAILED -> EtaTheme.colors.danger
                else -> EtaTheme.colors.textTertiary
            }
            var played by rememberSaveable(runId, answer?.id, outcome) { mutableStateOf(false) }
            val entry = remember(runId, answer?.id, outcome) {
                androidx.compose.animation.core.Animatable(if (played || motion.reduceMotion) 1f else 0f)
            }
            androidx.compose.runtime.LaunchedEffect(entry, motion.reduceMotion) {
                if (previewProgress == null) {
                    played = true
                    if (motion.reduceMotion) entry.snapTo(1f)
                    else if (entry.value < 1f) entry.animateTo(1f, motion.calm())
                }
            }
            val fraction = previewProgress ?: { entry.value }
            StepTrack(Modifier.size(20.dp), tint, outcome == RunPerformanceSummary.Outcome.FAILED,
                fraction, fraction, stopped = outcome == RunPerformanceSummary.Outcome.STOPPED)
            Text(stringResource(title), style = EtaTheme.type.headline, color = EtaTheme.colors.textPrimary)
        }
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
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                success && reuse != null -> {
                    CardAction(R.string.turn_save_common, actionsEnabled) { reuse.onSaveAsCommon(reply!!.id) }
                    CardAction(R.string.turn_repeat_daily, actionsEnabled) { reuse.onRepeatDaily(reply!!.id) }
                }
                failed -> CardAction(R.string.task_card_failure_details, true) { showFailure = !showFailure }
                else -> CardAction(R.string.system_notice_run_performance, true) { expanded = !expanded }
            }
            val hasMore = (success && reuse != null) || failed
            if (hasMore) {
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.etaMenuAnchor(more).clip(CircleShape)
                        .clickable(role = androidx.compose.ui.semantics.Role.Button) { more.open { menu = true } }
                        .size(44.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(EtaSymbols.MoreHoriz, stringResource(R.string.task_card_more), Modifier.size(20.dp),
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

/** 卡片上的小按钮：看上去是 36dp 高的灰底胶囊，触控区 48dp。 */
@Composable
internal fun CardAction(label: Int, enabled: Boolean, onClick: () -> Unit) {
    val colors = EtaTheme.colors
    Box(Modifier.clip(EtaTheme.shapes.radiusFull).clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
        .heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
        Text(stringResource(label), style = EtaTheme.type.footnote, color = if (enabled) colors.textPrimary else colors.textQuiet,
            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.background(colors.controlFill, EtaTheme.shapes.radiusFull).padding(horizontal = 14.dp, vertical = 9.dp))
    }
}

/** 卡片里的一件成果（文件、生成的图片、截图）：灰底一行，左边图标、右边箭头，点开看。 */
@Composable
internal fun CardAttachmentRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val colors = EtaTheme.colors
    Row(Modifier.fillMaxWidth().clip(EtaTheme.shapes.radiusMd).background(colors.controlFill)
        .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, Modifier.size(20.dp), tint = colors.textSecondary)
        Text(label, Modifier.weight(1f), style = EtaTheme.type.subhead, color = colors.textPrimary, maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Icon(EtaSymbols.ChevronRight, null, Modifier.size(16.dp), tint = colors.textTertiary)
    }
}
