package io.github.mangi.eta.ui.screens.fastlane

import io.github.mangi.eta.ui.components.EtaSymbols

import android.content.res.Resources
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.fastlane.FastReplay
import io.github.mangi.eta.agent.fastlane.FastReplayRunner
import io.github.mangi.eta.agent.fastlane.FastRouteStats
import io.github.mangi.eta.agent.fastlane.FastRouteText
import io.github.mangi.eta.agent.fastlane.FastStepStore
import io.github.mangi.eta.agent.fastlane.LearnedRoutes
import io.github.mangi.eta.agent.fastlane.LocalModels
import io.github.mangi.eta.agent.fastlane.LocalScorerNative
import io.github.mangi.eta.agent.runtime.RuntimeDiagnostics
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaIconButton
import io.github.mangi.eta.ui.components.EtaListGroup
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceGroupFooter
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.EtaSwitchPreference
import io.github.mangi.eta.ui.components.EtaToastCenter
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.coui.EtaCouiDialog
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import java.util.Locale

/**
 * 22 号方案「快手层（实验）」：按路线操作（1b、1c）、记住的路线（第 2 期）、能省多少（0a）、
 * 记录操作步骤（0a）、本地模型下载 / 导入与离线回放（0b，本地模型不接手真正的任务）。
 */
