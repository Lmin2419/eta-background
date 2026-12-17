package io.github.mangi.eta.ui.components

import io.github.mangi.eta.ui.theme.EtaTypography
import io.github.mangi.eta.core.AppStrings
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.model.AgentContextUsageUi
import io.github.mangi.eta.ui.model.TokenUsageUi
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 每条回复正文下方的一行统计小字：`52 tok/s · 首字 0.6s · 4.8s`（生成速度、平均首字时间、总用时，
 * 没有数据的段省略）。11sp、等宽数字、最淡的文字色；点一下从这里展开本轮统计卡片。
 */
@Composable
internal fun TurnStatsLine(
    usage: TokenUsageUi,
    modifier: Modifier = Modifier,
) {
    if (!usage.hasPerformanceStats) return
    var open by remember { mutableStateOf(false) }
    var anchor by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    val steps = (usage.stepCount ?: 1).coerceAtLeast(1)
    val llmMs = usage.llmMs ?: 0L
    val toolMs = usage.toolMs ?: 0L
    val ttftSteps = usage.ttftSteps ?: if (usage.ttftMs != null) 1 else 0
    val avgTtftMs = if (ttftSteps > 0 && usage.ttftMs != null) usage.ttftMs / ttftSteps else null
    val decodeTokens = usage.decodeTokens ?: usage.outputTokens
    val tps = if (usage.decodeMs != null && usage.decodeMs > 0L && decodeTokens != null && decodeTokens > 0) {
        decodeTokens.toDouble() / (usage.decodeMs.toDouble() / 1_000.0)
    } else {
        null
    }
    val speedText = tps?.let { "${formatTokensPerSecond(it)} tok/s" }
    val ttftLabel = avgTtftMs?.takeIf { it > 0L }?.let { stringResource(R.string.turn_stats_ttft, formatStatShort(it)) }
    val total = (llmMs + toolMs).takeIf { it > 0L }?.let(::formatStatShort)
    val line = listOfNotNull(speedText, ttftLabel, total).joinToString(" · ")
    if (line.isEmpty()) return
    val colors = io.github.mangi.eta.ui.theme.EtaTheme.colors
    val description = stringResource(R.string.turn_stats_open)
    Text(
        text = line,
        style = io.github.mangi.eta.ui.theme.EtaTypography.tabular(io.github.mangi.eta.ui.theme.EtaTheme.type.micro),
        color = colors.textTertiary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .padding(top = 8.dp)
            .onGloballyPositioned { anchor = it.boundsInWindow() }
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClickLabel = description, role = Role.Button) { open = true }
            .padding(vertical = 4.dp),
    )
    ChatStatsPopoverPopup(show = open, anchor = anchor, onDismissRequest = { open = false }) {
        StatsSectionHeader(
            icon = ChatActionIcons.Gauge,
            title = stringResource(R.string.turn_stats_title),
            value = stringResource(R.string.turn_stats_steps, steps),
        )
        StatsSectionDivider()
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (llmMs > 0L) {
                StatsDetailRow(label = stringResource(R.string.turn_stats_model_time), value = formatStatDuration(llmMs))
            }
            if (toolMs > 0L) {
                StatsDetailRow(label = stringResource(R.string.turn_stats_tool_time), value = formatStatDuration(toolMs))
            }
            if (avgTtftMs != null && avgTtftMs > 0L) {
                StatsDetailRow(label = stringResource(R.string.turn_stats_ttft_label), value = formatStatDuration(avgTtftMs))
            }
            if (speedText != null) {
                StatsDetailRow(label = stringResource(R.string.turn_stats_speed_label), value = speedText)
            }
        }
    }
}

/**
 * 输入框右下角上下文圆环弹出的统计卡片：
 * 整合当前上下文窗口占用、会话累计 Token 明细（含缓存命中率）以及整场会话性能统计。
 */
