package io.github.mangi.eta.ui.components

import io.github.mangi.eta.ui.theme.EtaShapes
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.components.coui.rememberEtaMenuAnchor
import io.github.mangi.eta.ui.components.coui.etaMenuAnchor
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import io.github.mangi.eta.agent.document.DocumentShelf
import io.github.mangi.eta.agent.document.DocumentCitation
import io.github.mangi.eta.agent.document.DocumentPreview
import io.github.mangi.eta.agent.document.DocumentIntake
import io.github.mangi.eta.agent.document.DocumentUnit
import io.github.mangi.eta.agent.document.messageRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.AgentFileReference
import io.github.mangi.eta.agent.model.AgentFileReferenceKind
import io.github.mangi.eta.ui.model.PendingFileReferenceUi
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.LocalDismissState
import top.yukonga.miuix.kmp.layout.DialogDefaults

internal val ChatInputPopupMargin = 8.dp
internal val ChatInputActionSize = 40.dp
internal val ChatInputActionIconSize = 24.dp

@Composable
internal fun AgentAttachmentPickerButton(
    popupAnchorTopPx: Int,
    popupMaxHeight: Dp,
    onAttachImage: (String) -> Unit,
    onAttachFiles: (List<String>) -> Unit,
    onAttachFolder: (String) -> Unit,
    onAttachFilePath: (String) -> Unit,
    modifier: Modifier = Modifier,
    efforts: List<io.github.mangi.eta.data.model.ReasoningEffort> = emptyList(),
    effort: io.github.mangi.eta.data.model.ReasoningEffort = io.github.mangi.eta.data.model.ReasoningEffort.DEFAULT,
    onEffort: (io.github.mangi.eta.data.model.ReasoningEffort) -> Unit = {},
    onCommand: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var showPopup by remember { mutableStateOf(false) }
    var showPathDialog by remember { mutableStateOf(false) }
    var pathInput by remember { mutableStateOf("") }
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(),
    ) { uris ->
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            onAttachImage(uri.toString())
        }
    }
    // 拍照：相机把原片写到我们给的地址。地址要存进 saveable，相机开着时本页被系统回收也能接上。
    var cameraTarget by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val target = cameraTarget?.let(android.net.Uri::parse) ?: return@rememberLauncherForActivityResult
        cameraTarget = null
        if (saved) onAttachImage(target.toString()) else CameraCapture.discard(context, target)
    }
    val cameraAvailable = remember(context) { CameraCapture.available(context) }
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) onAttachFiles(uris.map { it.toString() })
    }
    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) onAttachFolder(uri.toString())
    }

    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    Box(modifier = modifier) {
        EtaIconButton({ keyboard?.hide(); showPopup = true }) {
            Icon(EtaSymbols.Add, stringResource(R.string.ui_add_attachment_dba9e8), Modifier.size(ChatInputActionIconSize), tint = EtaTheme.colors.textSecondary)
        }
    }
    // 「＋」（34 号第 4 节）：一张面板，上面一排大图标放最常用的，中间思考强度，下面几行放少用的。
    val remote = LocalRemoteComposer.current
    val takePhoto = {
        showPopup = false
        val target = CameraCapture.newTarget(context)
        if (target == null) {
            EtaToastCenter.show(context, R.string.attachment_camera_failed)
        } else {
            cameraTarget = target.toString()
            try {
                camera.launch(target)
            } catch (_: android.content.ActivityNotFoundException) {
                cameraTarget = null
                CameraCapture.discard(context, target)
                EtaToastCenter.show(context, R.string.attachment_camera_missing)
            }
        }
    }
    EtaSheet(showPopup, title = stringResource(R.string.attachment_add), onDismissRequest = { showPopup = false }, scrollContent = true) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (cameraAvailable) AttachmentTile(EtaSymbols.PhotoCamera, stringResource(R.string.attachment_camera), Modifier.weight(1f), takePhoto)
                AttachmentTile(EtaSymbols.Image, stringResource(R.string.attachment_image), Modifier.weight(1f)) {
                    showPopup = false; photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                AttachmentTile(EtaSymbols.Description, stringResource(R.string.attachment_file), Modifier.weight(1f)) {
                    showPopup = false; filePicker.launch(arrayOf("*/*"))
                }
                if (remote == null) AttachmentTile(EtaSymbols.Folder, stringResource(R.string.attachment_folder), Modifier.weight(1f)) {
                    showPopup = false; folderPicker.launch(null)
                }
            }
            EtaEffortSlider(efforts, effort, onEffort)
            Column {
                if (onCommand != null) EtaMenuItem(stringResource(R.string.hig_commands), icon = EtaSymbols.KeyboardCommandKey,
                    onClick = { showPopup = false; onCommand() })
                if (remote == null) EtaMenuItem(stringResource(R.string.attachment_enter_path), icon = EtaSymbols.Link, onClick = {
                    showPopup = false; pathInput = ""; showPathDialog = true
                })
                remote?.onBrowseDesktopFiles?.let { browse ->
                    EtaMenuItem(stringResource(R.string.desktop_file_browse), icon = EtaSymbols.Folder, onClick = { showPopup = false; browse() })
                }
            }
        }
    }

    io.github.mangi.eta.ui.components.coui.EtaCouiInputDialog(
        visible = showPathDialog,
        title = stringResource(R.string.ui_input_file_path_36d474),
        message = stringResource(R.string.ui_supports_files_and_folders_under_internal_storage_or_520786),
        value = pathInput,
        onValueChange = { pathInput = it },
        placeholder = stringResource(R.string.ui_absolute_path_9ac6fc),
        confirmText = stringResource(R.string.attachment_add),
        confirmEnabled = pathInput.trim().startsWith('/'),
        onConfirm = {
            val path = pathInput.trim()
            showPathDialog = false
            onAttachFilePath(path)
        },
        onDismissRequest = { showPathDialog = false },
    )
}

