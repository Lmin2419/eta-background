package io.github.mangi.eta.ui.voice

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaOverlayDropdownPreference
import io.github.mangi.eta.ui.components.EtaPreferenceGroup

@Composable
internal fun BoundSpeechSelector(store: SpeechSettingsStore, synthesis: Boolean) {
    val choices = if (synthesis) store.boundOutputs else store.boundInputs
    val selected = if (synthesis) store.settings.ttsBinding else store.settings.asrBinding
    val index = choices.indexOfFirst { it.binding == selected }
    val placeholder = stringResource(if (selected != null && index < 0) R.string.speech_bound_unavailable else R.string.speech_bound_choose)
    EtaPreferenceGroup {
        EtaOverlayDropdownPreference(
            title = stringResource(R.string.speech_bound_source),
            items = listOf(placeholder) + choices.map { it.label },
            selectedIndex = index + 1,
            enabled = choices.isNotEmpty(),
            onSelectedIndexChange = { position ->
                val binding = choices.getOrNull(position - 1)?.binding
                store.edit(if (synthesis) store.settings.copy(ttsBinding = binding) else store.settings.copy(asrBinding = binding))
            },
        )
    }
    if (choices.isEmpty()) SpeechNote(stringResource(R.string.speech_bound_empty))
    else if (synthesis) SpeechNote(stringResource(R.string.speech_bound_hint))
}