@Composable
internal fun FastLayerScreen(
    onBack: () -> Unit,
    totals: (() -> RuntimeDiagnostics.FastTotals?)? = null,
    nativeAvailable: Boolean = LocalScorerNative.available,
    modelStates: StateFlow<Map<String, LocalModels.State>> = LocalModels.states,
    replayState: StateFlow<FastReplayRunner.State> = FastReplayRunner.state,
    replayReport: StateFlow<FastReplay.Report?> = FastReplayRunner.report,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val appearance = LocalAppearanceSettings.current
    LaunchedEffect(Unit) { LocalModels.init(context); FastReplayRunner.init(context) }
    val version by FastStepStore.changes.collectAsState()
    val usage by produceState(FastStepStore.Usage(0, 0), version) {
        value = withContext(Dispatchers.IO) { FastStepStore.usage() }
    }
    val recent by produceState<RuntimeDiagnostics.FastTotals?>(null) {
        value = withContext(Dispatchers.IO) { totals?.invoke() ?: RuntimeDiagnostics.fastTotals(context) }
    }
    val routeVersion by FastRouteStats.changes.collectAsState()
    val routes by produceState(FastRouteStats.Totals(), routeVersion) {
        value = withContext(Dispatchers.IO) { FastRouteStats.totals() }
    }
    val learnedVersion by LearnedRoutes.changes.collectAsState()
    val learned by produceState(emptyList<LearnedRoutes.Entry>(), learnedVersion) {
        value = withContext(Dispatchers.IO) { LearnedRoutes.all() }
    }
    var showAllLearned by remember { mutableStateOf(false) }
    var confirmForget by remember { mutableStateOf(false) }
    fun appName(app: String): String = runCatching {
        context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(app, 0)).toString()
    }.getOrDefault(app)
    val states by modelStates.collectAsState()
    val replay by replayState.collectAsState()
    val report by replayReport.collectAsState()
    var confirmClear by remember { mutableStateOf(false) }
    var openModel by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf<String?>(null) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch(Dispatchers.IO) {
            val error = LocalModels.import(context, uri)
            withContext(Dispatchers.Main) {
                EtaToastCenter.show(context, if (error == null) resources.getString(R.string.fast_layer_import_done)
                    else resources.getString(R.string.fast_layer_model_failed, errorText(resources, error)))
            }
        }
    }
    // 想用的模型没就绪时，退到第一个就绪的。
    val chosen = (listOf(appearance.fastLayerModel) + LocalModels.catalog.map { it.id } + LocalModels.IMPORTED_ID)
        .distinct().firstOrNull { states[it] is LocalModels.State.Ready }
    fun title(id: String) = LocalModels.catalog.firstOrNull { it.id == id }?.title
        ?: resources.getString(R.string.fast_layer_model_imported)

    MiuixScaffoldPage(title = stringResource(R.string.fast_layer_title), onBack = onBack) {
        item(key = "intro") {
            Text(stringResource(R.string.fast_layer_intro), Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
                style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        }
        item(key = "stats") {
            EtaListGroup(title = stringResource(R.string.fast_layer_stats_title)) {
                val body = recent?.takeIf { it.modelMs > 0 }?.let { stats ->
                    pluralStringResource(R.plurals.fast_layer_stats_body, stats.runs, stats.runs,
                        seconds(stats.modelMs), stats.fastRounds, seconds(stats.fastModelMs), stats.percent)
                } ?: stringResource(R.string.fast_layer_stats_empty)
                Text(body, Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary)
            }
        }
        item(key = "route") {
            EtaListGroup(title = stringResource(R.string.fast_layer_route_group)) {
                EtaSwitchPreference(
                    title = stringResource(R.string.fast_layer_route_title),
                    summary = stringResource(R.string.fast_layer_route_summary),
                    checked = appearance.fastRouteLane,
                    startAction = { EtaPreferenceIcon(EtaSymbols.Route, tint = EtaPreferenceColors.Orange) },
                    onCheckedChange = { enabled -> scope.launch {
                        AppearanceSettingsRepository.update { it.copy(fastRouteLane = enabled) }
                    } },
                )
                EtaPreference(
                    title = stringResource(R.string.fast_layer_route_usage_title),
                    summary = if (routes.runs == 0) stringResource(R.string.fast_layer_route_usage_empty)
                        else listOfNotNull(
                            pluralStringResource(R.plurals.fast_layer_route_usage, routes.runs, routes.runs, routes.completed, routes.roundsSaved),
                            routes.topReason?.let { (reason, count) ->
                                stringResource(R.string.fast_layer_route_usage_reason, stringResource(routeReason(reason)), count)
                            },
                        ).joinToString("\n"),
                    startAction = { EtaPreferenceIcon(EtaSymbols.QueryStats, tint = EtaPreferenceColors.Green) },
                )
            }
        }
        item(key = "learned") {
            EtaListGroup(title = stringResource(R.string.fast_layer_learned_group)) {
                if (learned.isEmpty()) {
                    Text(stringResource(R.string.fast_layer_learned_empty), Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        style = EtaTheme.type.body, color = EtaTheme.colors.textSecondary)
                    return@EtaListGroup
                }
                learned.take(if (showAllLearned) learned.size else LEARNED_SHOWN).forEach { entry ->
                    EtaPreference(
                        title = entry.task,
                        summary = FastRouteText.chain(entry.steps, ::appName) + "\n" + listOfNotNull(
                            pluralStringResource(R.plurals.fast_layer_learned_times, entry.times, entry.times),
                            stringResource(R.string.fast_layer_learned_partial).takeIf { !entry.whole },
                        ).joinToString(" · "),
                        startAction = { EtaPreferenceIcon(EtaSymbols.Route, tint = EtaPreferenceColors.Orange) },
                        endActions = {
                            EtaIconButton(onClick = { scope.launch(Dispatchers.IO) { LearnedRoutes.remove(entry) } }) {
                                Icon(EtaSymbols.Delete, stringResource(R.string.action_delete), tint = EtaTheme.colors.textTertiary)
                            }
                        },
                    )
                }
                if (!showAllLearned && learned.size > LEARNED_SHOWN) EtaArrowPreference(
                    title = stringResource(R.string.fast_layer_learned_more, learned.size),
                    onClick = { showAllLearned = true },
                )
                EtaArrowPreference(
                    title = stringResource(R.string.fast_layer_learned_clear),
                    startAction = { EtaPreferenceIcon(EtaSymbols.DeleteSweep, tint = EtaPreferenceColors.Pink) },
                    onClick = { confirmForget = true },
                )
            }
            if (learned.isNotEmpty()) EtaPreferenceGroupFooter(stringResource(R.string.fast_layer_learned_footer))
        }
        item(key = "record") {
            EtaListGroup(title = stringResource(R.string.fast_layer_record_group)) {
                EtaSwitchPreference(
                    title = stringResource(R.string.fast_layer_record_title),
                    summary = stringResource(R.string.fast_layer_record_summary),
                    checked = appearance.fastStepRecording,
                    startAction = { EtaPreferenceIcon(EtaSymbols.FiberManualRecord, tint = EtaPreferenceColors.Indigo) },
                    onCheckedChange = { enabled -> scope.launch {
                        AppearanceSettingsRepository.update { it.copy(fastStepRecording = enabled) }
                    } },
                )
                val recorded = if (usage.steps == 0) stringResource(R.string.fast_layer_record_empty)
                    else pluralStringResource(R.plurals.fast_layer_record_usage, usage.steps, usage.steps,
                        Formatter.formatShortFileSize(context, usage.bytes))
                EtaArrowPreference(
                    title = stringResource(R.string.fast_layer_clear),
                    summary = recorded,
                    enabled = usage.steps > 0,
                    startAction = { EtaPreferenceIcon(EtaSymbols.DeleteSweep, tint = EtaPreferenceColors.Pink) },
                    onClick = { confirmClear = true },
                )
            }
        }
        item(key = "models") {
            EtaListGroup(title = stringResource(R.string.fast_layer_models_group)) {
                if (!nativeAvailable) {
                    Text(stringResource(R.string.fast_layer_models_unsupported), Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        style = EtaTheme.type.body, color = EtaTheme.colors.textSecondary)
                    return@EtaListGroup
                }
                val shown = LocalModels.catalog.map { it.id } +
                    listOf(LocalModels.IMPORTED_ID).filter { states[it] != null && states[it] != LocalModels.State.Missing }
                shown.forEach { id ->
                    val state = states[id] ?: LocalModels.State.Missing
                    val size = LocalModels.catalog.firstOrNull { it.id == id }?.bytes ?: 0L
                    EtaArrowPreference(
                        title = title(id),
                        summary = stateText(resources, context, state, size),
                        startAction = { EtaPreferenceIcon(EtaSymbols.Memory, tint = EtaPreferenceColors.Blue) },
                        endActions = {
                            if (state is LocalModels.State.Ready && chosen == id) {
                                Text(stringResource(R.string.fast_layer_model_in_use), style = EtaTheme.type.caption,
                                    color = EtaTheme.colors.accent)
                            }
                        },
                        onClick = { openModel = id },
                    )
                    if (state is LocalModels.State.Downloading && state.total > 0) {
                        LinearProgressIndicator(progress = { state.done.toFloat() / state.total },
                            modifier = Modifier.padding(start = 58.dp, end = 16.dp, bottom = 10.dp))
                    }
                }
                EtaArrowPreference(
                    title = stringResource(R.string.fast_layer_import),
                    summary = stringResource(R.string.fast_layer_import_summary),
                    startAction = { EtaPreferenceIcon(EtaSymbols.FileOpen, tint = EtaPreferenceColors.Teal) },
                    onClick = { importer.launch(arrayOf("application/octet-stream", "*/*")) },
                )
            }
        }
        item(key = "replay") {
            EtaListGroup(title = stringResource(R.string.fast_layer_replay_group)) {
                val running = replay is FastReplayRunner.State.Loading || replay is FastReplayRunner.State.Running
                val summary = when (val current = replay) {
                    FastReplayRunner.State.Loading -> stringResource(R.string.fast_layer_replay_loading)
                    is FastReplayRunner.State.Running -> stringResource(R.string.fast_layer_replay_running, current.done, current.total)
                    is FastReplayRunner.State.Failed -> stringResource(R.string.fast_layer_replay_failed, replayErrorText(resources, current.code))
                    FastReplayRunner.State.Idle -> when {
                        !nativeAvailable -> stringResource(R.string.fast_layer_models_unsupported)
                        chosen == null -> stringResource(R.string.fast_layer_replay_need_model)
                        usage.steps == 0 && appearance.fastStepRecording -> stringResource(R.string.fast_layer_replay_waiting_steps)
                        usage.steps == 0 -> stringResource(R.string.fast_layer_replay_need_steps)
                        else -> stringResource(R.string.fast_layer_replay_summary, FastReplayRunner.MAX_STEPS)
                    }
                }
                EtaArrowPreference(
                    title = stringResource(R.string.fast_layer_replay_run),
                    summary = summary,
                    enabled = running || (nativeAvailable && chosen != null && usage.steps > 0),
                    startAction = { EtaPreferenceIcon(EtaSymbols.PlayArrow, tint = EtaPreferenceColors.Green) },
                    onClick = {
                        if (running) FastReplayRunner.stop()
                        else chosen?.let { id -> LocalModels.file(id)?.let { file -> FastReplayRunner.start(file, title(id)) } }
                    },
                )
                (replay as? FastReplayRunner.State.Running)?.takeIf { it.total > 0 }?.let { run ->
                    LinearProgressIndicator(progress = { run.done.toFloat() / run.total },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                }
                report?.let { result ->
                    val lines = reportLines(resources, result)
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(stringResource(R.string.fast_layer_report_title), style = EtaTheme.type.caption,
                            color = EtaTheme.colors.textSecondary)
                        lines.forEach { line ->
                            Text(line, Modifier.padding(top = 4.dp), style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary)
                        }
                    }
                    EtaArrowPreference(
                        title = stringResource(R.string.fast_layer_report_copy),
                        startAction = { EtaPreferenceIcon(EtaSymbols.ContentCopy, tint = EtaPreferenceColors.Indigo) },
                        onClick = {
                            context.getSystemService(android.content.ClipboardManager::class.java)
                                ?.setPrimaryClip(android.content.ClipData.newPlainText("fast-layer-replay", lines.joinToString("\n")))
                            EtaToastCenter.show(context, resources.getString(R.string.fast_layer_report_copied))
                        },
                    )
                }
            }
        }
    }

    EtaCouiDialog(show = confirmClear, title = stringResource(R.string.fast_layer_clear_title), message = null,
        onDismissRequest = { confirmClear = false }, closeText = stringResource(R.string.action_cancel)) {
        MiuixDialogActions(confirmText = stringResource(R.string.fast_layer_clear_confirm), destructive = true,
            onCancel = { confirmClear = false },
            onConfirm = { confirmClear = false; scope.launch(Dispatchers.IO) { FastStepStore.clear() } })
    }

    EtaCouiDialog(show = confirmForget, title = stringResource(R.string.fast_layer_learned_clear_title), message = null,
        onDismissRequest = { confirmForget = false }, closeText = stringResource(R.string.action_cancel)) {
        MiuixDialogActions(confirmText = stringResource(R.string.fast_layer_learned_clear), destructive = true,
            onCancel = { confirmForget = false },
            onConfirm = { confirmForget = false; scope.launch(Dispatchers.IO) { LearnedRoutes.clear() } })
    }

    val dialogId = openModel
    val dialogState = dialogId?.let { states[it] } ?: LocalModels.State.Missing
    val dialogSize = LocalModels.catalog.firstOrNull { it.id == dialogId }?.bytes ?: 0L
    io.github.mangi.eta.ui.components.EtaSheet(
        show = dialogId != null,
        title = dialogId?.let(::title),
        summary = when (dialogState) {
            is LocalModels.State.Ready -> stringResource(R.string.fast_layer_model_ready_message,
                Formatter.formatShortFileSize(context, dialogState.bytes))
            is LocalModels.State.Downloading -> stringResource(R.string.fast_layer_model_running_message,
                Formatter.formatShortFileSize(context, dialogState.done), Formatter.formatShortFileSize(context, dialogState.total))
            is LocalModels.State.WaitingWifi -> stringResource(R.string.fast_layer_model_running_message,
                Formatter.formatShortFileSize(context, dialogState.done), Formatter.formatShortFileSize(context, dialogState.total))
            LocalModels.State.Verifying -> stringResource(R.string.fast_layer_model_verifying)
            else -> stringResource(R.string.fast_layer_model_download_message, Formatter.formatShortFileSize(context, dialogSize))
        },
        onDismissRequest = { openModel = null },
        closeText = stringResource(R.string.action_cancel), scrollContent = true
    ) {
        val id = dialogId ?: return@EtaSheet
        when (dialogState) {
            is LocalModels.State.Ready -> MiuixDialogActions(
                confirmText = stringResource(R.string.fast_layer_model_use),
                cancelText = stringResource(R.string.fast_layer_model_delete),
                onCancel = { openModel = null; confirmDelete = id },
                onConfirm = {
                    openModel = null
                    scope.launch { AppearanceSettingsRepository.update { it.copy(fastLayerModel = id) } }
                },
            )
            is LocalModels.State.Downloading, is LocalModels.State.WaitingWifi -> MiuixDialogActions(
                confirmText = stringResource(R.string.fast_layer_model_pause),
                onCancel = { openModel = null },
                onConfirm = { openModel = null; LocalModels.pause(id) },
            )
            LocalModels.State.Verifying -> Unit
            else -> if (id != LocalModels.IMPORTED_ID) MiuixDialogActions(
                confirmText = stringResource(if (dialogState is LocalModels.State.Missing) R.string.fast_layer_model_download
                    else R.string.fast_layer_model_resume),
                cancelText = if (dialogState is LocalModels.State.Missing) null else stringResource(R.string.fast_layer_model_delete),
                onCancel = {
                    openModel = null
                    if (dialogState !is LocalModels.State.Missing) confirmDelete = id
                },
                onConfirm = { openModel = null; LocalModels.download(context, id) },
            )
        }
    }

    EtaCouiDialog(show = confirmDelete != null, title = stringResource(R.string.fast_layer_model_delete_title), message = null,
        onDismissRequest = { confirmDelete = null }, closeText = stringResource(R.string.action_cancel)) {
        MiuixDialogActions(confirmText = stringResource(R.string.fast_layer_model_delete), destructive = true,
            onCancel = { confirmDelete = null },
            onConfirm = { confirmDelete?.let(LocalModels::delete); confirmDelete = null })
    }
}

