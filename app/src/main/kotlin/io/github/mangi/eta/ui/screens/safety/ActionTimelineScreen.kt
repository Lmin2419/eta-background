package io.github.mangi.eta.ui.screens.safety

import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaSymbols

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.safety.ActionTimeline
import io.github.mangi.eta.agent.safety.TimelineEntry
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaListGroup
import io.github.mangi.eta.agent.operate.ReviewArchive
import io.github.mangi.eta.ui.components.EtaSwitchPreference
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.coui.EtaCouiDialog
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 一条记录用一句话说出来（「打开「微信」」「点了「发送」」「输入了 12 个字」）。 */
@Composable
internal fun timelineAction(entry: TimelineEntry): String = when (entry.tool) {
    "launch_app" -> stringResource(R.string.timeline_launch, entry.detail)
    "open_uri" -> stringResource(R.string.timeline_open_uri, entry.detail)
    "tap", "tap_element" -> if (entry.detail.isBlank()) stringResource(R.string.timeline_tap_blank)
        else stringResource(R.string.timeline_tap, entry.detail)
    "long_press", "long_press_element" -> if (entry.detail.isBlank()) stringResource(R.string.timeline_long_press_blank)
        else stringResource(R.string.timeline_long_press, entry.detail)
    "type_text" -> stringResource(R.string.timeline_type, entry.detail.toIntOrNull() ?: 0)
    "press_key" -> stringResource(R.string.timeline_key, entry.detail)
    else -> stringResource(R.string.timeline_swipe)
}

private fun appLabel(context: Context, pkg: String?): String? {
    if (pkg.isNullOrBlank()) return null
    return runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)
}

/** 17.2「AI 操作记录」：只存在这台手机上，不含输入的文字和截图；按天分组，新的在前；可以全部清除。 */
@Composable
internal fun ActionTimelineScreen(onBack: () -> Unit, entries: (() -> List<TimelineEntry>)? = null) {
    val context = LocalContext.current
    val version by ActionTimeline.changes.collectAsState()
    val items by produceState(emptyList<TimelineEntry>(), version) {
        value = withContext(Dispatchers.IO) { entries?.invoke() ?: ActionTimeline.recent() }
    }
    val labels by produceState(emptyMap<String, String>(), items) {
        value = withContext(Dispatchers.IO) {
            items.mapNotNull { it.packageName }.distinct().associateWith { appLabel(context, it) ?: it }
        }
    }
    var extra by remember { mutableStateOf(ReviewArchive.enhanced) }
    var confirmClear by remember { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val dayFormat = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd") }
    val timeFormat = remember { DateTimeFormatter.ofPattern("HH:mm") }
    val byDay = items.groupBy { Instant.ofEpochMilli(it.atMs).atZone(zone).toLocalDate() }

    MiuixScaffoldPage(title = stringResource(R.string.timeline_title), onBack = onBack) {
        item(key = "review-setting") {
            EtaListGroup {
                EtaSwitchPreference(stringResource(R.string.review_keep), extra, {
                    extra = it
                    ReviewArchive.enhanced = it
                }, summary = stringResource(R.string.review_limits))
            }
        }
        item(key = "intro") {
            Text(stringResource(R.string.timeline_intro, ActionTimeline.MAX), Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
                style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        }
        if (items.isEmpty()) item(key = "empty") { ListEmptyState(stringResource(R.string.timeline_empty), icon = EtaSymbols.History,
                    action = { EtaButton(stringResource(R.string.action_back), onBack) }) }
        byDay.forEach { (day, dayItems) ->
            item(key = "day-$day") {
                val title = when (day) {
                    today -> stringResource(R.string.timeline_today)
                    today.minusDays(1) -> stringResource(R.string.timeline_yesterday)
                    else -> day.format(dayFormat)
                }
                EtaListGroup(title = title) {
                    dayItems.forEach { entry ->
                        TimelineRow(entry, timeFormat.format(Instant.ofEpochMilli(entry.atMs).atZone(zone)),
                            entry.packageName?.let { labels[it] ?: it })
                    }
                }
            }
        }
        if (items.isNotEmpty()) item(key = "clear") {
            EtaListGroup {
                EtaArrowPreference(title = stringResource(R.string.timeline_clear),
                    startAction = { EtaPreferenceIcon(EtaSymbols.DeleteSweep, tint = EtaPreferenceColors.Pink) },
                    onClick = { confirmClear = true })
            }
        }
    }

    EtaCouiDialog(show = confirmClear, title = stringResource(R.string.timeline_clear_title), message = null,
        onDismissRequest = { confirmClear = false }, closeText = stringResource(R.string.action_cancel)) {
        MiuixDialogActions(confirmText = stringResource(R.string.timeline_clear_confirm), destructive = true,
            onCancel = { confirmClear = false },
            onConfirm = { confirmClear = false; ActionTimeline.clear() })
    }
}

@Composable
private fun TimelineRow(entry: TimelineEntry, time: String, app: String?) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(time, style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary, modifier = Modifier.padding(top = 2.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(timelineAction(entry), style = EtaTheme.type.rowTitle, color = EtaTheme.colors.textPrimary, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(app, if (entry.background) stringResource(R.string.timeline_background) else null)
            if (meta.isNotEmpty()) Text(meta.joinToString(" · "), style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val badge = when (entry.outcome) {
            TimelineEntry.Outcome.PROTECTED -> R.string.timeline_outcome_protected
            TimelineEntry.Outcome.CONFIRM -> R.string.timeline_outcome_confirm
            TimelineEntry.Outcome.FAILED -> R.string.timeline_outcome_failed
            TimelineEntry.Outcome.DONE -> null
        }
        if (badge != null) Text(stringResource(badge),
            Modifier.clip(RoundedCornerShape(50)).background(EtaTheme.colors.surfaceSunken).padding(horizontal = 8.dp, vertical = 3.dp),
            style = EtaTheme.type.caption,
            color = if (entry.outcome == TimelineEntry.Outcome.FAILED) EtaTheme.colors.dangerText else EtaTheme.colors.textSecondary)
    }
}
