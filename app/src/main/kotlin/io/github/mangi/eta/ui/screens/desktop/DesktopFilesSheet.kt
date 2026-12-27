package io.github.mangi.eta.ui.screens.desktop

import android.content.res.Resources
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import io.github.mangi.eta.ui.components.etaAnimateItem

import io.github.mangi.eta.ui.components.EtaSymbols

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import kotlinx.coroutines.CancellationException
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.remote.DesktopBridge
import io.github.mangi.eta.agent.remote.DesktopBridgeException
import io.github.mangi.eta.agent.remote.DesktopDeskProtocol
import io.github.mangi.eta.agent.remote.DesktopDirectory
import io.github.mangi.eta.agent.remote.DesktopSearchMatch
import io.github.mangi.eta.agent.remote.DesktopTextPage
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.components.EtaIconButton
import io.github.mangi.eta.ui.components.EtaSearchField
import io.github.mangi.eta.ui.components.EtaSheet
import io.github.mangi.eta.ui.markdown.MarkdownTone
import io.github.mangi.eta.ui.markdown.StaticMarkdown
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.key
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import java.io.File

/** 工作区文件按扩展名分成几种预览方式。 */
internal object DesktopFileKind {
    enum class Kind { Image, Pdf, Markdown, Text }

    private val images = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "heic", "heif")

    fun of(path: String): Kind {
        val ext = path.substringAfterLast('/').substringAfterLast('.', "").lowercase()
        return when {
            ext in images -> Kind.Image
            ext == "pdf" -> Kind.Pdf
            ext == "md" || ext == "markdown" || ext == "mdx" -> Kind.Markdown
            else -> Kind.Text
        }
    }
}

/**
 * 会话工作区里的文件（21 号 D12，插件 1.0.0）：逐层浏览、按文件名搜索，点开预览文本、
 * Markdown、图片和 PDF。只读；只能看这个会话自己的工作区。
 */
@Composable
internal fun DesktopFilesSheet(show: Boolean, sessionId: String, onDismiss: () -> Unit) {
    var directory by remember(sessionId) { mutableStateOf("") }
    var opened by remember(sessionId) { mutableStateOf<String?>(null) }
    EtaSheet(show, initiallyExpanded = true,
        title = opened?.substringAfterLast('/') ?: stringResource(R.string.desktop_files_title),
        onDismissRequest = { opened = null; onDismiss() },
    ) {
        if (!show) return@EtaSheet
        val file = opened
        if (file != null) {
            key(sessionId, file) { DesktopFilePreview(sessionId, file, onBack = { opened = null }) }
        } else {
            DesktopFileBrowser(sessionId, directory, onDirectory = { directory = it }, onOpen = { opened = it }, onCancel = onDismiss)
        }
    }
}

