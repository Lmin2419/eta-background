package io.github.mangi.eta.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.repository.ConversationSearchRepository
import io.github.mangi.eta.ui.model.AgentChatHomeUiState
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

internal class ChatFindState {
    var open by mutableStateOf(false)
    var query by mutableStateOf("")
    var pending by mutableStateOf<String?>(null)
    var highlight by mutableStateOf<String?>(null)
    var hits by mutableStateOf(emptyList<ConversationSearchRepository.Hit>())
    var current by mutableIntStateOf(0)
    var failed by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var limit by mutableIntStateOf(40)
    var more by mutableStateOf(false)
    var attempt by mutableIntStateOf(0)
    fun move(step: Int) {
        if (hits.isEmpty()) return
        if (step > 0 && current == hits.lastIndex && more) { limit += 40; current++; return }
        current = Math.floorMod(current + step, hits.size)
        pending = hits[current].id
    }
    fun edit(value: String) {
        query = value; current = 0; limit = 40; hits = emptyList(); more = false
        pending = null; highlight = null; failed = false
    }
    fun close() { open = false; edit("") }
}

internal val LocalChatFind = staticCompositionLocalOf<ChatFindState?> { null }

@Composable
internal fun ChatFindHeader(find: ChatFindState, conversation: String, loaded: AgentChatHomeUiState) {
    val context = LocalContext.current
    val input = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { input.requestFocus(); keyboard?.show() }
    val query = find.query.trim()
    LaunchedEffect(query, conversation, find.limit, find.attempt, loaded.messages, loaded.messageStartIndex) {
        find.loading = query.isNotEmpty(); find.failed = false
        if (query.isEmpty()) return@LaunchedEffect
        delay(180)
        try {
            val found = ConversationSearchRepository.messages(context, conversation, loaded, query, find.limit + 1)
            val old = find.hits.getOrNull(find.current)?.id
            find.more = found.size > find.limit
            find.hits = found.take(find.limit)
            find.current = find.current.coerceIn(0, find.hits.lastIndex.coerceAtLeast(0))
            val match = find.hits.getOrNull(find.current)?.id
            if (old != match) find.pending = match
            find.loading = false
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { find.loading = false; find.failed = true }
    }
    BackHandler { find.close() }
    EtaSearchField(find.query, find::edit, stringResource(R.string.find_chat_hint),
        Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 6.dp).focusRequester(input),
        onSearch = { find.move(1) })
}

@Composable
internal fun ChatFindControls(find: ChatFindState, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        EtaIconButton(onClick = { find.move(-1) }, enabled = find.hits.isNotEmpty()) {
            Icon(EtaSymbols.ArrowUpward, stringResource(R.string.hig_previous_match))
        }
        EtaIconButton(onClick = { find.move(1) }, enabled = find.hits.isNotEmpty()) {
            Icon(EtaSymbols.ArrowDownward, stringResource(R.string.hig_next_match))
        }
        val status = when {
            find.hits.isNotEmpty() -> stringResource(R.string.hig_match_number, find.current + 1, find.hits.size) + if (find.more) "+" else ""
            find.loading -> stringResource(R.string.conversation_loading)
            find.query.isNotBlank() && !find.failed -> stringResource(R.string.trace_res_no_matches)
            else -> ""
        }
        Text(status, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, style = EtaTheme.type.footnote)
        if (find.failed) EtaButton(stringResource(R.string.action_retry), { find.attempt++ }, kind = EtaButtonKind.Ghost)
        EtaButton(stringResource(R.string.action_done), find::close, kind = EtaButtonKind.Ghost)
    }
}
