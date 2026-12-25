package io.github.mangi.eta.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.CrashRecord
import io.github.mangi.eta.agent.runtime.LocalCrashLog
import io.github.mangi.eta.agent.runtime.StartupLog
import io.github.mangi.eta.agent.runtime.StartupRecord
import io.github.mangi.eta.ui.components.*
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import java.text.DateFormat
import java.util.Date

@Composable
internal fun LocalDiagnosticsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val log = remember(context) { LocalCrashLog(context.applicationContext) }
    val startupLog = remember(context) { StartupLog(context.applicationContext) }
    var records by remember { mutableStateOf<List<CrashRecord>?>(null) }
    var startups by remember { mutableStateOf<List<StartupRecord>>(emptyList()) }
    var failed by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(log, refresh) {
        failed = false
        withContext(Dispatchers.IO) { runCatching { log.records() } }
            .onSuccess { records = it }.onFailure { failed = true }
        startups = withContext(Dispatchers.IO) { runCatching { startupLog.records() }.getOrDefault(emptyList()) }
    }
    LocalDiagnosticsContent(records, failed, onBack, startups = startups, onRefresh = { refresh++ }, onClear = {
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { log.clear() } }
                .onSuccess { records = emptyList(); refresh++ }.onFailure { failed = true }
        }
    })
}

@Composable
internal fun LocalDiagnosticsContent(records: List<CrashRecord>?, failed: Boolean, onBack: () -> Unit,
                                    onRefresh: () -> Unit, onClear: () -> Unit,
                                    startups: List<StartupRecord> = emptyList()) {
    var confirm by remember { mutableStateOf(false) }
    var detail by remember(records) { mutableStateOf<CrashRecord?>(null) }
    val dateFormat = remember { DateFormat.getDateTimeInstance() }
    MiuixScaffoldPage(title = stringResource(R.string.local_crashes_title), onBack = onBack,
        onRefresh = onRefresh, overlay = {
            EtaWindowDialog(show = confirm, title = stringResource(R.string.local_crashes_clear),
                summary = stringResource(R.string.local_crashes_confirm), onDismissRequest = { confirm = false }) {
                MiuixDialogActions(confirmText = stringResource(R.string.local_crashes_clear),
                    onConfirm = { confirm = false; onClear() }, onCancel = { confirm = false }, destructive = true)
            }
        }) {
        item(key = "health") {
            val summary = when {
                failed -> stringResource(R.string.layout_unavailable)
                records == null -> stringResource(R.string.local_crashes_loading)
                records.isEmpty() -> stringResource(R.string.local_crashes_empty)
                else -> stringResource(R.string.layout_incidents, records.size)
            }
            val recent = startups.take(5).asReversed()
            DataHeadline(summary, recent.map { it.totalMs }, columns = true, note = recent.lastOrNull()?.let {
                stringResource(R.string.layout_recent_start, seconds(it.totalMs))
            })
        }
        item {
            EtaListGroup {
                ExportDiagnosticsPreference()
                EtaPreferenceDivider(hasLeading = false)
                // 开发用：看模拟器跑出来的引擎测试报告；原来放在权限页最下面，和权限没关系。
                io.github.mangi.eta.ui.screens.permissions.EngineSmokeReportPreference()
            }
            // 清除是破坏性操作：单独一组、红字、不带图标（苹果设置页「清除历史记录」的写法）。
            EtaListGroup {
                EtaPreference(title = stringResource(R.string.local_crashes_clear),
                    titleColor = top.yukonga.miuix.kmp.basic.BasicComponentColors(
                        color = io.github.mangi.eta.ui.theme.EtaTheme.colors.dangerText,
                        disabledColor = top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.disabledOnSurface),
                    enabled = failed || !records.isNullOrEmpty(), onClick = { confirm = true })
            }
        }
        item(key = "startups") { StartupTimes(startups, dateFormat) }
        if (failed) {
            item {
                EtaListGroup { EtaPreference(title = stringResource(R.string.local_crashes_unavailable), onClick = onRefresh) }
            }
        }
        // 同一毫秒、同一进程的两条记录也要有不同的 key（LazyColumn 的 key 重复会崩）。
        items(crashRecordKeys(records.orEmpty()), key = { it.first }) { (_, record) ->
            val kind = when (record.kind) {
                "anr" -> R.string.local_crashes_anr
                "native" -> R.string.local_crashes_native
                "low_memory" -> R.string.local_crashes_memory
                else -> R.string.local_crashes_java
            }
            EtaListGroup {
                EtaArrowPreference(title = stringResource(kind),
                    summary = dateFormat.format(Date(record.time)) + " · " + record.process,
                    onClick = { detail = if (detail == record) null else record })
                if (detail == record) {
                    // 31.2：崩在启动后几秒、哪个版本（老记录和系统导入的记录没有）。
                    val timing = if (record.uptimeMs >= 0 && record.versionCode > 0)
                        stringResource(R.string.local_crashes_uptime, seconds(record.uptimeMs), record.versionCode) else ""
                    val lines = listOf(timing, record.error).filter(String::isNotEmpty) + record.frames
                    Text(text = if (lines.isEmpty()) stringResource(R.string.local_crashes_system) else lines.joinToString("\n"),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary)
                }
            }
        }
    }
}

/** 31.2：最近几次启动的耗时（冷启动看中位数），只在本机。 */
@Composable
private fun StartupTimes(startups: List<StartupRecord>, dateFormat: DateFormat) {
    EtaListGroup(title = stringResource(R.string.startup_section_title)) {
        if (startups.isEmpty()) {
            EtaPreference(title = stringResource(R.string.startup_empty))
            return@EtaListGroup
        }
        StartupLog.coldMedian(startups)?.let { median ->
            EtaPreference(title = stringResource(R.string.startup_median, seconds(median)))
        }
        startups.take(5).forEach { record ->
            val title = if (record.kind == StartupRecord.COLD) stringResource(R.string.startup_cold, seconds(record.totalMs))
            else stringResource(R.string.startup_warm, seconds(record.totalMs))
            val parts = buildList {
                add(dateFormat.format(Date(record.time)))
                add(if (record.kind == StartupRecord.COLD) {
                    stringResource(R.string.startup_detail_cold, record.processMs.toInt(), record.activityMs.toInt(), record.frameMs.toInt())
                } else stringResource(R.string.startup_detail_warm, record.frameMs.toInt()))
                if (record.slowSteps.isNotEmpty()) add(stringResource(R.string.startup_slow_steps,
                    record.slowSteps.joinToString(", ") { (step, ms) -> "$step $ms ms" }))
            }
            EtaPreference(title = title, summary = parts.joinToString("\n"))
        }
    }
}

private fun seconds(ms: Long): String = String.format(java.util.Locale.getDefault(), "%.2f", ms / 1000.0)

/** 崩溃记录的稳定 key：时间、进程、种类，撞上了再加序号。 */
internal fun crashRecordKeys(records: List<io.github.mangi.eta.agent.runtime.CrashRecord>): List<Pair<String, io.github.mangi.eta.agent.runtime.CrashRecord>> {
    val seen = HashMap<String, Int>()
    return records.map { record ->
        val base = "${record.time}/${record.process}/${record.kind}"
        val n = seen.merge(base, 1, Int::plus)!!
        (if (n == 1) base else "$base#$n") to record
    }
}