@Composable
private fun DesktopFileBrowser(sessionId: String, directory: String, onDirectory: (String) -> Unit, onOpen: (String) -> Unit, onCancel: () -> Unit) {
    val res = LocalResources.current
    val context = LocalContext.current
    var listing by remember(sessionId, directory) { mutableStateOf<DesktopDirectory?>(null) }
    var failure by remember(sessionId, directory) { mutableStateOf<String?>(null) }
    var query by remember(sessionId) { mutableStateOf("") }
    var matches by remember(sessionId, query) { mutableStateOf<Pair<List<DesktopSearchMatch>, Boolean>?>(null) }
    var searchError by remember(sessionId, query) { mutableStateOf<String?>(null) }
    LaunchedEffect(sessionId, directory) {
        try {
            listing = DesktopBridge.listDirectory(sessionId, directory)
            failure = null
        } catch (error: DesktopBridgeException) {
            failure = error.display(res)
        }
    }
    // 停止输入 350ms 后再搜，避免每敲一个字都问一次电脑。
    LaunchedEffect(sessionId, query) {
        if (query.isBlank()) { matches = null; return@LaunchedEffect }
        delay(350)
        try {
            matches = DesktopBridge.searchFiles(sessionId, query.trim())
        } catch (error: DesktopBridgeException) {
            searchError = error.display(res)
        }
    }
    Column(Modifier.fillMaxWidth()) {
        EtaSearchField(query, { query = it }, stringResource(R.string.desktop_files_search), Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp))
        val found = matches
        if (query.isNotBlank() && found == null) {
            val message = searchError
            if (message != null) PreviewMessage(message)
            else DesktopWait(sessionId to query) { query = "" }
            return@Column
        }
        if (found != null) {
            if (found.first.isEmpty()) {
                Text(stringResource(R.string.desktop_files_no_match), style = EtaTheme.type.footnote, color = EtaTheme.colors.textTertiary, modifier = Modifier.padding(16.dp))
            } else LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
                items(found.first, key = { "m-${it.path}" }) { match ->
                    val isDir = match.type == "directory"
                    FileRow(
                        modifier = etaAnimateItem(),
                        name = match.path.substringAfterLast('/'),
                        detail = DesktopDeskProtocol.parent(match.path).ifEmpty { "/" },
                        directory = isDir,
                        kind = DesktopFileKind.of(match.path),
                        onClick = { if (isDir) { query = ""; onDirectory(match.path) } else onOpen(match.path) },
                    )
                }
                if (found.second) item(key = "more") {
                    Text(stringResource(R.string.desktop_files_more_matches), style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary, modifier = Modifier.padding(16.dp))
                }
            }
            return@Column
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (directory.isNotEmpty()) EtaIconButton(onClick = { onDirectory(DesktopDeskProtocol.parent(directory)) }) {
                Icon(EtaSymbols.ChevronLeft, contentDescription = stringResource(R.string.desktop_files_up))
            }
            Text(
                if (directory.isEmpty()) stringResource(R.string.desktop_files_root) else "/$directory",
                style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.StartEllipsis,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp).weight(1f),
            )
        }
        val current = listing
        when {
            current == null && failure == null -> DesktopWait(sessionId to directory, onCancel)
            current == null -> Text(failure.orEmpty(), style = EtaTheme.type.footnote, color = EtaTheme.colors.dangerText, modifier = Modifier.padding(16.dp))
            current.entries.isEmpty() -> Text(stringResource(R.string.desktop_files_empty), style = EtaTheme.type.footnote, color = EtaTheme.colors.textTertiary, modifier = Modifier.padding(16.dp))
            else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
                items(current.entries, key = { "e-${it.name}" }) { entry ->
                    val path = DesktopDeskProtocol.child(directory, entry.name)
                    FileRow(
                        modifier = etaAnimateItem(),
                        name = entry.name,
                        detail = entry.size?.takeIf { !entry.directory }?.let { Formatter.formatShortFileSize(context, it) },
                        directory = entry.directory,
                        kind = DesktopFileKind.of(entry.name),
                        onClick = { if (entry.directory) onDirectory(path) else if (entry.type == "file") onOpen(path) },
                    )
                }
                if (current.truncated) item(key = "truncated") {
                    Text(stringResource(R.string.desktop_files_truncated), style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary, modifier = Modifier.padding(16.dp))
                }
            }
        }
    }
}

@Composable
internal fun FileRow(name: String, detail: String?, directory: Boolean, kind: DesktopFileKind.Kind, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val icon = when {
            directory -> EtaSymbols.Folder
            kind == DesktopFileKind.Kind.Image -> EtaSymbols.Image
            kind == DesktopFileKind.Kind.Pdf -> EtaSymbols.PictureAsPdf
            else -> EtaSymbols.Description
        }
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp),
            tint = if (directory) EtaTheme.colors.textSecondary else EtaTheme.colors.textTertiary)
        Column(Modifier.weight(1f)) {
            Text(name, style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            detail?.let { Text(it, style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary, maxLines = 1, overflow = TextOverflow.StartEllipsis) }
        }
    }
}

/** 一个文件的预览；读不了（二进制、太大）时说明原因，请用户到电脑上打开。 */
@Composable
private fun DesktopFilePreview(sessionId: String, path: String, onBack: () -> Unit) {
    val kind = remember(path) { DesktopFileKind.of(path) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("/$path", style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary, maxLines = 1, overflow = TextOverflow.StartEllipsis)
        Box(Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 460.dp)) {
            when (kind) {
                DesktopFileKind.Kind.Image -> ImagePreview(sessionId, path, onBack)
                DesktopFileKind.Kind.Pdf -> PdfPreview(sessionId, path, onBack)
                DesktopFileKind.Kind.Markdown, DesktopFileKind.Kind.Text -> TextPreview(sessionId, path, onBack, markdown = kind == DesktopFileKind.Kind.Markdown)
            }
        }
        EtaButton(stringResource(R.string.desktop_files_back), onBack, kind = EtaButtonKind.Ghost, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp))
    }
}

