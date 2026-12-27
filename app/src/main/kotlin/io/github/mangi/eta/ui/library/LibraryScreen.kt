package io.github.mangi.eta.ui.library

import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.library.*
import io.github.mangi.eta.ui.artifact.ArtifactViewer
import io.github.mangi.eta.ui.app.LocalPlatformDensity
import io.github.mangi.eta.ui.artifact.ChartKind
import io.github.mangi.eta.ui.components.*
import io.github.mangi.eta.ui.theme.EtaShapes
import io.github.mangi.eta.ui.theme.EtaTheme
import java.text.DateFormat
import java.util.Date
import java.util.Calendar
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

internal fun LibraryKind.labelRes(): Int = when (this) {
    LibraryKind.WEB, LibraryKind.GRAPHIC -> R.string.artifact_library_web
    LibraryKind.CHART -> R.string.artifact_library_chart
    LibraryKind.TABLE -> R.string.artifact_library_table
    LibraryKind.IMAGE -> R.string.artifact_library_image
    LibraryKind.FILE -> R.string.artifact_library_file
}

internal enum class LibraryLayout { Gallery, Timeline, Focus }

@Composable
internal fun LibraryScreen(
    onBack: () -> Unit,
    onOpenConversation: (String) -> Unit,
    initialQuery: String = "",
    initialEntryId: String? = null,
) {
    val context = LocalContext.current.applicationContext
    val repository = remember(context) { LibraryRepository(context) }
    val loader = remember(repository) { LibraryPreviewLoader(context, repository) }
    val state by remember(repository) { repository.observe() }.collectAsState(LibraryState())
    LaunchedEffect(loader, state.entries, state.scanning, state.failed) {
        if (!state.scanning && !state.failed) loader.retainActive(state.entries)
    }
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<LibraryEntry?>(null) }
    var bounds by remember { mutableStateOf<Rect?>(null) }
    val previewer = LocalChatImagePreviewer.current
    val other = stringResource(R.string.artifact_others)
    fun openEntry(entry: LibraryEntry, rect: Rect?) {
        bounds = rect
        if (entry.kind == LibraryKind.IMAGE) {
            scope.launch {
                val preview = loader.load(entry, other)
                if (preview is LibraryPreview.Photo && previewer != null) {
                    previewer.open(listOf(preview.source), sourceBoundsProvider = { rect }, sourceCornerRadius = EtaShapes.md)
                } else selected = entry
            }
        } else selected = entry
    }
    var openingResult by rememberSaveable(initialEntryId) { mutableStateOf(initialEntryId != null) }
    LaunchedEffect(initialEntryId, state.entries, state.scanning) {
        if (openingResult) {
            val result = state.entries.firstOrNull { it.id == initialEntryId }
            // Re-resolve the exact source before opening even a cached result.
            // No full-library scan is needed once this one original is verified.
            if (result != null && repository.original(result, result.latest) != null) {
                openingResult = false
                openEntry(result, null)
            } else if (!state.scanning) {
                openingResult = false
            }
        }
    }
    LibraryContent(state, onBack, onEntry = ::openEntry, load = { loader.load(it, other) }, initialQuery = initialQuery)
    // 关上时面板带着原来的内容滑下去，滑完才清掉。
    var held by remember { mutableStateOf<LibraryEntry?>(null) }
    selected?.let { held = it }
    held?.let { entry ->
        // A removed conversation must not continue exposing a cached preview.
        LaunchedEffect(state.entries, state.scanning) {
            if (!state.scanning && state.entries.none { it.id == entry.id }) selected = null
        }
        LibraryEntryDetail(entry, repository, selected != null, { selected = null }, { if (selected == null) held = null }, { bounds },
            onOpenConversation = {
                scope.launch {
                    if (repository.original(entry, entry.latest) != null) {
                        selected = null
                        onOpenConversation(entry.conversationId)
                    } else {
                        selected = null
                        EtaToastCenter.show(context, R.string.artifact_library_missing)
                    }
                }
            })
    }
}

