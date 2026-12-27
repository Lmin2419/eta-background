package io.github.mangi.eta.ui.export

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.components.EtaToastCenter
import io.github.mangi.eta.ui.theme.EtaTheme
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text

/** Mount only after a private staged preview is visible; composition never initiates saving. */
@Composable
internal fun LongImageGalleryActions(
    pages: List<File>,
    ready: Boolean,
    onStartSaving: () -> Boolean,
    onSavingFinished: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext
    val latestStart by rememberUpdatedState(onStartSaving)
    val latestFinished by rememberUpdatedState(onSavingFinished)
    val cancel = remember(pages) { AtomicBoolean(false) }
    val disposed = remember(pages) { AtomicBoolean(false) }
    DisposableEffect(pages) {
        onDispose {
            disposed.set(true)
            // Do not cancel the coroutine while MediaStore may be committing: it needs to
            // finish cleanup/publication and report the real receipt, then release the owner.
            cancel.set(true)
        }
    }
    var saving by remember(pages) { mutableStateOf(false) }
    var cancelRequested by remember(pages) { mutableStateOf(false) }
    var outcome by remember(pages) { mutableStateOf<LongImageGallerySave.Outcome?>(null) }
    val needsCheck = when (val receipt = outcome) {
        is LongImageGallerySave.Outcome.Failed -> !receipt.cleanupComplete
        is LongImageGallerySave.Outcome.Cancelled -> !receipt.cleanupComplete
        else -> false
    }
    Column {
        EtaButton(
            text = stringResource(if (saving) R.string.chat_long_image_gallery_saving else R.string.chat_long_image_gallery_action),
            onClick = {
                if (ready && !disposed.get() && !saving &&
                    outcome !is LongImageGallerySave.Outcome.Saved && !needsCheck && latestStart()) {
                    cancel.set(false)
                    cancelRequested = false
                    outcome = null
                    saving = true
                    val finish = latestFinished
                    val snapshot = pages.toList()
                    // One finite, explicit user operation; no global queue or service. A disposed
                    // composition requests cancellation, but must not discard a commit receipt.
                    CoroutineScope(Dispatchers.Main.immediate).launch(start = CoroutineStart.UNDISPATCHED) {
                        try {
                            val receipt = try {
                                withContext(Dispatchers.IO) {
                                    LongImageGalleryDestination.save(app, snapshot) { cancel.get() }
                                }
                            } catch (_: CancellationException) {
                                LongImageGallerySave.Outcome.Cancelled(true)
                            } catch (_: Exception) {
                                LongImageGallerySave.Outcome.Failed(true)
                            }
                            if (disposed.get()) {
                                val message = when (receipt) {
                                    is LongImageGallerySave.Outcome.Saved ->
                                        app.resources.getQuantityString(R.plurals.chat_long_image_gallery_saved, receipt.pages, receipt.pages)
                                    is LongImageGallerySave.Outcome.Failed ->
                                        app.getString(R.string.chat_long_image_gallery_failed) +
                                            if (receipt.cleanupComplete) "" else "\n" +
                                                app.getString(R.string.chat_long_image_gallery_cleanup_incomplete)
                                    is LongImageGallerySave.Outcome.Cancelled ->
                                        app.getString(R.string.chat_long_image_gallery_cancelled) +
                                            if (receipt.cleanupComplete) "" else "\n" +
                                                app.getString(R.string.chat_long_image_gallery_cleanup_incomplete)
                                }
                                EtaToastCenter.show(app, message, Toast.LENGTH_LONG)
                            } else {
                                outcome = receipt
                            }
                        } finally {
                            if (!disposed.get()) saving = false
                            finish()
                        }
                    }
                }
            },
            enabled = ready && !saving && outcome !is LongImageGallerySave.Outcome.Saved && !needsCheck,
            modifier = Modifier.fillMaxWidth(),
            kind = EtaButtonKind.Primary,
        )
        if (saving) EtaButton(
            text = stringResource(R.string.chat_long_image_gallery_cancel),
            onClick = { cancel.set(true); cancelRequested = true },
            enabled = !cancelRequested,
            kind = EtaButtonKind.Ghost,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )
        when (val receipt = outcome) {
            is LongImageGallerySave.Outcome.Saved -> Text(
                pluralStringResource(R.plurals.chat_long_image_gallery_saved, receipt.pages, receipt.pages),
                color = EtaTheme.colors.textPrimary,
            )
            is LongImageGallerySave.Outcome.Failed -> Text(
                stringResource(R.string.chat_long_image_gallery_failed), color = EtaTheme.colors.textSecondary,
            )
            is LongImageGallerySave.Outcome.Cancelled -> Text(
                stringResource(R.string.chat_long_image_gallery_cancelled), color = EtaTheme.colors.textSecondary,
            )
            null -> Unit
        }
        if (needsCheck) Text(
            stringResource(R.string.chat_long_image_gallery_cleanup_incomplete),
            color = EtaTheme.colors.textSecondary,
        )
    }
}
