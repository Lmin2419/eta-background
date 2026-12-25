package io.github.mangi.eta.ui.artifact

import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.theme.EtaTheme
import java.io.File
import java.io.OutputStream
import kotlinx.coroutines.*
import top.yukonga.miuix.kmp.basic.Text

internal data class ExportKind(val mime: String, val extension: String)
internal fun Artifact.exportKind(): ExportKind = when (type) {
    ArtifactType.CHART -> ExportKind("image/png", "png")
    ArtifactType.SVG -> ExportKind("image/svg+xml", "svg")
    ArtifactType.CSV -> if (hasTabSeparator(body.lineSequence().firstOrNull { it.isNotEmpty() }.orEmpty())) {
        ExportKind("text/tab-separated-values", "tsv")
    } else ExportKind("text/csv", "csv")
    ArtifactType.HTML -> ExportKind("text/html", "html")
}

private fun hasTabSeparator(header: String): Boolean {
    var quoted = false
    for (c in header) {
        if (c == '"') quoted = !quoted
        if (c == '\t' && !quoted) return true
    }
    return false
}

internal fun Artifact.writeSource(stream: OutputStream) {
    stream.write(body.toByteArray(Charsets.UTF_8))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ExportActions(
    item: Artifact,
    layer: GraphicsLayer? = null,
    toolbar: (@Composable (save: () -> Unit, enabled: Boolean) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val kind = remember(item) { item.exportKind() }
    var working by remember(item) { mutableStateOf(false) }
    var message by remember(item) { mutableIntStateOf(0) }
    fun write(to: Uri?) {
        if (working) return
        working = true
        message = 0
        scope.launch {
            try {
                val bitmap = if (item.type == ArtifactType.CHART) {
                    val capture = requireNotNull(layer)
                    check(capture.size.width.toLong() * capture.size.height in 1L..12_000_000L)
                    capture.toImageBitmap().asAndroidBitmap()
                } else null
                val share = withContext(Dispatchers.IO) {
                    fun export(stream: OutputStream) = stream.use {
                        if (bitmap != null) check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                        else item.writeSource(it)
                    }
                    if (to != null) {
                        export(checkNotNull(context.contentResolver.openOutputStream(to, "wt")))
                        null
                    } else {
                        val dir = File(context.cacheDir, "shared_images/artifacts").apply { mkdirs() }
                        val expired = System.currentTimeMillis() - 86_400_000
                        dir.listFiles()?.filter { it.isFile && it.lastModified() < expired }?.forEach { it.delete() }
                        val file = File.createTempFile("pang-", ".${kind.extension}", dir)
                        export(file.outputStream())
                        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    }
                }
                if (share != null) {
                    val send = Intent(Intent.ACTION_SEND).setType(kind.mime)
                        .putExtra(Intent.EXTRA_STREAM, share)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    send.clipData = ClipData.newRawUri("PANG", share)
                    context.startActivity(Intent.createChooser(send, null))
                } else message = R.string.artifact_saved
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                message = R.string.artifact_failed
            } finally { working = false }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(kind.mime)) {
        if (it != null) write(it)
    }
    fun save() {
        runCatching { picker.launch("PANG.${kind.extension}") }.onFailure { message = R.string.artifact_failed }
    }
    if (toolbar != null) toolbar(::save, !working)
    else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EtaButton(stringResource(R.string.artifact_save), ::save, enabled = !working)
        EtaButton(stringResource(R.string.artifact_share), { write(null) }, enabled = !working)
    }
    if (message != 0) Text(stringResource(message), color = EtaTheme.colors.textSecondary)
}
