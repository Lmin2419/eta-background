package io.github.mangi.eta.ui.components

import io.github.mangi.eta.ui.theme.EtaTypography
import io.github.mangi.eta.ui.theme.EtaTheme
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalAccessibilityManager
import io.github.mangi.eta.ui.components.coui.etaMenuAnchor
import io.github.mangi.eta.ui.components.coui.rememberEtaMenuAnchor
import io.github.mangi.eta.ui.screens.imagegen.GalleryDeletion
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.imagegen.GeneratedImageActivityPayload
import io.github.mangi.eta.agent.imagegen.GeneratedImageStore
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.ToolActivityStatusUi
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 聊天流中的原生 AI 生图卡片（脱离工作过程折叠条，直接展示在对话正文）。
 *
 * - Running: 按比例自适应的呼吸加载占位卡片 + 实时计时与提示词预览；
 * - Success: 单图自适应比例 / 多图 2 列紧凑画廊 + 点击 120Hz 原位全屏预览 + 保存/分享/继续编辑；
 * - Failed: 清晰可读的错误卡片。
 */
@Composable
internal fun GeneratedImageMessageCard(
    message: ToolActivityMessageUi,
    assistantOverlay: Boolean = false,
    onEditImage: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val payload = remember(message.command) { GeneratedImageActivityPayload.decode(message.command) }
    // PANG 只有一套 COUI 风格界面，卡片按 COUI 配色画。
    val isCoui = true
    val horizontalPad = if (assistantOverlay) 14.dp else 20.dp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPad, vertical = 6.dp),
    ) {
        when (message.status) {
            ToolActivityStatusUi.Running -> {
                GeneratingPlaceholderCard(
                    messageId = message.id,
                    payload = payload,
                    isCoui = isCoui,
                    assistantOverlay = assistantOverlay,
                )
            }

            ToolActivityStatusUi.Success -> {
                val images = payload?.images.orEmpty()
                if (images.isNotEmpty()) {
                    GeneratedImagesGalleryCard(
                        messageId = message.id,
                        payload = payload!!,
                        isCoui = isCoui,
                        assistantOverlay = assistantOverlay,
                        onEditImage = onEditImage,
                    )
                } else {
                    GeneratedImageStatusNotice(
                        isError = false,
                        title = message.resultSummary ?: stringResource(R.string.imagegen_card_completed),
                        detail = payload?.prompt,
                        isCoui = isCoui,
                    )
                }
            }

            ToolActivityStatusUi.Failed, ToolActivityStatusUi.Unknown -> {
                val failedTitle = stringResource(R.string.imagegen_card_failed)
                val detail = payload?.errorMessage
                    ?: message.outcomeLine()
                    ?: message.resultSummary
                    ?: failedTitle
                GeneratedImageStatusNotice(
                    isError = true,
                    title = failedTitle,
                    detail = detail,
                    isCoui = isCoui,
                )
            }
        }
    }
}

