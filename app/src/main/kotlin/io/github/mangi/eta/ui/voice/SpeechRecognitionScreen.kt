package io.github.mangi.eta.ui.voice

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.speech.SpeechRecognizer
import io.github.mangi.eta.ui.components.EtaSymbols

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.mangi.eta.agent.voice.SystemSpeechProbe
import io.github.mangi.eta.ui.components.EtaToastCenter
import io.github.mangi.eta.ui.components.EtaWindowDialog
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.voice.SystemSpeechRecognizer
import io.github.mangi.eta.agent.voice.validateSpeechSettings
import io.github.mangi.eta.data.model.AsrProvider
import io.github.mangi.eta.data.model.SpeechSettings
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaOverlayDropdownPreference
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.EtaSwitchPreference
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.StatusError
import io.github.mangi.eta.data.provider.SpeechModelCatalog
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun SpeechRecognitionScreen(onBack: () -> Unit, onOpenOss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { SpeechSettingsStore(context, scope) }
    SpeechLifecycle { store.stop() }
    val settings = store.settings
    val capabilities = SpeechModelCatalog.asrCapabilities(settings.asr)

    MiuixScaffoldPage(
        title = stringResource(R.string.speech_recognition_title),
        onBack = onBack,
        modifier = Modifier.imePadding(),
    ) {
        if (!store.loaded) {
            item(key = "loading") { SpeechLoadingState(store.message, onBack) }
            return@MiuixScaffoldPage
        }
        item(key = "recognition_enabled") {
            EtaPreferenceGroup {
                EtaSwitchPreference(
                    title = stringResource(R.string.speech_recognition_enabled),
                    summary = stringResource(R.string.speech_recognition_enabled_summary),
                    checked = settings.recognitionEnabled,
                    onCheckedChange = { store.edit(settings.copy(recognitionEnabled = it)) },
                )
            }
        }
        if (settings.recognitionEnabled) {
            item(key = "service_title") {
                EtaPreferenceGroupTitle(stringResource(R.string.speech_group_service))
            }
            item(key = "service") {
                Column {
                    EtaPreferenceGroup {
                        EtaOverlayDropdownPreference(
                            title = stringResource(R.string.speech_service_and_model),
                            items = AsrProvider.entries.map { it.label() },
                            selectedIndex = settings.asr.ordinal,
                            onSelectedIndexChange = { index ->
                                AsrProvider.entries.getOrNull(index)?.let { store.edit(settings.copy(asr = it)) }
                            },
                        )
                        SpeechAsrModelRow(store)
                    }
                    SpeechNote(
                        stringResource(
                            when (settings.asr) {
                                AsrProvider.BOUND -> R.string.speech_bound_hint
                                AsrProvider.SYSTEM -> R.string.speech_asr_note_system
                                AsrProvider.QWEN_REALTIME, AsrProvider.DOUBAO -> R.string.speech_asr_note_streaming
                                AsrProvider.QWEN_FLASH -> R.string.speech_asr_note_flash
                                AsrProvider.QWEN_FILE -> R.string.speech_asr_note_file
                                AsrProvider.MIMO -> R.string.speech_asr_note_mimo
                                AsrProvider.DEEPSEEK -> R.string.speech_asr_note_deepseek
                                AsrProvider.OPENAI_COMPATIBLE -> R.string.speech_asr_note_openai
                            },
                        ),
                    )
                }
            }
            if (settings.asr == AsrProvider.SYSTEM) {
                item(key = "system_service") {
                    SystemRecognizerSection(settings.systemRecognizer) { store.edit(settings.copy(systemRecognizer = it)) }
                }
            }
            if (settings.asr != AsrProvider.SYSTEM) {
                item(key = "connection") {
                    SpeechConnectionSection(store, synthesis = false)
                }
            }
            if (capabilities.supportsQwenLanguage) {
                item(key = "language") {
                    EtaPreferenceGroup {
                        SpeechFieldColumn {
                            SpeechField(
                                label = stringResource(R.string.speech_language_hint),
                                value = settings.language,
                                onChange = { store.edit(settings.copy(language = it.trim())) },
                            )
                        }
                    }
                }
            }
            if (capabilities.supportsOpenAiLanguage) {
                item(key = "openai_language") {
                    EtaPreferenceGroup {
                        SpeechFieldColumn {
                            SpeechField(
                                label = stringResource(R.string.speech_language_hint),
                                value = settings.openaiAsr.language,
                                onChange = {
                                    store.edit(settings.copy(openaiAsr = settings.openaiAsr.copy(language = it.trim())))
                                },
                            )
                        }
                    }
                }
            }
            item(key = "result_title") {
                EtaPreferenceGroupTitle(stringResource(R.string.speech_group_result))
            }
            item(key = "result") {
                SpeechResultSection(store, streaming = capabilities.streaming)
            }
            if (capabilities.requiresOss) {
                item(key = "oss") {
                    EtaPreferenceGroup {
                        EtaArrowPreference(
                            title = stringResource(R.string.speech_oss_title),
                            summary = settings.oss.bucket.ifBlank { stringResource(R.string.speech_oss_configure) },
                            startAction = {
                                EtaPreferenceIcon(icon = EtaSymbols.CloudUpload, tint = EtaPreferenceColors.Blue)
                            },
                            onClick = onOpenOss,
                        )
                    }
                }
            }
            item(key = "test") {
                SpeechRecognitionTestSection(store)
            }
        } else {
            item(key = "recognition_disabled_note") {
                SpeechNote(stringResource(R.string.speech_recognition_disabled_note))
            }
        }
        item(key = "save") {
            SpeechSaveBlock(store) {
                store.validateBinding(synthesis = false)
                validateSpeechSettings(
                    store.settings,
                    store.credentials,
                    synthesis = false,
                    hasProviderDeepSeekKey = store.hasProviderDeepSeekKey,
                )
            }
        }
    }
}

