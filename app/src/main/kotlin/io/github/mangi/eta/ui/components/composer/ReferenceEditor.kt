@file:OptIn(ExperimentalFoundationApi::class)

package io.github.mangi.eta.ui.components.composer

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.composer.*
import io.github.mangi.eta.ui.components.ChatCommand
import io.github.mangi.eta.ui.components.ChatCommandKind
import io.github.mangi.eta.ui.components.ChatCommandMenu
import io.github.mangi.eta.ui.components.EtaToastCenter
import io.github.mangi.eta.ui.model.*
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class ReferenceHost(
    val sources: (home: Boolean) -> ReferenceSources,
    val dispatch: (List<ComposerInlineToken>, () -> Unit) -> Unit,
    val restored: () -> List<ComposerInlineToken>,
    val openChat: (String) -> Unit,
    val openMcp: () -> Unit,
)

internal val LocalReferenceHost = staticCompositionLocalOf<ReferenceHost?> { null }

internal class ReferenceBuffer(initial: List<ComposerInlineToken> = emptyList()) {
    var tokens by mutableStateOf(initial)

    fun remove(field: TextFieldState, token: ComposerInlineToken): Boolean {
        if (token !in ComposerInlineTokenTracker.reconcile(tokens, field.text.toString())) return false
        field.edit { delete(token.start, token.end); selection = TextRange(token.start) }
        tokens = tokens.filter { it.end <= token.start } +
            ReferenceTokens.shift(tokens.filter { it.start >= token.end }, token.start - token.end)
        return true
    }

    companion object {
        val saver = Saver<ReferenceBuffer, String>(
            save = { ReferenceTokens.encode(it.tokens) },
            restore = { ReferenceBuffer(ReferenceTokens.decode(it)) },
        )
    }
}

internal class ReferenceEditor(
    val buffer: ReferenceBuffer,
    val input: InputTransformation,
    val output: OutputTransformation,
    val semantics: Modifier,
    val menu: ChatCommandMenu?,
    val submit: (String, (String) -> Unit) -> Unit,
    val restore: (String) -> Unit,
    val recall: (() -> Unit) -> Unit,
)

internal val ReferenceKind.commandKind: ChatCommandKind get() = when (this) {
    ReferenceKind.File -> ChatCommandKind.File
    ReferenceKind.Conversation -> ChatCommandKind.Conversation
    ReferenceKind.Mcp -> ChatCommandKind.Mcp
    ReferenceKind.Memory -> ChatCommandKind.Memory
}

internal val ComposerItemPayload.referenceKind: ReferenceKind get() = when (this) {
    is ComposerItemPayload.FileRef -> ReferenceKind.File
    is ComposerItemPayload.ConversationRef -> ReferenceKind.Conversation
    is ComposerItemPayload.McpRef -> ReferenceKind.Mcp
    else -> ReferenceKind.Memory
}