@Composable
private fun PreviewMessage(text: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
        Text(text, style = EtaTheme.type.footnote, color = EtaTheme.colors.textTertiary)
    }
}

private fun previewError(res: Resources, error: DesktopBridgeException): String = when (error.code) {
    "binary" -> res.getString(R.string.desktop_files_binary)
    "too-large" -> res.getString(R.string.desktop_preview_too_large)
    else -> error.display(res)
}

@Composable
internal fun TextPreview(
    sessionId: String,
    path: String,
    onCancel: () -> Unit,
    markdown: Boolean,
    read: suspend (String, String, Int) -> DesktopTextPage = DesktopBridge::readText,
) {
    val res = LocalResources.current
    var pages by remember(sessionId, path) { mutableStateOf(emptyList<DesktopTextPage>()) }
    var failure by remember(sessionId, path) { mutableStateOf<DesktopBridgeException?>(null) }
    var pending by remember(sessionId, path) { mutableStateOf<Int?>(1) }
    val offset = pending
    LaunchedEffect(sessionId, path, offset) {
        if (offset == null) return@LaunchedEffect
        try {
            val page = read(sessionId, path, offset)
            currentCoroutineContext().ensureActive()
            pages = pages + page
        } catch (error: DesktopBridgeException) {
            currentCoroutineContext().ensureActive()
            failure = error
        }
        pending = null
    }

    val list = pages
    val error = failure
    when {
        error != null && list.isEmpty() -> Column {
            PreviewMessage(previewError(res, error))
            DesktopErrorLink(error)
        }
        list.isEmpty() -> DesktopWait(sessionId to path, onCancel)
        else -> {
            val last = list.last()
            val chunks = remember(list, markdown) { if (markdown) emptyList() else list.map { desktopOutputBlocks(it.text) } }
            LazyColumn(Modifier.fillMaxWidth().background(EtaTheme.colors.surfaceSunken, EtaTheme.shapes.radiusMd).padding(10.dp)) {
                if (markdown) item(key = "body") {
                    // Preserve fenced code blocks across page boundaries.
                    StaticMarkdown(content = remember(list) { list.joinToString("\n") { it.text } }, tone = MarkdownTone.Answer)
                } else {
                    list.forEachIndexed { pageIndex, page ->
                        val blocks = chunks[pageIndex]
                        items(blocks.size, key = { "${page.offset}-$it" }) { index ->
                            SelectionContainer {
                                Text((if (index < blocks.lastIndex) blocks[index].removeSuffix("\n") else blocks[index]).ifEmpty { stringResource(R.string.desktop_files_empty_file) },
                                    style = EtaTheme.type.mono, color = EtaTheme.colors.textSecondary,
                                    softWrap = false, modifier = Modifier.horizontalScroll(rememberScrollState()))
                            }
                        }
                    }
                }
                if (!last.eof) item(key = "more") {
                    // 只取消本次翻页，保留已读内容和位置，重试仍从同一行接着读。
                    if (offset != null) {
                        DesktopWait(offset) { pending = null }
                    } else {
                        if (error != null) {
                            PreviewMessage(previewError(res, error))
                            DesktopErrorLink(error)
                        }
                        EtaButton(
                            stringResource(if (error == null) R.string.desktop_files_more_lines else R.string.desktop_retry),
                            { failure = null; pending = last.offset + last.lines },
                            kind = EtaButtonKind.Ghost, enabled = last.lines > 0 && !last.truncated,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                    }
                    if (last.truncated) Text(stringResource(R.string.desktop_preview_too_large), style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary)
                }
            }
        }
    }
}

@Composable
private fun ImagePreview(sessionId: String, path: String, onCancel: () -> Unit) {
    val res = LocalResources.current
    val image by produceState<Result<ImageBitmap?>?>(null, path) {
        value = try {
            val bytes = DesktopBridge.readBytes(sessionId, path)
            Result.success(withContext(Dispatchers.Default) { decodeScaled(bytes, 2048)?.asImageBitmap() })
        } catch (error: DesktopBridgeException) {
            Result.failure(error)
        }
    }
    val result = image
    when {
        result == null -> DesktopWait(sessionId to path, onCancel)
        result.isFailure -> PreviewMessage(previewError(res, result.exceptionOrNull() as DesktopBridgeException))
        result.getOrNull() == null -> PreviewMessage(stringResource(R.string.desktop_files_unreadable))
        else -> {
            val bitmap = result.getOrNull()!!
            Image(bitmap, contentDescription = path.substringAfterLast('/'), contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)))
        }
    }
}

