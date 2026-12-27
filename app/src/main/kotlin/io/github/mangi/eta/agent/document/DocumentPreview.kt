package io.github.mangi.eta.agent.document

import android.graphics.Bitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import io.github.mangi.eta.ui.navigation.PageGrowth
import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.*
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/** Keep normal web links on their existing route. Citation links never leave the app. */
@Composable
internal fun DocumentAnswerLinks(content: @Composable () -> Unit) {
    val base = LocalUriHandler.current
    val owner = LocalChatHomeShortcuts.current.conversationId
    var source by remember(owner) { mutableStateOf<DocumentCitation?>(null) }
    val handler = remember(base, owner) {
        object : UriHandler {
            override fun openUri(uri: String) {
                if (uri.startsWith(DocumentCitation.ROOT)) source = DocumentCitation.parse(uri)
                else base.openUri(uri)
            }
        }
    }
    CompositionLocalProvider(LocalUriHandler provides handler, content = content)
    source?.let { DocumentPreview(it, owner, onClose = { source = null }) }
}

@Composable
internal fun DocumentPreview(
    source: DocumentCitation, owner: String?, draft: Boolean = false,
    origin: Rect? = null, onClose: () -> Unit,
) {
    var open by remember(source) { mutableStateOf(true) }
    val (visible, progress) = rememberEtaOverlayProgress(open)
    LaunchedEffect(visible, open) { if (!open && !visible) onClose() }
    val close = { open = false }
    EtaOverlayBackHandler(visible, close)
    val window = LocalEtaOverlay.current?.origin ?: Offset.Zero
    val body: @Composable () -> Unit = {
        key(source, owner, draft) {
            DocumentPage(source, owner, draft, origin?.translate(-window), { progress.value }, close)
        }
    }
    if (!EtaOverlayEntry(visible, body) && visible) body()
}

/** 只记读过的起点。上一组的最后一段不一定从整齐的字符边界开始。 */
internal class PreviewPosition(
    val selection: DocumentSelection,
    private val previous: PreviewPosition? = null,
) {
    fun adjacent(slice: DocumentSlice, forward: Boolean): PreviewPosition? {
        val text = slice.unit == DocumentUnit.Line || slice.unit == DocumentUnit.Paragraph
        if (text) {
            if (!forward && previous != null) return previous
            if (!forward && selection.offset > 0) return PreviewPosition(selection.copy(offset = 0))
            val offset = slice.nextOffset
            if (forward && offset != null && offset > selection.offset) {
                return PreviewPosition(selection.copy(offset = offset), this)
            }
        }
        // 表格按坐标，图片和 PDF 按整页翻动，不能将摘录中间的字符当成新单元格或新页。
        val table = slice.unit == DocumentUnit.Row
        val first = if (table) CellWindow.parse(selection.range).top else selection.page
        val step = when (slice.unit) {
            DocumentUnit.Paragraph -> 20
            DocumentUnit.Line -> 100
            DocumentUnit.Row -> if (selection.range == null) 8 else 30
            else -> 1
        }
        if (!forward && first <= 1) return null
        val destination = when {
            !forward -> (first - step).coerceAtLeast(1)
            text && selection.through > first -> selection.through + 1
            else -> first + step
        }
        if (forward && destination > slice.count) return null
        val next = if (table) DocumentSelection(sheet = slice.sheet, range = "A$destination")
            else DocumentSelection(destination)
        return PreviewPosition(next, if (text && forward) this else null)
    }
}

private data class Rendered(val data: DocumentSlice, val bitmap: Bitmap?)