/** 记住的路线先显示这么多条。 */
private const val LEARNED_SHOWN = 5

private fun routeReason(code: String): Int = when (code) {
    "NOT_FOUND" -> R.string.fast_layer_route_reason_not_found
    "AMBIGUOUS" -> R.string.fast_layer_route_reason_ambiguous
    "SENSITIVE" -> R.string.fast_layer_route_reason_sensitive
    "NO_INPUT" -> R.string.fast_layer_route_reason_no_input
    "NO_SWITCH" -> R.string.fast_layer_route_reason_no_switch
    "NOT_OPENED" -> R.string.fast_layer_route_reason_not_opened
    "NOT_SHOWN" -> R.string.fast_layer_route_reason_not_shown
    "NO_CHANGE" -> R.string.fast_layer_route_reason_no_change
    "NOT_APPLIED" -> R.string.fast_layer_route_reason_not_applied
    else -> R.string.fast_layer_route_reason_failed
}

private fun percentOf(done: Long, total: Long): Int = if (total <= 0) 0 else ((done * 100) / total).toInt().coerceIn(0, 100)

private fun stateText(resources: Resources, context: android.content.Context, state: LocalModels.State, size: Long): String = when (state) {
    LocalModels.State.Missing -> resources.getString(R.string.fast_layer_model_missing, Formatter.formatShortFileSize(context, size))
    is LocalModels.State.Downloading -> resources.getString(R.string.fast_layer_model_downloading, percentOf(state.done, state.total),
        Formatter.formatShortFileSize(context, state.done), Formatter.formatShortFileSize(context, state.total))
    is LocalModels.State.WaitingWifi -> resources.getString(R.string.fast_layer_model_waiting_wifi, percentOf(state.done, state.total))
    is LocalModels.State.Paused -> resources.getString(R.string.fast_layer_model_paused, percentOf(state.done, state.total))
    LocalModels.State.Verifying -> resources.getString(R.string.fast_layer_model_verifying)
    is LocalModels.State.Ready -> resources.getString(R.string.fast_layer_model_ready, Formatter.formatShortFileSize(context, state.bytes))
    is LocalModels.State.Failed -> resources.getString(R.string.fast_layer_model_failed, errorText(resources, state.code))
}

