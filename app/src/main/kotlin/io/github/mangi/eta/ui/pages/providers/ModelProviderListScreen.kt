package io.github.mangi.eta.ui.pages.providers

import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.EtaSymbols

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.ProviderSetting
import io.github.mangi.eta.data.provider.BuiltinProviders
import io.github.mangi.eta.data.provider.effectiveProtocol
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaIconButton
import io.github.mangi.eta.ui.components.EtaOverlayDialog
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceDefaults
import io.github.mangi.eta.ui.components.EtaPreferenceDivider
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.EtaPreferenceRow
import io.github.mangi.eta.ui.components.EtaSearchField
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.navigation.NewProviderType
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 把 [fromIndex] 处的一项挪到 [toIndex]，其余顺序不变；越界时原样返回。 */
internal fun <T> moveListItem(items: List<T>, fromIndex: Int, toIndex: Int): List<T> {
    if (fromIndex !in items.indices || toIndex !in items.indices || fromIndex == toIndex) return items
    return items.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
}

@Composable
internal fun ModelProviderListScreen(
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val providers by remember { ProviderRepository.providersFlow() }.collectAsState(initial = emptyList())
    val selectedProviderId by remember { RuntimeConfigRepository.selectedProviderIdFlow() }.collectAsState(initial = null)
    var searchQuery by remember { mutableStateOf("") }
    var providerToDelete by remember { mutableStateOf<ProviderSetting?>(null) }
    // 28.6（跟上游 2fdbc05c）：服务商可以自己排顺序；未启用的默认收起，列表不再被十几家没开的挤满。
    var reordering by rememberSaveable { mutableStateOf(false) }
    var showDisabled by rememberSaveable { mutableStateOf(false) }
    var orderedProviders by remember { mutableStateOf<List<ProviderSetting>>(emptyList()) }

    LaunchedEffect(Unit) {
        RuntimeConfigRepository.ensureDefaults(EtaApp.serviceInstance)
    }
    LaunchedEffect(providers, reordering) {
        if (!reordering) return@LaunchedEffect
        // 排序时数据库那边变了（比如别处删掉一个），以数据库为准重排，保留本地已调好的相对顺序。
        val byId = providers.associateBy { it.id }
        val kept = orderedProviders.mapNotNull { byId[it.id] }
        val keptIds = kept.mapTo(mutableSetOf()) { it.id }
        orderedProviders = kept + providers.filterNot { it.id in keptIds }
        if (providers.size < 2) reordering = false
    }

    val isSearching = searchQuery.isNotBlank()
    val displayNames = providers.associate { provider ->
        val nameRes = BuiltinProviders.defaultNameRes(provider.id, provider.name)
        provider.id to (if (nameRes != null) stringResource(nameRes) else provider.name)
    }
    val filteredProviders = remember(providers, searchQuery, displayNames) {
        val query = searchQuery.trim()
        providers.filter { provider ->
            val protocol = provider.effectiveProtocol()
            query.isBlank() ||
                provider.name.contains(query, ignoreCase = true) ||
                (displayNames[provider.id] ?: provider.name).contains(query, ignoreCase = true) ||
                provider.baseUrl.contains(query, ignoreCase = true) ||
                protocol.displayName.contains(query, ignoreCase = true) ||
                protocol.shortLabel.contains(query, ignoreCase = true)
        }
    }
    val enabledProviders = filteredProviders.filter { it.isEnabled }
    val disabledProviders = filteredProviders.filterNot { it.isEnabled }

    fun persistOrder(order: List<ProviderSetting>) {
        scope.launch { ProviderRepository.reorderProviders(order.map { it.id }) }
    }
    val enterReorder: () -> Unit = {
        searchQuery = ""
        orderedProviders = providers
        reordering = true
    }
    val exitReorder: () -> Unit = { reordering = false }

    NavigationBackHandler(
        rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = reordering,
        onBackCompleted = exitReorder,
    )

    MiuixScaffoldPage(
        title = stringResource(R.string.ui_model_provider_e8c7f5),
        onBack = { if (reordering) exitReorder() else onBack() },
        actions = {
            if (providers.size > 1 && (reordering || !isSearching)) {
                EtaIconButton(onClick = { if (reordering) exitReorder() else enterReorder() }) {
                    Icon(
                        imageVector = if (reordering) EtaSymbols.Check else EtaSymbols.SwapVert,
                        contentDescription = stringResource(
                            if (reordering) R.string.provider_i18n_reorder_done else R.string.provider_i18n_reorder,
                        ),
                        tint = if (reordering) MiuixTheme.colorScheme.primary else EtaTheme.colors.textPrimary,
                    )
                }
            }
        },
    ) {
        if (reordering) {
            item(key = "reorder") {
                ProviderSection(title = stringResource(R.string.provider_i18n_reorder_hint)) {
                    ProviderReorderList(
                        providers = orderedProviders,
                        displayNames = displayNames,
                        onMove = { from, to -> orderedProviders = moveListItem(orderedProviders, from, to) },
                        onCommit = { persistOrder(orderedProviders) },
                    )
                }
            }
            return@MiuixScaffoldPage
        }

        item(key = "search") {
            EtaSearchField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                onSearch = {},
                placeholder = stringResource(R.string.ui_search_provider_74e049),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = EtaPreferenceDefaults.SidePadding)
                    .padding(top = 8.dp, bottom = 12.dp),
            )
        }

        if (!isSearching) item(key = "create_section") {
            ProviderSection(title = stringResource(R.string.ui_add_new_provider_74df54)) {
                EtaArrowPreference(
                    title = stringResource(R.string.provider_i18n_add_custom),
                    summary = stringResource(R.string.provider_i18n_add_custom_summary),
                    startAction = { EtaPreferenceIcon(EtaSymbols.Add, tint = EtaPreferenceColors.Blue) },
                    onClick = { onNavigate(AppRoute.ModelProviderNew(NewProviderType.Custom)) },
                )
                EtaPreferenceDivider()
                EtaArrowPreference(
                    title = stringResource(R.string.catalog_add_from_catalog),
                    summary = stringResource(R.string.catalog_add_from_catalog_summary),
                    startAction = { EtaPreferenceIcon(EtaSymbols.Storefront, tint = EtaPreferenceColors.Blue) },
                    onClick = { onNavigate(AppRoute.CommunityCatalog) },
                )
            }
        }

        if (filteredProviders.isEmpty()) {
            item(key = "empty") {
                ListEmptyState(
                    title = stringResource(if (searchQuery.isBlank()) R.string.provider_empty else R.string.provider_no_matches),
                    action = {
                        if (searchQuery.isNotBlank()) {
                            EtaButton(stringResource(R.string.eta_clear_search), { searchQuery = "" })
                        } else {
                            EtaButton(stringResource(R.string.catalog_add_from_catalog), { onNavigate(AppRoute.CommunityCatalog) })
                        }
                    },
                )
            }
        }

        val rows: @Composable (List<ProviderSetting>) -> Unit = { section ->
            section.forEachIndexed { index, provider ->
                if (index > 0) EtaPreferenceDivider()
                ProviderListItem(
                    provider = provider,
                    displayName = displayNames[provider.id] ?: provider.name,
                    isSelected = provider.id == selectedProviderId,
                    onOpen = { onNavigate(AppRoute.ModelProviderDetail(provider.id)) },
                    onDelete = if (!provider.isBuiltIn) {
                        { providerToDelete = provider }
                    } else {
                        null
                    },
                    onSelect = {
                        scope.launch {
                            RuntimeConfigRepository.setSelectedProviderId(provider.id)
                            RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                        }
                    },
                )
            }
        }

        if (enabledProviders.isNotEmpty()) item(key = "providers-enabled") {
            ProviderSection(title = stringResource(R.string.provider_i18n_enabled_count, enabledProviders.size)) {
                rows(enabledProviders)
            }
        }
        if (disabledProviders.isNotEmpty()) item(key = "providers-disabled") {
            // 搜索时直接展开，搜到的未启用项不藏起来。
            val expanded = showDisabled || isSearching
            ProviderSection(title = null) {
                DisabledProvidersHeader(
                    count = disabledProviders.size,
                    expanded = expanded,
                    enabled = !isSearching,
                    onToggle = { showDisabled = !showDisabled },
                )
                if (expanded) {
                    EtaPreferenceDivider(hasLeading = false)
                    rows(disabledProviders)
                }
            }
        }
    }

    if (providerToDelete != null) {
        EtaOverlayDialog(
            show = true,
            title = stringResource(R.string.ui_remove_provider_9f848f),
            summary = stringResource(R.string.provider_delete_summary, providerToDelete?.name.orEmpty()),
            onDismissRequest = { providerToDelete = null },
        ) {
            MiuixDialogActions(
                confirmText = stringResource(R.string.ui_delete_3755f5),
                destructive = true,
                onCancel = { providerToDelete = null },
                onConfirm = {
                    scope.launch {
                        providerToDelete?.let { provider ->
                            ProviderRepository.deleteProvider(provider.id)
                            RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                        }
                        providerToDelete = null
                    }
                },
            )
        }
    }
}