/** 大图先按长边缩到 [maxSide] 以内再解码，免得一张照片吃掉几十 MB 内存。 */
private fun decodeScaled(bytes: ByteArray, maxSide: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
}

/** PDF 逐页渲染：先把文件放进缓存目录，页面滑到时才画（同一时间只画一页）。 */
@Composable
private fun PdfPreview(sessionId: String, path: String, onCancel: () -> Unit) {
    val res = LocalResources.current
    val context = LocalContext.current
    val document by produceState<Result<PdfDocument>?>(null, sessionId, path) {
        // IO 打开成功后，主线程接收前也可能被取消，资源所有权始终留在生产协程。
        var owned: PdfDocument? = null
        try {
            val bytes = DesktopBridge.readBytes(sessionId, path)
            val pdf = withContext(Dispatchers.IO) { PdfDocument.open(context, bytes).also { owned = it } }
            value = Result.success(pdf)
            kotlinx.coroutines.awaitCancellation()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: DesktopBridgeException) {
            value = Result.failure(error)
        } catch (error: Exception) {
            value = Result.failure(DesktopBridgeException("unreadable", error.message.orEmpty()))
        } finally {
            owned?.close()
        }
    }
    val opened = document?.getOrNull()
    val result = document
    when {
        result == null -> DesktopWait(sessionId to path, onCancel)
        opened == null -> {
            val error = result.exceptionOrNull() as? DesktopBridgeException
            PreviewMessage(if (error == null || error.code == "unreadable") stringResource(R.string.desktop_files_unreadable) else previewError(res, error))
        }
        else -> LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(opened.pageCount, key = { "page-$it" }) { index ->
                val page by produceState<ImageBitmap?>(null, opened, index) { value = opened.render(index, 1080) }
                val bitmap = page
                if (bitmap == null) {
                    Box(Modifier.fillMaxWidth().aspectRatio(0.707f).background(EtaTheme.colors.surfaceSunken, EtaTheme.shapes.radiusMd))
                } else {
                    Image(bitmap, contentDescription = stringResource(R.string.desktop_files_pdf_page, index + 1), contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1))
                            .background(androidx.compose.ui.graphics.Color.White))
                }
            }
        }
    }
}

internal class PdfDocument private constructor(private val file: File, private val descriptor: ParcelFileDescriptor, private val renderer: PdfRenderer) {
    private val lock = Mutex()
    private var closed = false
    val pageCount: Int get() = renderer.pageCount

    suspend fun render(index: Int, width: Int): ImageBitmap? = lock.withLock {
        if (closed) return@withLock null
        withContext(Dispatchers.IO) {
            renderer.openPage(index).use { page ->
                val height = (width.toFloat() * page.height / page.width.coerceAtLeast(1)).toInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(android.graphics.Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap.asImageBitmap()
            }
        }
    }

    /** 等正在画的那一页画完再关，渲染器不能在页面打开时关闭。 */
    fun close() {
        closed = true
        @OptIn(DelicateCoroutinesApi::class)
        GlobalScope.launch(Dispatchers.IO) {
            lock.withLock {
                runCatching { renderer.close() }
                runCatching { descriptor.close() }
                file.delete()
            }
        }
    }

    companion object {
        fun open(
            context: Context,
            bytes: ByteArray,
            createRenderer: (ParcelFileDescriptor) -> PdfRenderer = { PdfRenderer(it) },
        ): PdfDocument {
            val file = File.createTempFile("desktop-preview", ".pdf", context.cacheDir)
            try {
                file.writeBytes(bytes)
                val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                try {
                    return PdfDocument(file, descriptor, createRenderer(descriptor))
                } catch (error: Throwable) {
                    runCatching { descriptor.close() }.onFailure(error::addSuppressed)
                    throw error
                }
            } catch (error: Throwable) {
                file.delete()
                throw error
            }
        }
    }
}
