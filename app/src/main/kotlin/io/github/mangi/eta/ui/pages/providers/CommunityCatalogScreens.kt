package io.github.mangi.eta.ui.pages.providers

import io.github.mangi.eta.ui.components.EtaListSkeleton
import io.github.mangi.eta.ui.components.EtaSymbols

import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.R
import io.github.mangi.eta.core.AppStrings
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.data.model.ApiProtocol
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.provider.CommunityCatalog
import io.github.mangi.eta.data.provider.CommunityCatalogModel
import io.github.mangi.eta.data.provider.CommunityCatalogProvider
import io.github.mangi.eta.data.provider.CommunityCatalogSource
import io.github.mangi.eta.ui.app.CommunityCatalogStore
import io.github.mangi.eta.ui.components.EtaCard
import io.github.mangi.eta.ui.components.EtaCheckmarkRow
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceGroupItem
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonPair
import io.github.mangi.eta.ui.components.EtaSegmented
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.model.formatCompactTokenCount
import io.github.mangi.eta.ui.navigation.AppRoute
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import io.github.mangi.eta.ui.components.EtaIconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import io.github.mangi.eta.ui.components.EtaSearchField
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

@Composable
internal fun CommunityCatalogScreen(
    store: CommunityCatalogStore,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val catalog = store.catalog
    val providers = remember(catalog, query) {
        val term = query.trim()
        catalog?.providers.orEmpty().filter { provider ->
            term.isEmpty() ||
                provider.name.contains(term, ignoreCase = true) ||
                provider.id.contains(term, ignoreCase = true) ||
                provider.baseUrl.contains(term, ignoreCase = true) ||
                provider.availableProtocols.any { protocol ->
                    protocol.displayName.contains(term, ignoreCase = true) ||
                        protocol.shortLabel.contains(term, ignoreCase = true)
                }
        }
    }

    LaunchedEffect(Unit) { store.openCatalog() }

    MiuixScaffoldPage(
        title = stringResource(R.string.catalog_add_from_catalog),
        compactTitle = LocalDensity.current.fontScale > 1f,
        onBack = onBack,
        actions = {
            EtaIconButton(
                onClick = store::refresh,
                enabled = !store.loading && !store.refreshing,
            ) {
                Icon(EtaSymbols.Refresh, contentDescription = stringResource(R.string.catalog_i18n_refresh))
            }
        },
    ) {
        item(key = "search") {
            EtaSearchField(
                value = query,
                onValueChange = { query = it },
                onSearch = {},
                placeholder = stringResource(R.string.catalog_i18n_search_providers),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        item(key = "catalog_status") {
            ProviderSection(title = stringResource(R.string.catalog_i18n_status_section)) {
                EtaPreference(
                    title = stringResource(R.string.catalog_i18n_community_title),
                    summary = stringResource(R.string.catalog_i18n_community_privacy),
                )
                EtaPreferenceDivider(hasLeading = false)
                EtaPreference(
                    title = stringResource(R.string.catalog_i18n_candidate_title),
                    summary = stringResource(R.string.catalog_i18n_candidate_summary),
                )
                EtaPreferenceDivider(hasLeading = false)
                EtaPreference(
                    title = catalog?.sourceLabel()
                        ?: stringResource(if (store.loading) R.string.catalog_i18n_loading_local else R.string.catalog_i18n_unavailable),
                    summary = catalog?.let(::catalogSummary),
                )
                if (store.refreshing) {
                    EtaPreferenceDivider(hasLeading = false)
                    EtaPreference(title = stringResource(R.string.catalog_i18n_updating_online))
                }
                store.refreshError?.let { error ->
                    EtaPreferenceDivider(hasLeading = false)
                    EtaPreference(
                        title = stringResource(R.string.catalog_i18n_update_failed),
                        summary = if (catalog != null) stringResource(R.string.catalog_i18n_update_failed_fallback, error) else error,
                    )
                }
                if (store.loadError && catalog == null) {
                    EtaPreferenceDivider(hasLeading = false)
                    EtaPreference(title = stringResource(R.string.catalog_i18n_local_load_failed), summary = stringResource(R.string.catalog_i18n_local_load_failed_summary))
                }
            }
        }

        item(key = "results_title") {
            EtaPreferenceGroupTitle(stringResource(R.string.catalog_i18n_importable_providers, providers.size))
        }
        if (catalog == null && store.loading) {
            item(key = "loading") { CatalogLoadingState() }
        } else if (providers.isEmpty()) {
            item(key = "empty") {
                ListEmptyState(
                    title = stringResource(if (catalog == null) R.string.catalog_i18n_empty_no_catalog else R.string.catalog_i18n_empty_no_match),
                    summary = stringResource(
                        if (catalog == null) R.string.catalog_i18n_empty_no_catalog_summary else R.string.catalog_i18n_empty_no_match_summary,
                    ),
                    icon = if (catalog == null) EtaSymbols.CloudOff else EtaSymbols.SearchOff,
                    action = { if (catalog == null || query.isBlank()) EtaButton(stringResource(R.string.catalog_i18n_refresh), store::refresh)
                               else EtaButton(stringResource(R.string.eta_clear_search), { query = "" }) },
                )
            }
        } else {
            items(providers, key = { "provider:${it.id}" }, contentType = { "provider" }) { provider ->
                EtaCard(
                    // 目录状态和字号变化会同时改变多行高度，不能让卡片从旧位置穿过标题和相邻的卡片。
                    modifier = Modifier.animateItem(
                        fadeInSpec = EtaTheme.motion.contentIn(),
                        placementSpec = null,
                        fadeOutSpec = null,
                    ).fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    pressFeedbackType = PressFeedbackType.None,
                    onClick = { onNavigate(AppRoute.CommunityCatalogProvider(provider.id)) },
                ) {
                    Text(
                        text = provider.name,
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = provider.baseUrl,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = provider.availableProtocols.joinToString(" / ") { it.shortLabel } + " · " +
                            pluralStringResource(R.plurals.catalog_i18n_importable_models_count, provider.models.size, provider.models.size),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}

@Composable
internal fun CommunityCatalogProviderScreen(
    catalogId: String,
    store: CommunityCatalogStore,
    onImported: (String) -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var query by rememberSaveable(catalogId) { mutableStateOf("") }
    var selectedProtocolWire by rememberSaveable(catalogId) { mutableStateOf<String?>(null) }
    var selectedIds by rememberSaveable(catalogId) { mutableStateOf(arrayListOf<String>()) }
    var importError by remember { mutableStateOf<String?>(null) }
    var importInFlight by remember { mutableStateOf(false) }
    var selection by remember(catalogId) { mutableStateOf<CommunityCatalogProvider?>(null) }
    val provider = selection ?: store.catalog?.providers?.firstOrNull { it.id == catalogId }
    val availableProtocols = remember(provider) { provider?.availableProtocols.orEmpty() }
    val selectedProtocol = remember(selectedProtocolWire, availableProtocols) {
        ApiProtocol.fromWire(selectedProtocolWire)?.takeIf { it in availableProtocols }
    }
    val protocolCounts = remember(provider) {
        if (provider == null) {
            emptyMap()
        } else {
            provider.models.groupingBy { it.effectiveProtocol(provider.protocol) }.eachCount()
        }
    }
    val filteredModels = remember(provider, query, selectedProtocol) {
        val term = query.trim()
        provider?.let { current ->
            current.models.filter { model ->
                (selectedProtocol == null || model.effectiveProtocol(current.protocol) == selectedProtocol) &&
                    (
                        term.isEmpty() ||
                            model.displayName.contains(term, ignoreCase = true) ||
                            model.modelId.contains(term, ignoreCase = true)
                        )
            }
        }.orEmpty()
    }

    LaunchedEffect(catalogId) { store.ensureLoaded() }
    LaunchedEffect(provider) {
        if (selection == null && provider != null) selection = provider
    }

    MiuixScaffoldPage(
        title = provider?.name ?: stringResource(R.string.catalog_i18n_select_models),
        compactTitle = true,
        onBack = onBack,
        actions = {
            EtaButton(
                text = stringResource(R.string.catalog_i18n_import_count, selectedIds.size),
                enabled = provider != null && selectedIds.isNotEmpty() && !importInFlight && !store.importing,
                onClick = {
                    val chosen = provider ?: return@EtaButton
                    if (importInFlight) return@EtaButton
                    importInFlight = true
                    importError = null
                    scope.launch {
                        try {
                            val addedId = store.importProvider(chosen, selectedIds.toSet())
                            onImported(addedId)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: IllegalArgumentException) {
                            importError = AppStrings.get(R.string.catalog_i18n_selection_expired, "模型选择已失效，请重新选择")
                        } catch (_: Throwable) {
                            importError = AppStrings.get(R.string.catalog_i18n_save_provider_failed, "保存提供商失败，请重试")
                        } finally {
                            importInFlight = false
                        }
                    }
                },
                insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            )
        },
    ) {
        if (provider == null) {
            item(key = "missing") {
                if (store.loading) {
                    CatalogLoadingState()
                } else {
                    ListEmptyState(
                        title = stringResource(R.string.catalog_i18n_provider_not_found),
                        summary = stringResource(R.string.catalog_i18n_provider_not_found_summary),
                        action = { EtaButton(stringResource(R.string.action_back), onBack) },
                    )
                }
            }
            return@MiuixScaffoldPage
        }

        item(key = "provider") {
            ProviderSection(title = stringResource(R.string.catalog_i18n_provider_section)) {
                EtaPreference(title = stringResource(R.string.catalog_i18n_field_name), summary = provider.name)
                EtaPreferenceDivider(hasLeading = false)
                // 目录里同一服务商的个别模型可能走别的协议（上游 527d4769）。
                val overrideProtocols = availableProtocols.filter { it != provider.protocol }
                val protocolSummary = if (overrideProtocols.isEmpty()) {
                    provider.protocol.displayName
                } else {
                    stringResource(
                        R.string.catalog_i18n_protocol_mixed,
                        provider.protocol.displayName,
                        overrideProtocols.joinToString(" / ") { it.shortLabel },
                    )
                }
                EtaPreference(title = stringResource(R.string.provider_i18n_api_protocol), summary = protocolSummary)
                EtaPreferenceDivider(hasLeading = false)
                EtaPreference(title = null) {
                    Text(
                        text = "Base URL",
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.Medium,
                    )
                    SelectionContainer {
                        Text(
                            text = provider.baseUrl,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            softWrap = true,
                        )
                    }
                }
            }
        }
        item(key = "selection_status") {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
                Text(
                    text = stringResource(R.string.catalog_selected_of_total, selectedIds.size, provider.models.size),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Text(
                    text = stringResource(R.string.catalog_import_hint),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                importError?.let { error ->
                    Text(
                        text = error,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.error,
                    )
                }
            }
        }
        item(key = "model_search") {
            EtaSearchField(
                value = query,
                onValueChange = { query = it },
                onSearch = {},
                placeholder = stringResource(R.string.catalog_i18n_search_models),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        if (availableProtocols.size > 1) {
            // 按协议筛选：第一格是全部，其余各协议带模型数。
            item(key = "protocol_filters") {
                val labels = listOf(stringResource(R.string.catalog_i18n_filter_all, provider.models.size)) +
                    availableProtocols.map { "${it.shortLabel} ${protocolCounts[it] ?: 0}" }
                EtaSegmented(
                    items = labels,
                    selectedIndex = selectedProtocol?.let { availableProtocols.indexOf(it) + 1 } ?: 0,
                    onSelectedIndexChange = { index ->
                        selectedProtocolWire = availableProtocols.getOrNull(index - 1)?.wireId
                    },
                    enabled = !store.importing,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        }
        item(key = "model_actions") {
            EtaButtonPair(Modifier.padding(horizontal = 16.dp), first = {
                EtaButton(
                    text = stringResource(R.string.catalog_select_all_results),
                    enabled = filteredModels.isNotEmpty() && !store.importing,
                    onClick = {
                        selectedIds = ArrayList((selectedIds + filteredModels.map { it.modelId }).distinct())
                    },
                )
            }) {
                EtaButton(
                    text = stringResource(R.string.catalog_clear_selection),
                    enabled = selectedIds.isNotEmpty() && !store.importing,
                    onClick = { selectedIds = arrayListOf() },
                )
            }
        }
        item(key = "models_title") {
            EtaPreferenceGroupTitle(stringResource(R.string.catalog_i18n_models_count, filteredModels.size))
        }
        if (filteredModels.isEmpty()) {
            item(key = "empty_models") {
                ListEmptyState(title = stringResource(R.string.catalog_i18n_no_matching_models), action = { if (query.isNotBlank()) EtaButton(stringResource(R.string.eta_clear_search), {query = ""}) else EtaButton(stringResource(R.string.action_back), onBack) })
            }
        } else {
            // 与提供商自己的模型页一致：逐项组合，画成一个连续分组。
            itemsIndexed(filteredModels, key = { _, model -> "model:${model.modelId}" }, contentType = { _, _ -> "model" }) { index, model ->
                EtaPreferenceGroupItem(
                    isFirst = index == 0,
                    isLast = index == filteredModels.lastIndex,
                ) {
                    val reasoningSummary = catalogReasoningSummary(model)
                    EtaCheckmarkRow(
                        title = model.displayName,
                        summary = buildString {
                            append(model.modelId)
                            model.protocolOverride?.let { append(" · "); append(it.shortLabel) }
                            append(" · ")
                            append(stringResource(R.string.catalog_i18n_context_tokens, formatCompactTokenCount(model.contextWindow)))
                            reasoningSummary?.let { append(" · "); append(it) }
                            model.releaseDate?.let { append(" · "); append(it) }
                        },
                        selected = model.modelId in selectedIds,
                        enabled = !store.importing,
                        onClick = {
                            val checked = model.modelId !in selectedIds
                            selectedIds = if (checked) {
                                ArrayList(selectedIds + model.modelId)
                            } else {
                                ArrayList(selectedIds.filterNot { it == model.modelId })
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun catalogReasoningSummary(model: CommunityCatalogModel): String? {
    if (!model.reasoning) return null
    val capabilities = model.reasoningCapabilities
        ?: return stringResource(R.string.catalog_i18n_reasoning_supported)
    if (capabilities.supportedEfforts.isNotEmpty()) {
        val labels = buildList {
            if (capabilities.canDisable && !capabilities.mandatory) {
                add(ReasoningEffort.OFF.displayName)
            }
            capabilities.supportedEfforts.forEach { add(it.displayName) }
        }
        return stringResource(R.string.catalog_i18n_reasoning_efforts, labels.joinToString("/"))
    }
    return stringResource(
        if (capabilities.canDisable && !capabilities.mandatory) {
            R.string.catalog_i18n_reasoning_toggle
        } else {
            R.string.catalog_i18n_reasoning_always_on
        },
    )
}

@Composable
private fun CatalogLoadingState() {
    EtaListSkeleton()
}

private fun CommunityCatalog.sourceLabel(): String = when (source) {
    CommunityCatalogSource.SNAPSHOT -> AppStrings.get(R.string.catalog_i18n_source_snapshot, "内置目录快照")
    CommunityCatalogSource.CACHE -> AppStrings.get(R.string.catalog_i18n_source_cache, "本地缓存目录")
    CommunityCatalogSource.ONLINE -> AppStrings.get(R.string.catalog_i18n_source_online, "在线目录")
}

private fun catalogSummary(catalog: CommunityCatalog): String {
    val updated = catalog.fetchedAt?.let { timestamp ->
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(timestamp))
    }
    val count = AppStrings.quantity(
        R.plurals.catalog_i18n_providers_count,
        catalog.providers.size,
        "%d 家可导入提供商",
        "%d 家可导入提供商",
        catalog.providers.size,
    )
    return listOfNotNull(count, updated?.let { AppStrings.get(R.string.catalog_i18n_updated_at, "更新于 %1\$s", it) })
        .joinToString(" · ")
}
