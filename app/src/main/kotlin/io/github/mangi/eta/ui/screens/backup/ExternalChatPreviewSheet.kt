package io.github.mangi.eta.ui.screens.backup

import java.io.IOException
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.importer.ExternalChatPreview
import io.github.mangi.eta.data.importer.ExternalChatReader
import io.github.mangi.eta.ui.components.EtaAnimatedContent
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.components.EtaProgressTrack
import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.components.EtaToastCenter
import io.github.mangi.eta.ui.theme.EtaTheme
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Text

/** 写入选中的对话；进度回调在后台线程。 */
internal typealias ImportChats =
    suspend (ExternalChatPreview, Set<ExternalChatPreview.Key>, (Int) -> Unit) -> ExternalChatPreview.Receipt

internal data class ExternalChatPreviewEntry(val active: Boolean, val open: () -> Unit)

private sealed interface PreviewState {
    data object Loading : PreviewState
    data class Ready(val preview: ExternalChatPreview) : PreviewState
    data class Importing(val done: Int, val total: Int) : PreviewState
    data class Failed(val message: String) : PreviewState
}

/** 选导出文件 → 列出里面的对话 → 勾选 → 写进本机。文件先原样存一份在私有目录里读，关掉面板就删。 */
@Composable
internal fun rememberExternalChatPreview(context: Context, onImport: ImportChats): ExternalChatPreviewEntry {
    var uri by remember { mutableStateOf<Uri?>(null) }
    var state by remember(uri) { mutableStateOf<PreviewState>(PreviewState.Loading) }
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { chosen ->
        if (chosen != null) uri = chosen
    }
    val staged = remember(uri) { StagedPreview() }
    DisposableEffect(staged) { onDispose { staged.release() } }

    LaunchedEffect(uri) {
        val selected = uri ?: return@LaunchedEffect
        state = try {
            withContext(Dispatchers.IO) {
                val cancellation = currentCoroutineContext()
                val preview = context.contentResolver.openInputStream(selected)?.use { input ->
                    ExternalChatPreview.stage(context.cacheDir, input, check = cancellation::ensureActive)
                } ?: throw IOException()
                staged.hold(preview)
                PreviewState.Ready(preview)
            }
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: ExternalChatReader.Rejected) {
            PreviewState.Failed(context.getString(when (failure.problem) {
                ExternalChatReader.Problem.UNKNOWN_FORMAT -> R.string.external_chat_preview_unknown
                ExternalChatReader.Problem.LIMIT -> R.string.external_chat_preview_limit
                ExternalChatReader.Problem.INVALID, ExternalChatReader.Problem.UNSAFE_PATH,
                ExternalChatReader.Problem.DUPLICATE_ENTRY -> R.string.external_chat_preview_invalid
            }))
        } catch (_: Exception) {
            PreviewState.Failed(context.getString(R.string.external_chat_preview_unreadable))
        }
    }

    if (uri != null) ExternalChatPreviewSheet(state, onClose = { uri = null }) { preview, selected ->
        state = PreviewState.Importing(0, selected.size)
        staged.busy = true
        scope.launch {
            try {
                val receipt = onImport(preview, selected) { done -> scope.launch { state = PreviewState.Importing(done, selected.size) } }
                val message = context.resources.getQuantityString(R.plurals.external_chat_import_done, receipt.imported, receipt.imported) +
                    if (receipt.skipped > 0) context.getString(R.string.external_chat_import_known, receipt.skipped) else ""
                EtaToastCenter.show(context, message, Toast.LENGTH_LONG)
                uri = null
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                state = PreviewState.Failed(failure.message?.takeIf { failure is IllegalStateException }
                    ?: context.getString(R.string.external_chat_import_failed))
            } finally {
                staged.finish()
            }
        }
    }
    return ExternalChatPreviewEntry(active = uri != null, open = { launcher.launch(arrayOf("*/*")) })
}

/** 暂存文件的归属：面板关了就删，正在写入时等写完再删。 */
private class StagedPreview {
    @Volatile var busy = false
    private var preview: ExternalChatPreview? = null
    private var released = false

    @Synchronized fun hold(value: ExternalChatPreview) {
        if (released) value.close() else preview = value
    }

    @Synchronized fun release() {
        released = true
        if (!busy) preview?.close()
    }

    @Synchronized fun finish() {
        busy = false
        preview?.close()
    }
}