@Composable
internal fun rememberReferenceEditor(
    field: TextFieldState,
    focused: Boolean,
    home: Boolean = false,
    enabled: Boolean = true,
    incoming: ReferenceBuffer? = null,
): ReferenceEditor? {
    val host = LocalReferenceHost.current ?: return null
    if (!enabled) return null
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val buffer = rememberSaveable(field, saver = ReferenceBuffer.saver) {
        incoming ?: ReferenceBuffer(if (home) emptyList() else ComposerInlineTokenTracker.reconcile(host.restored(), field.text.toString()))
    }
    val input = remember(field, buffer) {
        InputTransformation {
            if (changes.changeCount == 1 && buffer.tokens.isNotEmpty()) {
                val old = changes.getOriginalRange(0)
                val new = changes.getRange(0)
                val decision = ComposerInlineTokenTracker.evaluateInputChange(
                    buffer.tokens, null, old.min, old.max, new.min, new.max, asCharSequence().toString(), false,
                )
                decision.expandDeleteRange?.let { range ->
                    ComposerInlineTokenTracker.remainingBufferDeleteBounds(range, old.min, old.max, length)?.let {
                        delete(it.first, it.second)
                        selection = TextRange(it.first)
                    }
                }
                buffer.tokens = decision.tokens
            }
        }
    }
    val colors = EtaTheme.colors
    val output = remember(colors, buffer) {
        OutputTransformation {
            for (token in buffer.tokens) {
                if (token.end <= length && asCharSequence().regionMatches(token.start, token.displayText, 0, token.displayText.length)) {
                    addStyle(SpanStyle(color = colors.onAccentSoft, background = colors.accentSoft), token.start, token.end)
                }
            }
        }
    }
    LaunchedEffect(field, buffer) {
        snapshotFlow { field.text.toString() to field.selection }.collect { (text, cursor) ->
            if (field.composition != null) return@collect
            buffer.tokens = ComposerInlineTokenTracker.reconcile(buffer.tokens, text)
            val inside = buffer.tokens.firstOrNull { cursor.collapsed && cursor.start > it.start && cursor.end < it.end }
            if (inside != null) field.edit {
                selection = TextRange(if (cursor.start - inside.start < inside.end - cursor.start) inside.start else inside.end)
            }
        }
    }
    val hit by remember(field, focused, buffer) { derivedStateOf {
        if (focused) ComposerTriggerDetector.detect(
            field.text.toString(), field.selection.start, field.selection.end,
            guard = ComposerTriggerGuard.CLAIMED, inlineTokens = buffer.tokens,
        ) else null
    } }
    var dismissed by remember(field) { mutableStateOf<ComposerTriggerHit?>(null) }
    LaunchedEffect(hit) { if (dismissed != hit) dismissed = null }
    val active = hit?.takeIf { it != dismissed }
    val catalog = if (active == null) null else key(field, host, home) {
        produceState<ReferenceIndex?>(null) {
            val options = ReferenceCatalog.load(context, host.sources(home))
            value = withContext(Dispatchers.Default) { ReferenceIndex(options) }
        }.value
    }
    var expanded by remember(active) { mutableStateOf(emptySet<ReferenceKind>()) }
    var selected by remember(active) { mutableIntStateOf(0) }
    var blocked by remember(active) { mutableStateOf(false) }
    val query = active?.query.orEmpty()
    val sections = when {
        active == null || catalog == null -> emptyList()
        catalog.immediate(query, expanded) -> remember(catalog, query) { catalog.search(query, emptySet()) }
        else -> key(catalog, query) {
            // 展开时保留同一查询的首屏和读屏焦点，换词就丢弃旧结果。
            val requested = expanded
            val preview = remember {
                if (catalog.immediate(query, emptySet())) catalog.search(query, emptySet()) else emptyList()
            }
            produceState(preview, requested) {
                value = withContext(Dispatchers.Default) { catalog.search(query, requested) }
            }.value
        }
    }
    val rows = remember(sections, resources) {
        buildList {
            for ((kind, choices, more) in sections) {
                choices.forEach { choice -> add(ChatCommand(kind.commandKind, choice.key, choice.title)) }
                if (more) add(ChatCommand(kind.commandKind, "more", resources.getString(R.string.composer_reference_more)))
            }
        }
    }
    val menu = if (active == null || rows.isEmpty()) null else ChatCommandMenu(
        items = rows,
        active = selected.coerceIn(rows.indices),
        highlight = { selected = it },
        choose = select@{ command ->
            if (active != hit) return@select
            if (command.id == "more") {
                expanded = expanded + ReferenceKind.entries.first { it.commandKind == command.kind }
                return@select
            }
            val choice = sections.firstOrNull { it.kind.commandKind == command.kind }
                ?.rows?.firstOrNull { it.key == command.id } ?: return@select
            val next = ComposerInlineTokenTracker.insertToken(
                buffer.tokens, active.triggerStart, active.end, choice.label, "", ComposerTriggerKind.AT,
                false, ComposerTokenDeletePolicy.ATOMIC_ONE_STEP, choice.payload,
            )
            if (!ReferenceTokens.withinLimit(next)) { blocked = true; return@select }
            field.edit {
                replace(active.triggerStart, active.end, choice.label)
                selection = TextRange(active.triggerStart + choice.label.length)
            }
            buffer.tokens = next
        },
        dismiss = { dismissed = active },
        references = true, atLimit = blocked,
    )
    val semantics = Modifier.semantics {
        if (buffer.tokens.isNotEmpty()) {
            stateDescription = buffer.tokens.joinToString { token ->
                resources.getString(R.string.composer_reference_announce, resources.getString(token.payload.referenceKind.commandKind.label), token.displayText)
            }
            customActions = buffer.tokens.map { token ->
                CustomAccessibilityAction(resources.getString(R.string.composer_reference_remove, token.displayText)) { buffer.remove(field, token) }
            }
        }
    }
    var checking by remember(field) { mutableStateOf(false) }
    return ReferenceEditor(buffer, input, output, semantics, menu, submit = submit@{ raw, send ->
        if (checking) return@submit
        val original = field.text.toString()
        val typed = raw.trim()
        val trimmed = raw.length - raw.trimStart().length
        val selectedTokens = ReferenceTokens.shift(ComposerInlineTokenTracker.reconcile(buffer.tokens, raw), -trimmed)
        if (selectedTokens.isEmpty() && '@' !in typed && '＠' !in typed) { send(raw); return@submit }
        val sources = host.sources(home)
        val tokens = ReferenceTokens.withTypedIds(typed, selectedTokens, sources.conversations, sources.conversationId)
        if (tokens.isEmpty()) { send(raw); return@submit }
        if (!ReferenceTokens.withinLimit(tokens)) {
            EtaToastCenter.show(context, resources.getString(R.string.composer_reference_limit), Toast.LENGTH_SHORT)
            return@submit
        }
        checking = true
        scope.launch {
            try {
                val missing = tokens.firstOrNull { !ReferenceCatalog.available(context, sources, it.payload) }
                if (field.text.toString() != original || host.sources(home).conversationId != sources.conversationId) return@launch
                if (missing != null) {
                    buffer.tokens = ReferenceTokens.shift(tokens, trimmed)
                    field.edit { selection = TextRange(missing.start + trimmed, missing.end + trimmed) }
                    EtaToastCenter.show(context, resources.getString(R.string.composer_reference_missing), Toast.LENGTH_LONG)
                    return@launch
                }
                host.dispatch(tokens) { send(typed) }
            } finally {
                checking = false
            }
        }
    }, restore = { text ->
        buffer.tokens = ComposerInlineTokenTracker.reconcile(host.restored(), text)
    }, recall = { callback -> host.dispatch(buffer.tokens, callback) })
}
