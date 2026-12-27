package io.github.mangi.eta.ui.screens.settings

import io.github.mangi.eta.ui.screens.subagent.SubagentModelPickerContent
import io.github.mangi.eta.ui.components.labelRes
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.ConversationTitleSettings
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.model.enabledModel
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.model.AgentModelPickerProjector
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.components.EtaSwitchPreference
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference

@Composable
internal fun ConversationTitleSettingsScreen(
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val providers by remember { ProviderRepository.providersFlow() }.collectAsState(initial = emptyList())
    val primaryProviderId by remember { RuntimeConfigRepository.selectedProviderIdFlow() }.collectAsState(initial = null)
    val primaryModelId by remember { RuntimeConfigRepository.selectedModelIdFlow() }.collectAsState(initial = null)
    val titleSettings by remember { RuntimeConfigRepository.conversationTitleSettingsFlow() }
        .collectAsState(initial = ConversationTitleSettings())

    LaunchedEffect(Unit) {
        RuntimeConfigRepository.ensureDefaults(EtaApp.serviceInstance)
    }

    val pickerState = remember(providers, primaryProviderId, primaryModelId) {
        AgentModelPickerProjector.project(providers, primaryProviderId, primaryModelId)
    }
    val resolvedCustom = remember(providers, titleSettings.modelId) {
        titleSettings.modelId?.takeIf { it.isNotBlank() }?.let { id ->
            providers.enabledModel(id)
        }
    }
    val primaryModelName = pickerState.selectedModel?.displayName
    val followTitle = stringResource(R.string.conversation_title_settings_follow_conversation)
    val followSubtitle = primaryModelName?.let {
        stringResource(R.string.conversation_title_settings_follow_conversation_with_name, it)
    } ?: stringResource(R.string.conversation_title_settings_follow_conversation_hint)
    val modelSummary = when {
        resolvedCustom != null -> "${resolvedCustom.provider.name} / ${resolvedCustom.model.displayName}"
        !primaryModelName.isNullOrBlank() ->
            stringResource(R.string.conversation_title_settings_follow_conversation_with_name, primaryModelName)
        else -> followTitle
    }

    val effectiveCapabilities = remember(providers, resolvedCustom, primaryModelId) {
        val target = resolvedCustom ?: providers.enabledModel(primaryModelId)
        target?.let { (provider, model) ->
            RuntimeConfigRepository.reasoningCapabilities(provider, model)
        }
    }
    val effortOptions = remember(effectiveCapabilities) {
        val efforts = effectiveCapabilities?.selectableEfforts.orEmpty()
        listOf<ReasoningEffort?>(null) + efforts
    }
    val autoMinimalLabel = stringResource(R.string.conversation_title_settings_reasoning_auto_minimal)
    val providerDefaultLabel = stringResource(R.string.conversation_title_settings_reasoning_provider_default)
    val effortLabels = effortOptions.map { effort ->
        when (effort) {
            null -> autoMinimalLabel
            ReasoningEffort.DEFAULT -> providerDefaultLabel
            else -> stringResource(effort.labelRes())
        }
    }
    val selectedEffortIndex = remember(effortOptions, titleSettings.reasoningEffort) {
        val current = titleSettings.resolvedReasoningEffort
        effortOptions.indexOf(current).takeIf { it >= 0 } ?: 0
    }

    var showModelSheet by remember { mutableStateOf(false) }

    val onToggleEnabled: (Boolean) -> Unit = { checked ->
        scope.launch {
            RuntimeConfigRepository.setConversationTitleSettings(
                titleSettings.copy(enabled = checked),
            )
        }
    }
    val onSelectModel: (String?) -> Unit = { modelId ->
        showModelSheet = false
        val nextTarget = modelId?.let { providers.enabledModel(it) } ?: providers.enabledModel(primaryModelId)
        val nextCapabilities = nextTarget?.let { (provider, model) ->
            RuntimeConfigRepository.reasoningCapabilities(provider, model)
        }
        val currentEffort = titleSettings.resolvedReasoningEffort
        val keepEffort = currentEffort != null &&
            nextCapabilities?.selectableEfforts?.contains(currentEffort) == true
        scope.launch {
            RuntimeConfigRepository.setConversationTitleSettings(
                titleSettings.copy(
                    modelId = modelId,
                    reasoningEffort = if (keepEffort) currentEffort.wireValue else null,
                ),
            )
        }
    }
    val onEffortChange: (Int) -> Unit = { index ->
        val chosen = effortOptions.getOrNull(index)
        scope.launch {
            RuntimeConfigRepository.setConversationTitleSettings(
                titleSettings.copy(reasoningEffort = chosen?.wireValue),
            )
        }
    }

    val pageTitle = stringResource(R.string.conversation_title_settings_title)
    val groupTitle = stringResource(R.string.conversation_title_settings_group)
    val enabledTitle = stringResource(R.string.conversation_title_settings_enabled)
    val modelTitle = stringResource(R.string.conversation_title_settings_model)
    val effortTitle = stringResource(R.string.conversation_title_settings_reasoning_effort)
    val unsupportedSummary = stringResource(R.string.conversation_title_settings_reasoning_unsupported)
    val noteText = stringResource(R.string.conversation_title_settings_note)

    MiuixScaffoldPage(
        title = pageTitle,
        onBack = onBack,
        overlay = {
            EtaSheet(
                show = showModelSheet,
                title = modelTitle,
                onDismissRequest = { showModelSheet = false },
                insideMargin = DpSize(0.dp, 0.dp),
            ) {
                SubagentModelPickerContent(
                    pickerState = pickerState,
                    selectedSecondaryModelId = resolvedCustom?.model?.id,
                    primaryModelName = primaryModelName,
                    inheritLabel = followTitle,
                    onSelectModel = onSelectModel,
                )
            }
        },
    ) {
        item(key = "title_settings_group") {
            EtaPreferenceGroupTitle(groupTitle)
            EtaPreferenceGroup {
                EtaSwitchPreference(
                    title = enabledTitle,
                    checked = titleSettings.enabled,
                    onCheckedChange = onToggleEnabled,
                )
                EtaPreferenceDivider(hasLeading = false)
                EtaArrowPreference(
                    title = modelTitle,
                    summary = modelSummary,
                    enabled = titleSettings.enabled,
                    onClick = { showModelSheet = true },
                )
                EtaPreferenceDivider(hasLeading = false)
                if (effortOptions.size > 1) {
                    OverlayDropdownPreference(
                        title = effortTitle,
                        items = effortLabels,
                        selectedIndex = selectedEffortIndex,
                        enabled = titleSettings.enabled,
                        onSelectedIndexChange = onEffortChange,
                    )
                } else {
                    BasicComponent(title = effortTitle, summary = unsupportedSummary, enabled = false)
                }
            }
            Text(
                text = noteText,
                style = EtaTheme.type.caption,
                color = EtaTheme.colors.textTertiary,
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
            )
        }
    }
}
