package io.github.mangi.eta.ui.components

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.EvidenceDocument
import io.github.mangi.eta.agent.runtime.TaskAttachments
import io.github.mangi.eta.agent.runtime.TaskEvidenceStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text

private class OpenOriginal : ActivityResultContracts.OpenDocument() {
    var initial: Uri? = null
    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input).apply { initial?.let { putExtra(DocumentsContract.EXTRA_INITIAL_URI, it) } }
}

@Composable
internal fun TaskEvidenceContent(runId: String, hasSources: Boolean) {
    val context = LocalContext.current
    val store = remember(context) { TaskEvidenceStore.get(context) }
    val revision by store.changes.collectAsState()
    val attachments by produceState<TaskAttachments?>(null, runId, revision) {
        value = withContext(Dispatchers.IO) { runCatching { store.list(runId) }.getOrNull() }
    }
    val scope = rememberCoroutineScope()
    var photo by remember(runId) { mutableStateOf(false) }
    var text by remember(runId) { mutableStateOf<Pair<EvidenceDocument, String>?>(null) }
    var pending by androidx.compose.runtime.saveable.rememberSaveable(runId) { mutableStateOf<String?>(null) }
    var error by remember(runId) { mutableStateOf(false) }
    val picker = remember { OpenOriginal() }
    val originals = rememberLauncherForActivityResult(picker) { uri ->
        val expected = pending
        pending = null
        if (uri != null && expected != null) {
            error = runCatching {
                require(uri.authority == "com.android.externalstorage.documents" &&
                    DocumentsContract.getDocumentId(uri) == "primary:$expected")
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                viewDocument(context, uri, expected)
            }.isFailure
        }
    }
    var selectionEpoch by androidx.compose.runtime.saveable.rememberSaveable(runId) { mutableLongStateOf(0L) }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            error = withContext(Dispatchers.IO) {
                runCatching {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    val image = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        val w = info.size.width
                        val h = info.size.height
                        require(w > 0 && h > 0)
                        val scale = minOf(1.0, 1280.0 / maxOf(w, h))
                        decoder.setTargetSize(maxOf(1, (w * scale).toInt()), maxOf(1, (h * scale).toInt()))
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                    try { store.saveScreenshot(runId, selectionEpoch, image) } finally { image.recycle() }
                }.isFailure
            }
        }
    }
    fun open(doc: EvidenceDocument) {
        error = false
        val original = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:${doc.relativePath}")
        if (doc.snapshot == null) {
            if (context.contentResolver.persistedUriPermissions.any { it.uri == original && it.isReadPermission } &&
                runCatching { viewDocument(context, original, doc.name) }.isSuccess) return
            pending = doc.relativePath
            picker.initial = original
            runCatching { originals.launch(arrayOf("*/*")) }.onFailure { error = true }
        } else {
            // write_file produces UTF-8. Display the confirmed snapshot in the app even without a document viewer.
            scope.launch {
                val content = withContext(Dispatchers.IO) { runCatching {
                    doc.snapshot.bufferedReader().use { reader ->
                        val buffer = CharArray(65537)
                        val size = reader.readBlock(buffer)
                        String(buffer, 0, minOf(size, 65536)) + if (size > 65536) "…" else ""
                    }
                } }
                content.onSuccess { text = doc to it }.onFailure { error = true }
            }
        }
    }
    val items = attachments ?: return
    if (items.screenshot != null) CardAction(R.string.task_evidence_screenshot, true) { error = false; photo = true }
    items.documents.forEach { doc ->
        val name = if (items.documents.count { it.name == doc.name } > 1) doc.relativePath else doc.name
        val label = if (doc.snapshot == null) stringResource(R.string.task_evidence_original, name) else name
        Text(label, modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) { open(doc) }.heightIn(min = 48.dp).padding(vertical = 12.dp), color = io.github.mangi.eta.ui.theme.EtaTheme.colors.accent)
    }
    items.images.forEachIndexed { index, id ->
        val label = stringResource(R.string.task_evidence_generated_image, index + 1)
        Text(label, modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) {
            scope.launch {
                val record = withContext(Dispatchers.IO) { io.github.mangi.eta.agent.imagegen.GeneratedImageStore.findById(context, id) }
                error = record == null || runCatching {
                    val file = java.io.File(record.filePath)
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    viewDocument(context, uri, file.name)
                }.isFailure
            }
        }.heightIn(min = 48.dp).padding(vertical = 12.dp), color = io.github.mangi.eta.ui.theme.EtaTheme.colors.accent)
    }
    items.openedUrl?.let { url ->
        MessageSourcesPill("evidence-$runId", listOf(io.github.mangi.eta.ui.model.MessageSourceUi(url)))
    }
    if (!hasSources && items.screenshot == null && items.documents.isEmpty() && items.images.isEmpty() && items.openedUrl == null) Text(stringResource(R.string.task_card_no_evidence))
    if (items.screenshot == null) CardAction(R.string.task_evidence_add_picture, true) {
        selectionEpoch = store.generation()
        runCatching { photos.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            .onFailure { error = true }
    }
    if (error) Text(stringResource(R.string.task_evidence_unavailable))
    if (photo && items.screenshot != null) {
        val bitmap by produceState<android.graphics.Bitmap?>(null, items.screenshot, revision) {
            value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(items.screenshot.absolutePath) }
        }
        EtaWindowDialog(show = true, title = stringResource(R.string.task_evidence_screenshot), onDismissRequest = { photo = false }) {
            bitmap?.let { Image(it.asImageBitmap(), stringResource(R.string.task_evidence_screenshot), Modifier.fillMaxWidth().heightIn(max = 420.dp)) }
        }
    }
    text?.takeIf { it.first in items.documents }?.let { (doc, body) ->
        val name = doc.name
        EtaWindowDialog(show = true, title = name, onDismissRequest = { text = null }) {
            SelectionContainer { Text(body, Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState())) }
            val file = doc.snapshot
            if (file != null) CardAction(R.string.task_evidence_open_document, true) {
                error = runCatching {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file, name)
                    viewDocument(context, uri, name)
                }.isFailure
                text = null
            }
        }
    }
}

private fun java.io.Reader.readBlock(buffer: CharArray): Int {
    var size = 0
    while (size < buffer.size) {
        val n = read(buffer, size, buffer.size - size)
        if (n <= 0) break
        size += n
    }
    return size
}

private fun viewDocument(context: Context, uri: Uri, name: String) {
    val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.').lowercase())
        ?: "application/octet-stream"
    context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).apply {
        clipData = ClipData.newRawUri("document", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    })
}
