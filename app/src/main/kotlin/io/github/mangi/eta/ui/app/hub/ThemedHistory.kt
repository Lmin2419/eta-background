package io.github.mangi.eta.ui.app.hub

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import java.time.Instant
import java.time.ZoneId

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

/** 手记首页按日期分组用（19 号方案起，三套主题自己的「浏览对话」页并进「全部对话」）。 */
internal fun journalEntriesByDate(conversations: List<ConversationSummaryUi>, zone: ZoneId) =
    conversations.filter { it.archivedAt == null && it.updatedAtMillis > 0 }
        .sortedByDescending { it.updatedAtMillis }
        .groupBy { Instant.ofEpochMilli(it.updatedAtMillis).atZone(zone).toLocalDate() }