@Composable
internal fun ContextUsageStatsPopoverPopup(
    usage: AgentContextUsageUi,
    summaryText: String,
    detailText: String,
    canCompact: Boolean,
    onCompact: () -> Unit,
    onDismissRequest: () -> Unit,
    show: Boolean = true,
    anchor: androidx.compose.ui.geometry.Rect = androidx.compose.ui.geometry.Rect.Zero,
    backgroundCompacting: Boolean = false,
) {
    val stats = usage.sessionStats
    val cacheHit = if (stats.promptTokens > 0L && stats.cachedTokens > 0L) {
        formatCacheHitPercent(stats.cachedTokens, stats.promptTokens)
    } else {
        null
    }
    val avgTtftMs = if (stats.ttftSteps > 0) stats.ttftMs / stats.ttftSteps else null
    val sessionSpeed = if (stats.decodeMs > 0L && stats.decodeTokens > 0L) {
        "${formatTokensPerSecond(stats.decodeTokens.toDouble() / (stats.decodeMs.toDouble() / 1_000.0))} tok/s"
    } else {
        null
    }

    ChatStatsPopoverPopup(show = show, anchor = anchor, align = EtaPopoverAlign.End, onDismissRequest = onDismissRequest) {
        if (backgroundCompacting) {
            Text(
                text = stringResource(R.string.context_background_compacting),
                style = io.github.mangi.eta.ui.theme.EtaTheme.type.footnote,
                color = io.github.mangi.eta.ui.theme.EtaTheme.colors.textSecondary,
                modifier = Modifier.padding(bottom = 10.dp),
            )
        }
        StatsSectionHeader(
            icon = ChatActionIcons.Database,
            title = if (stats.hasTokenUsage) stringResource(R.string.stats_token_usage) else stringResource(R.string.ui_contextual_usage_d12810),
            value = if (stats.hasTokenUsage) "${formatExactTokenCount(stats.totalTokens)} tok" else null,
        )
        StatsSectionDivider()
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (usage.contextTokens != null && usage.contextWindow != null && usage.contextWindow > 0) {
                StatsDetailRow(
                    label = stringResource(R.string.ui_contextual_usage_d12810),
                    value = summaryText.replace(" tokens · ", " · "),
                )
            } else {
                Text(
                    text = detailText,
                    style = MiuixTheme.textStyles.footnote1.copy(
                        fontSize = EtaTypography.caption.fontSize,
                        lineHeight = EtaTypography.footnote.lineHeight,
                    ),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            if (stats.hasTokenUsage) {
                if (stats.promptTokens > 0L || stats.outputTokens > 0L) {
                    if (cacheHit != null) {
                        StatsDetailRow(label = stringResource(R.string.stats_cache_hit), value = "$cacheHit%")
                    }
                    StatsDetailRow(
                        label = stringResource(R.string.stats_cache_miss),
                        value = "${formatExactTokenCount(stats.uncachedInputTokens)} tok",
                    )
                    if (stats.hasCacheWriteTokens || stats.cacheWriteTokens > 0L) {
                        StatsDetailRow(
                            label = stringResource(R.string.stats_cache_write),
                            value = "${formatExactTokenCount(stats.cacheWriteTokens)} tok",
                        )
                    }
                    if (stats.cachedTokens > 0L) {
                        StatsDetailRow(
                            label = stringResource(R.string.stats_cache_read),
                            value = "${formatExactTokenCount(stats.cachedTokens)} tok",
                        )
                    }
                    StatsOutputRow(
                        outputTokens = stats.outputTokens,
                        reasoningTokens = stats.reasoningTokens,
                    )
                }
                if (stats.compactionCount > 0) {
                    val lastIn = stats.lastCompactionPromptTokens ?: stats.compactionPromptTokens
                    val lastCached = stats.lastCompactionCachedTokens ?: stats.compactionCachedTokens
                    val lastHit = formatCacheHitPercent(lastCached, lastIn)
                    val label = when {
                        stats.compactionCount == 1 && stats.lastCompactionArchiveId.isNotBlank() ->
                            stringResource(R.string.stats_last_compaction_id, stats.lastCompactionArchiveId)
                        stats.compactionCount == 1 -> stringResource(R.string.stats_last_compaction)
                        else -> pluralStringResource(R.plurals.stats_compaction_requests, stats.compactionCount, stats.compactionCount)
                    }
                    val lastHitText = lastHit?.let { stringResource(R.string.stats_hit_percent, it) }
                    val detailValue = buildString {
                        append("${formatExactTokenCount(lastIn)} tok")
                        lastHitText?.let { append(" · ").append(it) }
                    }
                    StatsDetailRow(label = label, value = detailValue)
                    if (stats.compactionCount > 1) {
                        StatsDetailRow(
                            label = stringResource(R.string.stats_compaction_total),
                            value = "${formatExactTokenCount(stats.compactionPromptTokens + stats.compactionOutputTokens)} tok",
                        )
                    }
                    stats.lastCompactionPaybackTurns?.let { paybackTurns ->
                        val paybackValue = if (stats.lastCompactionPaidBack) {
                            pluralStringResource(
                                R.plurals.stats_payback_done,
                                stats.lastCompactionTurnsAfter,
                                stats.lastCompactionTurnsAfter,
                            )
                        } else {
                            stringResource(R.string.stats_payback_needed, paybackTurns, stats.lastCompactionTurnsAfter)
                        }
                        StatsDetailRow(label = stringResource(R.string.stats_compaction_payback), value = paybackValue)
                    }
                }
                if (stats.subagentCount > 0) {
                    val subLabel = if (stats.subagentCount == 1) {
                        stringResource(R.string.stats_subagent_single)
                    } else {
                        pluralStringResource(R.plurals.stats_subagent_count, stats.subagentCount, stats.subagentCount)
                    }
                    val subHit = formatCacheHitPercent(stats.subagentCachedTokens, stats.subagentPromptTokens)
                    val subHitText = subHit?.let { stringResource(R.string.stats_hit_percent, it) }
                    val subValue = buildString {
                        append("${formatExactTokenCount(stats.subagentPromptTokens)} tok")
                        subHitText?.let { append(" · ").append(it) }
                    }
                    StatsDetailRow(label = subLabel, value = subValue)
                }
                if (stats.ttlOrPrefixMissTokens > 5_000L) {
                    StatsDetailRow(
                        label = stringResource(R.string.stats_non_incremental_miss),
                        value = "${formatExactTokenCount(stats.ttlOrPrefixMissTokens)} tok",
                    )
                }
            }
        }

        if (stats.hasPerformanceStats) {
            Spacer(Modifier.height(14.dp))
            StatsSectionHeader(
                icon = ChatActionIcons.Gauge,
                title = stringResource(R.string.stats_session_title),
                value = stringResource(
                    R.string.stats_turns_steps_join,
                    pluralStringResource(R.plurals.stats_turns_count, stats.turns, stats.turns),
                    pluralStringResource(R.plurals.stats_steps_count, stats.steps, stats.steps),
                ),
            )
            StatsSectionDivider()
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (stats.llmMs > 0L) {
                    StatsDetailRow(label = stringResource(R.string.stats_llm_time), value = formatStatDuration(stats.llmMs))
                }
                if (stats.toolMs > 0L) {
                    StatsDetailRow(label = stringResource(R.string.stats_tool_time), value = formatStatDuration(stats.toolMs))
                }
                if (avgTtftMs != null && avgTtftMs > 0L) {
                    StatsDetailRow(label = stringResource(R.string.stats_avg_ttft), value = formatStatDuration(avgTtftMs))
                }
                if (sessionSpeed != null) {
                    StatsDetailRow(label = stringResource(R.string.stats_output_speed), value = sessionSpeed)
                }
            }
        }

        if (canCompact) {
            Spacer(Modifier.height(12.dp))
            val compactLabel = stringResource(R.string.context_compact_action)
            // 半窗底部按钮栏：主操作「压缩」，次操作「关闭」。
            MiuixDialogActions(
                confirmText = compactLabel,
                onCancel = onDismissRequest,
                onConfirm = {
                    onDismissRequest()
                    onCompact()
                },
                cancelText = stringResource(R.string.action_close),
            )
        }
    }
}

