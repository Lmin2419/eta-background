package io.github.mangi.eta.ui.components

import io.github.mangi.eta.ui.components.composer.rememberReferenceEditor
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import io.github.mangi.eta.ui.app.ContinueInterrupted37
import io.github.mangi.eta.ui.app.ModelIssueCard37
import io.github.mangi.eta.agent.remote.DesktopBridgeException
import io.github.mangi.eta.ui.screens.desktop.DesktopErrorLink
import io.github.mangi.eta.ui.app.RetryCountdown37
import io.github.mangi.eta.ui.app.WaitingForNetwork37
import io.github.mangi.eta.ui.app.OfflineTurn37
import io.github.mangi.eta.ui.theme.EtaShapes
import io.github.mangi.eta.ui.theme.EtaTypography
import io.github.mangi.eta.ui.components.coui.rememberEtaMenuAnchor
import io.github.mangi.eta.ui.components.coui.etaMenuAnchor
import androidx.core.graphics.get
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned

import android.graphics.BitmapFactory
import android.util.Base64
import io.github.mangi.eta.ui.components.EtaAnimatedVisibility as AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.produceState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.looksLikeGaveUp
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.model.TaskVisualStatus
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.combinedClickable
import io.github.mangi.eta.ui.voice.SpeechReadAloudMenuItem
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.BoxWithConstraints
import io.github.mangi.eta.agent.imagegen.ImageGenToolCatalog
import io.github.mangi.eta.agent.model.AgentFileReferencePromptCodec
import io.github.mangi.eta.agent.runtime.RunPerformanceSummary
import io.github.mangi.eta.agent.overlay.toolDisplayName
import io.github.mangi.eta.ui.markdown.MarkdownTone
import io.github.mangi.eta.ui.markdown.StaticMarkdown
import io.github.mangi.eta.ui.markdown.StreamingMarkdown
import io.github.mangi.eta.ui.markdown.StreamingMarkdownState
import io.github.mangi.eta.ui.markdown.THINKING_LINE_HEIGHT_SP
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.RunTraceMessageUi
import io.github.mangi.eta.ui.model.SuggestionChipsMessageUi
import io.github.mangi.eta.ui.model.SystemNoticeCode
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.model.CompactionStatus
import io.github.mangi.eta.ui.model.compactionStatus
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.ToolSummaryMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.voice.SpeechReadAloudButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.RichTooltip
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TooltipAnchorPosition
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.basic.TooltipDefaults
import top.yukonga.miuix.kmp.basic.rememberTooltipState
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 一排消息图片缩略图：点开在原位放大到全屏，可左右翻页、双指缩放，下滑关闭。
 * 用户消息、电脑会话的回答和工具结果共用；[ownerId] 区分是哪条消息的图。
 */
@Composable
internal fun MessageImageRow(images: List<String>, ownerId: String, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 120.dp) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val previewer = LocalChatImagePreviewer.current
        val imageBounds = remember(ownerId) { mutableMapOf<Int, androidx.compose.ui.geometry.Rect>() }
        images.forEachIndexed { index, url ->
            key(ownerId, index, url) {
                val frame = Modifier.size(size)
                    .onGloballyPositioned { imageBounds[index] = it.boundsInWindow() }
                    .graphicsLayer { alpha = if (previewer?.isPresenting(ownerId, index) == true) 0f else 1f }
                    .clip(EtaTheme.shapes.radiusMd)
                MessageThumbnail(url, frame, previewer != null) {
                    previewer?.open(images, index, ownerId, { imageBounds[it] }, 12.dp)
                }
            }
        }
    }
}

/** At most 49 reads from the decoded thumbnail, never copy or reopen the source. */
internal fun thumbnailTone(bitmap: android.graphics.Bitmap): Color? {
    if (bitmap.isRecycled || bitmap.config == android.graphics.Bitmap.Config.HARDWARE) return null
    val count = IntArray(64)
    val red = IntArray(64)
    val green = IntArray(64)
    val blue = IntArray(64)
    var best = 0
    for (y in 0..6) for (x in 0..6) {
        val pixel = bitmap[(2 * x + 1) * bitmap.width / 14, (2 * y + 1) * bitmap.height / 14]
        if (pixel ushr 24 < 128) continue
        val r = (pixel ushr 16) and 255
        val g = (pixel ushr 8) and 255
        val b = pixel and 255
        val bin = (r ushr 6) * 16 + (g ushr 6) * 4 + (b ushr 6)
        red[bin] += r
        green[bin] += g
        blue[bin] += b
        if (++count[bin] > count[best]) best = bin
    }
    val n = count[best]
    return if (n == 0) null else Color(red[best] / n, green[best] / n, blue[best] / n)
}