private val filters = listOf(null, LibraryKind.WEB, LibraryKind.CHART, LibraryKind.TABLE, LibraryKind.IMAGE, LibraryKind.FILE)
internal fun filterLibrary(entries: List<LibraryEntry>, filter: LibraryKind?, query: String): List<LibraryEntry> =
    entries.filter { (filter == null || it.kind == filter || filter == LibraryKind.WEB && it.kind == LibraryKind.GRAPHIC) &&
        (query.isBlank() || it.title.contains(query.trim(), ignoreCase = true)) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LibraryContent(
    state: LibraryState,
    onBack: () -> Unit,
    onEntry: (LibraryEntry, Rect?) -> Unit,
    load: suspend (LibraryEntry) -> LibraryPreview,
    layout: LibraryLayout = LibraryLayout.Gallery,
    grid: LazyGridState = rememberLazyGridState(),
    initialQuery: String = "",
    onFilterTextLayout: ((String, TextLayoutResult) -> Unit)? = null,
) {
    val colors = EtaTheme.colors
    val layoutDensity = LocalDensity.current
    // The compact cover screen scales app density; retain a physical 44dp hit target.
    val platformDensity = LocalPlatformDensity.current ?: layoutDensity
    val filterTarget = maxOf(44.dp, (44f * platformDensity.density / layoutDensity.density).dp)
    var query by rememberSaveable(initialQuery) { mutableStateOf(initialQuery) }
    var filter by rememberSaveable { mutableStateOf<LibraryKind?>(null) }
    val visible = remember(state.entries, filter, query) { filterLibrary(state.entries, filter, query) }
    LaunchedEffect(query, filter) { grid.requestScrollToItem(0) }
    val grouped = remember(visible) {
        visible.groupBy { entry ->
            Calendar.getInstance().apply {
                timeInMillis = entry.time
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }.toSortedMap(compareByDescending { it })
    }
    val dateFormat = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val scroll by remember { derivedStateOf { grid.isScrollInProgress } }
    val motion = EtaTheme.motion
    Column(Modifier.fillMaxSize().background(colors.canvas).safeDrawingPadding().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            MiuixBackButton(onBack)
            Text(stringResource(R.string.artifact_library_title), color = colors.textPrimary, style = EtaTheme.type.headline)
        }
        EtaTextField(query, { query = it }, Modifier.fillMaxWidth(), label = stringResource(R.string.artifact_library_search),
            singleLine = true, useLabelAsPlaceholder = true)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            filters.forEach { item ->
                val active = filter == item
                val label = stringResource(item?.labelRes() ?: R.string.artifact_library_all)
                EtaButton(label, { filter = item },
                    // Always use the real fully measured layout for these six accessible labels.
                    // The diagnostic callback is optional, the production layout branch is not.
                    onLabelLayout = { measured -> onFilterTextLayout?.invoke(label, measured) },
                    kind = if (active) EtaButtonKind.Primary else EtaButtonKind.Ghost,
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp), minHeight = filterTarget, minWidth = filterTarget,
                    cornerRadius = EtaShapes.sm)
            }
        }
        if (visible.isEmpty()) {
            val all = query.isBlank() && filter == null
            val message = when {
                state.failed -> R.string.artifact_library_failed
                state.scanning -> R.string.artifact_library_scanning
                all -> R.string.artifact_library_empty
                else -> R.string.artifact_library_no_matches
            }
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                EtaCrossfade(message, label = "library_empty") { shown ->
                    ListEmptyState(stringResource(shown), icon = when (shown) {
                        R.string.artifact_library_failed -> EtaSymbols.Error
                        R.string.artifact_library_no_matches, R.string.artifact_library_scanning -> EtaSymbols.Search
                        else -> EtaSymbols.FolderOpen
                    })
                }
            }
        } else {
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val columns = when {
                    layout == LibraryLayout.Timeline || maxWidth < 300.dp -> 1
                    maxWidth >= 680.dp -> 3
                    else -> 2
                }
                LazyVerticalGrid(GridCells.Fixed(columns), state = grid, modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    grouped.forEach { (time, entries) ->
                        item(key = "date-$time", span = { GridItemSpan(maxLineSpan) }) {
                            Text(dateFormat.format(Date(time)), color = colors.textSecondary, style = EtaTheme.type.footnote,
                                modifier = Modifier.padding(top = 12.dp))
                        }
                        items(entries, key = { it.id }, span = { entry ->
                            GridItemSpan(if (layout == LibraryLayout.Focus && entry === entries.first()) maxLineSpan else 1)
                        }) { entry ->
                            LibraryTile(entry, scroll, load, layout == LibraryLayout.Timeline,
                                // 换一类、搜字时，留下来的那几张滑到新位置，不是整屏重来。
                                Modifier.animateItem(motion.contentIn(), if (motion.reduceMotion) null else motion.calm(), motion.contentOut()),
                                onOpen = { onEntry(entry, it) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryTile(entry: LibraryEntry, scrolling: Boolean, loader: suspend (LibraryEntry) -> LibraryPreview,
                        horizontal: Boolean, modifier: Modifier = Modifier, onOpen: (Rect?) -> Unit) {
    var preview by remember(entry) { mutableStateOf<LibraryPreview?>(null) }
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val currentLoader by rememberUpdatedState(loader)
    LaunchedEffect(entry, scrolling) {
        if (!scrolling && preview == null) preview = currentLoader(entry)
    }
    val colors = EtaTheme.colors
    val title = entry.title.ifBlank { stringResource(entry.kind.labelRes()) }
    val compact = preview == LibraryPreview.OpenOriginal || preview == LibraryPreview.Missing ||
        preview == LibraryPreview.LocalFile || preview == LibraryPreview.ExternalFile
    val previewPane: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier.onPlaced { coordinates = it }
            .clip(EtaShapes.radiusMd).background(if (colors.isDark) colors.surfaceRaised else colors.surfaceSunken)
            .border(1.dp, colors.outline, EtaShapes.radiusMd).padding(12.dp),
            contentAlignment = Alignment.Center) {
            // 画面读出来时淡进来，不是「网页」两个字一下子变成图。
            EtaAnimatedContent(preview, contentAlignment = Alignment.Center, label = "library_preview") { PreviewContent(it, entry) }
        }
    }
    val labels: @Composable () -> Unit = {
        Text(title, style = EtaTheme.type.rowTitle, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (entry.versions.size > 1) Text(stringResource(R.string.artifact_version, entry.versions.size),
            style = EtaTheme.type.caption, color = colors.textSecondary)
    }
    if (horizontal) Row(modifier.fillMaxWidth().clip(EtaShapes.radiusMd).clickable { onOpen(coordinates?.takeIf { it.isAttached }?.boundsInWindow()) },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        previewPane(Modifier.width(120.dp).heightIn(min = 56.dp).then(if (compact) Modifier else Modifier.height(104.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) { labels() }
    } else Column(modifier.fillMaxWidth().clip(EtaShapes.radiusMd).clickable { onOpen(coordinates?.takeIf { it.isAttached }?.boundsInWindow()) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        previewPane(Modifier.fillMaxWidth().then(if (compact) Modifier.heightIn(min = 64.dp) else Modifier.aspectRatio(1.25f)))
        Column(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { labels() }
    }
}

@Composable
private fun PreviewContent(preview: LibraryPreview?, entry: LibraryEntry) {
    val colors = EtaTheme.colors
    when (preview) {
        is LibraryPreview.Photo -> Image(remember(preview.bitmap) { preview.bitmap.asImageBitmap() },
            stringResource(R.string.artifact_library_image), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        is LibraryPreview.Plot -> {
            val chart = preview.chart
            val marks = chart.points
            val ink = colors.textPrimary
            val accent = colors.accent
            if (chart.kind == ChartKind.NUMBER) {
                Text(marks.first().value.toString().removeSuffix(".0"), color = ink, style = EtaTheme.type.headline,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // Use ordinary scaled text for an exact category/value, rather than
                // packing tiny labels onto every narrow bar. The full original is a tap away.
                val highlight = marks.maxBy { kotlin.math.abs(it.value) }
                Text("${highlight.label} · ${highlight.value.toString().removeSuffix(".0")}",
                    color = ink, style = EtaTheme.type.footnote, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Canvas(Modifier.fillMaxWidth().weight(1f)) {
                    val low = minOf(0.0, marks.minOf { it.value })
                    val high = maxOf(0.0, marks.maxOf { it.value })
                    val range = (high - low).takeIf { it > 0 } ?: 1.0
                    fun y(value: Double) = size.height * (1f - ((value - low) / range).toFloat())
                    val step = size.width / marks.size
                    when (chart.kind) {
                        ChartKind.SHARE -> {
                            var angle = -90f
                            val total = marks.sumOf { it.value }
                            marks.forEachIndexed { index, mark ->
                                val sweep = (mark.value / total * 360).toFloat()
                                val diameter = minOf(size.width, size.height)
                                drawArc(if (mark == highlight) accent else ink.copy(alpha = (.9f - index * .12f).coerceAtLeast(.25f)),
                                    angle, sweep, true, Offset((size.width-diameter)/2, (size.height-diameter)/2), Size(diameter,diameter))
                                angle += sweep
                            }
                        }
                        ChartKind.BAR -> {
                            drawLine(colors.outlineStrong, Offset(0f, y(0.0)), Offset(size.width, y(0.0)), 1.dp.toPx())
                            marks.forEachIndexed { index, mark ->
                                val value = y(mark.value)
                                val zero = y(0.0)
                                drawRect(if (mark == highlight) accent else ink, Offset(step * (index + .2f), minOf(value, zero)),
                                    Size(step * .6f, kotlin.math.abs(value - zero)))
                            }
                        }
                        else -> {
                            val path = Path()
                            val xy = marks.mapIndexed { index, mark -> Offset(step * (index + .5f), y(mark.value)) }
                            if (chart.kind == ChartKind.AREA) {
                                path.moveTo(xy.first().x, y(0.0))
                                xy.forEach { path.lineTo(it.x, it.y) }
                                path.lineTo(xy.last().x, y(0.0)); path.close()
                                drawPath(path, accent.copy(alpha = .22f))
                            }
                            xy.zipWithNext().forEach { (a, b) -> drawLine(ink, a, b, strokeWidth = 2.dp.toPx()) }
                            if (xy.size == 1) drawCircle(accent, 3.dp.toPx(), xy.first())
                        }
                    }
                }
            }
        }
        is LibraryPreview.Rows -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            preview.cells.forEachIndexed { row, cells ->
                if (row != 0) Box(Modifier.height(1.dp).fillMaxWidth().background(colors.outline))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    cells.forEach { cell ->
                        Text(cell, Modifier.weight(1f), color = if (row == 0) colors.textPrimary else colors.textSecondary,
                            style = EtaTheme.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        else -> Text(stringResource(when (preview) {
            LibraryPreview.Missing -> R.string.artifact_library_missing
            LibraryPreview.LocalFile, LibraryPreview.ExternalFile -> R.string.artifact_library_file
            LibraryPreview.OpenOriginal -> R.string.artifact_library_original
            else -> entry.kind.labelRes()
        }), color = colors.textSecondary, style = EtaTheme.type.footnote)
    }
}

@Composable
private fun LibraryEntryDetail(entry: LibraryEntry, repository: LibraryRepository, show: Boolean, onDismiss: () -> Unit,
                               onGone: () -> Unit, bounds: () -> Rect?, onOpenConversation: () -> Unit) {
    var version by remember(entry) { mutableIntStateOf(entry.versions.lastIndex) }
    val original by produceState<LibraryOriginal?>(null, entry, version) {
        value = repository.original(entry, entry.versions[version])
    }
    EtaSheet(show = show, title = entry.title.ifBlank { stringResource(entry.kind.labelRes()) }, scrollContent = true,
        onDismissRequest = onDismiss, onDismissFinished = onGone) {
        Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (entry.versions.size > 1) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                EtaIconButton({ version-- }, enabled = version > 0) {
                    Icon(EtaSymbols.ChevronLeft, stringResource(R.string.chat_long_image_previous), tint = EtaTheme.colors.textPrimary)
                }
                Text(stringResource(R.string.artifact_version, version + 1), color = EtaTheme.colors.textSecondary,
                    style = EtaTheme.type.footnote)
                EtaIconButton({ version++ }, enabled = version < entry.versions.lastIndex) {
                    Icon(EtaSymbols.ChevronRight, stringResource(R.string.chat_long_image_next), tint = EtaTheme.colors.textPrimary)
                }
            }
            val card = original as? LibraryOriginal.Card
            if (card != null) ArtifactViewer(card.artifact, version + 1, cardBounds = bounds)
            EtaButton(stringResource(R.string.artifact_library_original), onOpenConversation, Modifier.fillMaxWidth(),
                kind = EtaButtonKind.Primary)
        }
    }
}
