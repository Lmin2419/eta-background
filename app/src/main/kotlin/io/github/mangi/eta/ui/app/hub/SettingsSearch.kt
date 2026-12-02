package io.github.mangi.eta.ui.app.hub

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
internal fun SettingsSearchScreen(onNavigate: (AppRoute) -> Unit, onBack: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var firstVisit by rememberSaveable { mutableStateOf(true) }
    val results = rememberLazyListState()
    var resumeAtEnd by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    SettingsPageContent(
        context = LocalContext.current, onNavigate = { destination ->
            resumeAtEnd = results.canScrollBackward && !results.canScrollForward
            focusManager.clearFocus()
            onNavigate(destination)
        }, onBack = onBack, searchQuery = query, settingsList = results,
        hubList = { state, rows ->
            MiuixScaffold(title = stringResource(R.string.hub_settings_search), onBack = onBack) { padding, _, side ->
                Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()
                    .horizontalCutoutPadding().padding(horizontal = side)) {
                    EtaSearchField(query, { value ->
                        if (value != query) {
                            query = value
                            state.requestScrollToItem(0)
                        }
                    }, stringResource(R.string.hub_settings_search_hint),
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).focusRequester(focus),
                        onSearch = { focusManager.clearFocus() })
                    LazyColumn(state = state, modifier = Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(bottom = 16.dp), content = rows)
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
