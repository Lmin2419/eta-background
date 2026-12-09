package io.github.mangi.eta.ui.screens.characters

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.roleplay.CharacterCard
import io.github.mangi.eta.agent.roleplay.CharacterShareLink
import io.github.mangi.eta.agent.roleplay.CharacterQr
import io.github.mangi.eta.ui.components.EtaArrowPreference
import io.github.mangi.eta.ui.components.EtaWindowDialog
import io.github.mangi.eta.ui.components.MiuixDialogActions
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator

@Composable
internal fun CharacterQrPreference(card: CharacterCard, enabled: Boolean, exportFile: () -> Unit) {
    var show by rememberSaveable(card.name) { mutableStateOf(false) }
    val title = stringResource(R.string.role_qr_title)
    EtaArrowPreference(title = title, enabled = enabled, onClick = { show = true })
    if (!show) return
    var bitmap by remember(card) { mutableStateOf<Bitmap?>(null) }
    var fallbackLink by remember(card) { mutableStateOf<String?>(null) }
    var loading by remember(card) { mutableStateOf(true) }
    var sharing by remember { mutableStateOf(false) }
    LaunchedEffect(card) {
        val (link, rendered) = withContext(Dispatchers.Default) {
            val encoded = CharacterShareLink.encode(card)
            encoded to encoded?.let(CharacterQr::render)
        }
        fallbackLink = link
        bitmap = rendered
        loading = false
    }
    val context = LocalContext.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    val image = bitmap
    val tooLarge = !loading && image == null
    io.github.mangi.eta.ui.components.EtaSheet(show = true, title = title, onDismissRequest = { show = false },
        summary = stringResource(when {
            !tooLarge -> R.string.role_qr_hint
            fallbackLink != null -> R.string.role_qr_use_link
            else -> R.string.role_qr_large
        }), scrollContent = true) {
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (loading) InfiniteProgressIndicator(size = 24.dp)
            if (image != null) {
                val limit = minOf(maxWidth, 260.dp, (LocalConfiguration.current.screenHeightDp * 0.34f).dp)
                val size = with(LocalDensity.current) { CharacterQr.fittedSide(image.width, limit.roundToPx()).toDp() }
                Image(bitmap = image.asImageBitmap(), contentDescription = stringResource(R.string.role_qr_image, card.name), modifier = Modifier.size(size),
                    filterQuality = FilterQuality.None)
            }
        }
        MiuixDialogActions(
            confirmText = stringResource(when {
                !tooLarge -> R.string.role_qr_send
                fallbackLink != null -> R.string.role_link_share
                else -> R.string.character_action_export_json
            }),
            confirmEnabled = !loading && !sharing, cancelText = stringResource(R.string.action_close),
            onCancel = { show = false },
            onConfirm = {
                if (tooLarge) {
                    val link = fallbackLink
                    if (link == null) {
                        show = false
                        exportFile()
                    } else try {
                        shareCharacterLink(context, link, title)
                    } catch (_: android.content.ActivityNotFoundException) {
                        io.github.mangi.eta.ui.components.EtaToastCenter.show(context, R.string.character_error_export, Toast.LENGTH_LONG)
                    }
                } else if (image != null && !sharing) {
                    sharing = true
                    scope.launch {
                        try {
                            val app = context.applicationContext
                            val file = withContext(Dispatchers.IO) { writeCharacterQr(app, image) }
                            val send = characterQrShareIntent(app, file)
                            val chooser = Intent.createChooser(send, title)
                            if (activity != null) activity.startActivity(chooser)
                            else context.startActivity(chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            android.util.Log.w("CharacterQrShare", "Image share failed (" + error.javaClass.simpleName + ")")
                            io.github.mangi.eta.ui.components.EtaToastCenter.show(context, R.string.character_error_export, Toast.LENGTH_LONG)
                        } finally {
                            sharing = false
                        }
                    }
                }
            },
        )
    }
}

internal fun writeCharacterQr(context: Context, bitmap: Bitmap): File {
    val directory = File(context.cacheDir, "shared_images")
    if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) throw IOException("Share directory unavailable")
    val file = File.createTempFile("character-qr-", ".png", directory)
    try {
        file.outputStream().use { if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("PNG encoding failed") }
        return file
    } catch (error: Exception) {
        file.delete()
        throw error
    }
}

internal fun characterQrShareIntent(context: Context, file: File): Intent {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    return Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri(null, uri) }
}