@Composable
internal fun ChatStatsPopoverPopup(
    onDismissRequest: () -> Unit,
    show: Boolean = true,
    @Suppress("UNUSED_PARAMETER") anchor: androidx.compose.ui.geometry.Rect = androidx.compose.ui.geometry.Rect.Zero,
    @Suppress("UNUSED_PARAMETER") align: EtaPopoverAlign = EtaPopoverAlign.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    // 统计卡片：与上游一致的半窗（COUI 底部对话框，材质模糊背后的页面）。
    EtaSheet(show, onDismissRequest = onDismissRequest, scrollContent = true) {
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), content = content)
    }
}

@Composable
private fun StatsSectionHeader(
    icon: ImageVector,
    title: String,
    value: String?,
) {
    val primaryColor = MiuixTheme.colorScheme.onSurface
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f, fill = false),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = primaryColor,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = title,
                style = MiuixTheme.textStyles.footnote1.copy(
                    fontSize = EtaTypography.footnote.fontSize,
                    lineHeight = EtaTypography.footnote.lineHeight,
                    fontWeight = FontWeight.Medium,
                ),
                color = primaryColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!value.isNullOrBlank()) {
            Spacer(Modifier.width(16.dp))
            Text(
                text = value,
                style = MiuixTheme.textStyles.footnote1.copy(
                    fontSize = EtaTypography.footnote.fontSize,
                    lineHeight = EtaTypography.footnote.lineHeight,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                ),
                color = primaryColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun StatsSectionDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 10.dp)
            .height(0.5.dp)
            .background(MiuixTheme.colorScheme.dividerLine),
    )
}

