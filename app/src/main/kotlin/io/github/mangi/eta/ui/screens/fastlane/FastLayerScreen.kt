package io.github.mangi.eta.ui.screens.fastlane

import android.text.format.Formatter
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.FiberManualRecord
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.fastlane.FastStepStore
import io.github.mangi.eta.agent.runtime.RuntimeDiagnostics
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaListGroup
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.EtaSwitchPreference
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.coui.EtaCouiDialog
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text

/**
 * 22 号方案「快手层（实验）」：这一版有两样——最近的运行里能交给快手层的轮占了多少模型时间，
 * 以及「记录操作步骤」（默认关、只存在本机，给下一版的本地模型回放用）。
 */
@Composable
internal fun FastLayerScreen(
    onBack: () -> Unit,
    totals: (() -> RuntimeDiagnostics.FastTotals?)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appearance = LocalAppearanceSettings.current
    val version by FastStepStore.changes.collectAsState()
    val usage by produceState(FastStepStore.Usage(0, 0), version) {
        value = withContext(Dispatchers.IO) { FastStepStore.usage() }
    }
    val recent by produceState<RuntimeDiagnostics.FastTotals?>(null) {
        value = withContext(Dispatchers.IO) { totals?.invoke() ?: RuntimeDiagnostics.fastTotals(context) }
    }
    var confirmClear by remember { mutableStateOf(false) }

    MiuixScaffoldPage(title = stringResource(R.string.fast_layer_title), onBack = onBack) {
        item(key = "intro") {
            Text(stringResource(R.string.fast_layer_intro), Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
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
        item(key = "record") {
            EtaListGroup(title = stringResource(R.string.fast_layer_record_group)) {
                EtaSwitchPreference(
                    title = stringResource(R.string.fast_layer_record_title),
                    summary = stringResource(R.string.fast_layer_record_summary),
                    checked = appearance.fastStepRecording,
                    startAction = { EtaPreferenceIcon(Icons.Outlined.FiberManualRecord, tint = EtaPreferenceColors.Indigo) },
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
                    startAction = { EtaPreferenceIcon(Icons.Outlined.DeleteSweep, tint = EtaPreferenceColors.Pink) },
                    onClick = { confirmClear = true },
                )
            }
        }
    }

    EtaCouiDialog(show = confirmClear, title = stringResource(R.string.fast_layer_clear_title), message = null,
        onDismissRequest = { confirmClear = false }, closeText = stringResource(R.string.action_cancel)) {
        MiuixDialogActions(confirmText = stringResource(R.string.fast_layer_clear_confirm), destructive = true,
            onCancel = { confirmClear = false },
            onConfirm = { confirmClear = false; scope.launch(Dispatchers.IO) { FastStepStore.clear() } })
    }
}

/** 秒数取整，不到 1 秒按 1 秒算（有就不显示成 0）。 */
private fun seconds(ms: Long): Int = if (ms <= 0) 0 else ((ms + 500) / 1000).toInt().coerceAtLeast(1)
