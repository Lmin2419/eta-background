package io.github.mangi.eta.ui.screens.subagent

import io.github.mangi.eta.ui.model.AgentModelPickerUiState
import io.github.mangi.eta.ui.components.labelRes
import io.github.mangi.eta.ui.components.EtaSymbols

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.components.EtaMonospace
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.model.ProviderSetting
import io.github.mangi.eta.data.model.SubagentSettings
import io.github.mangi.eta.data.model.enabledModel
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaOverlayDropdownPreference
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceDefaults
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.EtaSwitchPreference
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaWindowDialog
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.ModelBrandMark
import io.github.mangi.eta.ui.components.StatusError
import io.github.mangi.eta.ui.model.AgentModelOptionUi
import io.github.mangi.eta.ui.model.AgentModelPickerProjector
import io.github.mangi.eta.ui.model.filterGroups
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import io.github.mangi.eta.ui.components.EtaIconButton
import io.github.mangi.eta.ui.components.EtaSearchField
import top.yukonga.miuix.kmp.basic.Text
import io.github.mangi.eta.ui.components.EtaTextField
import io.github.mangi.eta.ui.components.EtaSheet
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun SubagentSettingsScreen(
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val agentPrefs = remember { Prefs.localAgentPreferences() }
    val defaultEnabled = Prefs.Keys.BOOLEAN_DEFAULTS.getValue(Prefs.Keys.AGENT_SUBAGENT_ENABLED)
    var subagentEnabled by remember(agentPrefs) {
        mutableStateOf(agentPrefs?.getBoolean(Prefs.Keys.AGENT_SUBAGENT_ENABLED, defaultEnabled) ?: defaultEnabled)
    }

    val providers by remember { ProviderRepository.providersFlow() }.collectAsState(initial = emptyList())
    val primaryProviderId by remember { RuntimeConfigRepository.selectedProviderIdFlow() }.collectAsState(initial = null)
    val primaryModelId by remember { RuntimeConfigRepository.selectedModelIdFlow() }.collectAsState(initial = null)
    val subagentSettings by remember { RuntimeConfigRepository.subagentSettingsFlow() }.collectAsState(initial = SubagentSettings())

    LaunchedEffect(Unit) {
        RuntimeConfigRepository.ensureDefaults(EtaApp.serviceInstance)
    }

    val pickerState = remember(providers, primaryProviderId, primaryModelId) {
        AgentModelPickerProjector.project(providers, primaryProviderId, primaryModelId)
    }
    val resolvedSecondary = remember(providers, subagentSettings.modelId) {
        subagentSettings.modelId?.takeIf { it.isNotBlank() }?.let { id ->
            providers.enabledModel(id)
        }
    }
    val primaryModelName = pickerState.selectedModel?.displayName
    val secondaryUnavailable = !subagentSettings.modelId.isNullOrBlank() && resolvedSecondary == null
    val secondarySummary = when {
        resolvedSecondary != null -> "${resolvedSecondary.provider.name} / ${resolvedSecondary.model.displayName}"
        !primaryModelName.isNullOrBlank() -> stringResource(R.string.subagent_settings_follow_primary_named, primaryModelName)
        else -> stringResource(R.string.subagent_settings_follow_primary)
    }

    val effectiveCapabilities = remember(providers, resolvedSecondary, primaryProviderId, primaryModelId) {
        val target = resolvedSecondary ?: providers.enabledModel(primaryModelId)
        target?.let { (provider, model) ->
            RuntimeConfigRepository.reasoningCapabilities(provider, model)
        }
    }
    val effortOptions = remember(effectiveCapabilities) {
        val efforts = effectiveCapabilities?.selectableEfforts.orEmpty()
        listOf<ReasoningEffort?>(null) + efforts
    }
    val effortFollowLabel = stringResource(R.string.subagent_settings_reasoning_follow_default)
    val effortLabels = effortOptions.map { effort ->
        when (effort) {
            null -> effortFollowLabel
            ReasoningEffort.DEFAULT -> stringResource(R.string.eta_effort_auto)
            else -> stringResource(effort.labelRes())
        }
    }
    val selectedEffortIndex = remember(effortOptions, subagentSettings.reasoningEffort) {
        val current = subagentSettings.resolvedReasoningEffort
        effortOptions.indexOf(current).takeIf { it >= 0 } ?: 0
    }

    // 并行数和步数只给几档；旧设置里不在档位上的值也列出来，避免显示成别的档。
    val concurrentChoices = remember(subagentSettings.effectiveMaxConcurrent) {
        (SubagentSettings.CONCURRENT_CHOICES + subagentSettings.effectiveMaxConcurrent).distinct().sorted()
    }
    val stepChoices = remember(subagentSettings.effectiveMaxSteps) {
        (SubagentSettings.MAX_STEPS_CHOICES + subagentSettings.effectiveMaxSteps).distinct().sorted()
    }
    val resources = LocalResources.current

    var showModelSheet by remember { mutableStateOf(false) }

    MiuixScaffoldPage(
        title = stringResource(R.string.ui_misc_route_subagents),
        onBack = onBack,
        overlay = {
            EtaSheet(
                show = showModelSheet,
                title = stringResource(R.string.subagent_default_model),
                onDismissRequest = { showModelSheet = false },
                insideMargin = DpSize(0.dp, 0.dp),
            ) {
                SubagentModelPickerContent(
                    pickerState = pickerState,
                    selectedSecondaryModelId = subagentSettings.modelId,
                    primaryModelName = primaryModelName,
                    onSelectModel = { modelId ->
                        showModelSheet = false
                        scope.launch {
                            RuntimeConfigRepository.updateSubagentSettings { current ->
                                // 换模型后，新模型不支持的思考强度退回「跟随模型默认」。
                                val target = modelId?.takeIf { it.isNotBlank() }?.let { providers.enabledModel(it) }
                                    ?: providers.enabledModel(primaryModelId)
                                val newCapabilities = target?.let { (provider, model) ->
                                    RuntimeConfigRepository.reasoningCapabilities(provider, model)
                                }
                                val compatibleEffort = current.resolvedReasoningEffort
                                    ?.takeIf { newCapabilities?.selectableEfforts?.contains(it) == true }
                                    ?.wireValue
                                current.copy(modelId = modelId, reasoningEffort = compatibleEffort)
                            }
                        }
                    },
                )
            }
        },
    ) {
        item(key = "config_title") {
            EtaPreferenceGroupTitle(stringResource(R.string.subagent_settings_group_general))
        }
        item(key = "config_group") {
            EtaPreferenceGroup {
                EtaSwitchPreference(
                    title = stringResource(R.string.subagent_settings_enable),
                    checked = subagentEnabled,
                    enabled = agentPrefs != null,
                    startAction = {
                        EtaPreferenceIcon(
                            icon = EtaSymbols.Hub,
                            tint = EtaPreferenceColors.Violet,
                        )
                    },
                    onCheckedChange = { checked ->
                        val targetPrefs = agentPrefs ?: return@EtaSwitchPreference
                        if (targetPrefs.edit().putBoolean(Prefs.Keys.AGENT_SUBAGENT_ENABLED, checked).commit()) {
                            subagentEnabled = checked
                            Prefs.reconcileAgentPreferences(EtaApp.serviceInstance)
                            scope.launch {
                                RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                            }
                        }
                    },
                )
            }
        }
        item(key = "model_group") {
            EtaPreferenceGroup {
                EtaArrowPreference(
                    title = stringResource(R.string.subagent_default_model),
                    summary = secondarySummary.takeUnless { secondaryUnavailable },
                    bottomAction = if (secondaryUnavailable) ({
                        Text(stringResource(R.string.subagent_model_unavailable), color = EtaTheme.colors.attentionText,
                            style = EtaTheme.type.footnote)
                    }) else null,
                    enabled = subagentEnabled,
                    startAction = {
                        EtaPreferenceIcon(
                            icon = EtaSymbols.Cloud,
                            tint = EtaPreferenceColors.Blue,
                        )
                    },
                    onClick = { showModelSheet = true },
                )
                if (effortOptions.size > 1) {
                    EtaPreferenceDivider()
                    EtaOverlayDropdownPreference(
                        title = stringResource(R.string.subagent_default_reasoning),
                        items = effortLabels,
                        selectedIndex = selectedEffortIndex,
                        enabled = subagentEnabled,
                        startAction = {
                            EtaPreferenceIcon(
                                icon = EtaSymbols.Psychology,
                                tint = EtaPreferenceColors.Orange,
                            )
                        },
                        onSelectedIndexChange = { index ->
                            val chosen = effortOptions.getOrNull(index)
                            scope.launch {
                                RuntimeConfigRepository.updateSubagentSettings { it.copy(reasoningEffort = chosen?.wireValue) }
                            }
                        },
                    )
                }
            }
            Text(
                text = stringResource(R.string.subagent_settings_footer_hint),
                style = EtaTheme.type.footnote,
                color = EtaTheme.colors.textSecondary,
                modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 6.dp),
            )
        }

        item(key = "limits_title") {
            EtaPreferenceGroupTitle(stringResource(R.string.subagent_settings_group_limits))
        }
        item(key = "limits_group") {
            EtaPreferenceGroup {
                EtaOverlayDropdownPreference(
                    title = stringResource(R.string.subagent_settings_max_concurrent),
                    items = concurrentChoices.map { resources.getString(R.string.subagent_settings_max_concurrent_item, it) },
                    selectedIndex = concurrentChoices.indexOf(subagentSettings.effectiveMaxConcurrent).coerceAtLeast(0),
                    enabled = subagentEnabled,
                    startAction = {
                        EtaPreferenceIcon(
                            icon = EtaSymbols.Hub,
                            tint = EtaPreferenceColors.Green,
                        )
                    },
                    onSelectedIndexChange = { index ->
                        val chosen = concurrentChoices.getOrNull(index) ?: return@EtaOverlayDropdownPreference
                        scope.launch {
                            RuntimeConfigRepository.updateSubagentSettings { it.copy(maxConcurrent = chosen) }
                        }
                    },
                )
                EtaPreferenceDivider()
                EtaOverlayDropdownPreference(
                    title = stringResource(R.string.subagent_settings_max_steps),
                    items = stepChoices.map { resources.getString(R.string.subagent_settings_max_steps_item, it) },
                    selectedIndex = stepChoices.indexOf(subagentSettings.effectiveMaxSteps).coerceAtLeast(0),
                    enabled = subagentEnabled,
                    startAction = {
                        EtaPreferenceIcon(
                            icon = EtaSymbols.Route,
                            tint = EtaPreferenceColors.Orange,
                        )
                    },
                    onSelectedIndexChange = { index ->
                        val chosen = stepChoices.getOrNull(index) ?: return@EtaOverlayDropdownPreference
                        scope.launch {
                            RuntimeConfigRepository.updateSubagentSettings { it.copy(maxSteps = chosen) }
                        }
                    },
                )
            }
        }
    }
}