@Composable
private fun DocumentPage(
    source: DocumentCitation, owner: String?, draft: Boolean, origin: Rect?, progress: () -> Float, close: () -> Unit,
) {
    val app = LocalContext.current
    val colors = EtaTheme.colors
    val motion = EtaTheme.motion
    var position by remember { mutableStateOf(PreviewPosition(source.selection)) }
    val selection = position.selection
    var rendered by remember(selection) { mutableStateOf<Rendered?>(null) }
    var error by remember(selection) { mutableStateOf<DocumentFailure?>(null) }
    val pull = remember { Animatable(0f) }
    var drag by remember { mutableFloatStateOf(0f) }
    val flash = remember { Animatable(0f) }
    LaunchedEffect(selection) {
        flash.snapTo(0f)
        try {
            rendered = withContext(Dispatchers.IO) {
                if (!draft && (owner == null || !DocumentShelf.owns(app, source.path, owner)))
                    reject(DocumentFailure.Unavailable)
                val file = DocumentShelf.snapshot(app, source.path)
                val target = selection.range?.let { CellWindow.parse(it) }
                val window = if (target == null) selection else selection.copy(
                    range = "${CellWindow.column(target.left)}${target.top}:${CellWindow.column(minOf(target.left + 11, 16384))}${minOf(target.top + 29, 1_048_576)}")
                val cached = if (window == DocumentSelection()) DocumentIntake.cached(source.path) else null
                val data = cached?.takeIf { it.image != null }
                    ?: DocumentReader.read(file, window, render = true, budget = 16_000)
                Rendered(data, data.image?.let { BitmapFactory.decodeByteArray(it, 0, it.size) })
            }
            if (source.highlight && selection == source.selection) {
                flash.snapTo(1f)
                delay(1100)
                flash.animateTo(0f, motion.calm())
            }
        } catch (e: DocumentException) {
            error = e.reason
        }
    }
    val content = rendered
    val d = content?.data
    val table = d?.unit == DocumentUnit.Row
    val first = if (table) CellWindow.parse(selection.range).top else selection.page
    val previous = d?.let { position.adjacent(it, forward = false) }
    val next = d?.let { position.adjacent(it, forward = true) }
    val threshold = with(LocalDensity.current) { 100.dp.toPx() }
    val dragState = rememberDraggableState { dragDelta -> drag = (drag + dragDelta).coerceAtLeast(0f) }
    Column(Modifier.fillMaxSize().drawWithCache {
        val destination = Rect(0f, 0f, size.width, size.height)
        val mask = Path()
        val radius = 14.dp.toPx()
        onDrawWithContent {
            val p = progress().coerceIn(0f, 1f)
            if (origin == null || motion.reduceMotion || p >= 1f) drawContent()
            else {
                val frame = PageGrowth.bounds(origin, destination, p, media = true)
                mask.reset()
                mask.addRoundRect(RoundRect(frame, CornerRadius(radius * (1f - p))))
                clipPath(mask) { this@onDrawWithContent.drawContent() }
            }
        }
    }.graphicsLayer {
        val p = progress().coerceIn(0f, 1f)
        val pulled = ((drag + pull.value) / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
        // Keep the text behind the paper until the previous card is fully obscured.
        alpha = if (motion.reduceMotion) 1f else motion.panelAlpha(p)
        if (!motion.reduceMotion) {
            scaleX = (1f - .24f * pulled) * (if (origin == null) .94f + .06f * p else 1f)
            scaleY = scaleX
            translationY = drag + pull.value
        }
    }.background(colors.canvas).graphicsLayer {
        alpha = motion.panelInk(progress().coerceIn(0f, 1f))
    }.safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().draggable(dragState, Orientation.Vertical, onDragStopped = {
            if (drag > threshold) close() else {
                pull.snapTo(drag)
                drag = 0f
                pull.animateTo(0f, motion.calm())
            }
        }).padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(source.title ?: stringResource(R.string.doc_source), Modifier.weight(1f), style = EtaTheme.type.headline,
                color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            EtaIconButton(close) { Icon(EtaSymbols.Close, stringResource(R.string.action_close)) }
        }
        if (d != null && table && d.outline.size > 1) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                d.outline.forEach { title ->
                    EtaButton(title, { position = PreviewPosition(DocumentSelection(sheet = title)) },
                        size = EtaButtonSize.Small, kind = if (title == d.sheet) EtaButtonKind.Primary else EtaButtonKind.Tonal)
                }
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds(), contentAlignment = Alignment.TopStart) {
            when {
                error != null -> Text(stringResource(checkNotNull(error).messageRes), Modifier.padding(16.dp), style = EtaTheme.type.body)
                d == null -> EtaListSkeleton()
                else -> key(selection) {
                    when {
                        content.bitmap != null -> DocumentImage(content.bitmap, stringResource(R.string.doc_source))
                        table -> TableContent(d, flash.value, selection.range)
                        else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                            d.text.lines().forEachIndexed { i, line ->
                                Text(line, Modifier.fillMaxWidth().background(colors.accentSoft.copy(alpha = if (i == 0) flash.value else 0f))
                                    .padding(vertical = 3.dp),
                                    style = if (line.startsWith("# ")) EtaTheme.type.title2 else EtaTheme.type.body,
                                    color = colors.textPrimary)
                            }
                        }
                    }
                    if (content.bitmap != null && flash.value > 0f) {
                        Box(Modifier.fillMaxSize().background(colors.accent.copy(alpha = .10f * flash.value)))
                    }
                }
            }
        }
        if (d != null && (previous != null || next != null || d.count > 1)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                EtaIconButton({ previous?.let { position = it } }, enabled = previous != null) { Icon(EtaSymbols.ChevronLeft, stringResource(R.string.doc_previous)) }
                val label = when (d.unit) {
                    DocumentUnit.Row, DocumentUnit.Line -> R.string.doc_line_number
                    DocumentUnit.Paragraph -> R.string.doc_paragraph_number
                    else -> R.string.doc_page_number
                }
                Text(stringResource(label, first, d.count), Modifier.weight(1f), style = EtaTheme.type.footnote,
                    color = colors.textSecondary, textAlign = TextAlign.Center)
                EtaIconButton({ next?.let { position = it } }, enabled = next != null) { Icon(EtaSymbols.ChevronRight, stringResource(R.string.doc_next)) }
            }
        }
    }
}