/** 短音频与文件转写只在录音结束后识别，没有停顿判定，因此只对流式与系统识别提供自动发送。 */
@Composable
private fun SpeechResultSection(store: SpeechSettingsStore, streaming: Boolean) {
    val settings = store.settings
    val options = SpeechSettings.AUTO_SEND_SILENCE_OPTIONS
    Column {
        EtaPreferenceGroup {
            if (streaming) {
                EtaOverlayDropdownPreference(
                    title = stringResource(R.string.speech_auto_send_title),
                    items = options.map { millis ->
                        if (millis == 0) {
                            stringResource(R.string.speech_auto_send_off)
                        } else {
                            stringResource(R.string.speech_auto_send_seconds, (millis / 1_000f).toString().removeSuffix(".0"))
                        }
                    },
                    selectedIndex = options.indexOf(settings.autoSendSilenceMs)
                        .takeIf { it >= 0 }
                        ?: options.indexOf(SpeechSettings.DEFAULT_AUTO_SEND_SILENCE_MS),
                    onSelectedIndexChange = { index ->
                        options.getOrNull(index)?.let { store.edit(settings.copy(autoSendSilenceMs = it)) }
                    },
                )
            }
            EtaSwitchPreference(
                title = stringResource(R.string.speech_refine_title),
                summary = stringResource(R.string.speech_refine_summary),
                checked = settings.refineTranscript,
                onCheckedChange = { store.edit(settings.copy(refineTranscript = it)) },
            )
        }
        if (streaming) SpeechNote(stringResource(R.string.speech_auto_send_note))
    }
}

