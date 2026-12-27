package io.github.mangi.eta.ui.app.hub

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.repository.ConversationSearchRepository.Title
import io.github.mangi.eta.ui.components.ChatCommand
import io.github.mangi.eta.ui.components.ChatCommandKind
import io.github.mangi.eta.ui.components.matchingCommands
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import io.github.mangi.eta.data.library.LibraryEntry
import io.github.mangi.eta.data.library.LibraryState
import io.github.mangi.eta.ui.library.filterLibrary
import top.yukonga.miuix.kmp.basic.Text

internal class GlobalSearchSources(
    val refresh: () -> Unit,
    val conversations: suspend (String) -> List<Title>,
    val commands: () -> List<ChatCommand>,
    val openChat: (String) -> Unit,
    val draft: (ChatCommand) -> Unit,
    val creations: Flow<LibraryState>? = null,
    val openCreation: (LibraryEntry, String) -> Unit = { _, _ -> },
)

internal data class SearchRow(val id: String, val title: String, val open: () -> Unit)
internal data class SearchGroup(val label: Int, val rows: List<SearchRow>)
internal data class GlobalResults(
    val groups: List<SearchGroup>,
    val complete: Boolean,
    val failed: Boolean,
    val creationsComplete: Boolean = true,
    val creationsFailed: Boolean = false,
) {
    // A partial search (or failed source) is not evidence that every category is empty.
    val permitsEmptyState: Boolean
        get() = complete && creationsComplete && !failed && !creationsFailed && groups.all { it.rows.isEmpty() }
}

@Composable
internal fun globalSearchGroups(query: String, sources: GlobalSearchSources): GlobalResults {
    val current by rememberUpdatedState(sources)
    var chats by remember(query) { mutableStateOf(emptyList<Title>()) }
    var complete by remember(query) { mutableStateOf(false) }
    var failed by remember(query) { mutableStateOf(false) }
    LaunchedEffect(Unit) { current.refresh() }
    LaunchedEffect(query) {
        try {
            chats = current.conversations(query)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            failed = true
        }
        complete = true
    }
    val catalog by remember { derivedStateOf { current.commands() } }
    val matched = remember(catalog, query) { matchingCommands(catalog, query) }
    fun commands(kind: ChatCommandKind) = matched.filter { it.kind == kind }.map { item ->
        SearchRow(item.key, item.name) { current.draft(item) }
    }
    // Flow is remembered at the route; changing a non-empty query filters recent
    // metadata locally. The collection stops when the query clears or the page leaves.
    val creations = sources.creations?.collectAsState(LibraryState())?.value ?: LibraryState(scanning = false)
    val matchedCreations = remember(creations.entries, query) { filterLibrary(creations.entries, null, query) }
    val unnamed = stringResource(R.string.desktop_untitled)
    return GlobalResults(listOf(
        SearchGroup(R.string.search_chats, chats.map { chat -> SearchRow(chat.id, chat.text.ifBlank { unnamed }) { current.openChat(chat.id) } }),
        SearchGroup(R.string.search_tasks, commands(ChatCommandKind.Task)),
        SearchGroup(R.string.search_skills, commands(ChatCommandKind.Skill)),
        SearchGroup(R.string.artifact_library_title, matchedCreations.map { item ->
            SearchRow(item.id, item.title.ifBlank { unnamed }) { current.openCreation(item, query) }
        }),
    ), complete, failed, !creations.scanning, creations.failed)
}

internal fun globalResultIndex(groups: List<SearchGroup>, expanded: Set<Int>, key: String): Int? {
    var index = 0
    for ((label, rows) in groups) {
        if (rows.isEmpty()) continue
        index++ // Group heading.
        val visible = if (label in expanded) rows else rows.take(3)
        val match = visible.indexOfFirst { "global-$label-${it.id}" == key }
        if (match >= 0) return index + match
        index += visible.size
        if (visible.size < rows.size) index++
    }
    return null
}

internal fun LazyListScope.globalRows(
    groups: List<SearchGroup>, expanded: Set<Int>, expand: (Int) -> Unit, failed: Boolean,
    creationsFailed: Boolean = false, settingsMatched: Boolean = true, onOpen: (String) -> Unit,
) {
    for ((label, rows) in groups) {
        if (rows.isEmpty()) continue
        item(key = "global-heading-$label") { SearchHeading(label) }
        val visible = if (label in expanded) rows else rows.take(3)
        items(visible, key = { "global-$label-${it.id}" }) { row ->
            Text(row.title, Modifier.fillMaxWidth().clickable {
                onOpen("global-$label-${row.id}")
                row.open()
            }
                .heightIn(min = 48.dp).padding(horizontal = 22.dp, vertical = 10.dp),
                style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (visible.size < rows.size) item(key = "global-more-$label") {
            Text(stringResource(R.string.search_show_all, rows.size), Modifier.fillMaxWidth().clickable { expand(label) }
                .heightIn(min = 48.dp).padding(horizontal = 22.dp, vertical = 10.dp),
                style = EtaTheme.type.subhead, color = EtaTheme.colors.textSecondary)
        }
    }
    if (failed) item { Text(stringResource(R.string.search_chats_unavailable), Modifier.padding(16.dp),
        color = EtaTheme.colors.textSecondary, style = EtaTheme.type.subhead) }
    if (creationsFailed) item(key = "global-creations-unavailable") {
        Text(stringResource(R.string.artifact_library_failed), Modifier.padding(16.dp), color = EtaTheme.colors.textSecondary, style = EtaTheme.type.subhead)
    }
    if (settingsMatched && groups.any { it.rows.isNotEmpty() }) item(key = "global-settings") { SearchHeading(R.string.search_settings_group) }
}

@Composable
private fun SearchHeading(label: Int) = Text(stringResource(label),
    Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