@Composable
private fun GeneratingPlaceholderCard(
    messageId: String,
    payload: GeneratedImageActivityPayload?,
    isCoui: Boolean,
    assistantOverlay: Boolean,
) {
    var elapsedSeconds by remember(messageId) { mutableIntStateOf(0) }
    LaunchedEffect(messageId) {
        while (true) {
            delay(1_000L)
            elapsedSeconds += 1
        }
    }
    val pulse = if (EtaTheme.motion.reduceMotion) 0.72f else rememberInfiniteTransition(label = "gen_img_shimmer").animateFloat(
        initialValue = 0.36f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(EtaTheme.motion.imagePulse, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "gen_img_pulse",
    ).value

    val aspectRatio = remember(payload?.aspectRatio) { parsePlaceholderRatio(payload?.aspectRatio) }
    val couiDark = if (isCoui) EtaTheme.colors.isDark else false
    val surfaceBg = if (isCoui) {
        EtaTheme.colors.surfaceSunken
    } else {
        MiuixTheme.colorScheme.surfaceContainerHigh
    }
    val accent = if (isCoui) io.github.mangi.eta.ui.components.coui.etaCouiPageColors(couiDark).accent else MiuixTheme.colorScheme.primary
    val titleColor = if (isCoui) io.github.mangi.eta.ui.components.coui.etaCouiPageColors(couiDark).title else MiuixTheme.colorScheme.onSurface
    val summaryColor = if (isCoui) io.github.mangi.eta.ui.components.coui.etaCouiPageColors(couiDark).summary else MiuixTheme.colorScheme.onSurfaceVariantSummary
    val maxCardWidth = if (assistantOverlay) 260.dp else 300.dp
    val cornerShape = RoundedCornerShape(18.dp)

    Column(
        modifier = Modifier
            .widthIn(max = maxCardWidth)
            .fillMaxWidth()
            .then(
                if (isCoui) {
                    Modifier
                        .clip(cornerShape)
                        .background(surfaceBg)
                        .border(0.75.dp, accent.copy(alpha = 0.16f), cornerShape)
                } else {
                    Modifier
                        .squircleSurface(color = surfaceBg, cornerRadius = 18.dp)
                        .squircleBorder(0.75.dp, accent.copy(alpha = 0.16f), 18.dp)
                },
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.08f * pulse),
                            accent.copy(alpha = 0.18f * pulse),
                            accent.copy(alpha = 0.06f * pulse),
                        ),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(20.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = EtaSymbols.AutoAwesome,
                        contentDescription = null,
                        tint = accent.copy(alpha = pulse),
                        modifier = Modifier.size(22.dp),
                    )
                }
                val requestedCount = payload?.requestedCount ?: 1
                val isEditing = (payload?.referenceCount ?: 0) > 0
                val actionLabel = when {
                    isEditing && requestedCount > 1 -> stringResource(R.string.imagegen_card_editing_multiple, requestedCount)
                    isEditing -> stringResource(R.string.imagegen_card_editing)
                    requestedCount > 1 -> stringResource(R.string.imagegen_card_generating_multiple, requestedCount)
                    else -> stringResource(R.string.imagegen_card_generating)
                }
                Text(
                    text = actionLabel,
                    fontSize = EtaTypography.subhead.fontSize,
                    fontWeight = FontWeight.Medium,
                    color = titleColor,
                )
                Text(
                    text = if (elapsedSeconds > 0) {
                        stringResource(R.string.imagegen_card_elapsed_seconds, elapsedSeconds)
                    } else {
                        stringResource(R.string.imagegen_card_please_wait)
                    },
                    fontSize = EtaTypography.caption.fontSize,
                    color = summaryColor,
                )
            }
        }
        val promptPreview = payload?.prompt?.trim().orEmpty()
        if (promptPreview.isNotEmpty()) {
            Text(
                text = promptPreview,
                fontSize = EtaTypography.caption.fontSize,
                lineHeight = EtaTypography.caption.lineHeight,
                color = summaryColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun GeneratedImagesGalleryCard(
    messageId: String,
    payload: GeneratedImageActivityPayload,
    isCoui: Boolean,
    assistantOverlay: Boolean,
    onEditImage: ((String) -> Unit)?,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val previewer = LocalChatImagePreviewer.current.takeUnless { assistantOverlay }
    val imageBounds = remember(messageId) { mutableStateMapOf<Int, Rect>() }
    val imagePaths = remember(payload.images) { payload.images.map { it.filePath } }
    var promptExpanded by rememberSaveable(messageId) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    val couiDark = if (isCoui) EtaTheme.colors.isDark else false
    val surfaceBg = if (isCoui) {
        EtaTheme.colors.surfaceSunken
    } else {
        MiuixTheme.colorScheme.surfaceContainerHigh
    }
    val titleColor = if (isCoui) io.github.mangi.eta.ui.components.coui.etaCouiPageColors(couiDark).title else MiuixTheme.colorScheme.onSurface
    val summaryColor = if (isCoui) io.github.mangi.eta.ui.components.coui.etaCouiPageColors(couiDark).summary else MiuixTheme.colorScheme.onSurfaceVariantSummary
    val borderColor = if (isCoui) {
        if (couiDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)
    } else {
        MiuixTheme.colorScheme.outline.copy(alpha = 0.14f)
    }
    val maxWidth = if (assistantOverlay) 276.dp else 324.dp

    val openPreviewAt: (Int) -> Unit = { idx ->
        previewer?.open(
            images = imagePaths,
            initialIndex = idx,
            groupKey = messageId,
            sourceBoundsProvider = { page -> imageBounds[page] },
            sourceCornerRadius = 16.dp,
            onEditImage = onEditImage?.let { editCb ->
                { path -> editCb(toAttachableUri(path)) }
            },
        )
    }

    Column(
        modifier = Modifier
            .widthIn(max = maxWidth)
            .fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (payload.images.size == 1) {
            val item = payload.images.first()
            val ratio = if (item.width > 0 && item.height > 0) {
                (item.width.toFloat() / item.height.toFloat()).coerceIn(0.62f, 1.85f)
            } else {
                parsePlaceholderRatio(payload.aspectRatio)
            }
            GeneratedImageTile(
                image = item,
                groupKey = messageId,
                index = 0,
                previewer = previewer,
                isCoui = isCoui,
                surfaceBg = surfaceBg,
                borderColor = borderColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio),
                onBoundsChanged = { rect -> imageBounds[0] = rect },
                onClick = { openPreviewAt(0) },
            )
        } else {
            val rows = payload.images.chunked(2)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                rows.forEachIndexed { rowIdx, rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        rowItems.forEachIndexed { colIdx, item ->
                            val globalIdx = rowIdx * 2 + colIdx
                            GeneratedImageTile(
                                image = item,
                                groupKey = messageId,
                                index = globalIdx,
                                previewer = previewer,
                                isCoui = isCoui,
                                surfaceBg = surfaceBg,
                                borderColor = borderColor,
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f),
                                onBoundsChanged = { rect -> imageBounds[globalIdx] = rect },
                                onClick = { openPreviewAt(globalIdx) },
                            )
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // 图片下方轻巧操作栏（单图或多图首图快捷保存/分享/继续编辑 + 提示词折叠）
        if (!assistantOverlay) {
            val firstPath = payload.images.first().filePath
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ImageCardChipButton(
                    icon = EtaSymbols.Download,
                    label = when {
                        saving -> stringResource(R.string.imagegen_card_saving)
                        payload.images.size > 1 -> stringResource(R.string.imagegen_card_save_all)
                        else -> stringResource(R.string.action_save)
                    },
                    enabled = !saving,
                    surfaceBg = surfaceBg,
                    contentColor = titleColor,
                    onClick = {
                        if (saving) return@ImageCardChipButton
                        saving = true
                        scope.launch {
                            val okCount = withContext(Dispatchers.IO) {
                                payload.images.count { img ->
                                    GeneratedImageStore.saveToSystemGallery(context, img.filePath).isSuccess
                                }
                            }
                            saving = false
                            if (okCount > 0) {
                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                val msg = if (okCount == 1) {
                                    resources.getString(R.string.imagegen_card_saved_single)
                                } else {
                                    resources.getString(R.string.imagegen_card_saved_multiple, okCount)
                                }
                                EtaToastCenter.show(context, msg, Toast.LENGTH_SHORT)
                            } else {
                                EtaToastCenter.show(
                                    context,
                                    resources.getString(R.string.imagegen_card_save_failed),
                                    Toast.LENGTH_SHORT,
                                )
                            }
                        }
                    },
                )
                ImageCardChipButton(
                    icon = EtaSymbols.Share,
                    label = stringResource(R.string.imagegen_card_action_share),
                    surfaceBg = surfaceBg,
                    contentColor = titleColor,
                    onClick = {
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                GeneratedImageStore.shareImage(context, firstPath)
                            }
                            if (res.isFailure) {
                                EtaToastCenter.show(
                                    context,
                                    resources.getString(R.string.imagegen_card_share_failed),
                                    Toast.LENGTH_SHORT,
                                )
                            }
                        }
                    },
                )
                if (onEditImage != null) {
                    ImageCardChipButton(
                        icon = EtaSymbols.AutoFixHigh,
                        label = stringResource(R.string.imagegen_card_action_edit),
                        surfaceBg = surfaceBg,
                        contentColor = titleColor,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onEditImage(toAttachableUri(firstPath))
                            EtaToastCenter.show(
                                context,
                                resources.getString(R.string.imagegen_card_edit_loaded_hint),
                                Toast.LENGTH_SHORT,
                            )
                        },
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                if (payload.prompt.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { promptExpanded = !promptExpanded }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.imagegen_card_prompt_label),
                            fontSize = EtaTypography.micro.fontSize,
                            color = summaryColor,
                        )
                        Icon(
                            imageVector = if (promptExpanded) EtaSymbols.KeyboardArrowUp else EtaSymbols.KeyboardArrowDown,
                            contentDescription = null,
                            tint = summaryColor,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }

            AnimatedVisibility(visible = promptExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(surfaceBg)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (payload.model.isNotBlank()) {
                        val meta = buildString {
                            append(payload.model)
                            payload.images.firstOrNull()?.takeIf { it.width > 0 && it.height > 0 }?.let {
                                append(" · ${it.width}×${it.height}")
                            }
                        }
                        Text(
                            text = meta,
                            fontSize = EtaTypography.micro.fontSize,
                            fontWeight = FontWeight.Medium,
                            color = summaryColor,
                        )
                    }
                    Text(
                        text = payload.prompt,
                        fontSize = EtaTypography.caption.fontSize,
                        lineHeight = EtaTypography.caption.lineHeight,
                        color = titleColor.copy(alpha = 0.88f),
                    )
                }
            }
        }
    }
}

