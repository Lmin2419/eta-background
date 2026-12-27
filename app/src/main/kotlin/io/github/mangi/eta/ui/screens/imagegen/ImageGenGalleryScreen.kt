package io.github.mangi.eta.ui.screens.imagegen

import android.content.Context
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import io.github.mangi.eta.ui.theme.EtaShapes
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaSymbols

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.imagegen.GeneratedImageRecord
import io.github.mangi.eta.agent.imagegen.GeneratedImageStore
import io.github.mangi.eta.ui.components.EtaIconButton
import io.github.mangi.eta.ui.components.EtaToastCenter
import io.github.mangi.eta.ui.components.EtaWindowDialog
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.LocalChatImagePreviewer
import io.github.mangi.eta.ui.components.MiuixDialogActions
import io.github.mangi.eta.ui.components.MiuixScaffoldPage
import io.github.mangi.eta.ui.components.rememberChatImageBitmap
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

private const val GALLERY_COLUMNS = 3

/**
 * 已生成图片画廊（PANG 样式）：三列方格，点开全屏看大图（大图里可保存、分享），长按删一张，右上角清空全部。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ImageGenGalleryScreen(onBack: () -> Unit) {
    var settings by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (settings) {
        NavigationBackHandler(
            state = androidx.navigationevent.compose.rememberNavigationEventState(NavigationEventInfo.None),
            isBackEnabled = true, onBackCompleted = { settings = false },
        )
        ImageGenSettingsScreen(onBack = { settings = false }, onOpenGallery = { settings = false })
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val previewer = LocalChatImagePreviewer.current
    var records by remember { mutableStateOf<List<GeneratedImageRecord>>(emptyList()) }
    var totalBytes by remember { mutableLongStateOf(0L) }
    var confirmClearAll by remember { mutableStateOf(false) }
    val pending by GalleryDeletion.pending.collectAsState()
    val timeout = LocalAccessibilityManager.current
    val itemBounds = remember { mutableStateMapOf<Int, Rect>() }

    fun reload() {
        scope.launch {
            val (list, bytes) = withContext(Dispatchers.IO) {
                GeneratedImageStore.listRecords(context) to GeneratedImageStore.totalStorageBytes(context)
            }
            records = list
            totalBytes = bytes
        }
    }
    LaunchedEffect(pending) { reload() }
    val visibleRecords = records.filterNot { it.id in pending }
    val imagePaths = visibleRecords.map { it.filePath }
    val openAt: (Int) -> Unit = { idx ->
        previewer?.open(
            images = imagePaths,
            initialIndex = idx,
            groupKey = "image_gen_gallery",
            sourceBoundsProvider = { page -> itemBounds[page] },
            sourceCornerRadius = 14.dp,
        )
    }

    val resources = LocalResources.current
    MiuixScaffoldPage(
        title = stringResource(R.string.image_gen_gallery_title),
        onBack = onBack,
        actions = {
            if (records.isNotEmpty()) {
                EtaIconButton(onClick = { confirmClearAll = true }) {
                    Icon(EtaSymbols.DeleteSweep, contentDescription = stringResource(R.string.imagegen_gallery_clear_title), tint = EtaTheme.colors.textPrimary)
                }
            }
        },
        overlay = {
            EtaWindowDialog(
                show = confirmClearAll,
                title = stringResource(R.string.imagegen_gallery_clear_title),
                summary = pluralStringResource(
                    R.plurals.imagegen_gallery_clear_message,
                    records.size,
                    records.size,
                    formatImageStorageSize(totalBytes),
                ),
                onDismissRequest = { confirmClearAll = false },
            ) {
                MiuixDialogActions(
                    confirmText = stringResource(R.string.imagegen_action_clear),
                    onCancel = { confirmClearAll = false },
                    onConfirm = {
                        confirmClearAll = false
                        scope.launch {
                            val count = withContext(Dispatchers.IO) { GeneratedImageStore.clearAll(context) }
                            reload()
                            EtaToastCenter.show(
                                context,
                                if (count > 0) {
                                    resources.getQuantityString(R.plurals.imagegen_gallery_cleared, count, count)
                                } else {
                                    resources.getString(R.string.imagegen_gallery_nothing_to_clear)
                                },
                                Toast.LENGTH_SHORT,
                            )
                        }
                    },
                )
            }

        },
    ) {
        if (visibleRecords.isEmpty()) {
            item(key = "empty") {
                ListEmptyState(
                    title = stringResource(R.string.imagegen_gallery_empty_title),
                    icon = EtaSymbols.Image,
                    action = { EtaButton(stringResource(R.string.image_gen_settings_title), { settings = true }) },
                )
            }
            return@MiuixScaffoldPage
        }
        item(key = "summary") {
            Text(
                stringResource(
                    R.string.imagegen_gallery_header_with_delete,
                    pluralStringResource(
                        R.plurals.imagegen_gallery_header_summary,
                        records.size,
                        records.size,
                        formatImageStorageSize(totalBytes),
                    ),
                ),
                style = EtaTheme.type.caption,
                color = EtaTheme.colors.textTertiary,
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
            )
        }
        val rows = visibleRecords.withIndex().chunked(GALLERY_COLUMNS)
        rows.forEachIndexed { rowIndex, row ->
            item(key = "row-$rowIndex-${row.first().value.id}") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    row.forEach { (index, record) ->
                        GalleryTile(
                            record = record,
                            modifier = Modifier.weight(1f)
                                .onGloballyPositioned { itemBounds[index] = it.boundsInWindow() },
                            onClick = { openAt(index) },
                            onLongClick = {
                                val delayMs = timeout?.calculateRecommendedTimeoutMillis(4000, containsText = true, containsControls = true) ?: 4000L
                                GalleryDeletion.stage(context, record, delayMs)
                            },
                        )
                    }
                    repeat(GALLERY_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GalleryTile(
    record: GeneratedImageRecord,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val bitmap = rememberChatImageBitmap(record.filePath, maxDimensionPx = 480)
    Box(
        modifier.aspectRatio(1f).clip(EtaShapes.radiusMd).background(EtaTheme.colors.surfaceSunken)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        if (bitmap != null) {
            Image(bitmap, contentDescription = record.prompt.take(60), contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}


/** Hide immediately; delete only after the same accessible undo window as the notice.
 * Navigation or rotation does not discard an outstanding Undo. Process death keeps the file.
 */
internal object GalleryDeletion {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val jobs = mutableMapOf<String, Job>()
    val pending = MutableStateFlow<Set<String>>(emptySet())
    fun stage(context: Context, record: GeneratedImageRecord, timeout: Long) {
        val app = context.applicationContext
        if (record.id in jobs) return
        pending.value = pending.value + record.id
        jobs[record.id] = scope.launch {
            kotlinx.coroutines.delay(timeout.coerceAtLeast(4000L))
            jobs.remove(record.id)
            try {
                val ok = withContext(Dispatchers.IO) {
                    val current = GeneratedImageStore.findById(app, record.id)
                    current == null || (current.filePath == record.filePath && GeneratedImageStore.deleteRecord(app, current.filePath))
                }
                if (!ok) EtaToastCenter.show(app, R.string.imagegen_gallery_delete_failed)
            } finally {
                pending.value = pending.value - record.id
            }
        }
        EtaToastCenter.showAction(app.getString(R.string.imagegen_gallery_deleted), app.getString(R.string.eta_undo)) {
            if (jobs.remove(record.id)?.also { it.cancel() } != null) pending.value = pending.value - record.id
        }
    }
}