/** Keep the same preview bounds throughout loading, retries and the transition to the viewer. */
@Composable
private fun MessageThumbnail(source: String, modifier: Modifier, canOpen: Boolean, open: () -> Unit) {
    val remote = source.startsWith("dsh-image:")
    val loader = if (remote) LocalRemoteImageLoader.current else null
    val maxDimensionPx = 1600
    val cacheKey = remember(source) { if (remote) null else "$maxDimensionPx|$source" }
    var bitmap by remember { mutableStateOf(cacheKey?.let { chatImageBitmapCache.get(it) }) }
    var tone by remember { mutableStateOf<Color?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(loader, attempt) {
        if (bitmap != null) return@LaunchedEffect
        failed = false
        val decoded = try {
            val data = if (remote) loader?.invoke(source) else source
            withContext(Dispatchers.IO) {
                when {
                    data.isNullOrBlank() -> null
                    data.startsWith("data:", ignoreCase = true) -> decodeDataUrlBitmap(data)
                    remote -> null
                    else -> decodeLocalFileBitmap(data, maxDimensionPx)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        ensureActive()
        if (decoded == null) failed = true else {
            tone = withContext(Dispatchers.Default) {
                try {
                    thumbnailTone(decoded.asAndroidBitmap())
                } catch (_: IllegalStateException) {
                    null
                }
            }
            if (cacheKey != null) chatImageBitmapCache.put(cacheKey, decoded)
            bitmap = decoded
        }
    }

    val image = bitmap
    val motion = EtaTheme.motion
    val opacity = animateFloatAsState(if (image == null) 0f else 1f,
        if (motion.reduceMotion) androidx.compose.animation.core.snap() else motion.inkIn(),
        label = "messageThumbnail")
    val base = EtaTheme.colors.surfaceSunken
    val backdrop = tone?.let { androidx.compose.ui.graphics.lerp(base, it, .22f) } ?: base
    Box(modifier.background(backdrop), contentAlignment = Alignment.Center) {
        if (image != null) {
            Image(image, stringResource(R.string.chat_image_attachment),
                Modifier.matchParentSize().graphicsLayer { alpha = opacity.value }
                    .clickable(enabled = canOpen, onClickLabel = stringResource(R.string.chat_view_image), onClick = open),
                contentScale = ContentScale.Crop)
        } else if (failed) {
            val retry = stringResource(R.string.action_retry)
            Column(Modifier.matchParentSize().clickable(role = Role.Button, onClickLabel = retry) {
                failed = false
                attempt++
            }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(EtaSymbols.Refresh, null, Modifier.size(20.dp), tint = EtaTheme.colors.textSecondary)
                Text(retry, style = EtaTheme.type.footnote, color = EtaTheme.colors.textPrimary,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun rememberDataUrlBitmap(dataUrl: String): ImageBitmap? {
    val loader = LocalRemoteImageLoader.current
    if (loader == null || !dataUrl.startsWith("dsh-image:")) return rememberChatImageBitmap(source = dataUrl, maxDimensionPx = 1600)
    // 电脑会话的图片：按需向电脑取图，在后台线程解码。
    val bitmap by produceState<ImageBitmap?>(null, dataUrl) {
        value = loader(dataUrl)?.let { url -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { decodeDataUrlBitmap(url) } }
    }
    return bitmap
}

/** 聊天图片解码缓存：同一张图（按采样尺寸区分）只解码一次。 */
private val chatImageBitmapCache = android.util.LruCache<String, ImageBitmap>(48)

/** 电脑会话提供的取图函数：把 `dsh-image:` 地址换成 data URL。本机会话为空。 */
internal val LocalRemoteImageLoader = androidx.compose.runtime.staticCompositionLocalOf<(suspend (String) -> String?)?> { null }

/**
 * 统一聊天图片解码器：
 * - `data:image/...;base64,...` 同步命中/写入 LRU 缓存，保持现有用户预览图零首帧闪烁；
 * - 本地原图文件（含 AI 生图 1K~4K 高清图）在 IO 线程按 [maxDimensionPx] 采样解码，避免主线程卡顿与 OOM。
 */
@Composable
internal fun rememberChatImageBitmap(
    source: String,
    maxDimensionPx: Int = 1600,
): ImageBitmap? {
    val cacheKey = remember(source, maxDimensionPx) { "$maxDimensionPx|$source" }
    val cached = remember(cacheKey) {
        chatImageBitmapCache.get(cacheKey)
            ?: if (source.startsWith("data:", ignoreCase = true)) {
                decodeDataUrlBitmap(source)?.also { chatImageBitmapCache.put(cacheKey, it) }
            } else {
                null
            }
    }
    var asyncBitmap by remember(cacheKey) { mutableStateOf(cached) }
    LaunchedEffect(cacheKey) {
        if (asyncBitmap != null || source.isBlank() || source.startsWith("data:", ignoreCase = true)) return@LaunchedEffect
        val decoded = withContext(Dispatchers.IO) {
            decodeLocalFileBitmap(source, maxDimensionPx)
        }
        if (decoded != null) {
            chatImageBitmapCache.put(cacheKey, decoded)
            asyncBitmap = decoded
        }
    }
    return asyncBitmap
}

internal fun decodeDataUrlBitmap(dataUrl: String): ImageBitmap? {
    val base64 = dataUrl.substringAfter("base64,", "")
    if (base64.isBlank()) return null
    return runCatching {
        val bytes = Base64.decode(base64, Base64.NO_WRAP)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
}

private fun decodeLocalFileBitmap(source: String, maxDimensionPx: Int): ImageBitmap? {
    val file = File(source.removePrefix("file://").trim())
    if (!file.isFile) return null
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return null
        var sample = 1
        val limit = maxDimensionPx.coerceAtLeast(256)
        while ((w / sample) > limit || (h / sample) > limit) {
            sample *= 2
        }
        BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )?.asImageBitmap()
    }.getOrNull()
}

/**
 * 等待首个文本片段时的轻量反馈。
 */
@Composable
fun AITypingIndicator(modifier: Modifier = Modifier) {
    // 与等待回答共用窗口级循环，避免一屏出现两对同时动的脚印。
    EtaPawPair(PawMood.Thinking, modifier.padding(vertical = 2.dp), size = 20.dp)
}

@Composable
internal fun ChatMessageItem(
    message: AgentChatMessageUi,
    onSuggestionClick: (String) -> Unit,
    onRunTraceClick: () -> Unit,
    onOpenBrowser: () -> Unit,
    showBrowserShortcut: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    assistantOverlay: Boolean = false,
    retainedStreamingState: StreamingMarkdownState? = null,
    showCopyAction: Boolean = true,
    showMessageActions: Boolean = false,
    showBranchAction: Boolean = false,
    messageActionsEnabled: Boolean = true,
    showBranchButton: Boolean = false,
    branchEnabled: Boolean = messageActionsEnabled,
    isEditing: Boolean = false,
    onEditMessage: (String) -> Unit = {},
    onDeleteMessage: (String) -> Unit = {},
    onRegenerateMessage: (String) -> Unit = {},
    onBranchMessage: (String) -> Unit = {},
    onSelectReplyCandidate: (String, Int) -> Unit = { _, _ -> },
    onEditGeneratedImage: ((String) -> Unit)? = null,
    completionAnswer: AgentChatMessageUi? = null,
    sentFromComposer: Boolean = false,
) {
    when (message) {
        is UserMessageUi -> UserMessageBubble(
            sentFromComposer = sentFromComposer,
            message = message,
            assistantOverlay = assistantOverlay,
            actionsEnabled = messageActionsEnabled,
            isEditing = isEditing,
            onEdit = { onEditMessage(message.id) },
            onDelete = { onDeleteMessage(message.id) },
            modifier = modifier,
        )
        is AgentMessageUi -> androidx.compose.runtime.CompositionLocalProvider(LocalAnswerSources provides message.sources) {
            AgentMessageBlock(
                message = message,
                allowSpeech = true,
                assistantOverlay = assistantOverlay,
                retainedStreamingState = retainedStreamingState,
                showCopyAction = showCopyAction,
                showMessageActions = showMessageActions,
                showBranchAction = showBranchAction,
                showBranchButton = showBranchButton,
                branchEnabled = branchEnabled,
                onBranch = { onBranchMessage(message.id) },
                messageActionsEnabled = messageActionsEnabled,
                onDelete = { onDeleteMessage(message.id) },
                onRegenerate = { onRegenerateMessage(message.id) },
                onEdit = { onEditMessage(message.id) },
                onSelectCandidate = { onSelectReplyCandidate(message.id, it) },
                modifier = modifier,
            )
        }
        is SystemNoticeMessageUi -> if (message.code == SystemNoticeCode.ContextCompaction) {
            ContextCompactionMarker(message = message, modifier = modifier)
        } else if (message.code == SystemNoticeCode.RunPerformance) {
            val summary = remember(message.detail) { RunPerformanceSummary.fromJson(message.detail) }
            if (summary?.outcome != null && summary.toolCalls > 0) {
                TaskCompletionCard(summary, completionAnswer, messageActionsEnabled, modifier,
                    runId = message.id.removePrefix("assistant-").removeSuffix("-performance").takeIf { it.isNotBlank() })
            } else {
                RunPerformanceMarker(message = message, modifier = modifier)
            }
        } else if (message.code == SystemNoticeCode.Marker && message.id.startsWith(OfflineTurn37.PREFIX)) {
            WaitingForNetwork37(message.id, modifier)
        } else if (message.code == SystemNoticeCode.ModelRetry) {
            val retry = message.retryProgress
            val progress = retry?.let { " · ${it.attempt}/${it.maxAttempts}" }.orEmpty()
            val windowId = retry?.let { message.id.substringBeforeLast('-') + "-${it.round}" } ?: message.id
            RetryCountdown37(windowId, modifier, progress) {
                Text(stringResource(R.string.system_notice_model_retry) + progress, modifier, style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
            }
        } else if (message.code == SystemNoticeCode.RuntimeFailed && LocalRemoteComposer.current != null &&
            !message.detail.isNullOrBlank()) {
            val error = remember(message.detail) { DesktopBridgeException("error", message.detail) }
            DesktopErrorLink(error, modifier, showSummary = true)
        } else if (message.code == SystemNoticeCode.RuntimeFailed &&
            io.github.mangi.eta.agent.model.ModelIssue37.fromNotice(message.detail.orEmpty()) != null) {
            ModelIssueCard37(message.id, message.detail.orEmpty(), modifier,
                if (messageActionsEnabled && showMessageActions) ({ onRegenerateMessage(message.id) }) else null)
        } else if (message.code == SystemNoticeCode.Marker) {
            InfoMarker(message = message, modifier = modifier)
        } else {
            Column(modifier) {
                AgentMessageBlock(
                    message = AgentMessageUi(
                        id = message.id,
                        content = buildString {
                            append(
                                stringResource(
                                    when (message.code) {
                                        SystemNoticeCode.Stopped -> R.string.system_notice_stopped
                                        SystemNoticeCode.EmptyResult -> R.string.system_notice_empty_result
                                        SystemNoticeCode.ContextCompaction -> R.string.context_compaction
                                        SystemNoticeCode.ModelRetry -> R.string.system_notice_model_retry
                                        SystemNoticeCode.RuntimeFailed -> R.string.system_notice_runtime_failed
                                        SystemNoticeCode.Interrupted -> R.string.system_notice_interrupted
                                        SystemNoticeCode.RunPerformance, SystemNoticeCode.Marker -> R.string.system_notice_run_performance
                                    },
                                ),
                            )
                            message.detail?.takeIf(String::isNotBlank)?.let { detail ->
                                append("\n\n")
                                // 31.2：中断提示的 detail 存的是退出原因代号，按当前语言显示。
                                val reason = if (message.code == SystemNoticeCode.Interrupted) {
                                    io.github.mangi.eta.agent.runtime.ProcessExitReasons.text(detail)
                                } else null
                                append(if (reason != null) stringResource(reason) else detail)
                            }
                        },
                        renderMarkdown = false,
                    ),
                    assistantOverlay = false,
                    retainedStreamingState = null,
                    showCopyAction = showCopyAction,
                    showMessageActions = showMessageActions && message.code != SystemNoticeCode.Interrupted,
                    messageActionsEnabled = messageActionsEnabled,
                    onDelete = { onDeleteMessage(message.id) },
                    onRegenerate = { onRegenerateMessage(message.id) },
                    regenerateLabel = stringResource(R.string.action_retry),
                    modifier = Modifier,
                )
                if (message.code == SystemNoticeCode.Interrupted && messageActionsEnabled && showMessageActions) {
                    ContinueInterrupted37(message.id)
                }
            }
        }
        is ThinkingMessageUi -> ThinkingRow(
            message = message,
            retainedStreamingState = retainedStreamingState,
            modifier = modifier,
            compact = compact,
        )
        is RunTraceMessageUi -> RunTraceRow(message = message, onClick = onRunTraceClick, modifier = modifier)
        is ToolActivityMessageUi -> if (message.toolName == ImageGenToolCatalog.TOOL_NAME) {
            GeneratedImageMessageCard(
                message = message,
                assistantOverlay = assistantOverlay,
                onEditImage = onEditGeneratedImage,
                modifier = modifier,
            )
        } else {
            ToolActivityInline(
                message = message,
                onOpenBrowser = onOpenBrowser,
                showBrowserShortcut = showBrowserShortcut,
                modifier = modifier,
                compact = compact,
            )
        }
        is ToolSummaryMessageUi -> ToolSummaryInline(message = message, modifier = modifier, compact = compact)
        is SuggestionChipsMessageUi -> SuggestionChipsRow(message = message, onSuggestionClick = onSuggestionClick, modifier = modifier)
    }
}

// ── 用户消息：轻盈美观气泡 ──────────────────────────────────────────────

@Composable
private fun UserMessageBubble(
    sentFromComposer: Boolean,
    message: UserMessageUi,
    assistantOverlay: Boolean,
    actionsEnabled: Boolean,
    isEditing: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiMotion = EtaTheme.motion
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    var menu by remember(message.id) { mutableStateOf(false) }
    // Keep the host after its first use, including the exit animation. A row that
    // was merely scrolled past never registers a popup or creates menu actions.
    var menuMounted by remember(message.id) { mutableStateOf(false) }
    val couiAnchor = rememberEtaMenuAnchor()
    // 菜单打开时被按的气泡轻轻放大，提示「操作的是这一条」。
    val lift = Modifier.menuLift(menuMounted, menu, 1.03f, uiMotion.follow())
    val haptic = LocalHapticFeedback.current
    if (!actionsEnabled && menu) LaunchedEffect(Unit) { menu = false }
    val visiblePrompt = remember(message.content) { AgentFileReferencePromptCodec.parse(message.content) }
    val editor = LocalChatInlineEditor.current?.takeIf { it.messageId == message.id }
    // 09 第五期 5.1：多选中点一下切换选中，长按菜单不响应；选中的铺一层浅色底、右上角对勾（不改布局）。
    val selection = LocalMessageSelection.current
    val selecting = selection?.active == true
    val isSelected = selection?.selected?.contains(message.id) == true
    // 用户消息：统一 18dp 圆角、不带尾角，字号略小于回复正文，退到次要层级。
    val preset = io.github.mangi.eta.ui.app.LocalAppearanceSettings.current.themePreset
    val journal = !assistantOverlay && preset == io.github.mangi.eta.data.model.AppearanceThemePreset.MULBERRY
    val board = !assistantOverlay && preset == io.github.mangi.eta.data.model.AppearanceThemePreset.TIDE
    val focus = !assistantOverlay && preset == io.github.mangi.eta.data.model.AppearanceThemePreset.CELADON
    val quoteInk = EtaTheme.colors.textSecondary
    val article = journal || board
    val shape = EtaTheme.shapes.userBubble
    BoxWithConstraints(modifier.fillMaxWidth().selectionHighlight(isSelected)
        .then(if (selecting && selection != null) Modifier.clickable { selection.toggle(message.id) } else Modifier)
        .padding(horizontal = if (assistantOverlay) 16.dp else 20.dp, vertical = if (assistantOverlay) 4.dp else 0.dp)) {
        Column(Modifier.align(if (article) Alignment.CenterStart else Alignment.CenterEnd)
            .widthIn(max = if (article) maxWidth else maxWidth * 0.8f)
            .then(if (article) Modifier.fillMaxWidth() else Modifier),
            horizontalAlignment = if (article) Alignment.Start else Alignment.End) {
            if (message.images.isNotEmpty()) MessageImageRow(message.images, message.id, Modifier.padding(bottom = 8.dp))
            Column(Modifier.etaMenuAnchor(couiAnchor)
                .then(lift)
                .then(when {
                    board -> Modifier.fillMaxWidth().background(EtaTheme.colors.surfaceSunken)
                    journal -> Modifier.fillMaxWidth().drawBehind {
                        drawRect(quoteInk, size = androidx.compose.ui.geometry.Size(2.dp.toPx(), size.height))
                    }
                    // 留白：用主题的浅主色衬底，和 AI 的回答一眼分开（以前是没有底色的灰字）。
                    focus -> Modifier.sentBackground(sentFromComposer, EtaTheme.colors.accentSoft, shape)
                    // 你发的消息放在暖灰气泡里，和不加气泡的回答一眼分开。
                    else -> Modifier.sentBackground(sentFromComposer, EtaTheme.colors.userBubble, shape)
                })
                .then(if (isEditing) Modifier.border(1.dp, EtaTheme.colors.outlineStrong, shape) else Modifier)
                .combinedClickable(enabled = actionsEnabled || selecting, onClick = { if (selecting) selection?.toggle(message.id) },
                    onLongClick = {
                        if (selecting) return@combinedClickable
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress); couiAnchor.open { menuMounted = true; menu = true }
                    }).padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (visiblePrompt.references.isNotEmpty()) SentFileReferenceFlow(visiblePrompt.references,
                    Modifier.padding(bottom = if (visiblePrompt.request.isNotBlank()) 8.dp else 0.dp))
                if (isEditing && editor != null) InlineUserMessageEditor(editor, message.images.isNotEmpty() || visiblePrompt.references.isNotEmpty())
                else if (visiblePrompt.request.isNotBlank()) MaskedUserText(visiblePrompt.request,
                    references = if (selecting || assistantOverlay) emptyList() else message.references,
                    style = when {
                    // 你发的话和回答同一个字号（16）；看板的简报、手记的引文只加粗，不再放大。
                    journal || board -> EtaTheme.type.body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                    else -> EtaTheme.type.body
                }, color = if (focus) EtaTheme.colors.onAccentSoft else EtaTheme.colors.textPrimary,
                    // 打码处用次要色，点一下显示原文、再点遮回去；复制拿到的还是原文。
                    linkColor = if (focus) EtaTheme.colors.onAccentSoft else EtaTheme.colors.textSecondary)
                if (message.isEdited) Text(stringResource(R.string.ui_edited_c36776), style = EtaTheme.type.caption,
                    color = EtaTheme.colors.textTertiary, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
    if (menuMounted) EtaContextMenu(menu, onDismiss = { menu = false }, couiAnchor = couiAnchor) {
        EtaMenuItem(stringResource(R.string.ui_copy_4edd1d), icon = EtaSymbols.ContentCopy, onClick = {
            clipboardManager.setText(AnnotatedString(message.content)); menu = false
        })
        if (!assistantOverlay) EtaMenuItem(stringResource(R.string.ui_edit_a7f814), icon = EtaSymbols.Edit, onClick = { menu = false; onEdit() })
        if (selection != null) EtaMenuItem(stringResource(R.string.message_selection_menu), icon = EtaSymbols.Checklist,
            onClick = { menu = false; selection.start(message.id) })
        if (!assistantOverlay && LocalMessageDeleteSupported.current) EtaMenuItem(stringResource(R.string.ui_delete_3755f5), icon = EtaSymbols.Delete, onClick = { menu = false; onDelete() }, destructive = true)
    }
}

@Composable
private fun InlineUserMessageEditor(editor: ChatInlineEditor, hasAttachments: Boolean) {
    val field = rememberSaveable(editor.messageId, saver = TextFieldState.Saver) { TextFieldState(editor.initialText) }
    val refs = rememberReferenceEditor(field, true, enabled = !editor.preserveFollowing)
    val text = field.text.toString()
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(editor.messageId) { focus.requestFocus(); keyboard?.show() }
    Column {
        refs?.menu?.let { ChatCommandPanel(it) }
        BasicTextField(state = field, modifier = (refs?.semantics ?: Modifier).fillMaxWidth().focusRequester(focus),
            inputTransformation = refs?.input, outputTransformation = refs?.output,
            lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 8),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(EtaTheme.colors.accent),
            textStyle = EtaTheme.type.body.copy(color = EtaTheme.colors.textPrimary),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Text, imeAction = androidx.compose.ui.text.input.ImeAction.Default))
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EtaButton(stringResource(R.string.action_cancel), editor.onCancel, size = EtaButtonSize.Small, kind = EtaButtonKind.Tonal)
            EtaButton(stringResource(if (editor.preserveFollowing) R.string.chat_save_message else R.string.eta_edit_resend),
                { if (refs != null) refs.submit(text, editor.onSubmit) else editor.onSubmit(text) },
                enabled = text.isNotBlank() || hasAttachments, size = EtaButtonSize.Small)
        }
    }
}

@Composable
private fun MessageTooltipAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = icon,
            // 下方文字已经命名该操作，图标不再重复朗读。
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MiuixTheme.colorScheme.onSurface,
        )
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurface,
        )
    }
}

// ── 上下文压缩：时间线中的轻量胶囊标记 ─────────────────────────────────

/**
 * 压缩不是一轮对话结果，而是上下文维护事件；用居中胶囊标记与助手正文区分。
 * 进行中显示转圈，失败显示原因；完成后是「上下文已压缩 · 覆盖 12 轮 ›」，点开看压缩摘要（28.2，上游 8e59bee1）。
 */
@Composable
private fun ContextCompactionMarker(
    message: SystemNoticeMessageUi,
    modifier: Modifier = Modifier,
) {
    val inspectable = message.canInspectCompaction()
    val historyIndex = LocalCompactionHistorySummaries.current
    val fallback = remember(inspectable, historyIndex, message.summaryText, message.archiveId) {
        if (inspectable && message.summaryText.isNullOrBlank()) historyIndex.resolve(message.archiveId) else null
    }
    val summary = message.summaryText?.takeIf(String::isNotBlank) ?: fallback?.summaryText
    val coveredTurns = message.coveredUserTurns ?: fallback?.coveredUserTurns
    var showSheet by rememberSaveable(message.id) { mutableStateOf(false) }
    val label = when (message.compactionStatus()) {
        CompactionStatus.Succeeded -> compactionMarkerLabel(message, coveredTurns)
        CompactionStatus.Failed -> message.detail?.takeIf(String::isNotBlank) ?: stringResource(R.string.ui_misc_compaction_failed)
        CompactionStatus.Running -> message.detail?.takeIf(String::isNotBlank) ?: stringResource(R.string.context_compaction)
    }
    val viewSummary = stringResource(R.string.compaction_view_summary_desc)
    Box(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
        Row(Modifier.clip(EtaTheme.shapes.radiusFull).background(EtaTheme.colors.surfaceSunken)
            .then(if (inspectable) Modifier.clickable(onClickLabel = viewSummary, role = Role.Button) { showSheet = true } else Modifier)
            .padding(start = 12.dp, end = if (inspectable) 8.dp else 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (message.running) StatusRing(TaskVisualStatus.Running, size = 12.dp)
            else Icon(EtaSymbols.Compress, null, Modifier.size(16.dp), tint = EtaTheme.colors.textTertiary)
            Text(label, style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary,
                maxLines = if (inspectable) 1 else 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (inspectable) Icon(EtaSymbols.ChevronRight, contentDescription = null, modifier = Modifier.size(16.dp),
                tint = EtaTheme.colors.textTertiary)
        }
    }
    if (inspectable) ContextCompactionSheet(
        show = showSheet,
        message = message,
        summaryText = summary,
        coveredUserTurns = coveredTurns,
        onDismiss = { showSheet = false },
    )
}

// ── Agent 结果 ───────────────────────────────────────────────────────

@Composable
private fun RunPerformanceMarker(message: SystemNoticeMessageUi, modifier: Modifier = Modifier) {
    val summary = remember(message.detail) { RunPerformanceSummary.fromJson(message.detail) } ?: return
    var expanded by rememberSaveable(message.id) { mutableStateOf(false) }
    val chinese = stringResource(R.string.system_notice_run_performance).any { it.code in 0x4e00..0x9fff }
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            modifier = Modifier.clip(EtaTheme.shapes.radiusFull).background(EtaTheme.colors.surfaceSunken)
                .clickable { expanded = !expanded }.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(EtaSymbols.Speed, null, Modifier.padding(end = 6.dp).size(16.dp), tint = EtaTheme.colors.textTertiary)
            val title = summary.reportedTokens?.let { tokens ->
                stringResource(R.string.run_performance_tokens, summary.title(chinese), tokens)
            } ?: summary.title(chinese)
            Text(title, style = EtaTheme.type.caption,
                color = EtaTheme.colors.textTertiary, modifier = Modifier.weight(1f, fill = false))
            Icon(EtaSymbols.ChevronRight, contentDescription = null,
                modifier = Modifier.size(16.dp).graphicsLayer(rotationZ = if (expanded) 90f else 0f),
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
        AnimatedVisibility(visible = expanded) {
            SelectionContainer {
                Text(summary.details(chinese), style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
        }
    }
}

/** 通用小胶囊：标题一行，点开展开详情；与执行统计同一视觉。 */
@Composable
private fun InfoMarker(message: SystemNoticeMessageUi, modifier: Modifier = Modifier) {
    val parsed = remember(message.detail) {
        runCatching { org.json.JSONObject(message.detail.orEmpty()) }.getOrNull()
    } ?: return
    // 电脑会话的「运行工作流」节点：同一个标记换成成员卡片。
    val workflow = remember(parsed) { if (parsed.optString("icon") == "workflow") parseWorkflowRun(parsed.optJSONObject("workflow")) else null }
    if (workflow != null) {
        WorkflowRunCard(id = message.id, run = workflow, modifier = modifier)
        return
    }
    // 电脑会话一轮结束时的「改动了 N 个文件」，以及回答末尾的推荐卡。
    when (parsed.optString("icon")) {
        "changes" -> {
            val changes = remember(parsed) { parseTurnChanges(parsed.optJSONObject("changes")) }
            if (changes != null) {
                TurnChangesCard(id = message.id, changes = changes, modifier = modifier)
                return
            }
        }
        "card" -> {
            val card = remember(parsed) { parseActionCard(parsed) }
            if (card != null) {
                ActionCardBlock(card = card, modifier = modifier)
                return
            }
        }
    }
    val title = parsed.optString("title")
    val details = parsed.optString("details")
    val icon = when (parsed.optString("icon")) {
        "usage" -> EtaSymbols.Speed
        "subagent" -> EtaSymbols.Hub
        "schedule" -> EtaSymbols.Schedule
        "review" -> EtaSymbols.FactCheck
        "command" -> EtaSymbols.Terminal
        "skill" -> EtaSymbols.Extension
        "context" -> EtaSymbols.Description
        else -> EtaSymbols.Bolt
    }
    var expanded by rememberSaveable(message.id) { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            modifier = Modifier.clip(EtaTheme.shapes.radiusFull).background(EtaTheme.colors.surfaceSunken)
                .clickable(enabled = details.isNotBlank()) { expanded = !expanded }.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, Modifier.padding(end = 6.dp).size(16.dp), tint = EtaTheme.colors.textTertiary)
            Text(title, style = EtaTheme.type.caption, color = EtaTheme.colors.textTertiary,
                maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false))
            if (details.isNotBlank()) Icon(EtaSymbols.ChevronRight, contentDescription = null,
                modifier = Modifier.size(16.dp).graphicsLayer(rotationZ = if (expanded) 90f else 0f),
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
        AnimatedVisibility(visible = expanded) {
            SelectionContainer {
                Text(details, style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun AgentMessageBlock(
    message: AgentMessageUi,
    allowSpeech: Boolean = false,
    assistantOverlay: Boolean = false,
    retainedStreamingState: StreamingMarkdownState?,
    showCopyAction: Boolean,
    showMessageActions: Boolean,
    showBranchAction: Boolean = false,
    /** 操作行里直接放一个「分支」按钮（电脑会话每一轮完成的回复都有，和桌面一致）。 */
    showBranchButton: Boolean = false,
    branchEnabled: Boolean = true,
    onBranch: () -> Unit = {},
    messageActionsEnabled: Boolean,
    onDelete: () -> Unit,
    onRegenerate: () -> Unit,
    onEdit: () -> Unit = {},
    onSelectCandidate: (Int) -> Unit = {},
    /** 停止 / 报错提示借用这个块显示时，「重新生成回复」叫「重试」。 */
    regenerateLabel: String = stringResource(R.string.ui_regenerate_reply_84a7d9),
    modifier: Modifier = Modifier,
) {
    val uiMotion = EtaTheme.motion
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    var menu by remember(message.id) { mutableStateOf(false) }
    // Keep the host after its first use, including the exit animation. A row that
    // was merely scrolled past never registers a popup or creates menu actions.
    var menuMounted by remember(message.id) { mutableStateOf(false) }
    var historyActions by remember(message.id) { mutableStateOf(false) }
    var historyOpened by remember(message.id) { mutableStateOf(false) }
    var selectingText by remember(message.id) { mutableStateOf(false) }
    val export = LocalChatHomeShortcuts.current.onExportConversation
    var copied by remember(message.id) { mutableStateOf(false) }
    val keepStreamingMarkdown = remember(message.id) { message.isStreaming }
    if (retainedStreamingState != null) DisposableEffect(retainedStreamingState) {
        retainedStreamingState.attachContent()
        onDispose { retainedStreamingState.detachContent() }
    }
    var streamingRevealComplete by remember(message.id) {
        mutableStateOf(!keepStreamingMarkdown)
    }
    // 渲染会话由列表层按 message.id 持有，item 滚出视口被销毁后滑回时复用同一
    // 会话；没有外部持有者时（如嵌套条目）退回组合内 remember，行为与之前一致。
    val streamingState = if (keepStreamingMarkdown) {
        retainedStreamingState ?: remember(message.id) { StreamingMarkdownState() }
    } else {
        null
    }
    val completedDocument = (streamingState ?: retainedStreamingState)
        ?.snapshot?.completedDocumentFor(message.content)
    val revealComplete = streamingRevealComplete && !message.isStreaming &&
        (streamingState == null || completedDocument != null)
    if (retainedStreamingState != null) LaunchedEffect(retainedStreamingState, revealComplete, message.content) {
        retainedStreamingState.revealedContent = message.content.takeIf { revealComplete }
    }
    if (copied) LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(1_400)
        copied = false
    }

    val couiAnchor = rememberEtaMenuAnchor()
    val selection = LocalMessageSelection.current
    val selecting = selection?.active == true
    val isSelected = selection?.selected?.contains(message.id) == true
    // 长按出菜单时，这条回复轻轻「浮起」，菜单收起后落回。
    val lift = Modifier.menuLift(menuMounted, menu, 1.015f, uiMotion.pop())
    Column(
        modifier = modifier
            .fillMaxWidth()
            .etaMenuAnchor(couiAnchor)
            .then(lift)
            .selectionHighlight(isSelected)
            .then(if (selecting && selection != null) Modifier.clickable { selection.toggle(message.id) }
                else Modifier.combinedClickable(enabled = showMessageActions && messageActionsEnabled && revealComplete,
                    onClick = { if (!showCopyAction) { historyOpened = true; historyActions = !historyActions } },
                    onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); selectingText = false; couiAnchor.open { menuMounted = true; menu = true } }))
            .padding(
                horizontal = if (assistantOverlay) 16.dp else 20.dp,
                vertical = if (assistantOverlay) 8.dp else 0.dp,
            ),
    ) {
        if (message.images.isNotEmpty()) MessageImageRow(message.images, message.id, Modifier.padding(bottom = 8.dp))
        // Rows first composed after completion never showed the waiting mark. Avoid
        // a permanent layer, two boxes, an Animatable and an effect per history row.
        WithAnswerDecorations(message, keepStreamingMarkdown) {
            when {
                streamingState != null && !revealComplete -> {
                    StreamingMarkdown(
                        state = streamingState,
                        content = message.content,
                        isStreaming = message.isStreaming,
                        tone = MarkdownTone.Answer,
                        onRevealCompleteChange = { streamingRevealComplete = it },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                message.renderMarkdown -> {
                    AnswerTextSelection(enabled = !showMessageActions) {
                        StaticMarkdown(
                            content = message.content,
                            tone = MarkdownTone.Answer,
                            parsed = completedDocument,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                message.content.isNotBlank() -> {
                    AnswerTextSelection(enabled = !showMessageActions) {
                        Text(
                            text = message.content,
                            style = if (assistantOverlay) EtaTheme.type.body.copy(fontSize = EtaTypography.subhead.fontSize, lineHeight = EtaTypography.body.lineHeight) else MiuixTheme.textStyles.body1,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        if (message.sources.isNotEmpty() || keepStreamingMarkdown) AnimatedVisibility(
            visible = !message.isStreaming &&
                message.sources.isNotEmpty() &&
                revealComplete,
            enter = fadeIn(tween(uiMotion.short)) + expandVertically(tween(uiMotion.short), expandFrom = Alignment.Top),
            exit = fadeOut(tween(uiMotion.micro)) + shrinkVertically(tween(uiMotion.micro), shrinkTowards = Alignment.Top),
        ) {
            MessageSourcesPill(
                messageId = message.id,
                sources = message.sources,
                modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
            )
        }

        // 每条回复下方的统计小字（不受操作行只在最新回复显示的限制）；只有 2026111402 之后的回复有数据。
        if (!assistantOverlay && !message.isStreaming && revealComplete && message.savingsModelName != null) {
            val support = LocalRegenerateWithModel.current
            val defaultId = message.savingsDefaultModelId
            Text(stringResource(R.string.savings_answer_model, message.savingsModelName), style = EtaTheme.type.footnote,
                color = EtaTheme.colors.textSecondary)
            if (defaultId != null && support != null &&
                support.models.providerGroups.any { group -> group.models.any { it.id == defaultId } }) {
                Text(stringResource(R.string.savings_retry_default),
                    Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) { support.onRegenerate(message.id, defaultId) }
                        .padding(vertical = 8.dp),
                    style = EtaTheme.type.footnote.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), color = EtaTheme.colors.textPrimary)
            }
        }
        val showTurnStats = io.github.mangi.eta.ui.app.LocalAppearanceSettings.current.showTurnStats
        if (showTurnStats && !assistantOverlay && !message.isStreaming && revealComplete &&
            message.usage != null && message.usage.hasPerformanceStats) {
            TurnStatsLine(usage = message.usage)
        }

        // Keep the same action slot before and after the last character is committed.
        val actions = showCopyAction || showBranchButton || historyActions
        if (actions || keepStreamingMarkdown || menuMounted || historyOpened) Box(Modifier.fillMaxWidth().then(
            if (actions && (message.isStreaming || message.content.isNotBlank())) Modifier.heightIn(min = 48.dp) else Modifier,
        )) {
            androidx.compose.animation.AnimatedVisibility(
                visible = actions && message.content.isNotBlank() && revealComplete,
                enter = if (uiMotion.reduceMotion) androidx.compose.animation.EnterTransition.None
                    else fadeIn(tween(uiMotion.short, delayMillis = if (keepStreamingMarkdown) uiMotion.micro else 0)),
                exit = if (uiMotion.reduceMotion) androidx.compose.animation.ExitTransition.None
                    else fadeOut(tween(uiMotion.micro)),
            ) {
                // 往左让出触控区的留白，图标左边和正文左边对齐。
                Row(Modifier.fillMaxWidth().padding(top = 4.dp).offset(x = -AnswerActionCenterOffset), verticalAlignment = Alignment.CenterVertically) {
                    if (message.characterEditable && message.candidateCount > 1) CandidateSwitcher(
                        message.selectedCandidate, message.candidateCount, messageActionsEnabled, onSelectCandidate)
                    AnswerActionButton(if (copied) EtaSymbols.Check else EtaSymbols.ContentCopy,
                        stringResource(if (copied) R.string.copy_copied else R.string.copy_answer), {
                            clipboardManager.setText(AnnotatedString(message.content)); copied = true
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        }, tint = if (copied) EtaTheme.colors.textPrimary else null)
                    // 更早的回复轻点展开操作。电脑会话保留常驻的分支按钮。
                    if (!assistantOverlay && showMessageActions && (showCopyAction || historyActions)) AnswerActionButton(EtaSymbols.Refresh, regenerateLabel, onRegenerate, messageActionsEnabled && !selecting)
                    if (showBranchButton) AnswerActionButton(EtaSymbols.CallSplit, stringResource(R.string.conversation_branch), onBranch, branchEnabled && !selecting)
                    if (allowSpeech && showCopyAction) SpeechReadAloudButton(message.id, message.content)
                    if (showMessageActions && (showCopyAction || historyActions)) AnswerActionButton(EtaSymbols.MoreHoriz, stringResource(R.string.eta_message_actions), { selectingText = false; couiAnchor.open { menuMounted = true; menu = true } }, messageActionsEnabled && !selecting)
                    // 最新一条回答像是「做不到 / 失败」时：一键让它先复核报错再试（只在点的时候发）。
                    val recheck = LocalRecheckAction.current
                    val gaveUp = remember(message.content) { message.content.looksLikeGaveUp() }
                    if (recheck != null && showMessageActions && recheck.latestAnswerId == message.id && recheck.offers(gaveUp)) {
                        val prompt = stringResource(R.string.eta_recheck_prompt)
                        RecheckChip(enabled = recheck.enabled && messageActionsEnabled) { recheck.submit(prompt) }
                    }
                }
            }
        }
    }
    // 选择文字仍用底部面板（需要整段可选的大区域）；其余操作是贴着回答弹出的气泡菜单。
    // 整轮的思考与回答在同一个可选区域里：可以从思考一直选到回答（手机对话、电脑会话一样）。
    val segmentsOf = LocalTurnSegments.current
    // 只看 selectingText：点菜单项时菜单会顺手把 menu 关掉，以前写成 menu && selectingText，面板永远打不开（2026120303 反馈）。
    if (menuMounted) EtaSheet(selectingText, initiallyExpanded = true, title = stringResource(R.string.eta_select_text), onDismissRequest = { menu = false; selectingText = false }) {
        val segments = remember(message.id, message.content, segmentsOf) {
            segmentsOf?.invoke(message.id)?.takeIf { it.isNotEmpty() } ?: listOf(TurnSegment(message.content, thinking = false))
        }
        TurnSelectionContent(segments)
    }
    // 09 第三期 3.2：换模型重答——在长按菜单原来的位置再弹一个模型列表（模型多时是半窗）。
    val regenerateWith = LocalRegenerateWithModel.current
    var choosingModel by remember(message.id) { mutableStateOf(false) }
    if (menuMounted && regenerateWith != null) RegenerateModelChooser(choosingModel, couiAnchor, regenerateWith.models,
        onPick = { modelId -> choosingModel = false; regenerateWith.onRegenerate(message.id, modelId) },
        onDismiss = { choosingModel = false })
    if (menuMounted) EtaContextMenu(menu && !selectingText, onDismiss = { menu = false }, couiAnchor = couiAnchor) {
        EtaMenuItem(stringResource(R.string.eta_select_text), icon = EtaSymbols.TextFields, onClick = { menu = false; selectingText = true })
        EtaMenuItem(stringResource(R.string.copy_answer), icon = EtaSymbols.ContentCopy, onClick = {
            clipboardManager.setText(AnnotatedString(message.content)); copied = true; menu = false
        })
        if (allowSpeech) SpeechReadAloudMenuItem(message.id, message.content) { menu = false }
        if (!assistantOverlay) EtaMenuItem(regenerateLabel, icon = EtaSymbols.Refresh, enabled = messageActionsEnabled,
            onClick = { menu = false; onRegenerate() })
        if (regenerateWith != null && regenerateWith.models.providerGroups.any { it.models.isNotEmpty() }) {
            EtaMenuItem(stringResource(R.string.regenerate_with_model_ellipsis), icon = EtaSymbols.SwapHoriz,
                enabled = messageActionsEnabled && !regenerateWith.models.isChanging,
                onClick = { menu = false; choosingModel = true })
        }
        // 17.3：做成一次的事，一键存成常用、每天再做，或把办法记进记忆。
        LocalTurnReuse.current?.let { reuse ->
            EtaMenuItem(stringResource(R.string.turn_save_common), icon = EtaSymbols.BookmarkAdd, enabled = messageActionsEnabled,
                onClick = { menu = false; reuse.onSaveAsCommon(message.id) })
            EtaMenuItem(stringResource(R.string.turn_repeat_daily), icon = EtaSymbols.Schedule, enabled = messageActionsEnabled,
                onClick = { menu = false; reuse.onRepeatDaily(message.id) })
            EtaMenuItem(stringResource(R.string.turn_remember), icon = EtaSymbols.Psychology, enabled = messageActionsEnabled,
                onClick = { menu = false; reuse.onRemember(message.id) })
        }
        if (message.characterEditable) EtaMenuItem(stringResource(R.string.chat_edit_character_reply), icon = EtaSymbols.Edit, onClick = { menu = false; onEdit() })
        // 上游 3.4.1：从这条已完成的回复另开一个独立对话，原对话不受影响。
        if (showBranchAction) EtaMenuItem(stringResource(R.string.conversation_branch), icon = EtaSymbols.CallSplit, enabled = branchEnabled,
            onClick = { menu = false; onBranch() })
        if (selection != null) EtaMenuItem(stringResource(R.string.message_selection_menu), icon = EtaSymbols.Checklist,
            enabled = messageActionsEnabled, onClick = { menu = false; selection.start(message.id) })
        if (!assistantOverlay) EtaMenuItem(stringResource(R.string.action_export), icon = EtaSymbols.IosShare, onClick = { menu = false; export() })
        if (!assistantOverlay && LocalMessageDeleteSupported.current) EtaMenuItem(stringResource(R.string.ui_delete_3755f5), icon = EtaSymbols.Delete, onClick = { menu = false; onDelete() }, destructive = true)
    }
}

/** 思考卡片与运行记录等全宽描边卡片共用的圆角与描边强度，相邻时轮廓一致。 */
private val ChatCardCorner = 12.dp
private const val ChatCardOutlineAlpha = 0.5f

/** 回答操作按钮的触控尺寸；整行左移 (40 − 18) / 2，让第一个图标的左边和正文对齐。 */
internal val AnswerActionSize = 40.dp
private val AnswerActionCenterOffset = 11.dp

/** 回答下方的轻量操作：图标显式着色，因此禁用态需要自己换成禁用色，否则看起来仍可点。 */
/** 回答操作行末尾的「复核报错再试」小胶囊。 */
@Composable
private fun RecheckChip(enabled: Boolean, onClick: () -> Unit) {
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Row(
        Modifier.padding(start = 6.dp).heightIn(min = 32.dp)
            .etaPressScale(press, pressedScale = 0.95f)
            .clip(EtaTheme.shapes.radiusFull)
            .background(EtaTheme.colors.surfaceSunken)
            .clickable(interactionSource = press, indication = null, enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // 与旁边「重新生成」的刷新图标区分开：复核报错用小虫图标。
        Icon(EtaSymbols.BugReport, null, Modifier.size(16.dp),
            tint = if (enabled) EtaTheme.colors.textSecondary else EtaTheme.colors.textQuiet)
        Text(stringResource(R.string.eta_recheck_retry), style = EtaTheme.type.footnote,
            color = if (enabled) EtaTheme.colors.textSecondary else EtaTheme.colors.textQuiet, maxLines = 1)
    }
}

@Composable
internal fun AnswerActionButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color? = null,
) {
    val uiMotion = EtaTheme.motion
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(AnswerActionSize)
            .clip(EtaShapes.radiusXs)
            .etaPressScale(interactionSource, enabled, pressedScale = 0.88f)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // 图标切换（如复制 → 对勾）带一点缩放淡入，不是生硬替换。
        val iconTint = when {
            !enabled -> MiuixTheme.colorScheme.disabledOnSurface
            tint != null -> tint
            else -> EtaTheme.colors.textTertiary
        }
        if (icon == EtaSymbols.Check || icon == EtaSymbols.ContentCopy) {
            ActionGlyph(StrokeKind.Copy, icon == EtaSymbols.Check, iconTint, Modifier.size(18.dp), contentDescription)
        } else io.github.mangi.eta.ui.components.EtaAnimatedContent(
            targetState = icon,
            transitionSpec = {
                (androidx.compose.animation.fadeIn(tween(uiMotion.short)) + androidx.compose.animation.scaleIn(uiMotion.pop(), initialScale = 0.6f))
                    .togetherWith(androidx.compose.animation.fadeOut(tween(uiMotion.micro)) + androidx.compose.animation.scaleOut(tween(uiMotion.micro), targetScale = 0.6f))
            },
            label = "answerActionIcon",
        ) { current ->
            Icon(imageVector = current, contentDescription = contentDescription, modifier = Modifier.size(18.dp), tint = iconTint)
        }
    }
}

@Composable
private fun CandidateSwitcher(
    selected: Int,
    count: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(EtaTheme.colors.surfaceSunken)
            .padding(horizontal = 2.dp),
    ) {
        AnswerActionButton(
            icon = EtaSymbols.ChevronLeft,
            contentDescription = stringResource(R.string.chat_previous_candidate),
            onClick = { onSelect(selected - 1) },
            enabled = enabled && selected > 0,
            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Text(
            text = "${selected + 1}/$count",
            style = EtaTheme.type.caption.copy(fontFeatureSettings = "tnum"),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 28.dp),
        )
        AnswerActionButton(
            icon = EtaSymbols.ChevronRight,
            contentDescription = stringResource(R.string.chat_next_candidate),
            onClick = { onSelect(selected + 1) },
            enabled = enabled && selected < count - 1,
            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

// ── 思考过程 ─────────────────────────────────────────────────────────

@Composable
internal fun ThinkingRow(
    message: ThinkingMessageUi,
    retainedStreamingState: StreamingMarkdownState?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    DisposableEffect(retainedStreamingState) {
        retainedStreamingState?.attachContent()
        onDispose { retainedStreamingState?.detachContent() }
    }
    // null 表示跟随思考生命周期；用户点过之后只认手动选择。
    var manualExpanded by rememberSaveable(message.id) { mutableStateOf<Boolean?>(null) }
    val keepStreamingMarkdown = remember(message.id) { message.isStreaming }
    val streamingState = if (keepStreamingMarkdown) {
        retainedStreamingState ?: remember(message.id) { StreamingMarkdownState() }
    } else {
        null
    }
    val completedDocument = (streamingState ?: retainedStreamingState)
        ?.snapshot?.completedDocumentFor(message.content)
    // 展开态必须在组合期同步推导：若经 LaunchedEffect 晚一帧收起，思考结束的那一帧尾部窗口
    // 已解除而正文仍展开，会以全文高度闪现一帧，再从该高度执行收起动画。
    val expanded = manualExpanded ?: message.isStreaming
    // 自动模式下高度上限覆盖到收起动画结束，退出过程不会先撑开再收拢。
    val tailWindow = manualExpanded == null

    val pulseAlpha = rememberDrawPhasePulse(message.isStreaming && !compact, minAlpha = 0.58f)

    // compact 模式渲染在工作过程时间线内，节点徽章已承担图标，这里只保留文字与展开控制。
    val containerModifier = if (compact) {
        modifier.fillMaxWidth()
    } else {
        modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .squircleSurface(
                color = MiuixTheme.colorScheme.surface,
                cornerRadius = ChatCardCorner,
            )
            .squircleBorder(
                width = 0.5.dp,
                color = MiuixTheme.colorScheme.outline.copy(alpha = ChatCardOutlineAlpha),
                cornerRadius = ChatCardCorner,
            )
    }

    Column(modifier = containerModifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(EtaShapes.radiusSm)
                .clickable {
                    // 尾部窗口下点击视为要看全文，保持展开并放开高度限制。
                    manualExpanded = (tailWindow && expanded) || !expanded
                }
                .then(
                    if (compact) {
                        Modifier.heightIn(min = WorkRowHeight)
                    } else {
                        Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                    },
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!compact) {
                Icon(
                    imageVector = EtaSymbols.Lightbulb,
                    contentDescription = null,
                    modifier = Modifier
                        .size(15.dp)
                        .graphicsLayer { alpha = pulseAlpha?.value ?: 1f },
                    tint = if (message.isStreaming) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            ShimmerText(
                active = message.isStreaming,
                text = if (message.isStreaming) {
                    stringResource(R.string.reasoning_in_progress)
                } else {
                    message.elapsedSeconds?.takeIf { it > 0 }?.let { seconds ->
                        pluralStringResource(
                            R.plurals.reasoning_completed_seconds,
                            seconds,
                            seconds,
                        )
                    } ?: stringResource(R.string.reasoning_completed)
                },
                style = MiuixTheme.textStyles.body2,
                color = if (message.isStreaming) {
                    MiuixTheme.colorScheme.onSurface
                } else {
                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                },
                modifier = Modifier.weight(1f, fill = !compact),
            )
            ExpandChevron(
                expanded = expanded,
                contentDescription = stringResource(
                    if (expanded) R.string.reasoning_collapse else R.string.reasoning_expand,
                ),
                modifier = Modifier.padding(start = 4.dp, end = if (compact) 8.dp else 0.dp),
            )
        }

        val motion = EtaTheme.motion
        // 顶边始终贴着标题，正文参与每一帧的排版。收起途中再次点开时沿用当前高度。
        AnimatedVisibility(
            visible = expanded && message.content.isNotBlank(),
            enter = expandVertically(motion.settle(), expandFrom = Alignment.Top) +
                fadeIn(tween(motion.short, easing = motion.emphasizedDecelerate)),
            exit = shrinkVertically(motion.settle(), shrinkTowards = Alignment.Top) +
                fadeOut(motion.contentOut()),
        ) {
            // 点流式尾窗看全文不会切换 visible，内容本身也需要从尾窗的高度展开。
            Column(Modifier.animateContentSize(animationSpec = motion.settle())) {
                if (!compact) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .height(0.5.dp)
                            .background(MiuixTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    )
                }
                val contentModifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = if (compact) 0.dp else 12.dp,
                        end = if (compact) 8.dp else 12.dp,
                        top = if (compact) 0.dp else 8.dp,
                        bottom = if (compact) 8.dp else 12.dp,
                    )
                if (streamingState != null &&
                    (message.isStreaming || completedDocument == null || tailWindow)
                ) {
                    ThinkingTailWindow(
                        enabled = tailWindow,
                        modifier = contentModifier,
                    ) {
                        StreamingMarkdown(
                            state = streamingState,
                            content = message.content,
                            isStreaming = message.isStreaming,
                            tone = MarkdownTone.Thinking,
                        )
                    }
                } else {
                    StaticMarkdown(
                        content = message.content,
                        tone = MarkdownTone.Thinking,
                        parsed = completedDocument,
                        modifier = contentModifier,
                    )
                }
            }
        }
    }
}

/**
 * 进行中的思考只露出最近几行：内容按底部对齐超出部分向上裁掉，顶部渐隐提示还有更早内容。
 * 高度封顶后增量不再推高工作过程卡片，列表也不必随每次思考快照重新跟底。
 */
@Composable
private fun ThinkingTailWindow(
    enabled: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        Box(modifier) { content() }
        return
    }
    val maxHeight = with(LocalDensity.current) {
        (THINKING_TAIL_WINDOW_LINES * THINKING_LINE_HEIGHT_SP).sp.toDp()
    }
    Box(
        modifier = modifier
            .heightIn(max = maxHeight)
            .clipToBounds()
            // 离屏合成只覆盖这块有界区域，用于让渐隐遮罩作用在文字 alpha 上。
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                if (size.height >= maxHeight.toPx() - 1f) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.35f to Color.Black,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentHeight(align = Alignment.Bottom, unbounded = true),
        ) {
            content()
        }
    }
}

private const val THINKING_TAIL_WINDOW_LINES = 4

// ── Run trace：轻量入口行 ─────────────────────────────────────────────

@Composable
private fun RunTraceRow(
    message: RunTraceMessageUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .squircleSurface(color = MiuixTheme.colorScheme.surface, cornerRadius = ChatCardCorner)
            .squircleBorder(
                width = 0.5.dp,
                color = MiuixTheme.colorScheme.outline.copy(alpha = ChatCardOutlineAlpha),
                cornerRadius = ChatCardCorner,
            )
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = EtaSymbols.Check,
            contentDescription = null,
            modifier = Modifier.size(15.dp),
            tint = MiuixTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.ui_available_capacity_743337),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = EtaSymbols.ChevronRight,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.7f),
        )
    }
}

// ── 工具摘要 ──────────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ToolSummaryInline(
    message: ToolSummaryMessageUi,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (compact) 10.dp else 20.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        message.tools.forEach { tool ->
            Row(
                modifier = Modifier
                    .clip(EtaShapes.radiusSm)
                    .background(MiuixTheme.colorScheme.surface)
                    .border(
                        0.5.dp,
                        MiuixTheme.colorScheme.outline.copy(alpha = 0.5f),
                        EtaShapes.radiusSm,
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = iconForTool(tool),
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = MiuixTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = toolDisplayName(tool),
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        }
    }
}

// ── 建议语 ────────────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuggestionChipsRow(
    message: SuggestionChipsMessageUi,
    onSuggestionClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        message.prompts.forEach { prompt ->
            Row(
                modifier = Modifier
                    .clip(EtaShapes.radiusSm)
                    .background(MiuixTheme.colorScheme.surface)
                    .border(
                        0.5.dp,
                        MiuixTheme.colorScheme.outline.copy(alpha = 0.55f),
                        EtaShapes.radiusSm,
                    )
                    .clickable { onSuggestionClick(prompt) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = EtaSymbols.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = MiuixTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = prompt,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun AnswerTextSelection(enabled: Boolean, content: @Composable () -> Unit) {
    if (enabled) SelectionContainer(content = content) else content()
}

@Composable
private inline fun WithAnswerDecorations(
    message: AgentMessageUi,
    keepStreaming: Boolean,
    crossinline content: @Composable () -> Unit,
) {
    // Preserve the composition across the first token, links appearing and finalization.
    if (keepStreaming || message.isStreaming) {
        io.github.mangi.eta.agent.document.DocumentAnswerLinks {
            FirstWord(message.isStreaming && message.content.isBlank()) { content() }
        }
    } else if (io.github.mangi.eta.agent.document.DocumentCitation.ROOT in message.content) {
        io.github.mangi.eta.agent.document.DocumentAnswerLinks { content() }
    } else content()
}

/** A resting chat list needs no animation state or graphics layer per menu. */
@Composable
private fun Modifier.menuLift(
    mounted: Boolean,
    open: Boolean,
    scale: Float,
    spec: androidx.compose.animation.core.FiniteAnimationSpec<Float>,
): Modifier {
    if (!mounted || EtaTheme.motion.reduceMotion) return this
    val lift = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(open, spec) { lift.animateTo(if (open) scale else 1f, spec) }
    return graphicsLayer { scaleX = lift.value; scaleY = lift.value }
}
