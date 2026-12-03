package io.github.mangi.eta.ui.app.hub

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaSearchField
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.theme.EtaTheme
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/** The sidebar and dashboard share a search backend. Only the visible search surface owns its query. */
@Composable
internal fun rememberHistorySearch(currentQuery: String, updateQuery: (String) -> Unit, initialQuery: String = ""): (String) -> Unit {
    var saved by rememberSaveable { mutableStateOf(initialQuery) }
    val update by rememberUpdatedState(updateQuery)
    DisposableEffect(Unit) {
        if (saved.isNotEmpty() || currentQuery.isNotEmpty()) update(saved)
        onDispose { if (saved.isNotEmpty()) update("") }
    }
    return { text ->
        saved = text
        update(text)
    }
}

@Composable
private fun BrowseHeader(title: String, back: () -> Unit, manage: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        ThemeAction(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.action_back), back)
        Text(title, Modifier.weight(1f), style = EtaTheme.type.headline, color = EtaTheme.colors.textPrimary)
        Text(stringResource(R.string.history_manage), Modifier.clip(EtaTheme.shapes.radiusSm)
            .clickable(role = Role.Button, onClick = manage).heightIn(min = 48.dp).wrapContentHeight()
            .padding(horizontal = 12.dp), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
    }
}

@Composable
internal fun FocusHistory(state: ConversationPaneUiState, actions: ChatHubActions, back: () -> Unit, manage: () -> Unit) {
    val search = rememberHistorySearch(state.searchQuery, actions.onSearchChange)
    val focus = remember { FocusRequester() }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    var firstVisit by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        if (firstVisit) {
            firstVisit = false
            focus.requestFocus()
        }
    }
    val recent = remember(state.conversations) {
        state.conversations.filter { it.archivedAt == null }.sortedByDescending { it.updatedAtMillis }
    }
    val rows = if (state.searchQuery.isBlank()) recent.take(6) else recent
    Column(Modifier.fillMaxSize().background(EtaTheme.colors.canvas).imePadding()) {
        BrowseHeader(stringResource(R.string.conversation_search_hint), back, manage)
        EtaSearchField(state.searchQuery, search, stringResource(R.string.conversation_search_hint),
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus), onSearch = { focusManager.clearFocus() })
        LazyColumn(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)) {
            if (state.searchQuery.isBlank() && rows.isNotEmpty()) item {
                Text(stringResource(R.string.history_recent), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
            }
            if (rows.isEmpty()) item {
                EmptyHistory(if (state.searchQuery.isBlank()) R.string.conversation_empty else R.string.conversation_no_results)
            }
            items(rows, key = { it.id }) { row ->
                Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { actions.onConversationSelected(row.id) }
                    .heightIn(min = 48.dp).padding(vertical = 11.dp)) {
                    Text(row.title, style = EtaTheme.type.rowTitle, color = EtaTheme.colors.textPrimary)
                    Text(row.preview, style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private enum class BoardFilter(val label: Int) {
    Recent(R.string.history_recent), Running(R.string.board_running), Pinned(R.string.conversation_section_pinned)
}

@Composable
internal fun BoardHistory(conversations: List<ConversationSummaryUi>, open: (String) -> Unit, back: () -> Unit, manage: () -> Unit) {
    var filter by rememberSaveable { mutableStateOf(BoardFilter.Recent) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val rows = remember(conversations, filter) {
        conversations.filter { row -> row.archivedAt == null && when (filter) {
            BoardFilter.Recent -> true
            BoardFilter.Running -> row.isActiveRun
            BoardFilter.Pinned -> row.isPinned
        } }.sortedByDescending { it.updatedAtMillis }
    }
    Column(Modifier.fillMaxSize().background(EtaTheme.colors.canvas)) {
        BrowseHeader(stringResource(R.string.board_browse), back, manage)
        Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 12.dp)) {
            BoardFilter.entries.forEach { item ->
                val active = filter == item
                Column(Modifier.selectable(active, role = Role.Tab) {
                    if (filter != item) {
                        filter = item
                        expanded = null
                    }
                }.heightIn(min = 48.dp).padding(horizontal = 10.dp), verticalArrangement = Arrangement.Center) {
                    Text(stringResource(item.label), style = EtaTheme.type.subhead,
                        color = if (active) EtaTheme.colors.textPrimary else EtaTheme.colors.textSecondary)
                    if (active) Spacer(Modifier.padding(top = 3.dp).size(24.dp, 2.dp).background(EtaTheme.colors.accent))
                }
            }
        }
        key(filter) {
            LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                if (rows.isEmpty()) item { EmptyHistory(R.string.board_no_matches) }
                items(rows, key = { it.id }) { row ->
                    val active = expanded == row.id
                    val motion = EtaTheme.motion
                    val sizeMotion = if (motion.reduceMotion) Modifier else
                        Modifier.animateContentSize(tween(motion.short, easing = motion.standard))
                    Column(Modifier.fillMaxWidth().then(sizeMotion)) {
                        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = if (active) null else row.id }
                            .semantics { selected = active }.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(row.title, Modifier.weight(1f), style = EtaTheme.type.rowTitle, color = EtaTheme.colors.textPrimary)
                            Text(row.timeLabel, Modifier.padding(start = 8.dp), style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
                        }
                        if (active) {
                            Text(row.preview, style = EtaTheme.type.body, color = EtaTheme.colors.textSecondary,
                                maxLines = 4, overflow = TextOverflow.Ellipsis)
                            Text(stringResource(R.string.overlay_open_conversation), Modifier.clip(EtaTheme.shapes.radiusSm)
                                .clickable(role = Role.Button) { open(row.id) }.heightIn(min = 48.dp).wrapContentHeight(),
                                style = EtaTheme.type.subhead, color = EtaTheme.colors.accent)
                        }
                        Spacer(Modifier.fillMaxWidth().height(1.dp).background(EtaTheme.colors.outline))
                    }
                }
            }
        }
    }
}

internal fun journalEntriesByDate(conversations: List<ConversationSummaryUi>, zone: ZoneId) =
    conversations.filter { it.archivedAt == null && it.updatedAtMillis > 0 }
        .sortedByDescending { it.updatedAtMillis }
        .groupBy { Instant.ofEpochMilli(it.updatedAtMillis).atZone(zone).toLocalDate() }

@Composable
internal fun JournalIndex(conversations: List<ConversationSummaryUi>, selectedDay: Long, choose: (Long) -> Unit,
    open: (String) -> Unit, back: () -> Unit, manage: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val byDate = remember(conversations, zone) { journalEntriesByDate(conversations, zone) }
    val months = remember(byDate) { byDate.entries.groupBy { YearMonth.from(it.key) } }
    val indexScroll = rememberLazyListState()
    var showingDay by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = showingDay) { showingDay = false }
    val locale = LocalConfiguration.current.locales[0]
    fun format(skeleton: String) = DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, skeleton), locale)
    val monthLabel = remember(locale) { format("yMMMM") }
    val dayLabel = remember(locale) { format("MMMEd") }
    Column(Modifier.fillMaxSize().background(EtaTheme.colors.canvas)) {
        if (showingDay) {
            val day = LocalDate.ofEpochDay(selectedDay)
            val fullDay = remember(locale) { format("yMMMd") }
            BrowseHeader(fullDay.format(day), { showingDay = false }, manage)
            LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                journalDayEntries(byDate[day].orEmpty(), open)
            }
            return@Column
        }
        BrowseHeader(stringResource(R.string.journal_date_index), back, manage)
        LazyColumn(state = indexScroll, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            if (months.isEmpty()) item { EmptyHistory(R.string.conversation_empty) }
            months.forEach { (month, days) ->
                item(key = month.toString()) {
                    Text(monthLabel.format(month.atDay(1)), Modifier.padding(top = 16.dp, bottom = 4.dp),
                        style = EtaTheme.type.headline, color = EtaTheme.colors.textPrimary)
                }
                items(days, key = { it.key.toEpochDay() }) { (day, entries) ->
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) {
                        choose(day.toEpochDay())
                        showingDay = true
                    }
                        .semantics { selected = day.toEpochDay() == selectedDay }.heightIn(min = 56.dp)
                        .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(dayLabel.format(day), style = EtaTheme.type.subhead, color = EtaTheme.colors.textPrimary)
                            Text(entries.first().title, style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp), tint = EtaTheme.colors.textSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyHistory(label: Int) {
    Text(stringResource(label), Modifier.padding(vertical = 20.dp), style = EtaTheme.type.body, color = EtaTheme.colors.textSecondary)
}