@Composable
private fun ExternalChatPreviewSheet(
    state: PreviewState, onClose: () -> Unit,
    onImport: (ExternalChatPreview, Set<ExternalChatPreview.Key>) -> Unit,
) {
    val importing = state is PreviewState.Importing
    EtaSheet(
        show = true,
        title = stringResource(R.string.external_chat_preview_title),
        initiallyExpanded = true, allowDismiss = !importing,
        insideMargin = DpSize(0.dp, 16.dp),
        onDismissRequest = onClose,
    ) {
        Text(stringResource(R.string.external_chat_preview_notice),
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 12.dp),
            style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        // 读完、开始搬、搬不成，几个样子之间淡过去；进度在走时不重来。
        EtaAnimatedContent(state, contentKey = { it::class }, label = "chat_import") { state -> when (state) {
            is PreviewState.Ready -> ExternalChatPicker(state.preview) { onImport(state.preview, it) }
            else -> Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (state) {
                    is PreviewState.Failed -> Text(state.message, style = EtaTheme.type.body, color = EtaTheme.colors.dangerText)
                    is PreviewState.Importing -> {
                        EtaProgressTrack(state.done.toFloat() / state.total.coerceAtLeast(1))
                        Text(stringResource(R.string.external_chat_import_progress, state.done, state.total),
                            style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
                    }
                    else -> {
                        EtaProgressTrack(null)
                        Text(stringResource(R.string.external_chat_preview_loading),
                            style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
                    }
                }
            }
        } }
    }
}

/** 默认全选；只列有文字的对话，新的在前。 */
@Composable
private fun ExternalChatPicker(preview: ExternalChatPreview, onConfirm: (Set<ExternalChatPreview.Key>) -> Unit) {
    val items = remember(preview) {
        preview.items.filter { it.messageCount > 0 }.sortedByDescending { it.updatedAt ?: it.createdAt ?: 0L }
    }
    var selected by remember(preview) { mutableStateOf(items.mapTo(HashSet()) { it.key }.toSet()) }
    val all = items.isNotEmpty() && selected.size == items.size
    val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } * 0.66f
    val format = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val colors = EtaTheme.colors
    Column(Modifier.fillMaxWidth().height(height).navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(pluralStringResource(R.plurals.external_chat_preview_count, items.size, items.size) +
                if (preview.unreadable > 0) stringResource(R.string.external_chat_import_unreadable, preview.unreadable) else "",
                Modifier.weight(1f), style = EtaTheme.type.footnote, color = colors.textSecondary)
            EtaButton(stringResource(if (all) R.string.page_select_none_ba20eb else R.string.page_select_all_3e44b2),
                { selected = if (all) emptySet() else items.mapTo(HashSet()) { it.key } },
                enabled = items.isNotEmpty(), kind = EtaButtonKind.Ghost)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(items, key = { "${it.key.source}:${it.key.id}" }) { item ->
                val checked = item.key in selected
                fun toggle() { selected = if (checked) selected - item.key else selected + item.key }
                Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) { toggle() }
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(item.title.ifBlank { stringResource(R.string.external_chat_preview_untitled) },
                            style = EtaTheme.type.rowTitle, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val source = stringResource(when (item.key.source) {
                            ExternalChatReader.Source.CHATGPT -> R.string.external_chat_preview_chatgpt
                            ExternalChatReader.Source.CLAUDE -> R.string.external_chat_preview_claude
                        })
                        val date = (item.updatedAt ?: item.createdAt)?.let { " · " + format.format(Date(it)) }.orEmpty()
                        Text(pluralStringResource(R.plurals.external_chat_preview_item, item.messageCount, source, item.messageCount) + date,
                            Modifier.padding(top = 2.dp), style = EtaTheme.type.footnote, color = colors.textSecondary)
                    }
                    Checkbox(if (checked) ToggleableState.On else ToggleableState.Off, { toggle() }, Modifier.clearAndSetSemantics {})
                }
            }
        }
        EtaButton(
            text = if (selected.isEmpty()) stringResource(R.string.external_chat_import_pick)
                else pluralStringResource(R.plurals.external_chat_import_confirm, selected.size, selected.size),
            onClick = { onConfirm(selected) }, enabled = selected.isNotEmpty(), kind = EtaButtonKind.Primary,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 12.dp),
        )
    }
}
