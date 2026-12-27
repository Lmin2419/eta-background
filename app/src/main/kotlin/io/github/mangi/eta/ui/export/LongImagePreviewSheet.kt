package io.github.mangi.eta.ui.export

import java.io.File
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaAnimatedContent
import io.github.mangi.eta.ui.components.EtaIconButton
import io.github.mangi.eta.ui.components.EtaProgressTrack
import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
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
    val omitted = stringResource(R.string.chat_long_image_images_omitted)
    val labels = ConversationLongImage.Labels(user, assistant) { count -> String.format(omitted, count) }
    var result by remember(owner) { mutableStateOf<LongImagePreviewStage.Result?>(null) }
    var failed by remember(owner) { mutableStateOf(false) }
    var index by remember(owner) { mutableIntStateOf(0) }
    var saving by remember(owner) { mutableStateOf(false) }
    var firstPreviewReady by remember(owner) { mutableStateOf(false) }
    var readyPage by remember(owner) { mutableStateOf<File?>(null) }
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
    EtaSheet(show = true, title = stringResource(R.string.chat_long_image_preview),
        initiallyExpanded = true, scrollContent = true, allowDismiss = !saving,
        onDismissRequest = { if (!saving) onDismiss() }) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.chat_long_image_limit), color = colors.textSecondary, style = EtaTheme.type.footnote)
            val files = result?.files
            when {
                failed -> Text(stringResource(R.string.chat_long_image_failed), color = colors.textPrimary)
                files == null -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    EtaProgressTrack(null)
                    Text(stringResource(R.string.chat_long_image_loading), color = colors.textSecondary, style = EtaTheme.type.footnote)
                }
                else -> {
                    val file = files[index]
                    // One bounded preview page at a time; no sharing URI or file resolver.
                    // 下一页读出来以前留着这一页，读出来了再接过去：不闪「正在准备」，面板也不先塌下去一截。
                    var page by remember(owner) { mutableStateOf<Pair<Int, Bitmap>?>(null) }
                    LaunchedEffect(file) {
                        val bitmap = withContext(Dispatchers.IO) {
                            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 2 })
                        }
                        if (bitmap == null) {
                            owner.close()
                            failed = true
                        } else {
                            page = index to bitmap
                            readyPage = file
                            firstPreviewReady = true
                        }
                    }
                    if (files.size > 1) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        EtaIconButton({ if (!saving && index > 0) index-- }, enabled = !saving && index > 0) {
                            Icon(EtaSymbols.ChevronLeft, stringResource(R.string.chat_long_image_previous), tint = colors.textPrimary)
                        }
                        Text(stringResource(R.string.chat_long_image_page, index + 1, files.size), color = colors.textSecondary,
                            style = EtaTheme.type.footnote)
                        EtaIconButton({ if (!saving && index < files.lastIndex) index++ }, enabled = !saving && index < files.lastIndex) {
                            Icon(EtaSymbols.ChevronRight, stringResource(R.string.chat_long_image_next), tint = colors.textPrimary)
                        }
                    }
                    val motion = EtaTheme.motion
                    EtaAnimatedContent(page, contentKey = { it?.first }, transitionSpec = {
                        val side = if ((targetState?.first ?: 0) >= (initialState?.first ?: 0)) 1 else -1
                        if (initialState == null) fadeIn(motion.inkIn()) togetherWith fadeOut(motion.inkIn()) using null
                        else (slideInHorizontally(motion.calm()) { side * it / 6 } + fadeIn(motion.inkIn())) togetherWith
                            (slideOutHorizontally(motion.calm()) { -side * it / 6 } + fadeOut(motion.contentOut(motion.short))) using null
                    }, label = "long_image_page") { shown ->
                        if (shown == null) EtaProgressTrack(null)
                        else Image(shown.second.asImageBitmap(), stringResource(R.string.chat_long_image_page, shown.first + 1, files.size),
                            Modifier.fillMaxWidth().aspectRatio(shown.second.width.toFloat() / shown.second.height).clip(EtaTheme.shapes.radiusMd))
                    }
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