@Composable
internal fun SubagentModelPickerContent(
    pickerState: AgentModelPickerUiState,
    selectedSecondaryModelId: String?,
    primaryModelName: String?,
    inheritLabel: String = stringResource(R.string.subagent_settings_follow_primary),
    onSelectModel: (String?) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var providerFilter by remember { mutableStateOf<String?>(null) }
    val filteredGroups = remember(pickerState.providerGroups, query, providerFilter) {
        pickerState.filterGroups(query)
            .filter { providerFilter == null || it.providerId == providerFilter }
    }
    val density = LocalDensity.current
    val sheetHeight = with(density) { LocalWindowInfo.current.containerSize.height.toDp() } * 0.68f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(sheetHeight)
            .navigationBarsPadding(),
    ) {
        EtaSearchField(
            value = query,
            onValueChange = { query = it },
            onSearch = {},
            placeholder = stringResource(R.string.subagent_search_models),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
        if (pickerState.providerGroups.size > 1) {
            val groups = pickerState.providerGroups
            EtaOverlayDropdownPreference(title = stringResource(R.string.model_picker_filter_all),
                items = listOf(stringResource(R.string.model_picker_filter_all)) + groups.map { it.providerName },
                selectedIndex = groups.indexOfFirst { it.providerId == providerFilter } + 1,
                onSelectedIndexChange = { providerFilter = groups.getOrNull(it - 1)?.providerId })
        }

        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            if (query.isBlank() && providerFilter == null) {
                item(key = "inherit_primary") {
                    SubagentModelRow(
                        title = inheritLabel,
                        subtitle = primaryModelName?.let { stringResource(R.string.subagent_settings_follow_primary_current, it) }
                            ?: stringResource(R.string.subagent_settings_follow_primary_hint),
                        modelId = pickerState.selectedModel?.modelId,
                        sourceType = pickerState.selectedModel?.providerSourceType,
                        selected = selectedSecondaryModelId == null,
                        onClick = { onSelectModel(null) },
                    )
                }
            }
            filteredGroups.forEach { group ->
                if (providerFilter == null) {
                    item(key = "header:${group.providerId}") {
                        Text(
                            text = group.providerName,
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
                        )
                    }
                }
                items(
                    items = group.models,
                    key = { model -> "model:${model.providerId}:${model.id}" },
                ) { model ->
                    SubagentModelOptionRow(
                        model = model,
                        selected = model.id == selectedSecondaryModelId,
                        onClick = { onSelectModel(model.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SubagentModelOptionRow(
    model: AgentModelOptionUi,
    selected: Boolean,
    onClick: () -> Unit,
) {
    SubagentModelRow(
        title = model.displayName,
        subtitle = model.modelId.takeIf { !it.equals(model.displayName, ignoreCase = true) },
        modelId = model.modelId,
        sourceType = model.providerSourceType,
        selected = selected,
        onClick = onClick,
    )
}

@Composable
private fun SubagentModelRow(
    title: String,
    subtitle: String?,
    modelId: String?,
    sourceType: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .squircleSurface(
                color = if (selected) {
                    MiuixTheme.colorScheme.primary.copy(alpha = 0.10f)
                } else {
                    MiuixTheme.colorScheme.surface.copy(alpha = 0f)
                },
                cornerRadius = 14.dp,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ModelBrandMark(
            modelId = modelId,
            sourceType = sourceType,
            size = 20.dp,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body1,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            Icon(
                imageVector = EtaSymbols.Check,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
