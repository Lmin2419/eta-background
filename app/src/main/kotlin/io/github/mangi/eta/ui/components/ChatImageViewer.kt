package io.github.mangi.eta.ui.components

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigationevent.NavigationEventTransitionState
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.CancellationException
import io.github.mangi.eta.ui.theme.EtaTypography
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import io.github.mangi.eta.ui.navigation.PageGrowth
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import io.github.mangi.eta.R
import kotlin.math.abs
import kotlinx.coroutines.launch
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalHapticFeedback
import io.github.mangi.eta.agent.imagegen.GeneratedImageStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Stable
internal class ChatImagePreviewer {
    internal var request by mutableStateOf<ChatImagePreviewRequest?>(null)
        private set
    internal var targetOpen by mutableStateOf(false)
        private set
    internal var activePage by mutableIntStateOf(0)
    private var sessionId by mutableIntStateOf(0)

    fun open(
        images: List<String>,
        initialIndex: Int = 0,
        groupKey: Any? = null,
        sourceBoundsProvider: ((Int) -> Rect?)? = null,
        sourceCornerRadius: Dp = 16.dp,
        onEditImage: ((String) -> Unit)? = null,
    ) {
        if (images.isEmpty()) return
        val safeIndex = initialIndex.coerceIn(0, images.lastIndex)
        sessionId += 1
        activePage = safeIndex
        request = ChatImagePreviewRequest(
            id = sessionId,
            images = images.toList(),
            initialIndex = safeIndex,
            groupKey = groupKey,
            sourceBoundsProvider = sourceBoundsProvider,
            sourceCornerRadius = sourceCornerRadius,
            onEditImage = onEditImage,
        )
        targetOpen = true
    }

    fun dismiss() {
        targetOpen = false
    }

    /** 路由切换或导航重置时立即关闭，避免飞回已销毁页面的旧缩略图位置。 */
    fun closeImmediately() {
        targetOpen = false
        request = null
    }

    /** 绘制阶段读取：当前正在飞行或全屏展示的缩略图隐藏原位，避免开合过渡出现重影。 */
    fun isPresenting(groupKey: Any?, index: Int): Boolean {
        val current = request ?: return false
        return groupKey != null && current.groupKey == groupKey && activePage == index
    }

    internal fun clearIfClosed(id: Int) {
        if (!targetOpen && request?.id == id) {
            request = null
        }
    }
}

internal class ChatImagePreviewRequest(
    val id: Int,
    val images: List<String>,
    val initialIndex: Int,
    val groupKey: Any?,
    val sourceBoundsProvider: ((Int) -> Rect?)?,
    val sourceCornerRadius: Dp,
    val onEditImage: ((String) -> Unit)? = null,
)

internal val LocalChatImagePreviewer = compositionLocalOf<ChatImagePreviewer?> { null }

/**
 * 壳层顶部的全屏图片查看器宿主。
 *
 * 采用单 Animatable 驱动的原位共享边界过渡：从缩略图的真实窗口矩形（Crop 裁剪）平滑展开到全屏居中（Fit），
 * 全程只在绘制阶段读取动画进度，不创建 Dialog 子窗口、不改动系统栏触发整树重排，保证 120Hz 满帧过渡。
 */
