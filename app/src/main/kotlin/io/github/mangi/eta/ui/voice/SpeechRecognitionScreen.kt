package io.github.mangi.eta.ui.voice

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun SpeechRecognitionScreen(onBack: () -> Unit, onOpenOss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { SpeechSettingsStore(context, scope) }
    SpeechLifecycle { store.stop() }
    val settings = store.settings

    MiuixScaffoldPage(
        title = stringResource(R.string.speech_recognition_title),
        onBack = onBack,
        modifier = Modifier.imePadding(),
    ) {
        if (!store.loaded) {
            item(key = "loading") { SpeechLoadingState(store.message) }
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
            if (settings.asr != AsrProvider.SYSTEM && settings.asr != AsrProvider.BOUND && settings.asr != AsrProvider.DOUBAO && settings.asr != AsrProvider.MIMO && settings.asr != AsrProvider.DEEPSEEK) {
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
            item(key = "result_title") {
                EtaPreferenceGroupTitle(stringResource(R.string.speech_group_result))
            }
            item(key = "result") {
                SpeechResultSection(store)
            }
            if (settings.asr == AsrProvider.QWEN_FILE) {
                item(key = "oss") {
                    EtaPreferenceGroup {
                        EtaArrowPreference(
                            title = stringResource(R.string.speech_oss_title),
                            summary = settings.oss.bucket.ifBlank { stringResource(R.string.speech_oss_configure) },
                            startAction = {
                                EtaPreferenceIcon(icon = Icons.Outlined.CloudUpload, tint = EtaPreferenceColors.Blue)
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
                validateSpeechSettings(store.settings, store.credentials, synthesis = false)
            }
        }
    }
}

/** 短音频与文件转写只在录音结束后识别，没有停顿判定，因此只对流式与系统识别提供自动发送。 */
@Composable
private fun SpeechResultSection(store: SpeechSettingsStore) {
    val settings = store.settings
    val streaming = settings.asr == AsrProvider.QWEN_REALTIME || settings.asr == AsrProvider.DOUBAO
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
        runCatching { android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
    }
    val dialog = remember { SystemSpeechRecognizer.dialogAvailable(context) }
    val automatic = SystemSpeechRecognizer.orderSources(candidates, null).firstOrNull()
        ?.let { first -> candidates.first { it.component == first }.label }
        ?: if (onDevice) stringResource(R.string.speech_system_on_device) else null
    val autoLabel = automatic?.let { stringResource(R.string.speech_system_auto_with, it) }
        ?: stringResource(R.string.speech_system_auto)
    Column {
        EtaPreferenceGroup {
            EtaOverlayDropdownPreference(
                title = stringResource(R.string.speech_system_service),
                items = listOf(autoLabel) + candidates.map { it.label },
                selectedIndex = candidates.indexOfFirst { it.key == selected } + 1,
                onSelectedIndexChange = { index -> onSelect(if (index <= 0) "" else candidates[index - 1].key) },
            )
        }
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
