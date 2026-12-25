package io.github.mangi.eta.ui.ask

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.runtime.AgentConversationIdentity
import io.github.mangi.eta.agent.runtime.AgentEvent
import io.github.mangi.eta.agent.runtime.AgentExternalArchivePayload
import io.github.mangi.eta.agent.runtime.AgentRunArchiveStore
import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.agent.runtime.AgentRuntimeWire
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val AnswerLimit = 24_000

internal data class AskReply(
    val id: String,
    val command: String,
    val body: String = "",
    val busy: Boolean = true,
    val failed: Boolean = false,
    val replace: Boolean = false,
) {
    val complete get() = !busy && !failed && body.isNotBlank()

    fun delta(event: AgentEvent): AskReply {
        if (!busy || event !is AgentEvent.AssistantBlockDelta || event.kind != AgentEvent.AssistantBlockKind.TEXT ||
            body.length >= AnswerLimit) return this
        return copy(body = body + event.delta.take(AnswerLimit - body.length))
    }

    fun finished(text: String, editableRewrite: Boolean): AskReply {
        val result = text.take(AnswerLimit).dropLastWhile { it.isHighSurrogate() }
        return copy(body = result.ifBlank { body }, busy = false, failed = result.isBlank(),
            replace = editableRewrite && result.isNotBlank() && result == text)
    }

    /** The importer seeds the user message separately. Only the assistant belongs in the transcript. */
    fun archive(selection: String): AgentRunArchiveStore.ArchivedRun {
        check(complete)
        val question = command + "\n\n" + selection
        val payload = AgentExternalArchivePayload(question, id, command.take(64)).toJson()
        val assistant = AgentModelClient.ConversationMessage("assistant", body, messageId = "assistant-$id")
        return AgentRunArchiveStore.ArchivedRun(
            AgentRuntimeWire.EntryHandoff(id, AgentConversationIdentity.ASK_CARD_SOURCE, payload),
            emptyList(), AgentRuntimeWire.RunResult(id, true, body, transcript = listOf(assistant)),
            System.currentTimeMillis(),
        )
    }
}

/** Tied to the card's lifetime. A new window observes the same response after a resize. */
internal class AskSession : ViewModel() {
    private val response = MutableStateFlow<AskReply?>(null)
    val reply = response.asStateFlow()
    private var controller: AgentRunController? = null
    var opening by mutableStateOf(false)
        private set
    var openError by mutableStateOf<Int?>(null)
        private set
    var ready by mutableStateOf(false)
        private set

    fun submit(command: String, selection: String, editableRewrite: Boolean, policy: String) {
        if (command.isBlank() || response.value?.busy == true || opening) return
        val active = AgentRunController()
        controller = active
        val request = AskReply(UUID.randomUUID().toString(), command.trim())
        response.value = request
        openError = null
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    AgentModelClient.complete(
                        config = AgentModelClient.loadConfig(),
                        prompt = request.command + "\n" + JSONObject().put("quotation", selection),
                        extraSystemContext = policy,
                        toolExecutor = { AgentModelClient.ToolResult("{}") },
                        toolFilter = { JSONArray() }, maxRounds = 1, runController = active,
                        onEvent = { event ->
                            val current = response.value
                            if (current?.id == request.id) response.value = current.delta(event)
                        },
                    ).content
                }
                response.value = request.finished(result, editableRewrite)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                response.value = response.value?.copy(busy = false, failed = true)
            } finally {
                if (controller === active) controller = null
            }
        }
    }

    fun prepare(context: Context, selection: String, files: List<Uri>) {
        if (opening || response.value?.busy == true) return
        opening = true
        openError = null
        val app = context.applicationContext
        val answer = response.value?.takeIf { it.complete }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    // Open the descriptor only on confirmation. Streaming providers need not advertise a size.
                    for (uri in files) checkNotNull(app.contentResolver.openAssetFileDescriptor(uri, "r")).use { }
                    if (answer != null) AgentRunArchiveStore.add(app, answer.archive(selection))
                }
                ready = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                launchFailed(files.isNotEmpty())
            }
        }
    }

    fun launchFailed(share: Boolean) {
        ready = false
        opening = false
        openError = if (share) R.string.ask_unreadable else R.string.ask_open_error
    }

    override fun onCleared() { controller?.cancel() }
}
