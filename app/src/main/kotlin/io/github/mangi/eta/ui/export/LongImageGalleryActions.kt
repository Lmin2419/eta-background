package io.github.mangi.eta.ui.export

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.theme.EtaTheme
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text

/** Mount only after a private staged preview is visible; composition never initiates saving. */
@Composable
internal fun LongImageGalleryActions(pages: List<File>, onSavingChanged: (Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestSavingChanged by rememberUpdatedState(onSavingChanged)
    val cancel = remember(pages) { AtomicBoolean(false) }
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
            text = stringResource(if (saving) R.string.longimage39_gallery_saving else R.string.longimage39_gallery_action),
            onClick = {
                if (!saving && outcome !is LongImageGallerySave.Outcome.Saved && !needsCheck) {
                    cancel.set(false)
                    cancelRequested = false
                    outcome = null
                    saving = true
                    latestSavingChanged(true)
                    scope.launch {
                        try {
                            val work = currentCoroutineContext()
                            outcome = withContext(Dispatchers.IO) {
                                LongImageGalleryDestination.save(context, pages) { cancel.get() || !work.isActive }
                            }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            // Destination setup failed before an operation could be attempted.
                            outcome = LongImageGallerySave.Outcome.Failed(true)
                        } finally {
                            saving = false
                            latestSavingChanged(false)
                        }
                    }
                }
            },
            enabled = !saving && outcome !is LongImageGallerySave.Outcome.Saved && !needsCheck,
            modifier = Modifier.fillMaxWidth(),
            kind = EtaButtonKind.Primary,
        )
        if (saving) EtaButton(
            text = stringResource(R.string.longimage39_gallery_cancel),
            onClick = { cancel.set(true); cancelRequested = true },
            enabled = !cancelRequested,
            kind = EtaButtonKind.Ghost,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )
        when (val receipt = outcome) {
            is LongImageGallerySave.Outcome.Saved -> Text(
                stringResource(R.string.longimage39_gallery_saved, receipt.pages),
                color = EtaTheme.colors.textPrimary,
            )
            is LongImageGallerySave.Outcome.Failed -> Text(
                stringResource(R.string.longimage39_gallery_failed), color = EtaTheme.colors.textSecondary,
            )
            is LongImageGallerySave.Outcome.Cancelled -> Text(
                stringResource(R.string.longimage39_gallery_cancelled), color = EtaTheme.colors.textSecondary,
            )
            null -> Unit
        }
        if (needsCheck) Text(
            stringResource(R.string.longimage39_gallery_cleanup_incomplete),
            color = EtaTheme.colors.textSecondary,
        )
    }
}