@Composable
private fun StatsDetailRow(
    label: String,
    value: String,
) {
    val labelColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val valueColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.82f)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1.copy(
                fontSize = EtaTypography.caption.fontSize,
                lineHeight = EtaTypography.footnote.lineHeight,
            ),
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = value,
            style = MiuixTheme.textStyles.footnote1.copy(
                fontSize = EtaTypography.caption.fontSize,
                lineHeight = EtaTypography.footnote.lineHeight,
                fontFeatureSettings = "tnum",
            ),
            color = valueColor,
            textAlign = TextAlign.End,
            maxLines = 1,
        )
    }
}

@Composable
private fun StatsOutputRow(
    outputTokens: Long,
    reasoningTokens: Long,
) {
    val labelColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val valueColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.82f)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = stringResource(R.string.stats_output),
            style = MiuixTheme.textStyles.footnote1.copy(
                fontSize = EtaTypography.caption.fontSize,
                lineHeight = EtaTypography.footnote.lineHeight,
            ),
            color = labelColor,
        )
        Spacer(Modifier.width(16.dp))
        val reasoningSuffix = stringResource(R.string.stats_output_reasoning_suffix, formatExactTokenCount(reasoningTokens))
        val text = buildAnnotatedString {
            withStyle(SpanStyle(color = valueColor)) {
                append("${formatExactTokenCount(outputTokens)} tok")
            }
            if (reasoningTokens > 0L) {
                withStyle(SpanStyle(color = labelColor)) {
                    append(reasoningSuffix)
                }
            }
        }
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1.copy(
                fontSize = EtaTypography.caption.fontSize,
                lineHeight = EtaTypography.footnote.lineHeight,
                fontFeatureSettings = "tnum",
            ),
            textAlign = TextAlign.End,
            maxLines = 1,
        )
    }
}

/** 统计小字用的短格式：`0.6s`、`12s`、`1m 12s`。 */
internal fun formatStatShort(ms: Long): String {
    val clamped = ms.coerceAtLeast(0L)
    if (clamped < 10_000L) {
        val tenths = (clamped / 100.0).roundToLong()
        return "${tenths / 10L}.${tenths % 10L}s"
    }
    val seconds = (clamped / 1_000.0).roundToLong()
    return if (seconds < 60L) "${seconds}s" else "${seconds / 60L}m ${seconds % 60L}s"
}

internal fun formatStatDuration(ms: Long): String {
    val clampedMs = ms.coerceAtLeast(0L)
    val seconds = clampedMs / 1_000.0
    if (seconds < 60.0) {
        val tenths = (seconds * 10.0).roundToLong()
        val whole = tenths / 10L
        val decimal = tenths % 10L
        val number = if (decimal == 0L) "$whole" else "$whole.$decimal"
        return AppStrings.get(R.string.stats_duration_seconds, "%1\$s秒", number)
    }
    val totalSeconds = seconds.roundToLong()
    val minutes = totalSeconds / 60L
    val remSeconds = totalSeconds % 60L
    return AppStrings.get(R.string.stats_duration_min_sec, "%1\$d分%2\$d秒", minutes.toInt(), remSeconds.toInt())
}

internal fun formatTokensPerSecond(tps: Double): String {
    val clamped = tps.coerceAtLeast(0.0)
    if (clamped >= 10.0) {
        return clamped.roundToInt().toString()
    }
    val tenths = (clamped * 10.0).roundToInt()
    val whole = tenths / 10
    val decimal = tenths % 10
    return if (decimal == 0) whole.toString() else "$whole.$decimal"
}

internal fun formatExactTokenCount(tokens: Long, locale: Locale = Locale.getDefault()): String =
    NumberFormat.getIntegerInstance(locale).format(tokens.coerceAtLeast(0L))

internal fun formatExactTokenCount(tokens: Int, locale: Locale = Locale.getDefault()): String =
    formatExactTokenCount(tokens.toLong(), locale)

internal fun formatCacheHitPercent(cachedTokens: Long, promptTokens: Long): String? {
    if (promptTokens <= 0L || cachedTokens < 0L) return null
    if (cachedTokens >= promptTokens) return "100"
    val ratio = cachedTokens.toDouble() / promptTokens.toDouble() * 100.0
    val rounded = ratio.roundToInt()
    if (rounded < 100) return rounded.toString()
    val oneDecimal = (ratio * 10.0).toInt() / 10.0
    return if (oneDecimal < 100.0) "%.1f".format(Locale.US, oneDecimal) else "99.9"
}

internal fun formatCacheHitPercent(cachedTokens: Int, promptTokens: Int): String? =
    formatCacheHitPercent(cachedTokens.toLong(), promptTokens.toLong())