@Composable
internal fun ChatImagePreviewHost(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val previewer = remember { ChatImagePreviewer() }
    var hostWindowOffset by remember { mutableStateOf(Offset.Zero) }
    CompositionLocalProvider(LocalChatImagePreviewer provides previewer) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        hostWindowOffset = coords.positionInWindow()
                    }
                },
        ) {
            content()
            val activeRequest = previewer.request
            if (activeRequest != null) {
                key(activeRequest.id) {
                    ChatImageViewerOverlay(
                        request = activeRequest,
                        previewer = previewer,
                        hostWindowOffset = hostWindowOffset,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatImageViewerOverlay(
    request: ChatImagePreviewRequest,
    previewer: ChatImagePreviewer,
    hostWindowOffset: Offset,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val progress = remember { Animatable(0f) }
    val targetOpen = previewer.targetOpen
    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backState,
        isBackEnabled = targetOpen,
        onBackCompleted = previewer::dismiss,
    )

    val motion = EtaTheme.motion
    val back = backState.transitionState as? NavigationEventTransitionState.InProgress
    LaunchedEffect(targetOpen, back, motion) {
        if (targetOpen && back != null && !motion.reduceMotion) {
            progress.snapTo(1f - back.latestEvent.progress.coerceIn(0f, 1f))
            return@LaunchedEffect
        }
        if (targetOpen) keyboard?.hide()
        progress.animateTo(if (targetOpen) 1f else 0f, motion.sharedPage(targetOpen))
        if (!targetOpen) previewer.clearIfClosed(request.id)
    }

    var toolsVisible by remember(request.id) { mutableStateOf(true) }
    val toggleTools = { toolsVisible = !toolsVisible }
    val toggleLabel = stringResource(if (toolsVisible) R.string.image_hide_controls else R.string.image_show_controls)
    var zoomedPage by remember { mutableIntStateOf(-1) }
    val sourceCornerPx = with(LocalDensity.current) { request.sourceCornerRadius.toPx() }
    // 电脑会话的图片地址是 `dsh-image:`：先向电脑取回原图（data URL）再显示，保存、分享也用取回的原图。
    val remoteLoader = LocalRemoteImageLoader.current
    val resolved = remember(request.id) { androidx.compose.runtime.mutableStateMapOf<String, String>() }
    val failed = remember(request.id) { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
    var retry by remember(request.id) { mutableIntStateOf(0) }
    fun viewSource(source: String): String = if (source.startsWith(REMOTE_IMAGE_SCHEME)) resolved[source].orEmpty() else source
    if (remoteLoader != null) {
        val page = previewer.activePage
        LaunchedEffect(request.id, page, retry) {
            // 当前页和左右各一页，翻页时不再等。
            for (index in listOf(page, page + 1, page - 1)) {
                val source = request.images.getOrNull(index) ?: continue
                if (!source.startsWith(REMOTE_IMAGE_SCHEME) || source in resolved) continue
                if (index == page) failed.remove(source)
                val url = try {
                    remoteLoader(source)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                if (!url.isNullOrBlank()) resolved[source] = url else if (index == page) failed[source] = true
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(Color.Black.copy(alpha = 0.94f * progress.value.coerceIn(0f, 1f)))
            },
    ) {
        if (request.images.size == 1) {
            val bitmap = rememberChatImageBitmap(viewSource(request.images[0]), maxDimensionPx = 2560)
            val sourceRect = request.sourceBoundsProvider?.invoke(0)?.translate(
                translateX = -hostWindowOffset.x,
                translateY = -hostWindowOffset.y,
            )
            HeroZoomableImageCanvas(
                bitmap = bitmap,
                progress = { progress.value },
                closing = !targetOpen,
                sourceRect = sourceRect,
                sourceCornerPx = sourceCornerPx,
                isActivePage = true,
                onZoomedChange = {},
                onToggleTools = toggleTools, toggleLabel = toggleLabel, onDismiss = previewer::dismiss,
            )
        } else {
            val pagerState = rememberPagerState(
                initialPage = request.initialIndex,
                pageCount = { request.images.size },
            )
            LaunchedEffect(pagerState.currentPage) {
                previewer.activePage = pagerState.currentPage
            }
            val pagerScrollEnabled by remember {
                derivedStateOf { zoomedPage != pagerState.currentPage && targetOpen && progress.value > 0.96f }
            }
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 0,
                pageSpacing = 16.dp,
                userScrollEnabled = pagerScrollEnabled,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val bitmap = rememberChatImageBitmap(viewSource(request.images[page]), maxDimensionPx = 2560)
                val sourceRect = if (pagerState.currentPage == page) {
                    request.sourceBoundsProvider?.invoke(page)?.translate(
                        translateX = -hostWindowOffset.x,
                        translateY = -hostWindowOffset.y,
                    )
                } else {
                    null
                }
                HeroZoomableImageCanvas(
                    bitmap = bitmap,
                    progress = { progress.value },
                    closing = !targetOpen,
                    sourceRect = sourceRect,
                    sourceCornerPx = sourceCornerPx,
                    isActivePage = pagerState.settledPage == page,
                    onZoomedChange = { zoomed ->
                        if (zoomed) {
                            zoomedPage = page
                        } else if (zoomedPage == page) {
                            zoomedPage = -1
                        }
                    },
                    onToggleTools = toggleTools, toggleLabel = toggleLabel, onDismiss = previewer::dismiss,
                )
            }
        }

        if (toolsVisible) {
            EtaIconButton(onClick = previewer::dismiss,
                modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp),
                backgroundColor = Color.Black.copy(alpha = 0.56f)) {
                Icon(EtaSymbols.Close, stringResource(R.string.action_close), tint = Color.White)
            }
        }
        if (toolsVisible && request.images.size > 1) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .graphicsLayer {
                        alpha = ((progress.value - 0.45f) / 0.55f).coerceIn(0f, 1f)
                    }
                    .statusBarsPadding()
                    .padding(top = 12.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = "${previewer.activePage + 1} / ${request.images.size}",
                    style = MiuixTheme.textStyles.footnote1.copy(
                        fontSize = EtaTypography.footnote.fontSize,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = Color.White.copy(alpha = 0.94f),
                )
            }
        }

        val rawSource = request.images.getOrNull(previewer.activePage)
        if (rawSource != null && failed[rawSource] == true && rawSource !in resolved) {
            Column(
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 32.dp)
                    .graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.chat_image_remote_failed),
                    style = MiuixTheme.textStyles.footnote1,
                    textAlign = TextAlign.Center,
                    color = Color.White.copy(alpha = 0.8f),
                )
                if (remoteLoader != null) {
                    Box(
                        Modifier.clip(CircleShape).background(Color.White.copy(alpha = .14f))
                            .clickable(enabled = targetOpen, role = Role.Button) {
                                if (request.images.getOrNull(previewer.activePage) == rawSource &&
                                    failed.remove(rawSource) == true
                                ) retry++
                            }.heightIn(min = 48.dp).padding(horizontal = 24.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(stringResource(R.string.action_retry), style = EtaTypography.body, color = Color.White)
                    }
                }
            }
        }
        val currentSource = rawSource?.let(::viewSource)
        if (!currentSource.isNullOrBlank()) {
            val viewerContext = LocalContext.current
            val viewerResources = LocalResources.current
            val viewerScope = rememberCoroutineScope()
            val viewerHaptic = LocalHapticFeedback.current
            var saving by remember { mutableStateOf(false) }
            if (toolsVisible) Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .graphicsLayer {
                        alpha = ((progress.value - 0.45f) / 0.55f).coerceIn(0f, 1f)
                    }
                    .navigationBarsPadding()
                    .padding(bottom = 20.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.56f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ViewerActionPill(
                    icon = EtaSymbols.Download,
                    label = stringResource(if (saving) R.string.ui_misc_saving else R.string.action_save),
                    enabled = !saving,
                    onClick = {
                        if (saving) return@ViewerActionPill
                        saving = true
                        viewerScope.launch {
                            val result = withContext(Dispatchers.IO) {
                                GeneratedImageStore.saveToSystemGallery(viewerContext, currentSource)
                            }
                            saving = false
                            if (result.isSuccess) {
                                viewerHaptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                EtaToastCenter.show(
                                    viewerContext,
                                    viewerResources.getString(R.string.ui_misc_image_saved_gallery),
                                    Toast.LENGTH_SHORT,
                                )
                            } else {
                                EtaToastCenter.show(
                                    viewerContext,
                                    viewerResources.getString(R.string.ui_misc_save_failed_retry),
                                    Toast.LENGTH_SHORT,
                                )
                            }
                        }
                    },
                )
                ViewerActionPill(
                    icon = EtaSymbols.Share,
                    label = stringResource(R.string.ui_misc_share),
                    onClick = {
                        viewerScope.launch {
                            val result = withContext(Dispatchers.IO) {
                                GeneratedImageStore.shareImage(viewerContext, currentSource)
                            }
                            if (result.isFailure) {
                                EtaToastCenter.show(
                                    viewerContext,
                                    viewerResources.getString(R.string.ui_misc_share_failed),
                                    Toast.LENGTH_SHORT,
                                )
                            }
                        }
                    },
                )
                request.onEditImage?.let { onEdit ->
                    ViewerActionPill(
                        icon = EtaSymbols.AutoFixHigh,
                        label = stringResource(R.string.ui_misc_continue_editing),
                        onClick = {
                            viewerHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            previewer.dismiss()
                            onEdit(currentSource)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ViewerActionPill(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White.copy(alpha = if (enabled) 0.94f else 0.45f),
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1.copy(
                fontSize = EtaTypography.footnote.fontSize,
                fontWeight = FontWeight.Medium,
            ),
            color = Color.White.copy(alpha = if (enabled) 0.94f else 0.45f),
        )
    }
}

@Composable
internal fun HeroZoomableImageCanvas(
    bitmap: ImageBitmap?,
    progress: () -> Float,
    closing: Boolean,
    sourceRect: Rect?,
    sourceCornerPx: Float,
    isActivePage: Boolean,
    onZoomedChange: (Boolean) -> Unit,
    onToggleTools: () -> Unit,
    toggleLabel: String,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val scale = remember { Animatable(1f) }
    val offsetX = remember { Animatable(0f) }
    val offsetY = remember { Animatable(0f) }
    val clipPath = remember { Path() }
    val imageDescription = stringResource(R.string.chat_image_attachment)
    val isZoomed by remember { derivedStateOf { scale.value > 1.02f } }

    LaunchedEffect(isZoomed) {
        onZoomedChange(isZoomed)
    }

    LaunchedEffect(isActivePage) {
        if (!isActivePage && scale.value != 1f) {
            scale.snapTo(1f)
            offsetX.snapTo(0f)
            offsetY.snapTo(0f)
        }
    }

    LaunchedEffect(closing) {
        if (closing && (scale.value != 1f || offsetX.value != 0f || offsetY.value != 0f)) {
            val closeSpec = spring<Float>(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = CLOSE_SPRING_STIFFNESS,
            )
            launch { scale.animateTo(1f, closeSpec) }
            launch { offsetX.animateTo(0f, closeSpec) }
            launch { offsetY.animateTo(0f, closeSpec) }
        }
    }

    if (bitmap == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = toggleLabel, onClick = onToggleTools,
                ),
        )
        return
    }

    val bmpW = bitmap.width.coerceAtLeast(1)
    val bmpH = bitmap.height.coerceAtLeast(1)
    val imageAspect = bmpW.toFloat() / bmpH.toFloat()
    val zoomSpring = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = ZOOM_SPRING_STIFFNESS,
    )

    fun fittedDimensions(viewW: Float, viewH: Float): Pair<Float, Float> {
        val viewAspect = viewW / viewH.coerceAtLeast(1f)
        return if (imageAspect > viewAspect) {
            viewW to (viewW / imageAspect)
        } else {
            (viewH * imageAspect) to viewH
        }
    }

    fun maxPan(viewW: Float, viewH: Float, targetScale: Float): Pair<Float, Float> {
        val (fitW, fitH) = fittedDimensions(viewW, viewH)
        val maxX = ((fitW * targetScale - viewW) / 2f).coerceAtLeast(0f)
        val maxY = ((fitH * targetScale - viewH) / 2f).coerceAtLeast(0f)
        return maxX to maxY
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .semantics { contentDescription = imageDescription; onClick(toggleLabel) { onToggleTools(); true } }
            .pointerInput(bitmap) {
                detectTapGestures(
                    onTap = { onToggleTools() },
                    onDoubleTap = { tapOffset ->
                        val viewW = size.width.toFloat().coerceAtLeast(1f)
                        val viewH = size.height.toFloat().coerceAtLeast(1f)
                        scope.launch {
                            if (scale.value > 1.05f) {
                                launch { scale.animateTo(1f, zoomSpring) }
                                launch { offsetX.animateTo(0f, zoomSpring) }
                                launch { offsetY.animateTo(0f, zoomSpring) }
                            } else {
                                val targetScale = DOUBLE_TAP_ZOOM_SCALE
                                val (maxX, maxY) = maxPan(viewW, viewH, targetScale)
                                val targetX = ((viewW / 2f - tapOffset.x) * (targetScale - 1f))
                                    .coerceIn(-maxX, maxX)
                                val targetY = ((viewH / 2f - tapOffset.y) * (targetScale - 1f))
                                    .coerceIn(-maxY, maxY)
                                launch { scale.animateTo(targetScale, zoomSpring) }
                                launch { offsetX.animateTo(targetX, zoomSpring) }
                                launch { offsetY.animateTo(targetY, zoomSpring) }
                            }
                        }
                    },
                )
            }
            .pointerInput(bitmap) {
                awaitEachGesture {
                    val first = awaitFirstDown(requireUnconsumed = false)
                    var pull = 0f
                    var single = true
                    var dragging = false
                    val viewW = size.width.toFloat().coerceAtLeast(1f)
                    val viewH = size.height.toFloat().coerceAtLeast(1f)
                    do {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.count { it.pressed }
                        val currentlyZoomed = scale.value > 1.02f
                        if (pointerCount > 1 || currentlyZoomed) single = false
                        if (single && pointerCount == 1) {
                            val change = event.changes.first()
                            val delta = change.position - first.position
                            if (!dragging && delta.y > viewConfiguration.touchSlop && delta.y > abs(delta.x)) dragging = true
                            if (dragging) {
                                pull = delta.y.coerceAtLeast(0f)
                                scope.launch { offsetY.snapTo(pull) }
                                change.consume()
                            }
                        }
                        if (pointerCount >= 2 || currentlyZoomed) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            if (zoomChange != 1f || panChange != Offset.Zero) {
                                val nextScale = (scale.value * zoomChange).coerceIn(MIN_PINCH_SCALE, MAX_ZOOM_SCALE)
                                val (maxX, maxY) = maxPan(viewW, viewH, nextScale.coerceAtLeast(1f))
                                val nextX = if (nextScale <= 1f) {
                                    0f
                                } else {
                                    (offsetX.value + panChange.x).coerceIn(-maxX, maxX)
                                }
                                val nextY = if (nextScale <= 1f) {
                                    0f
                                } else {
                                    (offsetY.value + panChange.y).coerceIn(-maxY, maxY)
                                }
                                val canConsume = pointerCount >= 2 ||
                                    (panChange.x != 0f && nextX != offsetX.value) ||
                                    abs(panChange.y) > abs(panChange.x)
                                scope.launch {
                                    scale.snapTo(nextScale)
                                    offsetX.snapTo(nextX)
                                    offsetY.snapTo(nextY)
                                }
                                if (canConsume) {
                                    event.changes.forEach { change ->
                                        if (change.positionChanged()) change.consume()
                                    }
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (dragging && single && pull >= viewH * 0.18f) onDismiss()
                    else if (dragging && !isZoomed) scope.launch { offsetY.animateTo(0f, zoomSpring) }
                    if (scale.value < 1f) {
                        scope.launch {
                            launch { scale.animateTo(1f, zoomSpring) }
                            launch { offsetX.animateTo(0f, zoomSpring) }
                            launch { offsetY.animateTo(0f, zoomSpring) }
                        }
                    }
                }
            },
    ) {
        val viewW = size.width
        val viewH = size.height
        if (viewW <= 0f || viewH <= 0f) return@Canvas

        val p = progress().coerceIn(0f, 1f)
        val (fitW, fitH) = fittedDimensions(viewW, viewH)
        val targetLeft = (viewW - fitW) / 2f
        val targetTop = (viewH - fitH) / 2f
        val targetRight = targetLeft + fitW
        val targetBottom = targetTop + fitH

        val pullScale = if (scale.value == 1f) PageGrowth.pullScale(offsetY.value, viewH) else 1f
        val src = sourceRect?.takeIf { PageGrowth.usable(it, Rect(0f, 0f, viewW, viewH)) }
        if (src != null && p < 0.999f) {
            // 从缩略图的 Crop 矩形连续插值到全屏 Fit 矩形，亚像素浮点矩阵变换无抖动。
            val cropScale = maxOf(src.width / fitW, src.height / fitH)
            val currentScale = lerp(cropScale, pullScale, p) * scale.value
            val centerX = lerp(src.center.x, viewW / 2f, p) + offsetX.value * p
            val centerY = lerp(src.center.y, viewH / 2f, p) + offsetY.value * p
            val insetX = fitW * (1f - pullScale) / 2f
            val insetY = fitH * (1f - pullScale) / 2f
            val shift = if (scale.value == 1f) offsetY.value else 0f
            val mask = PageGrowth.bounds(src, Rect(targetLeft + insetX, targetTop + insetY + shift,
                targetRight - insetX, targetBottom - insetY + shift), p, media = true)
            val corner = PageGrowth.corner(sourceCornerPx, p)

            clipPath.reset()
            clipPath.addRoundRect(
                RoundRect(
                    left = mask.left,
                    top = mask.top,
                    right = mask.right,
                    bottom = mask.bottom,
                    cornerRadius = CornerRadius(corner, corner),
                ),
            )
            val totalScaleX = (fitW / bmpW.toFloat()) * currentScale
            val totalScaleY = (fitH / bmpH.toFloat()) * currentScale
            clipPath(clipPath) {
                withTransform({
                    translate(
                        left = centerX - (bmpW * totalScaleX) / 2f,
                        top = centerY - (bmpH * totalScaleY) / 2f,
                    )
                    scale(scaleX = totalScaleX, scaleY = totalScaleY, pivot = Offset.Zero)
                }) {
                    drawImage(
                        image = bitmap,
                        dstSize = IntSize(bmpW, bmpH),
                        filterQuality = FilterQuality.High,
                    )
                }
            }
        } else {
            val fallbackAlpha = if (src == null) p else 1f
            val fallbackScale = if (src == null) lerp(0.94f, pullScale, p) else pullScale
            val totalScaleX = (fitW / bmpW.toFloat()) * fallbackScale * scale.value
            val totalScaleY = (fitH / bmpH.toFloat()) * fallbackScale * scale.value
            val centerX = viewW / 2f + offsetX.value
            val centerY = viewH / 2f + offsetY.value
            withTransform({
                translate(
                    left = centerX - (bmpW * totalScaleX) / 2f,
                    top = centerY - (bmpH * totalScaleY) / 2f,
                )
                scale(scaleX = totalScaleX, scaleY = totalScaleY, pivot = Offset.Zero)
            }) {
                drawImage(
                    image = bitmap,
                    dstSize = IntSize(bmpW, bmpH),
                    alpha = fallbackAlpha,
                    filterQuality = FilterQuality.High,
                )
            }
        }
    }
}

private const val CLOSE_SPRING_STIFFNESS = 680f
private const val ZOOM_SPRING_STIFFNESS = 520f
private const val DOUBLE_TAP_ZOOM_SCALE = 2.5f
private const val MIN_PINCH_SCALE = 0.85f
private const val MAX_ZOOM_SCALE = 4f

/** 电脑会话图片地址的前缀（与 DesktopBridge.IMAGE_SCHEME 相同）；组件层不依赖电脑同步模块。 */
private const val REMOTE_IMAGE_SCHEME = "dsh-image:"