/** 「＋」面板最上面那一排：灰底圆角块，图标在上、字在下。 */
@Composable
private fun AttachmentTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    val colors = EtaTheme.colors
    Column(modifier.clip(EtaTheme.shapes.radiusLg).background(colors.controlFill)
        .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick).padding(horizontal = 4.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.size(24.dp), tint = colors.textPrimary)
        Text(label, style = EtaTheme.type.footnote, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun PendingFileReferenceStrip(
    references: List<PendingFileReferenceUi>,
    onRemoveReference: (String) -> Unit,
    modifier: Modifier = Modifier,
    onBounds: (Rect) -> Unit = {},
) {
    val uiMotion = EtaTheme.motion
    val listState = rememberLazyListState()
    var previousCount by remember { mutableIntStateOf(references.size) }
    LaunchedEffect(references.size) {
        if (references.size > previousCount && references.isNotEmpty()) {
            listState.animateScrollToItem(references.lastIndex)
        }
        previousCount = references.size
    }
    LazyRow(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(
            items = references,
            key = { it.id },
        ) { pending ->
            AttachmentCard(
                pending.reference,
                Modifier.animateItem(fadeInSpec = null, placementSpec = uiMotion.calm(), fadeOutSpec = null)
                    .attachmentItemEntrance().onGloballyPositioned { node ->
                        val box = node.boundsInRoot()
                        if (!box.isEmpty && listState.layoutInfo.visibleItemsInfo.firstOrNull()?.key == pending.id) onBounds(box)
                    },
                onRemove = { onRemoveReference(pending.id) },
            )
        }
    }
}

/**
 * 附件胶囊与缩略图的入场动效：在 graphicsLayer 阶段驱动缩放、纵向微移与透明度，避免引发组合期重组。
 */
internal fun Modifier.attachmentItemEntrance(): Modifier = composed {
    val motion = EtaTheme.motion
    if (motion.reduceMotion) return@composed this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, motion.settle()) }
    graphicsLayer {
        val p = progress.value
        alpha = p
        val scale = 0.9f + 0.1f * p
        scaleX = scale
        scaleY = scale
        translationY = (1f - p) * 6.dp.toPx()
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun SentFileReferenceFlow(
    references: List<AgentFileReference>,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        references.forEach { reference -> androidx.compose.runtime.key(reference.absolutePath) {
            AttachmentCard(reference)
        } }
    }
}

