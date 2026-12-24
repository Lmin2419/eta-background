package io.github.mangi.eta.ui.screens.characters

import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.components.EtaToolbarActions
import io.github.mangi.eta.ui.components.EtaToolbarAction
import io.github.mangi.eta.ui.components.EtaSymbols

import io.github.mangi.eta.ui.components.etaAnimateItem
import io.github.mangi.eta.R
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import io.github.mangi.eta.agent.roleplay.CharacterShareLink
import io.github.mangi.eta.ui.components.coui.EtaCouiInputDialog
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.agent.roleplay.CharacterProfile
import io.github.mangi.eta.ui.app.CharacterLibraryStore
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaPreferenceColors
import io.github.mangi.eta.ui.components.EtaPreferenceGroup
import io.github.mangi.eta.ui.components.EtaPreferenceGroupTitle
import io.github.mangi.eta.ui.components.EtaPreferenceIcon
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.navigation.AppRoute
import top.yukonga.miuix.kmp.basic.Icon
import io.github.mangi.eta.ui.components.EtaIconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import io.github.mangi.eta.ui.components.EtaSearchField
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val CharacterCardPadding = 16.dp
private val CharacterGridSpacing = 12.dp

internal fun characterGridColumns(availableWidth: Dp, fontScale: Float): Int {
    val minCardWidth = 160.dp * fontScale.coerceAtLeast(1f)
    return ((availableWidth + CharacterGridSpacing) / (minCardWidth + CharacterGridSpacing)).toInt().coerceIn(1, 4)
}

