package io.github.mangi.eta.ui.components.composer

import android.widget.Toast
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.document.DocumentCitation
import io.github.mangi.eta.agent.document.DocumentPreview
import io.github.mangi.eta.agent.document.DocumentShelf
import io.github.mangi.eta.agent.model.ComposerMemoryEntries
import io.github.mangi.eta.data.repository.AgentMemoryRepository
import io.github.mangi.eta.ui.app.composer.ComposerInlineTokenTracker
import io.github.mangi.eta.ui.app.composer.ReferenceCatalog
import io.github.mangi.eta.ui.components.EtaToastCenter
import io.github.mangi.eta.ui.components.ItemDescriptionDialog
import io.github.mangi.eta.ui.components.SecretMask
import io.github.mangi.eta.ui.model.ComposerInlineToken
import io.github.mangi.eta.ui.model.ComposerItemPayload
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 在已经打码的文本上加链接，绝不挤掉原来的打码区间或显示原值。 */
@Composable
internal fun referenceLinks(
    text: AnnotatedString,
    spans: List<SecretMask.Span>,
    references: List<ComposerInlineToken>,
): AnnotatedString {
    val host = LocalReferenceHost.current ?: return text
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val missingLabel = stringResource(R.string.composer_reference_deleted)
    val memoryLabel = stringResource(R.string.composer_reference_memory)
    var sheet by remember(text.text) { mutableStateOf<Pair<String, String>?>(null) }
    var document by remember(text.text) { mutableStateOf<Pair<DocumentCitation, String?>?>(null) }
    sheet?.let { ItemDescriptionDialog(it.first, it.second) { sheet = null } }
    document?.let { DocumentPreview(it.first, it.second) { document = null } }
    val colors = EtaTheme.colors
    val style = TextLinkStyles(SpanStyle(color = colors.onAccentSoft, background = colors.accentSoft))
    val markers = ComposerInlineTokenTracker.reconcile(references, text.text)
    val linked = AnnotatedString.Builder(text)
    for (token in markers) {
        if (spans.any { it.start < token.end && token.start < it.end }) continue
        val link = LinkAnnotation.Clickable("reference-${token.start}", style) {
            val value = token.payload
            val sources = host.sources(false)
            scope.launch {
                fun missing() = EtaToastCenter.show(context, missingLabel, Toast.LENGTH_SHORT)
                if (!ReferenceCatalog.available(context, sources, value)) {
                    missing()
                    return@launch
                }
                if (host.sources(false).conversationId != sources.conversationId) return@launch
                when (value) {
                    is ComposerItemPayload.ConversationRef -> host.openChat(value.conversationId)
                    is ComposerItemPayload.McpRef -> host.openMcp()
                    is ComposerItemPayload.MindVaultRef -> {
                        val memory = withContext(Dispatchers.IO) {
                            runCatching { ComposerMemoryEntries.from(AgentMemoryRepository.snapshot().content)[value.slug] }.getOrNull()
                        }
                        if (memory == null) missing()
                        else sheet = memoryLabel to SecretMask.mask(memory)
                    }
                    is ComposerItemPayload.FileRef -> {
                        if (DocumentShelf.alias(value.absolutePath) != null) {
                            document = DocumentCitation(value.absolutePath, title = value.displayName, highlight = false) to sources.conversationId
                        } else {
                            val body = ReferenceCatalog.projectPreview(context, sources, value)
                            if (body == null) missing()
                            else sheet = SecretMask.mask(value.displayName) to SecretMask.mask(body)
                        }
                    }
                    else -> Unit
                }
            }
        }
        linked.addLink(link, token.start, token.end)
    }
    return linked.toAnnotatedString()
}