private fun errorText(resources: Resources, code: String): String = resources.getString(when (code) {
    "NETWORK" -> R.string.fast_layer_error_network
    "CHECKSUM" -> R.string.fast_layer_error_checksum
    "NO_SPACE" -> R.string.fast_layer_error_no_space
    "NOT_GGUF" -> R.string.fast_layer_error_not_gguf
    else -> R.string.fast_layer_error_io
})

private fun replayErrorText(resources: Resources, code: String): String = when (code) {
    "UNSUPPORTED_DEVICE" -> resources.getString(R.string.fast_layer_models_unsupported)
    "NO_STEPS" -> resources.getString(R.string.fast_layer_replay_need_steps)
    "NO_MODEL" -> resources.getString(R.string.fast_layer_replay_need_model)
    "LOAD_FAILED", "MODEL_LOAD_FAILED", "CONTEXT_INIT_FAILED" -> resources.getString(R.string.fast_layer_replay_error_load)
    else -> resources.getString(R.string.fast_layer_replay_error_other, code.take(40))
}

/** 回放结果按行写成人话；复制出去的也是这几行，只有数字。 */
internal fun reportLines(resources: Resources, report: FastReplay.Report): List<String> = buildList {
    add(resources.getQuantityString(R.plurals.fast_layer_report_head, report.steps, report.model, report.steps, report.covered))
    if (report.covered > 0) {
        add(resources.getString(R.string.fast_layer_report_latency, oneDecimal(report.medianMs), oneDecimal(report.p90Ms),
            report.medianPromptTokens))
        add(resources.getString(R.string.fast_layer_report_task_only, report.percent(report.agreedTaskOnly, report.covered)))
        add(resources.getString(R.string.fast_layer_report_with_intent, report.percent(report.agreedWithIntent, report.covered)))
        if (report.version >= 2) add(resources.getString(R.string.fast_layer_report_top3, report.percent(report.top3WithIntent, report.covered)))
        report.thresholds.forEach { threshold ->
            add(resources.getString(R.string.fast_layer_report_threshold, (threshold.confidence * 100).toInt(),
                report.percent(threshold.handled, report.covered), report.percent(threshold.agreed, threshold.handled)))
        }
        if (report.version >= 2) {
            add(resources.getString(R.string.fast_layer_report_match, report.percent(report.matchPicked, report.covered),
                report.percent(report.matchAgreed, report.matchPicked)))
            add(resources.getString(R.string.fast_layer_report_inputs, report.withIntentText, report.withPositions, report.covered))
        }
    }
    if (report.notCovered + report.notInTable > 0) {
        add(resources.getQuantityString(R.plurals.fast_layer_report_skipped, report.notCovered, report.notCovered, report.notInTable))
    }
}

private fun oneDecimal(ms: Int): String = String.format(Locale.ROOT, "%.1f", ms / 1000f)

/** 秒数取整，不到 1 秒按 1 秒算（有就不显示成 0）。 */
private fun seconds(ms: Long): Int = if (ms <= 0) 0 else ((ms + 500) / 1000).toInt().coerceAtLeast(1)
