package io.github.mangi.eta.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.repository.ConversationSearchRepository
import io.github.mangi.eta.ui.model.AgentChatHomeUiState
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Text

internal class ChatFindState {
    var open by mutableStateOf(false)
    var query by mutableStateOf("")
    var pending by mutableStateOf<String?>(null)
    var highlight by mutableStateOf<String?>(null)
}

internal val LocalChatFind = staticCompositionLocalOf<ChatFindState?> { null }

@Composable
internal fun ChatFindDialog(find: ChatFindState, conversation: String, loaded: AgentChatHomeUiState) {
    val context = LocalContext.current
    val query = find.query.trim()
    var limit by remember(query) { mutableIntStateOf(40) }
    var attempt by remember { mutableIntStateOf(0) }
    var hits by remember(query, limit, attempt) { mutableStateOf<List<ConversationSearchRepository.Hit>?>(null) }
    var failed by remember(query, limit, attempt) { mutableStateOf(false) }
    LaunchedEffect(query, limit, attempt, loaded.messages, loaded.messageStartIndex) {
        if (query.isEmpty()) return@LaunchedEffect
        delay(180)
        try {
            hits = ConversationSearchRepository.messages(context, conversation, loaded, query, limit + 1)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }
    EtaWindowDialog(true, title = stringResource(R.string.find_chat_messages), onDismissRequest = { find.open = false }) {
        EtaSearchField(find.query, { find.query = it }, stringResource(R.string.find_chat_hint))
        val results = hits
        when {
            query.isEmpty() -> Unit
            failed -> EtaButton(stringResource(R.string.action_retry), onClick = { attempt++ })
            results == null -> Text(stringResource(R.string.conversation_loading), style = EtaTheme.type.footnote)
            results.isEmpty() -> Text(stringResource(R.string.trace_res_no_matches), style = EtaTheme.type.footnote)
            else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
                items(results.take(limit), key = { it.id }) { row ->
                    Column(Modifier.fillMaxWidth().clickable(role = Role.Button) {
                        find.pending = row.id
                        find.open = false
                    }.heightIn(min = 48.dp).padding(8.dp)) {
                        Text(stringResource(if (row.fromUser) R.string.find_chat_user else R.string.find_chat_assistant),
                            style = EtaTheme.type.caption, color = EtaTheme.colors.textSecondary)
                        Text(row.excerpt, style = EtaTheme.type.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (results.size > limit) item {
                    EtaButton(stringResource(R.string.find_chat_more), onClick = { limit += 40 })
                }
            }
        }
    }
}
