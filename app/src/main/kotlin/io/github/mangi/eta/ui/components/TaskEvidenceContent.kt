package io.github.mangi.eta.ui.components

import android.graphics.Bitmap
import android.webkit.MimeTypeMap
import androidx.activity.result.PickVisualMediaRequest
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import io.github.mangi.eta.agent.imagegen.GeneratedImageStore
import java.io.File
import java.io.Reader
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
import androidx.compose.ui.graphics.graphicsLayer
import io.github.mangi.eta.ui.theme.EtaTheme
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
    CompletionEvidence(runId, hasSources, details = true)
}

@Composable
internal fun CompletionEvidence(
    runId: String,
    hasSources: Boolean,
    details: Boolean,
    @StringRes copyError: Int = R.string.task_evidence_unavailable_named,
) {
    key(runId) { EvidenceForRun(runId, hasSources, details, copyError) }
}

private data class DocumentNotice(
    @StringRes val message: Int,
    val path: String,
    val copyUnreadable: Boolean = false,
)

private sealed interface ScreenshotPreview {
    data object Loading : ScreenshotPreview
    data object Unavailable : ScreenshotPreview
    data class Ready(val bitmap: Bitmap) : ScreenshotPreview
}

@Composable
private fun EvidenceForRun(runId: String, hasSources: Boolean, details: Boolean, @StringRes copyError: Int) {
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
    var documentNotice by remember { mutableStateOf<DocumentNotice?>(null) }
    val picker = remember { OpenOriginal() }
    val originals = rememberLauncherForActivityResult(picker) { uri ->
        val expected = pending
        pending = null
        if (expected != null) {
            val name = expected.substringAfterLast('/')
            val matches = uri != null && uri.authority == "com.android.externalstorage.documents" &&
                runCatching { DocumentsContract.getDocumentId(uri) == "primary:$expected" }.getOrDefault(false)
            documentNotice = if (uri == null || !matches) {
                DocumentNotice(R.string.task_evidence_select_named_original, expected)
            } else {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    viewDocument(context, uri, name)
                }.exceptionOrNull()?.let { DocumentNotice(R.string.task_evidence_unavailable_named, expected) }
            }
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
        documentNotice = null
        val original = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:${doc.relativePath}")
        if (doc.snapshot == null) {
            if (context.contentResolver.persistedUriPermissions.any { it.uri == original && it.isReadPermission } &&
                runCatching { viewDocument(context, original, doc.name) }.isSuccess) return
            pending = doc.relativePath
            picker.initial = original
            runCatching { originals.launch(arrayOf("*/*")) }.onFailure {
                pending = null
                documentNotice = DocumentNotice(R.string.task_evidence_unavailable_named, doc.relativePath)
            }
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
                content.onSuccess { text = doc to it }.onFailure {
                    documentNotice = DocumentNotice(R.string.task_evidence_unavailable_named, doc.relativePath, copyUnreadable = true)
                }
            }
        }
    }
    val items = attachments ?: return
    var more by androidx.compose.runtime.saveable.rememberSaveable(runId) { mutableStateOf(false) }
    val photosShown = if (items.screenshot == null) 0 else 1
    val total = photosShown + items.documents.size + items.images.size + if (items.openedUrl != null) 1 else 0
    val limit = if (more) total else 2
    if (items.screenshot != null) CardAttachmentRow(EtaSymbols.Image, stringResource(R.string.task_evidence_screenshot), fileName = false) { error = false; photo = true }
    items.documents.take(limit - photosShown).forEach { doc ->
        val name = if (items.documents.count { it.name == doc.name } > 1) doc.relativePath else doc.name
        val label = if (doc.snapshot == null) stringResource(R.string.task_evidence_original, name) else name
        val notice = documentNotice?.takeIf { it.path == doc.relativePath }
        val icon = if (notice?.copyUnreadable == true) EtaSymbols.Warning else EtaSymbols.Description
        CardAttachmentRow(icon, label, fileName = true) { open(doc) }
        if (notice != null) {
            // 只知道卡片上的副本读不到，不能据此推断原文件丢失或任务失败。
            val message = if (notice.copyUnreadable) copyError else notice.message
            Text(stringResource(message, name), style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
        }
    }
    items.images.take((limit - photosShown - items.documents.size).coerceAtLeast(0)).forEachIndexed { index, id ->
        val label = stringResource(R.string.task_evidence_generated_image, index + 1)
        CardAttachmentRow(EtaSymbols.Image, label, fileName = false) {
            scope.launch {
                val record = withContext(Dispatchers.IO) { GeneratedImageStore.findById(context, id) }
                error = record == null || runCatching {
                    val file = File(record.filePath)
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    viewDocument(context, uri, file.name)
                }.isFailure
            }
        }
    }
    items.openedUrl?.takeIf { total <= limit }?.let { url ->
        CardAttachmentRow(EtaSymbols.OpenInNew, sourceDisplayHost(url), fileName = false) { openSourceUrl(context, url) }
    }
    if (total > 2) {
        Text(if (more) stringResource(R.string.speech_collapse)
            else androidx.compose.ui.res.pluralStringResource(R.plurals.completion_more, total - 2, total - 2),
            style = EtaTheme.type.subhead, color = EtaTheme.colors.textSecondary,
            modifier = Modifier.clickable { more = !more }.padding(vertical = 12.dp))
    }
    if (details && !hasSources && total == 0) Text(stringResource(R.string.task_card_no_evidence))
    if (details && items.screenshot == null) CardAction(R.string.task_evidence_add_picture, true) {
        selectionEpoch = store.generation()
        runCatching { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            .onFailure { error = true }
    }
    if (error) Text(stringResource(R.string.task_evidence_unavailable))
    if (photo) {
        val file = items.screenshot
        var attempt by remember { mutableIntStateOf(0) }
        val preview by produceState<ScreenshotPreview>(ScreenshotPreview.Loading, file, revision, attempt) {
            value = ScreenshotPreview.Loading
            value = withContext(Dispatchers.IO) {
                file?.let { BitmapFactory.decodeFile(it.absolutePath) }?.let(ScreenshotPreview::Ready)
                    ?: ScreenshotPreview.Unavailable
            }
        }
        val title = stringResource(R.string.task_evidence_screenshot)
        EtaFormPage(show = true, title = title, onDismissRequest = { photo = false }) {
            when (val result = preview) {
                ScreenshotPreview.Loading -> EtaListSkeleton(Modifier.height(420.dp), rows = 6)
                ScreenshotPreview.Unavailable -> {
                    Text(stringResource(R.string.task_evidence_screenshot_unreadable))
                    CardAction(R.string.action_retry, true) { attempt++ }
                }
                is ScreenshotPreview.Ready -> {
                    val motion = EtaTheme.motion
                    val ink = remember { Animatable(0f) }
                    LaunchedEffect(motion.reduceMotion) { ink.animateTo(1f, motion.calm()) }
                    Image(result.bitmap.asImageBitmap(), title,
                        Modifier.fillMaxWidth().height(420.dp).graphicsLayer { alpha = ink.value })
                }
            }
        }
    }
    text?.takeIf { it.first in items.documents }?.let { (doc, body) ->
        val name = doc.name
        EtaFormPage(show = true, title = name, onDismissRequest = { text = null }) {
            SelectionContainer { Text(body, Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState())) }
            val file = doc.snapshot
            if (file != null) CardAction(R.string.task_evidence_open_document, true) {
                documentNotice = runCatching {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file, name)
                    viewDocument(context, uri, name)
                }.exceptionOrNull()?.let { DocumentNotice(R.string.task_evidence_unavailable_named, doc.relativePath) }
                text = null
            }
        }
    }
}

private fun Reader.readBlock(buffer: CharArray): Int {
    var size = 0
    while (size < buffer.size) {
        val n = read(buffer, size, buffer.size - size)
        if (n <= 0) break
        size += n
    }
    return size
}

private fun viewDocument(context: Context, uri: Uri, name: String) {
    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.').lowercase())
        ?: "application/octet-stream"
    context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).apply {
        clipData = ClipData.newRawUri("document", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    })
}
