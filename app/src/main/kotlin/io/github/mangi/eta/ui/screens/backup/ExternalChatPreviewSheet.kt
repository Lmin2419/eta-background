package io.github.mangi.eta.ui.screens.backup

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.importer.ExternalChatPreview
import io.github.mangi.eta.data.importer.ExternalChatReader
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaProgressTrack
import io.github.mangi.eta.ui.components.EtaSheet
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class ExternalChatPreviewEntry(val active: Boolean, val open: () -> Unit)

private sealed interface PreviewState {
    data object Loading : PreviewState
    data class Ready(val items: List<ExternalChatPreview.Item>) : PreviewState
    data class Failed(val problem: ExternalChatReader.Problem?) : PreviewState
}

/** Explicit file picker and read-only preview. No database, model, or networking here. */
@Composable
internal fun rememberExternalChatPreview(context: Context): ExternalChatPreviewEntry {
    var uri by remember { mutableStateOf<Uri?>(null) }
    var state by remember(uri) { mutableStateOf<PreviewState>(PreviewState.Loading) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { chosen ->
        if (chosen != null) uri = chosen
    }

    LaunchedEffect(uri) {
        val selected = uri ?: return@LaunchedEffect
        state = try {
            val items = withContext(Dispatchers.IO) {
                val cancellation = currentCoroutineContext()
                context.contentResolver.openInputStream(selected)?.use { input ->
                    ExternalChatPreview.stage(context.cacheDir, input, check = cancellation::ensureActive).use { staged ->
                        staged.items
                    }
                } ?: throw java.io.IOException()
            }
            PreviewState.Ready(items)
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: ExternalChatReader.Rejected) {
            PreviewState.Failed(failure.problem)
        } catch (_: Exception) {
            PreviewState.Failed(null)
        }
    }

    if (uri != null) ExternalChatPreviewSheet(state, onClose = { uri = null })
    return ExternalChatPreviewEntry(active = uri != null, open = {
        launcher.launch(arrayOf("application/json", "application/zip", "application/octet-stream"))
    })
}

@Composable
private fun ExternalChatPreviewSheet(state: PreviewState, onClose: () -> Unit) {
    EtaSheet(
        show = true,
        title = stringResource(R.string.external_chat_preview_title),
        summary = stringResource(R.string.external_chat_preview_notice),
        onDismissRequest = onClose,
        scrollContent = true,
    ) {
        when (state) {
            PreviewState.Loading -> {
                EtaProgressTrack(null)
                Text(stringResource(R.string.external_chat_preview_loading),
                    style = MiuixTheme.textStyles.footnote1)
            }
            is PreviewState.Failed -> {
                val message = when (state.problem) {
                    ExternalChatReader.Problem.UNKNOWN_FORMAT -> R.string.external_chat_preview_unknown
                    ExternalChatReader.Problem.LIMIT -> R.string.external_chat_preview_limit
                    ExternalChatReader.Problem.INVALID, ExternalChatReader.Problem.UNSAFE_PATH,
                    ExternalChatReader.Problem.DUPLICATE_ENTRY -> R.string.external_chat_preview_invalid
                    null -> R.string.external_chat_preview_unreadable
                }
                Text(stringResource(message), color = MiuixTheme.colorScheme.error)
            }
            is PreviewState.Ready -> {
                val items = state.items
                Text(pluralStringResource(R.plurals.external_chat_preview_count, items.size, items.size))
                val range = remember(items) {
                    val dates = items.flatMap { listOfNotNull(it.createdAt, it.updatedAt) }
                    if (dates.isEmpty()) null else dates.min() to dates.max()
                }
                range?.let { (first, last) ->
                    val format = DateFormat.getDateInstance(DateFormat.MEDIUM)
                    Text(stringResource(R.string.external_chat_preview_dates, format.format(Date(first)),
                        format.format(Date(last))), style = MiuixTheme.textStyles.footnote1)
                }
                // Metadata only: no Markdown, links, tool blocks, image URIs or raw IDs.
                val displayed = items.take(20)
                displayed.forEach { item ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        val title = item.title.ifBlank { stringResource(R.string.external_chat_preview_untitled) }
                        Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val provider = stringResource(when(item.key.source) {
                            ExternalChatReader.Source.CHATGPT -> R.string.external_chat_preview_chatgpt
                            ExternalChatReader.Source.CLAUDE -> R.string.external_chat_preview_claude
                        })
                        Text(pluralStringResource(R.plurals.external_chat_preview_item, item.messageCount, provider, item.messageCount),
                            style = MiuixTheme.textStyles.footnote1)
                    }
                }
                if (items.size > displayed.size) Text(pluralStringResource(R.plurals.external_chat_preview_partial,
                    displayed.size, displayed.size),
                    style = MiuixTheme.textStyles.footnote1)
            }
        }
        EtaButton(
            text = stringResource(if (state == PreviewState.Loading) R.string.action_cancel else R.string.action_close),
            onClick = onClose,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        )
    }
}
