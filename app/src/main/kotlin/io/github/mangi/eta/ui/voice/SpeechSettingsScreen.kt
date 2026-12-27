package io.github.mangi.eta.ui.voice

import io.github.mangi.eta.ui.components.EtaSymbols

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.core.content.edit
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import io.github.mangi.eta.agent.voice.VoiceConversation
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.TtsProvider
import io.github.mangi.eta.data.repository.SpeechSettingsRepository
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.EtaSwitchPreference
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.navigation.AppRoute
import kotlinx.coroutines.launch

/**
 * 语音设置总览：识别与播报各有独立子页面（预测性返回与滑动返回由 miuix-nav 提供），
 * 这里的开关直接读写持久化配置，不涉及凭据草稿。
 */
@Composable
internal fun SpeechSettingsScreen(onBack: () -> Unit, onNavigate: (AppRoute) -> Unit) {
    val scope = rememberCoroutineScope()
    val settings by remember { SpeechSettingsRepository.settingsFlow() }.collectAsState(initial = null)
    val current = settings
    val context = LocalContext.current
    val preferences = remember(context) { VoiceConversation.preferences(context) }
    var continuous by remember(preferences) { mutableStateOf(preferences.getBoolean(VoiceConversation.CONTINUOUS, true)) }

    MiuixScaffoldPage(
        title = stringResource(R.string.speech_settings_title),
        onBack = onBack,
    ) {
        if (current == null) {
            item(key = "loading") { SpeechLoadingState(null, onBack) }
            return@MiuixScaffoldPage
        }
        item(key = "service_title") {
            EtaPreferenceGroupTitle(stringResource(R.string.speech_group_service))
        }
        item(key = "service") {
            EtaPreferenceGroup {
                EtaArrowPreference(
                    title = stringResource(R.string.speech_recognition_title),
                    summary = if (current.recognitionEnabled) current.asr.label()
                        else stringResource(R.string.speech_recognition_disabled),
                    startAction = {
                        EtaPreferenceIcon(icon = EtaSymbols.Mic, tint = EtaPreferenceColors.Blue)
                    },
                    onClick = { onNavigate(AppRoute.SpeechRecognition) },
                )
            }
        }
        item(key = "synthesis_service") {
            EtaPreferenceGroup {
                EtaArrowPreference(
                    title = stringResource(R.string.speech_synthesis_title),
                    summary = current.tts.label(),
                    startAction = {
                        EtaPreferenceIcon(
                            icon = EtaSymbols.VolumeUp,
                            tint = EtaPreferenceColors.Orange,
                        )
                    },
                    onClick = { onNavigate(AppRoute.SpeechSynthesis) },
                )
            }
        }
        item(key = "assistant_title") {
            EtaPreferenceGroupTitle(stringResource(R.string.speech_group_assistant))
        }
        item(key = "assistant") {
            Column {
                EtaPreferenceGroup {
                    EtaSwitchPreference(
                        title = stringResource(R.string.speech_auto_speak),
                        summary = stringResource(R.string.speech_auto_speak_summary),
                        checked = current.autoSpeak,
                        enabled = current.tts != TtsProvider.NONE,
                        startAction = {
                            EtaPreferenceIcon(
                                icon = EtaSymbols.RecordVoiceOver,
                                tint = EtaPreferenceColors.Green,
                            )
                        },
                        onCheckedChange = { enabled ->
                            scope.launch {
                                SpeechSettingsRepository.save(current.copy(autoSpeak = enabled))
                            }
                        },
                    )
                    EtaSwitchPreference(
                        title = stringResource(R.string.voice_interruption_continuous),
                        summary = stringResource(R.string.voice_interruption_continuous_hint),
                        checked = continuous,
                        enabled = current.recognitionEnabled && current.autoSpeak && current.tts != TtsProvider.NONE,
                        onCheckedChange = { value ->
                            continuous = value
                            preferences.edit { putBoolean(VoiceConversation.CONTINUOUS, value) }
                        },
                    )
                }
                SpeechNote(stringResource(R.string.speech_overview_note))
            }
        }
    }
}
