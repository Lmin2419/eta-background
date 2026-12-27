package io.github.mangi.eta.ui.screens.usage

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaCheckmarkRow
import io.github.mangi.eta.ui.components.EtaPreferenceGroupFooter
import io.github.mangi.eta.ui.components.EtaSegmented
import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.components.ListEmptyState
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import io.github.mangi.eta.ui.theme.EtaShapes
import io.github.mangi.eta.ui.components.EtaSymbols

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.UsageLedger
import io.github.mangi.eta.agent.runtime.UsageSummary
import io.github.mangi.eta.agent.runtime.UsageTotals
import io.github.mangi.eta.agent.runtime.formatTokens
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaListGroup
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.coui.EtaCouiDialog
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import java.time.LocalDate
import java.time.format.TextStyle
import kotlin.math.roundToInt

private val LIMIT_CHOICES = listOf(0L, 100_000L, 500_000L, 1_000_000L, 2_000_000L, 5_000_000L)

/**
 * 17.3 用量页：今天用了多少（输入、输出、缓存命中）、最近 7 天、按模型；每日提醒线（出厂不设）。
 * 从这一版开始记账，只算手机上的对话和任务；不估算花费（各家价格不同）。
 */
@Composable
internal fun UsageScreen(onBack: () -> Unit, summaryOverride: UsageSummary? = null) {
    val context = LocalContext.current
    val version by UsageLedger.changes.collectAsState()
    val summary by produceState(summaryOverride, version) {
        if (summaryOverride == null) value = withContext(Dispatchers.IO) {
            UsageLedger.summarize(UsageLedger.records(context), System.currentTimeMillis())
        }
    }
    val limit = remember(version) { UsageLedger.dailyLimit(context) }
    var pickingLimit by remember { mutableStateOf(false) }

    MiuixScaffoldPage(title = stringResource(R.string.usage_title), onBack = onBack) {
        val data = summary ?: return@MiuixScaffoldPage
        val empty = data.byModelWeek.isEmpty() && data.days.all { it.second.total == 0L }
        // 一周都没有记录：给一句话，不画一张空图表。
        if (empty) item(key = "empty") {
            ListEmptyState(stringResource(R.string.usage_empty_summary),
                icon = EtaSymbols.InsightsFilled, action = { EtaButton(stringResource(R.string.usage_limit_title), { pickingLimit = true }) })
        }
        if (!empty) item(key = "today") { TodayCard(data.today) }
        if (!empty) item(key = "week") { WeekChart(data.days) }
        if (data.byModelWeek.isNotEmpty()) item(key = "models") {
            EtaListGroup(title = stringResource(R.string.usage_by_model)) {
                data.byModelWeek.forEach { (model, totals) -> ModelRow(model, totals) }
            }
        }
        if (!empty) item(key = "limit") {
            EtaListGroup {
                EtaArrowPreference(title = stringResource(R.string.usage_limit_title),
                    summary = if (limit > 0) stringResource(R.string.usage_limit_value, formatTokens(limit))
                        else stringResource(R.string.usage_limit_off),
                    startAction = { EtaPreferenceIcon(EtaSymbols.NotificationsActive, tint = EtaPreferenceColors.Orange) },
                    onClick = { pickingLimit = true })
            }
        }
        if (!empty) item(key = "note") {
            EtaPreferenceGroupFooter(stringResource(R.string.layout_usage_note))
        }
    }

    if (pickingLimit) LimitDialog(limit, onPick = { UsageLedger.setDailyLimit(context, it); pickingLimit = false },
        onDismiss = { pickingLimit = false })
}