@Composable
private fun DocumentImage(bitmap: Bitmap, description: String) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Image(bitmap.asImageBitmap(), description, Modifier.fillMaxSize().pointerInput(bitmap) {
        detectTransformGestures { center, pan, zoom, _ ->
            val next = (scale * zoom).coerceIn(1f, 6f)
            val pivot = center - Offset(size.width / 2f, size.height / 2f)
            val shift = pivot + (offset - pivot) * (next / scale) + pan
            val x = size.width * (next - 1) / 2
            val y = size.height * (next - 1) / 2
            scale = next
            offset = Offset(shift.x.coerceIn(-x, x), shift.y.coerceIn(-y, y))
        }
    }.graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y })
}

@Composable
private fun TableContent(doc: DocumentSlice, flash: Float, range: String?) {
    val target = remember(range) { CellWindow.parse(range) }
    val colors = EtaTheme.colors
    val cells = remember(doc) { doc.text.lineSequence().mapNotNull { line ->
        val key = line.substringBefore('=')
        if (key.isEmpty() || '=' !in line) null else runCatching { CellWindow.cell(key) to line.substringAfter('=') }.getOrNull()
    }.toMap() }
    val columns = remember(cells, target) { (cells.keys.map { it.first } + target.left).distinct().sorted() }
    val rows = remember(cells, target) { (cells.keys.map { it.second } + target.top).distinct().sorted() }
    Column(Modifier.fillMaxSize().horizontalScroll(rememberScrollState()).verticalScroll(rememberScrollState()).padding(12.dp)) {
        (listOf(0) + rows).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Min)) {
                (listOf(0) + columns).forEach { column ->
                    val label = row == 0 || column == 0
                    val value = when {
                        row == 0 -> CellWindow.column(column)
                        column == 0 -> row.toString()
                        else -> cells[column to row].orEmpty()
                    }
                    val fill = when {
                        label -> colors.surfaceSunken
                        column == target.left && row == target.top -> colors.accentSoft.copy(alpha = flash)
                        else -> colors.surface
                    }
                    Text(value, Modifier.padding(1.dp).fillMaxHeight().width(if (column == 0) 64.dp else 132.dp)
                        .background(fill).padding(10.dp), color = colors.textPrimary, style = EtaTheme.type.subhead)
                }
            }
        }
    }
}