@Composable
internal fun CharacterLibraryScreen(
    store: CharacterLibraryStore,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
    routeSource: Boolean = false,
) {
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) store.previewImport(uri)
    }
    store.linkDraft?.let { draft ->
        val tooLong = draft.length > CharacterShareLink.MAX_LENGTH
        EtaCouiInputDialog(visible = true, title = stringResource(R.string.role_link_import),
            value = draft, onValueChange = store::editLinkDraft,
            message = stringResource(R.string.role_link_paste), confirmText = stringResource(R.string.role_link_preview),
            confirmEnabled = draft.isNotBlank() && !tooLong && !store.readingImport,
            error = if (tooLong) stringResource(R.string.role_link_large) else store.linkError,
            onConfirm = { store.previewLink(draft.trim()) }, onDismissRequest = store::discardImport)
    }
    val activity = LocalActivity.current
    DisposableEffect(store, activity) {
        onDispose { if (activity?.isChangingConfigurations != true) store.discardImport() }
    }
    val imported = store.importedCharacterId
    LaunchedEffect(imported) {
        if (imported != null) {
            store.discardImport()
            onNavigate(AppRoute.CharacterDetail(imported))
        }
    }
    store.importPreview?.let { preview ->
        CharacterImportDialog(preview, store.characters.any { it.card.name == preview.card.name },
            busy = store.busy, onCancel = store::discardImport, onImport = { store.confirmImport(preview) })
    }
    val importCard = {
        importer.launch(arrayOf("image/png", "image/jpeg", "application/json", "text/plain", "application/octet-stream"))
    }
    val createCharacter = {
        store.discardEditor()
        onNavigate(AppRoute.CharacterEditor())
    }
    val density = LocalDensity.current
    var rowWidthPx by remember { mutableIntStateOf(0) }
    val columns = if (rowWidthPx == 0) 2 else with(density) { characterGridColumns(rowWidthPx.toDp(), fontScale) }
    MiuixScaffoldPage(
        title = stringResource(R.string.character_library_title),
        onBack = onBack,
        actions = {
            if (store.readingImport) InfiniteProgressIndicator(size = 24.dp)
            EtaToolbarActions(
                EtaToolbarAction(stringResource(R.string.character_action_create), EtaSymbols.Add, !store.busy, createCharacter),
                EtaToolbarAction(stringResource(R.string.character_action_import_card), EtaSymbols.FileUpload, !store.busy && !store.readingImport, importCard),
                EtaToolbarAction(stringResource(R.string.role_link_import), EtaSymbols.Link, !store.busy && !store.readingImport) { store.editLinkDraft("") },
            )
        },
    ) {
        item(key = "search") {
            EtaSearchField(
                value = store.query,
                onValueChange = { store.query = it },
                onSearch = { store.query = it },
                placeholder = stringResource(R.string.character_library_search_hint),
                modifier = Modifier.fillMaxWidth().padding(horizontal = CharacterCardPadding)
                    .padding(top = 4.dp, bottom = 12.dp),
            )
        }
        when {
            store.busy && store.characters.isEmpty() -> {
                item(key = "loading") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = CharacterCardPadding).onSizeChanged { rowWidthPx = it.width },
                        horizontalArrangement = Arrangement.spacedBy(CharacterGridSpacing)) {
                        repeat(columns) {
                            Column(Modifier.weight(1f)) {
                                Box(Modifier.fillMaxWidth().aspectRatio(CharacterPortraitAspect)
                                    .background(io.github.mangi.eta.ui.theme.EtaTheme.colors.surfaceSunken,
                                        io.github.mangi.eta.ui.theme.EtaTheme.shapes.radiusLg))
                                io.github.mangi.eta.ui.components.EtaListSkeleton(rows = 1)
                            }
                        }
                    }
                }
            }
            store.characters.isEmpty() -> {
                item(key = "empty-library") {
                    ListEmptyState(
                        title = stringResource(R.string.character_library_empty_title),
                        summary = stringResource(R.string.character_library_empty_summary),
                        icon = EtaSymbols.TheaterComedy,
                        action = {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                EtaButton(
                                    text = stringResource(R.string.character_action_restore_default),
                                    onClick = { store.restoreDefaultCharacter() },
                                    enabled = !store.busy,
                                )
                                EtaButton(
                                    text = stringResource(R.string.character_action_create),
                                    onClick = createCharacter,
                                    kind = EtaButtonKind.Primary,
                                )
                            }
                        },
                    )
                }
            }
            store.filteredCharacters.isEmpty() -> {
                item(key = "empty-search") {
                    ListEmptyState(
                        title = stringResource(R.string.character_library_no_results_title),
                        summary = stringResource(R.string.character_library_no_results_summary),
                        icon = EtaSymbols.SearchOff,
                        action = { io.github.mangi.eta.ui.components.EtaButton(stringResource(R.string.eta_clear_search), { store.query = "" }) },
                    )
                }
            }
        }
        val showAddTile = store.query.isBlank() && store.characters.isNotEmpty()
        val tiles: List<CharacterProfile?> = store.filteredCharacters + if (showAddTile) listOf(null) else emptyList()
        val rows = tiles.chunked(columns)
        items(rows, key = { row -> row.joinToString("|") { it?.id ?: "add" } }) { row ->
            Row(
                modifier = etaAnimateItem()
                    .fillMaxWidth()
                    .padding(horizontal = CharacterCardPadding)
                    .padding(bottom = CharacterGridSpacing)
                    .onSizeChanged { rowWidthPx = it.width },
                horizontalArrangement = Arrangement.spacedBy(CharacterGridSpacing),
            ) {
                row.forEach { profile ->
                    if (profile == null) {
                        CharacterAddTile(
                            enabled = !store.busy,
                            onCreate = createCharacter,
                            onImport = importCard,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        CharacterPortraitCard(
                            profile = profile,
                            onClick = { if (!store.busy) onNavigate(AppRoute.CharacterDetail(profile.id)) },
                            onToggleFavorite = { store.toggleFavorite(profile.id) },
                            modifier = Modifier.weight(1f).then(
                                if (routeSource) Modifier.navTransitionSource(AppRoute.CharacterDetail(profile.id))
                                else Modifier
                            ),
                        )
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        item(key = "persona-title") { EtaPreferenceGroupTitle(stringResource(R.string.character_library_section_mine)) }
        item(key = "persona") {
            EtaPreferenceGroup {
                EtaArrowPreference(
                    title = stringResource(R.string.character_persona_title),
                    startAction = { EtaPreferenceIcon(EtaSymbols.Face, tint = EtaPreferenceColors.Pink) },
                    summary = stringResource(R.string.character_persona_entry_summary),
                    onClick = { onNavigate(AppRoute.CharacterPersona) },
                )
            }
        }
    }
}

@Composable
internal fun CharacterPageMessage(text: String) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}