@Composable
private fun TodayCard(today: UsageTotals) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.usage_today), style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
        Text(stringResource(R.string.usage_tokens, formatTokens(today.total)), style = EtaTheme.type.tabular(EtaTheme.type.largeTitle),
            color = EtaTheme.colors.textPrimary)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stats = listOf(
                formatTokens(today.input) to stringResource(R.string.usage_input),
                formatTokens(today.output) to stringResource(R.string.usage_output),
                (today.cacheHitRate?.let { "${(it * 100).roundToInt()}%" } ?: "—") to stringResource(R.string.usage_cache_hit),
            )
            if (maxWidth < 300.dp || LocalDensity.current.fontScale > 1.3f) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    stats.forEach { (value, label) ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(label, Modifier.weight(1f).alignByBaseline(), style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
                            Text(value, Modifier.alignByBaseline(), style = EtaTheme.type.tabular(EtaTheme.type.headline))
                        }
                    }
                }
            } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                stats.forEach { (value, label) -> Stat(value, label, Modifier.weight(1f)) }
            }
        }
        Text(stringResource(R.string.usage_runs, today.runs), style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, style = EtaTheme.type.tabular(EtaTheme.type.headline), color = EtaTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * 最近 7 天的 token 柱状图：一个系列、一个颜色（强调色），不放图例；柱顶 4dp 圆角贴着基线，柱间留空；
 * 只标一个数（默认今天，点哪天标哪天），数字用正文色。
 */
@Composable
private fun WeekChart(days: List<Pair<LocalDate, UsageTotals>>) {
    val today = days.lastOrNull()?.first
    var selected by remember(days) { mutableStateOf(days.lastIndex) }
    val max = days.maxOfOrNull { it.second.total }?.takeIf { it > 0 } ?: 1L
    val locale = LocalConfiguration.current.locales[0]
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(EtaShapes.radiusLg)
            .background(EtaTheme.colors.surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.usage_week), style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
        var table by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        EtaSegmented(
            listOf(stringResource(R.string.hig_usage_chart), stringResource(R.string.hig_usage_table)),
            if (table) 1 else 0, { table = it == 1 },
        )
        if (table) {
            val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
            days.forEach { (day, totals) ->
                Text(stringResource(R.string.usage_day_value, dateFormat.format(day), formatTokens(totals.total)),
                    Modifier.fillMaxWidth().padding(vertical = 6.dp), style = EtaTheme.type.body)
            }
            return@Column
        }
        days.getOrNull(selected)?.let { (day, totals) ->
            Text(
                stringResource(R.string.usage_day_value,
                    if (day == today) stringResource(R.string.usage_today) else day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale),
                    formatTokens(totals.total)),
                style = EtaTheme.type.rowTitle, color = EtaTheme.colors.textPrimary,
            )
        }
        Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.Bottom) {
            days.forEachIndexed { index, (day, totals) ->
                val fraction = (totals.total.toFloat() / max).coerceIn(0f, 1f)
                val label = day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
                Box(
                    Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Button) { selected = index }
                        .semantics { contentDescription = "$label ${formatTokens(totals.total)}" },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    if (totals.total > 0) Box(
                        Modifier.fillMaxWidth(0.62f).fillMaxHeight(fraction.coerceAtLeast(0.02f))
                            .clip(RoundedCornerShape(topStart = EtaShapes.xs, topEnd = EtaShapes.xs))
                            .background(if (index == selected) EtaTheme.colors.accent else EtaTheme.colors.accent.copy(alpha = 0.45f)),
                    )
                }
            }
        }
        Spacer(Modifier.height(1.dp).fillMaxWidth().background(EtaTheme.colors.textSecondary.copy(alpha = 0.25f)))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            days.forEach { (day, _) ->
                Text(if (day == today) stringResource(R.string.usage_today_short) else day.dayOfWeek.getDisplayName(TextStyle.NARROW, locale),
                    Modifier.weight(1f), style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary,
                    maxLines = 1, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun ModelRow(model: String, totals: UsageTotals) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(model, style = EtaTheme.type.rowTitle, color = EtaTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(stringResource(R.string.usage_runs, totals.runs),
                    totals.cacheHitRate?.let { stringResource(R.string.usage_cache_hit_value, (it * 100).roundToInt()) }).joinToString(" · "),
                style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary,
            )
        }
        Text(formatTokens(totals.total), style = EtaTheme.type.headline, color = EtaTheme.colors.textPrimary)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LimitDialog(current: Long, onPick: (Long) -> Unit, onDismiss: () -> Unit) {
    EtaSheet(show = true, title = stringResource(R.string.usage_limit_title), summary = stringResource(R.string.usage_limit_message),
        onDismissRequest = onDismiss, closeText = stringResource(R.string.action_cancel), scrollContent = true) {
        // 单选：打勾行（23 号第 5.4 节），点一行即选中并关闭。
        Column(Modifier.fillMaxWidth()) {
            LIMIT_CHOICES.forEach { value ->
                EtaCheckmarkRow(
                    title = if (value == 0L) stringResource(R.string.usage_limit_off) else formatTokens(value),
                    selected = value == current, onClick = { onPick(value) })
            }
        }
    }
}