@Composable
private fun GeneratedImageTile(
    image: GeneratedImageActivityPayload.GeneratedImageItem,
    groupKey: Any,
    index: Int,
    previewer: ChatImagePreviewer?,
    isCoui: Boolean,
    surfaceBg: Color,
    borderColor: Color,
    modifier: Modifier = Modifier,
    onBoundsChanged: (Rect) -> Unit,
    onClick: () -> Unit,
) {
    val filePath = image.filePath
    val pendingIds by GalleryDeletion.pending.collectAsState()
    val pending = image.id in pendingIds
    // The chat thumbnail cache can outlive its file. Recheck after either Undo or expiry.
    val fileMissing = remember(filePath, pending) { pending || !File(filePath.removePrefix("file://")).isFile }
    val bitmap = if (fileMissing) null else rememberChatImageBitmap(source = filePath, maxDimensionPx = 1600)
    val anchor = rememberEtaMenuAnchor()
    val context = LocalContext.current
    val timeout = LocalAccessibilityManager.current
    val scope = rememberCoroutineScope()
    var menu by remember(image.id) { mutableStateOf(false) }
    val cornerShape = RoundedCornerShape(16.dp)

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                if (coords.isAttached) onBoundsChanged(coords.boundsInWindow())
            }
            .graphicsLayer {
                alpha = if (previewer?.isPresenting(groupKey, index) == true) 0f else 1f
            }
            .then(
                if (isCoui) {
                    Modifier
                        .clip(cornerShape)
                        .background(surfaceBg)
                        .border(0.75.dp, borderColor, cornerShape)
                } else {
                    Modifier
                        .squircleSurface(color = surfaceBg, cornerRadius = 16.dp)
                        .squircleBorder(0.75.dp, borderColor, 16.dp)
                },
            )
            .etaMenuAnchor(anchor)
            .combinedClickable(enabled = bitmap != null && previewer != null, onClick = onClick,
                onLongClickLabel = stringResource(R.string.action_more), onLongClick = { anchor.open { menu = true } }),
        contentAlignment = Alignment.Center,
    ) {
        when {
            bitmap != null -> {
                Image(
                    bitmap = bitmap,
                    contentDescription = stringResource(R.string.imagegen_generated_image_desc),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            fileMissing -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(12.dp),
                ) {
                    Icon(
                        imageVector = EtaSymbols.BrokenImage,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = stringResource(R.string.imagegen_card_image_missing),
                        fontSize = EtaTypography.micro.fontSize,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(surfaceBg),
                )
            }
        }
        if (bitmap != null && previewer != null) {
            EtaIconButton(onClick = { anchor.open { menu = true } }, modifier = Modifier.align(Alignment.TopEnd)) {
                Icon(EtaSymbols.MoreHoriz, stringResource(R.string.action_more),
                    modifier = Modifier.clip(CircleShape).background(EtaTheme.colors.surface).padding(3.dp),
                    tint = EtaTheme.colors.textPrimary)
            }
        }
        EtaContextMenu(show = menu, onDismiss = { menu = false }, couiAnchor = anchor) {
            EtaMenuItem(stringResource(R.string.action_save), onClick = {
                menu = false
                scope.launch {
                    val saved = withContext(Dispatchers.IO) { GeneratedImageStore.saveToSystemGallery(context, filePath).isSuccess }
                    EtaToastCenter.show(context, if (saved) R.string.imagegen_card_saved_single else R.string.imagegen_card_save_failed)
                }
            }, icon = EtaSymbols.Download)
            EtaMenuItem(stringResource(R.string.imagegen_card_action_share), onClick = {
                menu = false
                if (GeneratedImageStore.shareImage(context, filePath).isFailure)
                    EtaToastCenter.show(context, R.string.imagegen_card_share_failed)
            }, icon = EtaSymbols.Share)
            EtaMenuItem(stringResource(R.string.imagegen_gallery_delete_image_desc), onClick = {
                menu = false
                scope.launch {
                    val record = withContext(Dispatchers.IO) { GeneratedImageStore.findById(context, image.id) }
                    if (record?.filePath == filePath) {
                        val millis = timeout?.calculateRecommendedTimeoutMillis(4000, containsIcons = true,
                            containsText = true, containsControls = true) ?: 4000L
                        GalleryDeletion.stage(context, record, millis)
                    } else EtaToastCenter.show(context, R.string.imagegen_gallery_delete_failed)
                }
            }, destructive = true, icon = EtaSymbols.Delete)
        }
    }
}

