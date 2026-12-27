package io.github.mangi.eta.ui.app.hub

import io.github.mangi.eta.ui.components.etaPageScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.SettingsPageContent
import io.github.mangi.eta.ui.components.EtaSearchField
import io.github.mangi.eta.ui.components.MiuixScaffold
import io.github.mangi.eta.ui.layout.horizontalCutoutPadding
import io.github.mangi.eta.ui.navigation.AppRoute
import kotlinx.coroutines.flow.first

@Composable
internal fun SettingsSearchScreen(onNavigate: (AppRoute) -> Unit, onBack: () -> Unit, global: GlobalSearchSources? = null) {
    var query by rememberSaveable { mutableStateOf("") }
    var firstVisit by rememberSaveable { mutableStateOf(true) }
    val results = rememberLazyListState()
    var resumeAtEnd by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val term = query.trim()
    val extra = if (global != null && term.isNotEmpty()) globalSearchGroups(term, global) else null
    var expanded by rememberSaveable(term) { mutableStateOf(intArrayOf()) }
    var openedRow by rememberSaveable { mutableStateOf<String?>(null) }
    var openedOffset by rememberSaveable { mutableIntStateOf(0) }
    val restoredRow = remember { openedRow }
    val restoredCreation = restoredRow?.startsWith("global-${R.string.artifact_library_title}-") == true
    LaunchedEffect(restoredRow, extra?.complete, extra?.creationsComplete) {
        if (restoredRow != null && openedRow == restoredRow && extra?.complete == true &&
            (!restoredCreation || extra.creationsComplete)) {
            val index = globalResultIndex(extra.groups, expanded.toSet(), restoredRow)
            if (index != null) results.scrollToItem(index, -openedOffset)
            openedRow = null
        }
    }
    var alignNewQuery by remember { mutableStateOf(false) }
    val dragging by results.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragging) { if (dragging) alignNewQuery = false }
    LaunchedEffect(term, extra?.complete) {
        if (alignNewQuery && extra?.complete == true) {
            // Chat matches arrive after the settings rows. Keep the first match above the fold.
            results.scrollToItem(0)
            alignNewQuery = false
        }
    }
    SettingsPageContent(
        context = LocalContext.current, onNavigate = { destination ->
            resumeAtEnd = results.canScrollBackward && !results.canScrollForward
            focusManager.clearFocus()
            onNavigate(destination)
        }, onBack = onBack, searchQuery = query, onClearSearch = { query = "" }, settingsList = results,
        allowSearchEmptyState = extra?.permitsEmptyState ?: true,
        hubList = { state, rows, settingsMatched ->
            MiuixScaffold(title = stringResource(R.string.hub_settings_search), onBack = onBack) { padding, _, side ->
                Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()
                    .horizontalCutoutPadding().padding(horizontal = side)) {
                    EtaSearchField(query, { value ->
                        if (value != query) {
                            alignNewQuery = true
                            query = value
                            state.requestScrollToItem(0)
                        }
                    }, stringResource(if (global?.creations != null) R.string.artifact_library_global_search_hint
                        else R.string.hub_settings_search_hint),
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).focusRequester(focus),
                        onSearch = { focusManager.clearFocus() })
                    LazyColumn(state = state, modifier = Modifier.fillMaxWidth().weight(1f).etaPageScroll(),
                        contentPadding = PaddingValues(bottom = 16.dp)) {
                        if (extra != null) globalRows(extra.groups, expanded.toSet(), { expanded += it }, extra.failed, extra.creationsFailed, settingsMatched) { key ->
                            openedRow = key
                            openedOffset = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.offset ?: 0
                            focusManager.clearFocus()
                        }
                        rows()
                    }
                }
                LaunchedEffect(Unit) {
                    // LazyListState restores the top item. At the end, anchor the bottom after the rows are measured.
                    if (resumeAtEnd) {
                        val count = snapshotFlow { results.layoutInfo.totalItemsCount }.first { it > 0 }
                        results.scrollToItem(count - 1)
                        resumeAtEnd = false
                    }
                    if (firstVisit) {
                        firstVisit = false
                        focus.requestFocus()
                    }
                }
            }
        },
    )
}