/** 「未启用 (N)」折叠行：点一下展开或收起，右侧箭头跟着转。 */
@Composable
private fun DisabledProvidersHeader(count: Int, expanded: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    EtaPreferenceRow(
        title = stringResource(R.string.provider_i18n_disabled_count, count),
        modifier = Modifier.fillMaxWidth(),
        interaction = Modifier.clickable(enabled = enabled, onClick = onToggle),
        endActions = {
            Icon(
                imageVector = EtaSymbols.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp).rotate(if (expanded) 90f else 0f),
                tint = EtaTheme.colors.textTertiary,
            )
        },
    )
}

/**
 * 排序模式的列表：每行右边是拖动手柄（≡）和上移 / 下移。
 * 拖过相邻一行的一半就交换，松手后一次性写回数据库；按钮每点一次就写一次。
 */
@Composable
private fun ProviderReorderList(
    providers: List<ProviderSetting>,
    displayNames: Map<String, String>,
    onMove: (from: Int, to: Int) -> Unit,
    onCommit: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val heights = remember { mutableStateMapOf<String, Int>() }
    var draggedId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val currentProviders by androidx.compose.runtime.rememberUpdatedState(providers)

    Column {
        providers.forEachIndexed { index, provider ->
            if (index > 0) EtaPreferenceDivider()
            val dragging = draggedId == provider.id
            Box(
                modifier = Modifier
                    .onSizeChanged { heights[provider.id] = it.height }
                    .zIndex(if (dragging) 1f else 0f)
                    .graphicsLayer {
                        translationY = if (dragging) dragOffset else 0f
                        val scale = if (dragging) 1.02f else 1f
                        scaleX = scale
                        scaleY = scale
                        shadowElevation = if (dragging) 8.dp.toPx() else 0f
                    },
            ) {
                ProviderReorderRow(
                    provider = provider,
                    displayName = displayNames[provider.id] ?: provider.name,
                    canMoveUp = index > 0,
                    canMoveDown = index < providers.lastIndex,
                    onMoveUp = {
                        onMove(index, index - 1)
                        onCommit()
                    },
                    onMoveDown = {
                        onMove(index, index + 1)
                        onCommit()
                    },
                    handleModifier = Modifier.pointerInput(provider.id) {
                        detectVerticalDragGestures(
                            onDragStart = {
                                draggedId = provider.id
                                dragOffset = 0f
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onVerticalDrag = { change, delta ->
                                change.consume()
                                dragOffset += delta
                                val list = currentProviders
                                val current = list.indexOfFirst { it.id == provider.id }
                                if (current < 0) return@detectVerticalDragGestures
                                val next = list.getOrNull(current + 1)
                                val previous = list.getOrNull(current - 1)
                                val nextHeight = next?.let { heights[it.id] } ?: 0
                                val previousHeight = previous?.let { heights[it.id] } ?: 0
                                if (next != null && dragOffset > nextHeight / 2f) {
                                    onMove(current, current + 1)
                                    dragOffset -= nextHeight
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                } else if (previous != null && dragOffset < -previousHeight / 2f) {
                                    onMove(current, current - 1)
                                    dragOffset += previousHeight
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            },
                            onDragEnd = {
                                draggedId = null
                                dragOffset = 0f
                                onCommit()
                            },
                            onDragCancel = {
                                draggedId = null
                                dragOffset = 0f
                                onCommit()
                            },
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun ProviderReorderRow(
    provider: ProviderSetting,
    displayName: String,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    handleModifier: Modifier,
) {
    val opacity = if (provider.isEnabled) 1f else 0.6f
    EtaPreferenceRow(
        title = null,
        modifier = Modifier.fillMaxWidth(),
        startAction = { Box(Modifier.graphicsLayer { alpha = opacity }) { ProviderIcon(provider) } },
        titleContent = {
            Text(
                text = displayName,
                style = MiuixTheme.textStyles.headline1,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer { alpha = opacity },
            )
            if (!provider.isEnabled) {
                Text(
                    text = stringResource(R.string.ui_disabled_0fe5a9),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        },
        endActions = {
            EtaIconButton(onClick = onMoveUp, enabled = canMoveUp) {
                Icon(
                    imageVector = EtaSymbols.KeyboardArrowUp,
                    contentDescription = stringResource(R.string.provider_i18n_move_up),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                )
            }
            EtaIconButton(onClick = onMoveDown, enabled = canMoveDown) {
                Icon(
                    imageVector = EtaSymbols.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.provider_i18n_move_down),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                )
            }
            val dragLabel = stringResource(R.string.provider_i18n_drag_handle)
            Box(
                modifier = handleModifier
                    .size(44.dp)
                    .semantics { contentDescription = dragLabel },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = EtaSymbols.Menu,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = EtaTheme.colors.textTertiary,
                )
            }
        },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProviderListItem(
    provider: ProviderSetting,
    displayName: String,
    isSelected: Boolean,
    onOpen: () -> Unit,
    onDelete: (() -> Unit)?,
    onSelect: () -> Unit,
) {
    EtaPreferenceRow(
        title = null,
        modifier = Modifier.fillMaxWidth().combinedClickable(onClick = onOpen, onLongClick = onDelete),
        startAction = { ProviderIcon(provider) },
        titleContent = {
            Text(displayName, style = EtaTheme.type.rowTitle,
                color = if (provider.isEnabled) EtaTheme.colors.textPrimary else EtaTheme.colors.textSecondary,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            // Detailed endpoints live in the connection form. Keep custom hosts distinct in this list.
            val host = remember(provider.baseUrl) { provider.baseUrl.toUri().host }
            val protocol = provider.effectiveProtocol().listLabel
            val count = pluralStringResource(R.plurals.provider_models_count, provider.models.size, provider.models.size)
            val label = if (provider.isBuiltIn) stringResource(R.string.ui_built_in_09ceea) else host
            // 默认的那家在说明里写明，右边只留一个安静的单选圈：十几行都挂「设为默认」按钮太吵（2026122401）。
            Text(listOfNotNull(stringResource(R.string.provider_selected).takeIf { isSelected }, protocol, count, label).joinToString(" · "),
                style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary,
                modifier = Modifier.padding(top = 2.dp))
        },
        endActions = {
            EtaIconButton(onClick = onSelect, modifier = Modifier.semantics { selected = isSelected; role = Role.RadioButton }) {
                Icon(
                    imageVector = if (isSelected) EtaSymbols.CheckCircleFilled else EtaSymbols.RadioButtonUnchecked,
                    contentDescription = stringResource(if (isSelected) R.string.provider_selected else R.string.provider_set_current),
                    modifier = Modifier.size(22.dp),
                    tint = if (isSelected) EtaTheme.colors.textPrimary else EtaTheme.colors.textTertiary,
                )
            }
        },
    )
}