@Composable
private fun AttachmentCard(reference: AgentFileReference, modifier: Modifier = Modifier, onRemove: (() -> Unit)? = null) {
    val path = reference.absolutePath
    val opaque = DocumentIntake.attachmentOnly(path)
    val document = DocumentShelf.alias(path) != null
    val folder = reference.kind == AgentFileReferenceKind.Directory
    val owner = LocalChatHomeShortcuts.current.conversationId
    val context = LocalContext.current
    val state = if (document) DocumentIntake.states.collectAsState().value[path] else null
    var failed by remember(path) { mutableStateOf<Int?>(null) }
    var show by remember(path) { mutableStateOf(false) }
    var bounds by remember(path) { mutableStateOf<Rect?>(null) }
    LaunchedEffect(path, owner, state == null) {
        if (document && state == null) {
            failed = withContext(Dispatchers.IO) {
                try {
                    if (onRemove == null && (owner == null || !DocumentShelf.owns(context, path, owner))) R.string.doc_unavailable
                    else if (opaque) { DocumentShelf.snapshot(context, path); null }
                    else { DocumentIntake.preview(context, path); null }
                } catch (error: io.github.mangi.eta.agent.document.DocumentException) {
                    error.reason.messageRes
                }
            }
        }
    }
    val error = state?.error ?: failed
    val colors = EtaTheme.colors
    val fraction = if (state != null && state.size > 0) (state.bytes.toFloat() / state.size).coerceIn(0f, 1f) else null
    val detail = when {
        error != null -> stringResource(error)
        opaque && (state == null || state.attachmentOnly) -> stringResource(R.string.doc_attached)
        state?.unit != null -> {
            val units = when (state.unit) {
                DocumentUnit.Slide, DocumentUnit.Page -> R.plurals.doc_pages
                DocumentUnit.Paragraph -> R.plurals.doc_paragraphs
                DocumentUnit.Line, DocumentUnit.Row -> R.plurals.doc_lines
                else -> null
            }
            listOfNotNull(units?.let { pluralStringResource(it, state.count, state.count) }, stringResource(R.string.doc_ready)).joinToString(" · ")
        }
        state != null && state.bytes > 0 -> stringResource(R.string.doc_bytes,
            android.text.format.Formatter.formatShortFileSize(context, state.bytes))
        document -> stringResource(R.string.doc_reading)
        else -> null
    }
    Row(modifier.widthIn(max = 276.dp).heightIn(min = 56.dp).clip(EtaTheme.shapes.radiusMd)
        .background(colors.controlFill).onGloballyPositioned { bounds = it.boundsInWindow() }
        .then(if (document && error == null && state?.unit != null) Modifier.clickable { show = true } else Modifier)
        .padding(start = 12.dp, end = if (onRemove == null) 12.dp else 2.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (document) {
            Text(reference.displayName.substringAfterLast('.').uppercase(), style = EtaTheme.type.caption,
                color = if (error == null) colors.attentionText else colors.dangerText, maxLines = 1)
        } else {
            Icon(if (folder) EtaSymbols.FolderOpen else EtaSymbols.Description, null,
                Modifier.size(20.dp), tint = colors.textSecondary)
        }
        Column(Modifier.weight(1f, fill = false)) {
            Text(reference.displayName + if (folder) "/" else "", style = EtaTheme.type.subhead,
                color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            if (detail != null) Text(detail, style = EtaTheme.type.footnote,
                color = if (error != null) colors.dangerText else colors.textSecondary,
                maxLines = if (error == null) 1 else 4, overflow = TextOverflow.Ellipsis)
            if (fraction != null && state?.unit == null && state?.attachmentOnly != true && error == null) {
                EtaProgressTrack(fraction, Modifier.fillMaxWidth().height(4.dp))
            }
        }
        if (onRemove != null) EtaIconButton(onRemove) {
            Icon(EtaSymbols.Close, stringResource(R.string.ui_remove_file_reference_04bbfc), Modifier.size(18.dp), tint = colors.textSecondary)
        }
    }
    if (show) DocumentPreview(DocumentCitation(path, title = reference.displayName, highlight = false), owner,
        draft = onRemove != null, origin = bounds, onClose = { show = false })
}

internal class InputPopupPositionProvider(
    private val inputContainerTopPx: Int,
    private val windowHorizontalInsetPx: Int? = null,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowBounds: IntRect,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
        popupMargin: IntRect,
        alignment: PopupPositionProvider.Align,
    ): IntOffset {
        val alignToEnd = when (alignment) {
            PopupPositionProvider.Align.End,
            PopupPositionProvider.Align.TopEnd,
            PopupPositionProvider.Align.BottomEnd,
            -> true

            else -> false
        }
        val physicalEnd = if (layoutDirection == LayoutDirection.Ltr) alignToEnd else !alignToEnd
        val requestedX = when {
            windowHorizontalInsetPx != null && physicalEnd ->
                windowBounds.right - popupContentSize.width - popupMargin.right - windowHorizontalInsetPx

            windowHorizontalInsetPx != null ->
                windowBounds.left + popupMargin.left + windowHorizontalInsetPx

            physicalEnd -> anchorBounds.right - popupContentSize.width - popupMargin.right
            else -> anchorBounds.left + popupMargin.left
        }
        val maxX = (windowBounds.right - popupContentSize.width - popupMargin.right)
            .coerceAtLeast(windowBounds.left)
        val requestedY = inputContainerTopPx - popupContentSize.height - popupMargin.bottom
        val maxY = windowBounds.bottom - popupContentSize.height - popupMargin.bottom
        val minY = (windowBounds.top + popupMargin.top).coerceAtMost(maxY)
        return IntOffset(
            x = requestedX.coerceIn(windowBounds.left, maxX),
            y = requestedY.coerceIn(minY, maxY),
        )
    }

    override fun getMargins(): PaddingValues = PaddingValues(vertical = ChatInputPopupMargin)
}

/** 附件小窗里的一格：实色方块（小窗圆角 24、内边距 8 → 方块圆角 16），图标在上、文字在下。 */
@Composable
private fun AttachmentTile(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val shape = EtaShapes.radiusMd
    Column(
        modifier
            .heightIn(min = 76.dp)
            .etaPressScale(press, pressedScale = 0.96f)
            .clip(shape)
            .background(io.github.mangi.eta.ui.theme.EtaTheme.colors.surfaceRaised)
            .clickable(interactionSource = press, indication = androidx.compose.foundation.LocalIndication.current, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = io.github.mangi.eta.ui.theme.EtaTheme.colors.textPrimary)
        Text(label, style = io.github.mangi.eta.ui.theme.EtaTheme.type.footnote,
            color = io.github.mangi.eta.ui.theme.EtaTheme.colors.textPrimary, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}
