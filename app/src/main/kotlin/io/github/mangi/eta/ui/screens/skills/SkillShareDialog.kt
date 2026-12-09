package io.github.mangi.eta.ui.screens.skills

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.roleplay.CharacterQr
import io.github.mangi.eta.agent.skill.SkillRuntime
import io.github.mangi.eta.agent.skill.SkillTransfer
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaWindowDialog
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class SkillExport(val zip: File, val link: String?, val qr: Bitmap?, val png: File?)

private fun prepareExport(context: Context, id: String): SkillExport {
    val directory = File(context.cacheDir, "skill_transfers")
    if (!directory.mkdirs() && !directory.isDirectory) throw IOException()
    val expires = System.currentTimeMillis() - 6 * 60 * 60 * 1000L
    directory.listFiles()?.filter { it.isFile && it.lastModified() < expires }?.forEach { it.delete() }
    if ((directory.listFiles()?.sumOf { it.length() } ?: 0L) > 128L * 1024 * 1024) throw IOException()
    val zip = File.createTempFile("skill-", ".zip", directory)
    var png: File? = null
    try {
        SkillRuntime.createIndexService(context).exportInstalledArchive(id, zip)
        val link = if (zip.length() <= SkillTransfer.MAX_LINK_BYTES) SkillTransfer.encode(zip.readBytes()) else null
        val qr = link?.let(CharacterQr::render)
        if (qr != null) {
            val image = File.createTempFile("skill-qr-", ".png", directory)
            png = image
            image.outputStream().use { if (!qr.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException() }
        }
        return SkillExport(zip, link, qr, png)
    } catch (error: Exception) {
        zip.delete()
        png?.delete()
        throw error
    }
}

@Composable
internal fun SkillShareDialog(id: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    var item by remember(id) { mutableStateOf<SkillExport?>(null) }
    var failed by remember(id) { mutableStateOf(false) }
    var pendingZip by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val title = stringResource(R.string.skill_transfer_share)
    LaunchedEffect(id) {
        try {
            item = withContext(Dispatchers.IO) { prepareExport(app, id) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val filename = pendingZip
        pendingZip = null
        if (uri != null && filename != null) scope.launch {
            saving = true
            try {
                withContext(Dispatchers.IO) {
                    require(filename == File(filename).name)
                    val file = File(File(app.cacheDir, "skill_transfers"), filename)
                    file.inputStream().use { input ->
                        val output = app.contentResolver.openOutputStream(uri, "wt") ?: throw IOException()
                        output.use { input.copyTo(it) }
                    }
                }
                onDismiss()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                io.github.mangi.eta.ui.components.EtaToastCenter.show(app, R.string.skill_transfer_failed, Toast.LENGTH_LONG)
            } finally { saving = false }
        }
    }
    fun send(intent: Intent) {
        try { context.startActivity(Intent.createChooser(intent, title)) }
        catch (_: android.content.ActivityNotFoundException) {
            io.github.mangi.eta.ui.components.EtaToastCenter.show(app, R.string.skill_transfer_failed, Toast.LENGTH_LONG)
        }
    }
    io.github.mangi.eta.ui.components.EtaSheet(show = true, title = title, onDismissRequest = { if (!saving) onDismiss() },
        summary = when {
            failed -> stringResource(R.string.skill_transfer_failed)
            item == null -> stringResource(R.string.skills_checking_package)
            else -> null
        }, scrollContent = true) {
        item?.let { export ->
            DisposableEffect(export) {
                onDispose { if (pendingZip != export.zip.name) export.zip.delete() }
            }
            export.qr?.let {
                Image(it.asImageBitmap(), stringResource(R.string.skill_transfer_qr), filterQuality = FilterQuality.None,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp))
            }
            EtaButton(text = stringResource(R.string.skill_transfer_zip), enabled = !saving && pendingZip == null, onClick = {
                pendingZip = export.zip.name
                try { save.launch("${id}.zip") } catch (_: android.content.ActivityNotFoundException) {
                    pendingZip = null
                    io.github.mangi.eta.ui.components.EtaToastCenter.show(app, R.string.skill_transfer_failed, Toast.LENGTH_LONG)
                }
            }, modifier = Modifier.fillMaxWidth())
            export.link?.let { link ->
                EtaButton(text = stringResource(R.string.skill_transfer_link), onClick = {
                    send(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link))
                }, modifier = Modifier.fillMaxWidth())
            }
            export.png?.let { image ->
                EtaButton(text = stringResource(R.string.skill_transfer_qr), onClick = {
                    val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", image)
                    send(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri(null, uri) })
                }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
