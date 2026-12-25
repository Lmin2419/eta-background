package io.github.mangi.eta.ui.export

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text

/** Owns staged files even if composition is disposed between IO completion and UI resume. */
private class PreviewOwner {
    @Volatile var closed = false
        private set
    @Volatile var disposed = false
        private set
    private var result: LongImagePreviewStage.Result? = null
    private var saving = false
    @Synchronized fun accept(value: LongImagePreviewStage.Result): LongImagePreviewStage.Result? {
        if (closed) { value.close(); return null }
        result = value
        return value
    }

    @Synchronized fun beginSave(): Boolean {
        if (closed || saving || result == null) return false
        saving = true
        return true
    }

    @Synchronized fun endSave() {
        saving = false
        if (closed) clear()
    }

    @Synchronized fun close() {
        closed = true
        // Disposal or a failed preview cannot remove bytes from an active gallery copy.
        if (!saving) clear()
    }

    @Synchronized fun dispose() {
        disposed = true
        close()
    }

    private fun clear() {
        result?.close()
        result = null
    }
}

@Composable
internal fun LongImagePreviewSheet(
    blocks: List<ConversationLongImage.Block>, user: String, assistant: String, onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val owner = remember(blocks) { PreviewOwner() }
    DisposableEffect(owner) { onDispose { owner.dispose() } }
    val colors = EtaTheme.colors
    val palette = ConversationLongImage.Palette(
        colors.canvas.toArgb(), colors.textPrimary.toArgb(),
        colors.textSecondary.toArgb(), colors.userBubble.toArgb(),
    )
    val omitted = stringResource(R.string.longimage39_images_omitted)
    val labels = ConversationLongImage.Labels(user, assistant) { count -> String.format(omitted, count) }
    var result by remember(owner) { mutableStateOf<LongImagePreviewStage.Result?>(null) }
    var failed by remember(owner) { mutableStateOf(false) }
    var index by remember(owner) { mutableIntStateOf(0) }
    var saving by remember(owner) { mutableStateOf(false) }
    var firstPreviewReady by remember(owner) { mutableStateOf(false) }
    var readyPage by remember(owner) { mutableStateOf<java.io.File?>(null) }
    LaunchedEffect(owner) {
        try {
            val rendering = currentCoroutineContext()
            result = withContext(Dispatchers.IO) {
                owner.accept(LongImagePreviewStage.prepare(context.cacheDir, blocks, labels, palette,
                    cancelled = { owner.closed || !rendering.isActive }))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    EtaSheet(show = true, title = stringResource(R.string.longimage39_preview),
        initiallyExpanded = true, scrollContent = true, allowDismiss = !saving,
        onDismissRequest = { if (!saving) onDismiss() }) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.longimage39_limit), color = colors.textSecondary, style = EtaTheme.type.footnote)
            val files = result?.files
            when {
                failed -> Text(stringResource(R.string.longimage39_failed), color = colors.textPrimary)
                files == null -> Text(stringResource(R.string.longimage39_loading), color = colors.textPrimary)
                else -> {
                    val file = files[index]
                    // One bounded preview page at a time; no sharing URI or file resolver.
                    val decoded = key(file) {
                        val state by produceState<Pair<Boolean, Bitmap?>>(false to null) {
                            val bitmap = withContext(Dispatchers.IO) {
                                BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 2 })
                            }
                            if (bitmap == null) {
                                owner.close()
                                failed = true
                            } else {
                                readyPage = file
                                firstPreviewReady = true
                            }
                            value = true to bitmap
                        }
                        state
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EtaButton(stringResource(R.string.longimage39_previous), { if (!saving && index > 0) index-- },
                            enabled = !saving && index > 0, kind = EtaButtonKind.Ghost)
                        Text(stringResource(R.string.longimage39_page, index + 1, files.size),
                            modifier = Modifier.weight(1f).padding(top = 12.dp), color = colors.textPrimary)
                        EtaButton(stringResource(R.string.longimage39_next), { if (!saving && index < files.lastIndex) index++ },
                            enabled = !saving && index < files.lastIndex, kind = EtaButtonKind.Ghost)
                    }
                    val bitmap = decoded.second
                    if (bitmap != null) Image(bitmap.asImageBitmap(),
                        stringResource(R.string.longimage39_page, index + 1, files.size),
                        Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height))
                    else Text(stringResource(if (decoded.first) R.string.longimage39_failed else R.string.longimage39_loading),
                        color = colors.textPrimary)
                }
            }
            // Keep the same controls/receipt for this staged set while browsing pages,
            // including a later decode failure. A failed or loading page cannot start saving.
            if (firstPreviewReady && files != null) {
                LongImageGalleryActions(
                    pages = files,
                    ready = !failed && readyPage == files.getOrNull(index),
                    onStartSaving = {
                        owner.beginSave().also { acquired -> if (acquired) saving = true }
                    },
                    onSavingFinished = {
                        owner.endSave()
                        if (!owner.disposed) saving = false
                    },
                )
            }
        }
    }
}