/** 使用当前草稿调用正式识别链路；进行中点击行完成，右侧可取消。 */
@Composable
private fun SpeechRecognitionTestSection(store: SpeechSettingsStore) {
    val state by store.recognition.state.collectAsState()
    val request = rememberSpeechPermission { store.recognition.start(store.settings, store.credentials) }
    val missingBinding = store.settings.asr == AsrProvider.BOUND &&
        store.boundInputs.none { it.binding == store.settings.asrBinding }
    val summary = state.error
        ?: if (missingBinding) stringResource(R.string.speech_bound_unavailable) else null
        ?: state.preview.take(200).ifBlank { state.progress }.ifBlank { null }

    Column {
        EtaPreferenceGroupTitle(stringResource(R.string.speech_test_recognition))
        EtaPreferenceGroup {
            EtaPreference(
                title = stringResource(
                    if (state.active) R.string.speech_test_finish else R.string.speech_test_recognition,
                ),
                summary = summary,
                summaryColor = BasicComponentDefaults.summaryColor(
                    color = if (state.error != null) StatusError else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                ),
                enabled = !store.saving && (state.active || !missingBinding),
                onClick = { if (state.active) store.recognition.finish() else request() },
                endActions = {
                    if (state.active) {
                        EtaButton(
                            text = stringResource(R.string.action_cancel),
                            onClick = { store.recognition.cancel() },
                            minWidth = 0.dp,
                            minHeight = 34.dp,
                            cornerRadius = 17.dp,
                            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        )
                    } else if (state.downloadAvailable) {
                        EtaButton(
                            text = stringResource(R.string.voice_download_model),
                            onClick = { store.recognition.downloadModel() },
                            minWidth = 0.dp,
                            minHeight = 34.dp,
                            cornerRadius = 17.dp,
                            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                },
            )
        }
        SpeechNote(stringResource(R.string.speech_test_note))
    }
}

/** 系统识别：列出手机上对外开放的识别服务，可以指定一个；连不上时会自动换下一个。 */
@Composable
private fun SystemRecognizerSection(selected: String, onSelect: (String) -> Unit) {
    val context = LocalContext.current
    val candidates = remember { runCatching { SystemSpeechRecognizer.candidates(context) }.getOrDefault(emptyList()) }
    val onDevice = remember {
        Build.VERSION.SDK_INT >= 33 && runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
    }
    val dialog = remember { SystemSpeechRecognizer.dialogAvailable(context) }
    val automatic = SystemSpeechRecognizer.orderSources(candidates, null).firstOrNull()
        ?.let { first -> candidates.first { it.component == first }.label }
        ?: if (onDevice) stringResource(R.string.speech_system_on_device) else null
    val autoLabel = automatic?.let { stringResource(R.string.speech_system_auto_with, it) }
        ?: stringResource(R.string.speech_system_auto)
    val scope = rememberCoroutineScope()
    var probing by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var report by remember { mutableStateOf<SystemSpeechProbe.Report?>(null) }
    val startProbe = rememberSpeechPermission {
        if (probing != null) return@rememberSpeechPermission
        probing = 0 to 0
        scope.launch {
            try {
                report = SystemSpeechProbe.run(context) { index, total -> probing = index to total }
            } finally {
                probing = null
            }
        }
    }
    Column {
        EtaPreferenceGroup {
            EtaOverlayDropdownPreference(
                title = stringResource(R.string.speech_system_service),
                items = listOf(autoLabel) + candidates.map { it.label },
                selectedIndex = candidates.indexOfFirst { it.key == selected } + 1,
                onSelectedIndexChange = { index -> onSelect(if (index <= 0) "" else candidates[index - 1].key) },
            )
            EtaArrowPreference(
                title = stringResource(R.string.speech_probe_title),
                summary = probing?.let { (index, total) ->
                    if (total > 0) stringResource(R.string.speech_probe_running, index, total) else stringResource(R.string.speech_probe_starting)
                } ?: stringResource(R.string.speech_probe_summary),
                enabled = probing == null,
                onClick = startProbe,
            )
        }
        SystemSpeechProbeDialog(report, selected, onSelect = onSelect, onDismiss = { report = null })
        SpeechNote(
            when {
                candidates.isNotEmpty() -> pluralStringResource(
                    R.plurals.speech_system_found, candidates.size, candidates.size,
                    candidates.joinToString(stringResource(R.string.speech_list_separator)) { it.label },
                )
                onDevice -> stringResource(R.string.speech_system_only_on_device)
                dialog -> stringResource(R.string.speech_system_none_dialog)
                else -> stringResource(R.string.speech_system_none)
            },
        )
    }
}

/** 检测结果：每个服务一行，能用的点一下就固定用它；结果可以复制出来发给开发者。 */
@Composable
internal fun SystemSpeechProbeDialog(
    report: SystemSpeechProbe.Report?,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val copied = stringResource(R.string.speech_probe_copied)
    io.github.mangi.eta.ui.components.EtaSheet(show = report != null, title = stringResource(R.string.speech_probe_result_title), onDismissRequest = onDismiss) {
        val current = report ?: return@EtaSheet
        Column(Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!current.micGranted) Text(stringResource(R.string.speech_probe_no_mic), style = EtaTheme.type.footnote, color = EtaTheme.colors.dangerText)
            if (current.results.isEmpty()) {
                Text(stringResource(R.string.speech_probe_none), style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary)
            }
            current.results.forEach { result ->
                val usable = result.outcome == SystemSpeechProbe.Outcome.Ready
                val pinned = result.key != null && result.key == selected
                Column(
                    Modifier.fillMaxWidth()
                        .then(if (usable && result.key != null && !pinned) Modifier.clickable {
                            onSelect(result.key)
                            EtaToastCenter.show(context, resources.getString(R.string.speech_probe_pinned, result.label))
                            onDismiss()
                        } else Modifier)
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        if (result.label == SystemSpeechProbe.ON_DEVICE) stringResource(R.string.speech_system_on_device) else result.label,
                        style = EtaTheme.type.rowTitle, color = EtaTheme.colors.textPrimary,
                    )
                    Text(
                        probeOutcomeText(result) + if (pinned) " · " + stringResource(R.string.speech_probe_in_use) else "",
                        style = EtaTheme.type.footnote,
                        color = if (usable) EtaTheme.colors.successText else EtaTheme.colors.textSecondary,
                    )
                }
            }
            Text(
                stringResource(when {
                    current.results.any { it.outcome == SystemSpeechProbe.Outcome.Ready && it.key != null } -> R.string.speech_probe_hint_pick
                    current.results.any { it.outcome == SystemSpeechProbe.Outcome.Ready } -> R.string.speech_probe_hint_on_device
                    current.dialogApps.isNotEmpty() -> R.string.speech_probe_hint_dialog
                    else -> R.string.speech_probe_hint_none
                }),
                style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary,
            )
            Text(current.device, style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary)
            MiuixDialogActions(
                confirmText = stringResource(R.string.speech_probe_copy),
                cancelText = stringResource(R.string.action_close),
                onCancel = onDismiss,
                onConfirm = {
                    context.getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText("speech-probe", current.text()))
                    EtaToastCenter.show(context, copied)
                },
            )
        }
    }
}

@Composable
private fun probeOutcomeText(result: SystemSpeechProbe.Result): String = when (result.outcome) {
    SystemSpeechProbe.Outcome.Ready -> stringResource(R.string.speech_probe_ready)
    SystemSpeechProbe.Outcome.Refused -> stringResource(R.string.speech_probe_refused)
    SystemSpeechProbe.Outcome.Busy -> stringResource(R.string.speech_probe_busy)
    SystemSpeechProbe.Outcome.Language -> stringResource(R.string.speech_probe_language)
    SystemSpeechProbe.Outcome.Network -> stringResource(R.string.speech_probe_network)
    SystemSpeechProbe.Outcome.Audio -> stringResource(R.string.speech_probe_audio)
    SystemSpeechProbe.Outcome.Failed -> result.code?.let { stringResource(R.string.speech_probe_failed_code, it) } ?: stringResource(R.string.speech_probe_failed)
    SystemSpeechProbe.Outcome.Silent -> stringResource(R.string.speech_probe_silent)
}