@Composable
private fun ImageCardChipButton(
    icon: ImageVector,
    label: String,
    surfaceBg: Color,
    contentColor: Color,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(surfaceBg)
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor.copy(alpha = if (enabled) 0.85f else 0.4f),
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = label,
            fontSize = EtaTypography.caption.fontSize,
            fontWeight = FontWeight.Medium,
            color = contentColor.copy(alpha = if (enabled) 0.88f else 0.4f),
        )
    }
}

@Composable
private fun GeneratedImageStatusNotice(
    isError: Boolean,
    title: String,
    detail: String?,
    isCoui: Boolean,
) {
    val couiDark = if (isCoui) EtaTheme.colors.isDark else false
    val bg = if (isError) {
        StatusError.copy(alpha = if (couiDark) 0.16f else 0.09f)
    } else if (isCoui) {
        EtaTheme.colors.surfaceSunken
    } else {
        MiuixTheme.colorScheme.surfaceContainerHigh
    }
    val tint = if (isError) StatusError else MiuixTheme.colorScheme.primary
    val titleColor = if (isCoui) io.github.mangi.eta.ui.components.coui.etaCouiPageColors(couiDark).title else MiuixTheme.colorScheme.onSurface
    val summaryColor = if (isCoui) io.github.mangi.eta.ui.components.coui.etaCouiPageColors(couiDark).summary else MiuixTheme.colorScheme.onSurfaceVariantSummary

    Row(
        modifier = Modifier
            .widthIn(max = 324.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = if (isError) EtaSymbols.Error else EtaSymbols.AutoAwesome,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(18.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = title,
                fontSize = EtaTypography.footnote.fontSize,
                fontWeight = FontWeight.Medium,
                color = titleColor,
            )
            if (!detail.isNullOrBlank()) {
                Text(
                    text = detail,
                    fontSize = EtaTypography.caption.fontSize,
                    lineHeight = EtaTypography.caption.lineHeight,
                    color = summaryColor,
                )
            }
        }
    }
}

private fun toAttachableUri(path: String): String =
    if (path.startsWith("data:", ignoreCase = true) || path.startsWith("file://", ignoreCase = true) || path.startsWith("content://", ignoreCase = true)) {
        path
    } else {
        File(path).toURI().toString()
    }

private fun parsePlaceholderRatio(ratio: String?): Float = when (ratio?.trim()) {
    "16:9" -> 16f / 9f
    "9:16" -> 9f / 16f
    "4:3" -> 4f / 3f
    "3:4" -> 3f / 4f
    "3:2" -> 3f / 2f
    "2:3" -> 2f / 3f
    else -> 1f
}
