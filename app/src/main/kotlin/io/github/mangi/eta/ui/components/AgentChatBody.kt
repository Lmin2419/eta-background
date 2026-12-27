package io.github.mangi.eta.ui.components

import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.width
import io.github.mangi.eta.agent.browser.AgentBrowserSession
import io.github.mangi.eta.ui.screens.browser.BrowserCompanionPane
import io.github.mangi.eta.ui.screens.browser.ChatBrowserDockStage
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.runtime.mutableFloatStateOf
import io.github.mangi.eta.ui.components.coui.rememberEtaBackdrop
import io.github.mangi.eta.ui.components.coui.etaBackdrop

import io.github.mangi.eta.ui.components.EtaAnimatedVisibility as AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.EtaElevation
import io.github.mangi.eta.ui.theme.etaElevation
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.imagegen.ImageGenToolCatalog
import io.github.mangi.eta.agent.browser.BrowserSessionSnapshot
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.repository.ConversationBranchBoundary
import io.github.mangi.eta.ui.model.branchMessageOutline
import io.github.mangi.eta.ui.app.AgentConversationRevisionReducer
import io.github.mangi.eta.ui.app.LocalBlurEnabled
import io.github.mangi.eta.ui.markdown.StreamingMarkdownStateCache
import io.github.mangi.eta.ui.model.ConversationHistoryLoadState
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.model.SystemNoticeCode
import io.github.mangi.eta.ui.model.AgentContextUsageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.AgentModelPickerUiState
import io.github.mangi.eta.ui.model.LiveTurnUsageUi
import io.github.mangi.eta.ui.model.MessageEditUiState
import io.github.mangi.eta.ui.model.PendingFileReferenceUi
import io.github.mangi.eta.ui.model.PendingImageUi
import io.github.mangi.eta.ui.model.QueuedMessageUi
import io.github.mangi.eta.ui.model.SessionStatsPrefixState
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.ToolSummaryMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.model.latestContextUsage
import io.github.mangi.eta.ui.voice.SpeechAutoReadAloud
import io.github.mangi.eta.ui.voice.SpeechPlaybackHost
import kotlin.math.exp
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.IconButtonDefaults
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/**
 * 聊天主体：消息流 + 底部输入框。
 *
 * AI 对话使用正向时间线：第一条消息从对话区顶部开始，后续回复顺序向下追加。
 * 空 assistant 占位不参与布局，避免刚发送时出现一个无内容消息节点。
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun AgentChatBody(
    messages: List<AgentChatMessageUi>,
    modelPickerState: AgentModelPickerUiState,
    isCompacting: Boolean,
    input: String,
    isStreaming: Boolean,
    reasoningEffort: ReasoningEffort,
    availableReasoningEfforts: List<ReasoningEffort>,
    pendingImages: List<PendingImageUi>,
    pendingFileReferences: List<PendingFileReferenceUi>,
    queuedMessages: List<QueuedMessageUi> = emptyList(),
    inputSyncVersion: Int = 0,
    focusInputRequest: String? = null,
    onInputFocusHandled: () -> Unit = {},
    messageEdit: MessageEditUiState?,
    onReasoningEffortChange: (ReasoningEffort) -> Unit,
    onCompactContext: () -> Unit,
    canCompactContext: Boolean,
    onModelSelected: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onInterruptAndSubmit: (String) -> Unit = onSubmit,
    onSteerQueuedMessage: (String) -> Unit = {},
    onRecallQueuedMessage: (String, String) -> Unit = { _, _ -> },
    onRemoveQueuedMessage: (String) -> Unit = {},
    onStop: () -> Unit,
    onAttachImage: (String) -> Unit,
    onRemoveImage: (String) -> Unit,
    onAttachFiles: (List<String>) -> Unit,
    onAttachFolder: (String) -> Unit,
    onAttachFilePath: (String) -> Unit,
    onRemoveFileReference: (String) -> Unit,
    onEditMessage: (String) -> Unit,
    onCancelMessageEdit: () -> Unit,
    onDeleteMessage: (String) -> Unit,
    onRegenerateMessage: (String) -> Unit,
    onSelectReplyCandidate: (String, Int) -> Unit,
    onSuggestionClick: (String) -> Unit,
    onRunTraceClick: () -> Unit,
    onOpenBrowser: () -> Unit,
    hasEarlierMessages: Boolean = false,
    messageStartIndex: Int = 0,
    earlierStatsPrefix: SessionStatsPrefixState = SessionStatsPrefixState.Empty,
    liveTurnUsage: LiveTurnUsageUi? = null,
    historyLoadState: ConversationHistoryLoadState = ConversationHistoryLoadState.Idle,
    onLoadEarlierMessages: () -> Unit = {},
    onHistoryViewportChanged: (Boolean) -> Unit = {},
    /** 输出中也允许往上翻出更早的记录（电脑会话：任务一跑就很久，不能一直锁着历史）。 */
    historyWhileStreaming: Boolean = false,
    isDrawerOpen: Boolean = false,
    /** 空对话时代替默认首页的内容（28.13：新对话在项目里时显示项目信息）。 */
    emptyContent: (@Composable (Modifier) -> Unit)? = null,
    /** 输入框占位文字覆盖（新对话在项目里时）。 */
    inputPlaceholderOverride: String? = null,
    modifier: Modifier = Modifier,
    isBranching: Boolean = false,
    onBranchMessage: (String) -> Unit = {},
    backgroundCompacting: Boolean = false,
) {
    val scrollState = rememberLazyListState(initialFirstVisibleItemIndex = messages.size + if (hasEarlierMessages) 1 else 0)
    val keyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val isKeyboardVisible = imeBottomPx > 0
    val browserSession = LocalAgentBrowserSession.current
    val browserSnapshot = browserSession?.snapshots?.collectAsState()?.value
        ?: BrowserSessionSnapshot()
    // 聊天区本身够宽（≥840dp）才在右侧放伴随浏览器；手机由输入框上方的浏览舞台承接。
    // 按聊天区宽度而不是窗口宽度判断：宽屏左侧常驻 320dp 会话栏，840–1160dp 的窗口里再放伴随栏会把聊天挤得太窄。
    val windowWidthDp = with(density) { androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width.toDp() }
    var chatAreaWidthDp by remember { mutableStateOf(windowWidthDp) }
    val isCompanionSupported = isBrowserCompanionSupported(chatAreaWidthDp)
    var companionDismissed by rememberSaveable(browserSession.hashCode()) { mutableStateOf(false) }
    var companionHadStreaming by remember(browserSession) { mutableStateOf(isStreaming) }
    var companionActiveInTurn by remember(browserSession) { mutableStateOf(browserSnapshot.isAgentActive) }
    LaunchedEffect(isStreaming) {
        if (isStreaming) {
            companionActiveInTurn = browserSnapshot.isAgentActive || browserSnapshot.needsUserAttention
        }
    }
    LaunchedEffect(browserSnapshot.isAgentActive, browserSnapshot.needsUserAttention) {
        if (browserSnapshot.isAgentActive || browserSnapshot.needsUserAttention) {
            companionActiveInTurn = true
            companionDismissed = false
        }
    }
    LaunchedEffect(
        isCompanionSupported,
        isStreaming,
        browserSnapshot.available,
        browserSnapshot.isUserControlling,
        browserSnapshot.needsUserAttention,
    ) {
        if (!isCompanionSupported || browserSession == null) return@LaunchedEffect
        if (isStreaming) {
            companionHadStreaming = true
            return@LaunchedEffect
        }
        if (!companionHadStreaming || !browserSnapshot.available) return@LaunchedEffect
        if (browserSnapshot.isUserControlling || browserSnapshot.needsUserAttention) {
            browserSession.setIdlePaused(false)
            companionHadStreaming = false
            return@LaunchedEffect
        }
        // 本轮结束后稍停再收起伴随栏，随后暂停页面渲染，空闲一段时间再释放页面。
        if (companionActiveInTurn) delay(1_100L)
        companionDismissed = true
        companionHadStreaming = false
        companionActiveInTurn = false
        delay(280L)
        browserSession.setIdlePaused(true)
        delay(90_000L)
        browserSession.releaseIdlePageAsync()
    }
    val showCompanionPane = isCompanionSupported &&
        browserSession != null &&
        browserSnapshot.available &&
        !companionDismissed &&
        (companionActiveInTurn || browserSnapshot.isAgentActive || browserSnapshot.isUserControlling || browserSnapshot.needsUserAttention)
    val contextUsage = remember(messages, earlierStatsPrefix, liveTurnUsage, modelPickerState.selectedModel) {
        latestContextUsage(
            messages = messages,
            selectedModel = modelPickerState.selectedModel,
            earlierStatsPrefix = earlierStatsPrefix,
            liveTurnUsage = liveTurnUsage,
        )
    }

    val visibleMessages = remember(messages, messageEdit?.targetMessageId, messageEdit?.preserveFollowingMessages) {
        AgentConversationRevisionReducer.visibleMessagesForEdit(
            messages = messages,
            targetMessageId = messageEdit?.takeUnless { it.preserveFollowingMessages }?.targetMessageId,
        ).filterNot { message ->
            message is AgentMessageUi && message.content.isBlank()
        }
    }
    val currentBrowserMessageId = remember(
        visibleMessages,
        browserSnapshot.available,
        browserSnapshot.lastAgentRunId,
        browserSnapshot.lastAgentToolCallId,
    ) {
        val runId = browserSnapshot.lastAgentRunId
        val toolCallId = browserSnapshot.lastAgentToolCallId
        if (!browserSnapshot.available || runId == null || toolCallId == null) {
            null
        } else {
            visibleMessages.lastOrNull { message ->
                message is ToolActivityMessageUi &&
                    message.toolName == "browser_use" &&
                    message.id.startsWith("$runId-tool-") &&
                    message.id.endsWith("-$toolCallId")
            }?.id
        }
    }
    var sentFromKeyboard by remember { mutableStateOf(false) }
    var keepBottomAnchored by rememberSaveable { mutableStateOf(true) }
    // 发送后把这一轮的用户消息停在屏幕上方、回复在下面展开（不再一直贴底）；计数器每次发送递增。
    var pinTurnRequest by remember { mutableIntStateOf(0) }

    // 一轮回复完整结束时轻轻振动一下（只在从「生成中」变为结束时，不在打开旧会话时）。
    val haptics = rememberEtaHaptics()
    // 09 第五期 5.1：消息多选。切换对话、开始回复、离开这一页时清掉；返回键先退出多选。
    val selection = LocalMessageSelection.current ?: remember { MessageSelectionState() }
    val selectionKey = LocalChatHomeShortcuts.current.conversationId
    LaunchedEffect(selectionKey) { selection.clear() }
    LaunchedEffect(isStreaming) { if (isStreaming) selection.clear() }
    androidx.compose.runtime.DisposableEffect(selection) { onDispose { selection.clear() } }
    EtaOverlayBackHandler(selection.active) { selection.clear() }
    var wasStreaming by remember { mutableStateOf(false) }
    LaunchedEffect(isStreaming) {
        if (wasStreaming && !isStreaming) haptics.confirm()
        wasStreaming = isStreaming
    }
    LaunchedEffect(isStreaming) {
        if (isStreaming && sentFromKeyboard) {
            keyboard?.hide()
            sentFromKeyboard = false
        }
    }

    LaunchedEffect(isDrawerOpen) {
        if (isDrawerOpen) {
            keyboard?.hide()
        }
    }

    val draftRequest = remember { mutableStateOf<ChatDraftRequest?>(null) }
    val inlineEditor = messageEdit?.takeIf { edit -> messages.any { it.id == edit.targetMessageId && it is io.github.mangi.eta.ui.model.UserMessageUi } }
        ?.let { ChatInlineEditor(it.targetMessageId, input, it.preserveFollowingMessages, { text -> keepBottomAnchored = true; onSubmit(text) }, onCancelMessageEdit) }
    val latestAnswerId = remember(messages) { messages.lastOrNull { it is io.github.mangi.eta.ui.model.AgentMessageUi }?.id }
    val toolSignal = remember(messages, latestAnswerId) { turnToolSignal(messages, latestAnswerId) }
    val recheck = RecheckAction(latestAnswerId, enabled = !isStreaming && !isCompacting, submit = onSubmit,
        turnUsedTools = toolSignal.first, lastToolFailed = toolSignal.second)
    // 「选择文字」取整轮的思考与回答（可以跨思考选段、一次复制）。
    val segmentsOf = remember(messages) { { answerId: String -> turnSegments(messages, answerId) } }
    CompositionLocalProvider(LocalDraftAnchor provides remember(browserSession) { DraftAnchor() }, LocalChatDraftRequest provides draftRequest, LocalChatInlineEditor provides inlineEditor,
        LocalRecheckAction provides recheck, LocalTurnSegments provides segmentsOf, LocalMessageSelection provides selection) {
    SpeechPlaybackHost {
        SpeechAutoReadAloud(messages = messages, isStreaming = isStreaming)
        Row(modifier = modifier.fillMaxSize().onSizeChanged { size ->
            chatAreaWidthDp = with(density) { size.width.toDp() }
        }) {
        AgentChatScaffold(
            visibleMessages = visibleMessages,
            hasMessages = visibleMessages.isNotEmpty() || hasEarlierMessages,
            scrollState = scrollState,
            input = input,
            modelPickerState = modelPickerState,
            isCompacting = isCompacting,
            backgroundCompacting = backgroundCompacting,
            isBranching = isBranching,
            contextUsage = contextUsage,
            isStreaming = isStreaming,
            reasoningEffort = reasoningEffort,
            availableReasoningEfforts = availableReasoningEfforts,
            pendingImages = pendingImages,
            pendingFileReferences = pendingFileReferences,
            queuedMessages = queuedMessages,
            inputSyncVersion = inputSyncVersion,
            focusInputRequest = focusInputRequest,
            onInputFocusHandled = onInputFocusHandled,
            messageEdit = messageEdit,
            showEmptySuggestions = !isKeyboardVisible,
            keepBottomAnchored = keepBottomAnchored,
            pinTurnRequest = pinTurnRequest,
            onBottomAnchorChanged = { keepBottomAnchored = it },
            onSubmit = { text ->
                sentFromKeyboard = true
                // 发送后新一轮停在顶部：先不跟底，新消息出现后滚到它，回复在其下展开。
                keepBottomAnchored = false
                pinTurnRequest++
                onSubmit(text)
            },
            onInterruptAndSubmit = { text ->
                sentFromKeyboard = true
                keepBottomAnchored = true
                onInterruptAndSubmit(text)
            },
            onSteerQueuedMessage = { id ->
                keepBottomAnchored = true
                onSteerQueuedMessage(id)
            },
            onRecallQueuedMessage = onRecallQueuedMessage,
            onRemoveQueuedMessage = onRemoveQueuedMessage,
            onReasoningEffortChange = onReasoningEffortChange,
            onCompactContext = onCompactContext,
            canCompactContext = canCompactContext,
            onModelSelected = onModelSelected,
            onStop = onStop,
            onAttachImage = onAttachImage,
            onRemoveImage = onRemoveImage,
            onAttachFiles = onAttachFiles,
            onAttachFolder = onAttachFolder,
            onAttachFilePath = onAttachFilePath,
            onRemoveFileReference = onRemoveFileReference,
            onEditMessage = onEditMessage,
            onCancelMessageEdit = onCancelMessageEdit,
            onDeleteMessage = onDeleteMessage,
            onRegenerateMessage = onRegenerateMessage,
            onBranchMessage = onBranchMessage,
            onSelectReplyCandidate = onSelectReplyCandidate,
            onSuggestionClick = { prompt -> draftRequest.value = ChatDraftRequest(prompt, (draftRequest.value?.sequence ?: 0L) + 1L) },
            onRunTraceClick = onRunTraceClick,
            onOpenBrowser = {
                if (isCompanionSupported && browserSession != null && browserSnapshot.available && companionDismissed) {
                    companionDismissed = false
                } else {
                    onOpenBrowser()
                }
            },
            browserSession = browserSession,
            browserSnapshot = browserSnapshot,
            isKeyboardVisible = isKeyboardVisible,
            suppressedByCompanionPane = showCompanionPane,
            currentBrowserMessageId = currentBrowserMessageId,
            hasEarlierMessages = hasEarlierMessages,
            messageStartIndex = messageStartIndex,
            historyLoadState = historyLoadState,
            onLoadEarlierMessages = onLoadEarlierMessages,
            onHistoryViewportChanged = onHistoryViewportChanged,
            historyWhileStreaming = historyWhileStreaming,
            emptyContent = emptyContent,
            inputPlaceholderOverride = inputPlaceholderOverride,
            modifier = Modifier.weight(1f),
        )
        if (isCompanionSupported && browserSession != null) {
            val uiMotion = EtaTheme.motion
            AnimatedVisibility(
                visible = showCompanionPane,
                enter = fadeIn(tween(uiMotion.short)) +
                    expandHorizontally(animationSpec = uiMotion.follow(), expandFrom = Alignment.End),
                exit = fadeOut(tween(uiMotion.exitDuration(uiMotion.short))) +
                    shrinkHorizontally(animationSpec = uiMotion.follow(), shrinkTowards = Alignment.End),
            ) {
                BrowserCompanionPane(
                    session = browserSession,
                    snapshot = browserSnapshot,
                    topInset = 0.dp,
                    onOpenFullBrowser = onOpenBrowser,
                    onDismiss = {
                        browserSession.setInlineUserControl(false)
                        companionDismissed = true
                        if (!isStreaming && !browserSnapshot.isAgentActive) {
                            browserSession.releaseIdlePageAsync()
                        }
                    },
                    modifier = Modifier.width(browserCompanionPaneWidth(chatAreaWidthDp)),
                )
            }
        }
        }
    }
}
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun AgentChatScaffold(
    visibleMessages: List<AgentChatMessageUi>,
    hasMessages: Boolean,
    scrollState: LazyListState,
    input: String,
    modelPickerState: AgentModelPickerUiState,
    isCompacting: Boolean,
    isBranching: Boolean,
    contextUsage: AgentContextUsageUi,
    isStreaming: Boolean,
    reasoningEffort: ReasoningEffort,
    availableReasoningEfforts: List<ReasoningEffort>,
    pendingImages: List<PendingImageUi>,
    pendingFileReferences: List<PendingFileReferenceUi>,
    queuedMessages: List<QueuedMessageUi>,
    inputSyncVersion: Int,
    focusInputRequest: String?,
    onInputFocusHandled: () -> Unit,
    messageEdit: MessageEditUiState?,
    showEmptySuggestions: Boolean,
    keepBottomAnchored: Boolean,
    pinTurnRequest: Int,
    onBottomAnchorChanged: (Boolean) -> Unit,
    onSubmit: (String) -> Unit,
    onInterruptAndSubmit: (String) -> Unit,
    onSteerQueuedMessage: (String) -> Unit,
    onRecallQueuedMessage: (String, String) -> Unit,
    onRemoveQueuedMessage: (String) -> Unit,
    onReasoningEffortChange: (ReasoningEffort) -> Unit,
    onCompactContext: () -> Unit,
    canCompactContext: Boolean,
    onModelSelected: (String) -> Unit,
    onStop: () -> Unit,
    onAttachImage: (String) -> Unit,
    onRemoveImage: (String) -> Unit,
    onAttachFiles: (List<String>) -> Unit,
    onAttachFolder: (String) -> Unit,
    onAttachFilePath: (String) -> Unit,
    onRemoveFileReference: (String) -> Unit,
    onEditMessage: (String) -> Unit,
    onCancelMessageEdit: () -> Unit,
    onDeleteMessage: (String) -> Unit,
    onRegenerateMessage: (String) -> Unit,
    onBranchMessage: (String) -> Unit,
    onSelectReplyCandidate: (String, Int) -> Unit,
    onSuggestionClick: (String) -> Unit,
    onRunTraceClick: () -> Unit,
    onOpenBrowser: () -> Unit,
    browserSession: AgentBrowserSession? = null,
    browserSnapshot: BrowserSessionSnapshot = BrowserSessionSnapshot(),
    isKeyboardVisible: Boolean = false,
    suppressedByCompanionPane: Boolean = false,
    currentBrowserMessageId: String?,
    hasEarlierMessages: Boolean,
    messageStartIndex: Int,
    historyLoadState: ConversationHistoryLoadState,
    onLoadEarlierMessages: () -> Unit,
    onHistoryViewportChanged: (Boolean) -> Unit,
    historyWhileStreaming: Boolean = false,
    emptyContent: (@Composable (Modifier) -> Unit)? = null,
    inputPlaceholderOverride: String? = null,
    modifier: Modifier = Modifier,
    backgroundCompacting: Boolean = false,
) {

    // 消息区的 COUI 背景源：顶部控件和输入框都从这里采样（它们是消息区的兄弟节点，不在源里面）。
    // 首页由外壳创建并传入，顶部控件共用；其他页面用自己的。
    val sharedSource = io.github.mangi.eta.ui.components.coui.LocalChatCouiSource.current
    val ownSource = trackRenderSource("消息区(COUI)", if (sharedSource == null && LocalBlurEnabled.current)
        rememberEtaBackdrop(diagnosticName = "chat-messages") else null)
    val messageCouiBackdrop = sharedSource ?: ownSource
    // 07 第四期·采样源精简：Android 14+ 走 COUI 液态玻璃时，输入框和顶部控件都从 COUI 源采样，
    // 消息区不再额外录一份 Miuix 模糊层（只给 Android 13 及以下的旧玻璃用）。
    val couiGlassActive = messageCouiBackdrop != null && android.os.Build.VERSION.SDK_INT >= 34 && EtaCouiSupport.shaders
    val glassBackdrop = trackRenderSource("消息区(Miuix)",
        if (couiGlassActive) null else rememberEtaGlassBackdrop(EtaTheme.colors.canvas))
    val hinge = io.github.mangi.eta.ui.layout.tabletopHinge()
    var windowTop by remember { mutableFloatStateOf(0f) }
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxSize().onGloballyPositioned {
        windowTop = it.positionInWindow().y
    }) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val split = hinge?.let { with(density) { (it.top - windowTop).toDp() } }?.takeIf { it > 0.dp && it < maxHeight }
    val lowerPane = if (split != null) (maxHeight - split).coerceAtLeast(0.dp) else 0.dp
    val seam = if (split != null && hinge != null) with(density) { hinge.height().toDp() } else 0.dp
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(
            left = 0.dp,
            top = 0.dp,
            right = 0.dp,
            bottom = 0.dp,
        ),
        bottomBar = {
            Box(Modifier.fillMaxWidth().heightIn(min = lowerPane).padding(top = seam), contentAlignment = Alignment.BottomCenter) {
            androidx.compose.runtime.CompositionLocalProvider(LocalEtaGlassBackdrop provides glassBackdrop,
                io.github.mangi.eta.ui.components.coui.LocalEtaCouiBackdrop provides messageCouiBackdrop) {
            val selected = LocalMessageSelection.current?.selected
            if (selected != null) MessageSelectionBottomBar(visibleMessages, selected, hasMessages)
            else if (LocalChatInlineEditor.current == null) AgentChatBottomBar(
                showFade = hasMessages,
                messageBackdrop = null,
                input = input,
                modelPickerState = modelPickerState,
                isCompacting = isCompacting,
                contextUsage = contextUsage,
                showContextUsage = hasMessages,
                isStreaming = isStreaming,
                reasoningEffort = reasoningEffort,
                availableReasoningEfforts = availableReasoningEfforts,
                pendingImages = pendingImages,
                pendingFileReferences = pendingFileReferences,
                queuedMessages = queuedMessages,
                inputSyncVersion = inputSyncVersion,
                focusInputRequest = focusInputRequest,
                onInputFocusHandled = onInputFocusHandled,
                messageEdit = messageEdit,
                onSubmit = onSubmit,
                onInterruptAndSubmit = onInterruptAndSubmit,
                onSteerQueuedMessage = onSteerQueuedMessage,
                onRecallQueuedMessage = onRecallQueuedMessage,
                onRemoveQueuedMessage = onRemoveQueuedMessage,
                onReasoningEffortChange = onReasoningEffortChange,
                onCompactContext = onCompactContext,
                canCompactContext = canCompactContext,
                onModelSelected = onModelSelected,
                onStop = onStop,
                onAttachImage = onAttachImage,
                onRemoveImage = onRemoveImage,
                onAttachFiles = onAttachFiles,
                onAttachFolder = onAttachFolder,
                onAttachFilePath = onAttachFilePath,
                onRemoveFileReference = onRemoveFileReference,
                onCancelMessageEdit = onCancelMessageEdit,
                placeholderOverride = inputPlaceholderOverride,
                backgroundCompacting = backgroundCompacting,
                browserSession = browserSession,
                browserSnapshot = browserSnapshot,
                isStreamingReplyText = isStreaming && visibleMessages.lastOrNull() is AgentMessageUi,
                isKeyboardVisible = isKeyboardVisible,
                suppressedByCompanionPane = suppressedByCompanionPane,
                onOpenBrowser = onOpenBrowser,
            ) else Spacer(Modifier.height(12.dp).navigationBarsPadding().imePadding())
            }
            }
        },
    ) { innerPadding ->
        val bottomPadding = innerPadding.calculateBottomPadding()
        // 发出第一条消息时问候语与建议淡出上移，消息随后升起，不再硬切。
        Box(Modifier.fillMaxSize().then(if (glassBackdrop != null) Modifier.layerBackdrop(glassBackdrop) else Modifier)
            .then(if (messageCouiBackdrop != null) Modifier.etaBackdrop(messageCouiBackdrop) else Modifier)
            .background(EtaTheme.colors.canvas)) {
        AnimatedVisibility(
            visible = !hasMessages,
            enter = fadeIn(EtaTheme.motion.contentIn()),
            exit = fadeOut(EtaTheme.motion.contentOut()) +
                slideOutVertically(EtaTheme.motion.contentOut()) { -it / 12 },
            label = "emptyChat",
        ) {
            val emptyModifier = Modifier
                .fillMaxSize()
                .padding(top = LocalTopBarInset.current, bottom = bottomPadding)
            if (emptyContent != null) {
                emptyContent(emptyModifier)
            } else {
                EmptyChatState(
                    showSuggestions = showEmptySuggestions,
                    onSuggestionClick = onSuggestionClick,
                    modifier = emptyModifier,
                )
            }
        }
        if (hasMessages) {
            AgentConversationMessages(
                visibleMessages = visibleMessages,
                scrollState = scrollState,
                isStreaming = isStreaming,
                bottomInset = bottomPadding,
                keepBottomAnchored = keepBottomAnchored,
                pinTurnRequest = pinTurnRequest,
                onBottomAnchorChanged = onBottomAnchorChanged,
                onSuggestionClick = onSuggestionClick,
                onRunTraceClick = onRunTraceClick,
                onOpenBrowser = onOpenBrowser,
                onEditMessage = onEditMessage,
                onDeleteMessage = onDeleteMessage,
                onRegenerateMessage = onRegenerateMessage,
                onBranchMessage = onBranchMessage,
                onSelectReplyCandidate = onSelectReplyCandidate,
                messageActionsEnabled = !isStreaming && !isCompacting && !isBranching && messageEdit == null,
                // 电脑会话：桌面在跑时也能从更早已完成的一轮分支（DSH 的 fork 不要求会话空闲）。
                branchActionsEnabled = !isCompacting && !isBranching && messageEdit == null,
                editTargetMessageId = messageEdit?.targetMessageId,
                currentBrowserMessageId = currentBrowserMessageId,
                hasEarlierMessages = hasEarlierMessages,
                messageStartIndex = messageStartIndex,
                historyLoadState = historyLoadState,
                onLoadEarlierMessages = onLoadEarlierMessages,
                onHistoryViewportChanged = onHistoryViewportChanged,
                historyWhileStreaming = historyWhileStreaming,
                onEditGeneratedImage = onAttachImage,
                modifier = Modifier
                    .fillMaxSize(),
            )
        }
        }
    }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun AgentConversationMessages(
    visibleMessages: List<AgentChatMessageUi>,
    scrollState: LazyListState,
    isStreaming: Boolean,
    bottomInset: Dp,
    keepBottomAnchored: Boolean,
    onBottomAnchorChanged: (Boolean) -> Unit,
    pinTurnRequest: Int = 0,
    assistantOverlay: Boolean = false,
    onSuggestionClick: (String) -> Unit = {},
    onRunTraceClick: () -> Unit = {},
    onOpenBrowser: () -> Unit = {},
    onEditMessage: (String) -> Unit = {},
    onDeleteMessage: (String) -> Unit = {},
    onRegenerateMessage: (String) -> Unit = {},
    onBranchMessage: (String) -> Unit = {},
    onSelectReplyCandidate: (String, Int) -> Unit = { _, _ -> },
    onEditGeneratedImage: ((String) -> Unit)? = null,
    messageActionsEnabled: Boolean = false,
    branchActionsEnabled: Boolean = messageActionsEnabled,
    editTargetMessageId: String? = null,
    currentBrowserMessageId: String? = null,
    hasEarlierMessages: Boolean = false,
    messageStartIndex: Int = 0,
    historyLoadState: ConversationHistoryLoadState = ConversationHistoryLoadState.Idle,
    onLoadEarlierMessages: () -> Unit = {},
    onHistoryViewportChanged: (Boolean) -> Unit = {},
    historyWhileStreaming: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val uiMotion = EtaTheme.motion
    val preset = io.github.mangi.eta.ui.app.LocalAppearanceSettings.current.themePreset
    // 19 号方案：手记不再按问题分页、看板不再在顶部挂执行记录——四套主题的对话页都从头到尾连续显示，
    // 主题只换消息样式和间距。
    val pageStart = 0
    val pageMessages = visibleMessages
    val pageStreaming = isStreaming
    val hasEarlierOnPage = hasEarlierMessages
    // 上一版条目只作复用比对，不参与组合观察。
    val previousTimelineEntries = remember { arrayOf(emptyList<AgentTimelineEntry>()) }
    // 电脑会话里子代理结束、定时任务等也会开启新一轮；它们和用户消息一样是轮次分界。
    val turnBoundaryIds = LocalTurnBoundaryIds.current
    val previousCompleted = remember { arrayOf(emptyList<AgentChatMessageUi>()) }
    val completed = remember(pageMessages) {
        io.github.mangi.eta.ui.artifact.ArtifactHistory.completedWindow(pageMessages, previousCompleted[0])
    }
    if (previousCompleted[0] !== completed) SideEffect { previousCompleted[0] = completed }
    val revisions by androidx.compose.runtime.produceState(
        initialValue = emptyMap<String, io.github.mangi.eta.ui.artifact.Revisions>(),
        key1 = completed,
    ) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            io.github.mangi.eta.ui.artifact.ArtifactHistory.groups(completed)
        }
    }
    val rawTimelineEntries = remember(pageMessages) {
        pageMessages.toTimelineEntries(previous = previousTimelineEntries[0])
    }
    SideEffect { previousTimelineEntries[0] = rawTimelineEntries }
    // 09 第二期 2.1：已完成的回合，最终回答之前的思考与步骤收成一行（外观设置可关）。
    // 下面的滚动定位、历史翻页、列表条目都用折叠后的同一个列表，条目 key 保持稳定。
    val foldProcess = io.github.mangi.eta.ui.app.LocalAppearanceSettings.current.foldFinishedProcess && !assistantOverlay
    var expandedTurns by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(emptySet<String>()) }
    val previousFolded = remember { arrayOf(emptyList<AgentTimelineEntry>()) }
    val timelineEntries = remember(rawTimelineEntries, pageStreaming, expandedTurns, foldProcess, turnBoundaryIds) {
        if (!foldProcess) rawTimelineEntries
        else foldFinishedTurns(rawTimelineEntries, latestTurnRunning = pageStreaming, expandedKeys = expandedTurns,
            previous = previousFolded[0], boundaryIds = turnBoundaryIds)
    }
    SideEffect { previousFolded[0] = timelineEntries }
    // 新发出的消息（以及紧随其后的回复开头）从下方升起；首屏和历史消息不动。
    val messageIndex = remember(visibleMessages) { visibleMessages.associateBy { it.id } }
    val seenTimelineKeys = remember { HashSet<Any>() }
    val freshTimelineKeys: Set<Any> = if (seenTimelineKeys.isEmpty()) emptySet()
        // 回复完成时出现的过程摘要行替换的是原地的过程，不算新消息，不升起。
        else timelineEntries.takeLast(2).filterNot { it is AgentTimelineEntry.TurnProcess }
            .map<AgentTimelineEntry, Any> { it.key }.filterNotTo(HashSet()) { it in seenTimelineKeys }
    // Only a new timeline can introduce keys. Composer, viewport and toolbar invalidations reuse it.
    val lastRecordedTimeline = remember { arrayOfNulls<List<AgentTimelineEntry>>(1) }
    if (lastRecordedTimeline[0] !== timelineEntries) SideEffect {
        timelineEntries.forEach { seenTimelineKeys += it.key }
        lastRecordedTimeline[0] = timelineEntries
    }
    val activeWorkProcessKey = if (pageStreaming) {
        (timelineEntries.lastOrNull() as? AgentTimelineEntry.WorkProcess)?.key
    } else {
        null
    }
    // 复制按钮只出现在每轮对话的最终结果上，中间步骤的过渡文本不提供复制入口。
    // 流式进行中当前这一轮尚未收尾，此时的“最后一条正文”只是中间步骤，不标记。
    val finalResultMessageIds = remember(visibleMessages, pageStreaming, turnBoundaryIds) {
        resolveFinalResultMessageIds(visibleMessages, isStreaming = pageStreaming, boundaryIds = turnBoundaryIds)
    }
    // 操作行（复制、重试、更多）只常显在最新一条回复下；更早的回复长按出同样的菜单，
    // 长会话里不再每条都挂一排图标。电脑会话例外：和桌面一样，每一轮完成的回复下都有复制和分支两个小按钮。
    val latestAnswerId = remember(visibleMessages, finalResultMessageIds) {
        visibleMessages.lastOrNull {
            (it is AgentMessageUi && (it.characterEditable || it.id in finalResultMessageIds)) ||
                (it is SystemNoticeMessageUi && it.id in finalResultMessageIds)
        }?.id
    }
    val branchOverride = LocalBranchableMessageIds.current
    val branchMessageIds = branchOverride ?: remember(visibleMessages, pageStreaming) {
        ConversationBranchBoundary.eligibleMessageIds(visibleMessages.branchMessageOutline(), running = pageStreaming)
    }
    // 流式消息的渲染会话按 id 提升到列表层持有：item 滚出视口被 LazyColumn 销毁后，
    // 滑回时复用同一解析会话与打字机进度，避免整段内容重新解析并重放显现动画。
    val streamingMarkdownCache = remember { StreamingMarkdownStateCache() }
    val streamingMarkdownStates = streamingMarkdownCache.states
    val streamingMessageIds = remember(visibleMessages) {
        visibleMessages.mapNotNullTo(mutableSetOf()) { message ->
            when (message) {
                is AgentMessageUi -> message.id.takeIf { message.isStreaming }
                is ThinkingMessageUi -> message.id.takeIf { message.isStreaming }
                else -> null
            }
        }
    }
    LaunchedEffect(streamingMarkdownCache, streamingMessageIds) {
        snapshotFlow { streamingMarkdownCache.unusedMessageIds(streamingMessageIds) }
            .collect { unused ->
                if (unused.isNotEmpty()) streamingMarkdownCache.discardUnused(streamingMessageIds)
            }
    }
    val earlierMessagesItemCount = if (hasEarlierOnPage) 1 else 0
    // 本轮还没有任何助手输出（连接、排队或模型预填充中）时，尾部补一行等待提示，避免整屏空等。
    val pendingReplyMessageId = pendingReplyMessageId(timelineEntries, pageStreaming)
    val pendingReplyItemCount = if (pendingReplyMessageId != null) 1 else 0
    val bottomItemIndex = timelineEntries.size + earlierMessagesItemCount + pendingReplyItemCount
    val isUserDragging by scrollState.interactionSource.collectIsDraggedAsState()
    val isAtBottom by remember(scrollState) {
        derivedStateOf { !scrollState.canScrollForward }
    }
    val isListMeasured by remember(scrollState) {
        derivedStateOf {
            scrollState.layoutInfo.let { it.totalItemsCount > 0 && it.viewportEndOffset > it.viewportStartOffset }
        }
    }
    val densityScale = LocalDensity.current.density
    val coroutineScope = rememberCoroutineScope()

    // 新一轮停在顶部：发送请求到达后，等这条用户消息出现，滚到它；尾部垫一屏高的空白让它
    // 能停在顶部。回复长到超过一屏时撤掉空白（它在屏幕外，撤掉不会跳），之后由用户自己滚动。
    var pinnedKey by remember { mutableStateOf<String?>(null) }
    var handledPinRequest by remember { mutableIntStateOf(pinTurnRequest) }
    val lastUserKey = timelineEntries.lastOrNull { (it as? AgentTimelineEntry.Message)?.message is io.github.mangi.eta.ui.model.UserMessageUi }?.key
    LaunchedEffect(pinTurnRequest, lastUserKey) {
        if (pinTurnRequest == handledPinRequest || lastUserKey == null) return@LaunchedEffect
        handledPinRequest = pinTurnRequest
        pinnedKey = lastUserKey
        onBottomAnchorChanged(false)
        val index = timelineEntries.indexOfFirst { it.key == lastUserKey }
        if (index >= 0) {
            withFrameNanos { }
            scrollState.animateScrollToItem(index + earlierMessagesItemCount, scrollOffset = -(12 * densityScale).toInt())
        }
    }
    LaunchedEffect(pinnedKey) {
        val key = pinnedKey ?: return@LaunchedEffect
        snapshotFlow {
            val info = scrollState.layoutInfo
            val pinned = info.visibleItemsInfo.firstOrNull { it.key == key }
            val lastContent = info.visibleItemsInfo.lastOrNull { it.key != ChatBottomSentinelKey }
            val viewport = info.viewportEndOffset - info.afterContentPadding
            // 回复已经填满一屏（或这条消息已滚出视野），垫高就不再需要。
            pinned == null && info.visibleItemsInfo.none { it.key == key } && info.totalItemsCount > 0 ||
                (pinned != null && lastContent != null && lastContent.offset + lastContent.size > viewport)
        }.first { it }
        pinnedKey = null
    }

    LaunchedEffect(
        isListMeasured,
        isUserDragging,
        isAtBottom,
        keepBottomAnchored,
        pinnedKey,
        historyLoadState,
    ) {
        if (!isListMeasured || pinnedKey != null) return@LaunchedEffect
        val next = resolveKeepBottomAnchored(
            current = keepBottomAnchored,
            isUserDragging = isUserDragging,
            isAtBottom = isAtBottom,
            // 往上加载更早记录期间列表会前插内容，此时不自动重新贴底，避免把读者拽回底部。
            suppressAutoReanchor = historyLoadState == ConversationHistoryLoadState.Loading,
        )
        if (next != keepBottomAnchored) {
            onBottomAnchorChanged(next)
        }
    }

    val tailMessage = pageMessages.lastOrNull() as? AgentMessageUi
    val currentTailMessage by rememberUpdatedState(tailMessage)
    // 显现进度属于尾部条目的高频状态；列表作用域只观察离散化后的布尔值。
    val isTailRendering by remember {
        derivedStateOf {
            currentTailMessage?.let { message ->
                streamingMarkdownStates[message.id]?.let { state ->
                    state.revealedContent != message.content
                }
            } == true
        }
    }
    var isBottomSettling by remember { mutableStateOf(pageStreaming) }

    LaunchedEffect(pageStreaming, isTailRendering, keepBottomAnchored, isUserDragging) {
        if (!keepBottomAnchored || isUserDragging) {
            isBottomSettling = false
        } else if (pageStreaming || isTailRendering) {
            isBottomSettling = true
        } else if (isBottomSettling) {
            // 显现完成后还会切换稳定排版并插入操作行，等其完成测量再收口跟底。
            withFrameNanos { }
            withFrameNanos { }
            snapshotFlow { !scrollState.canScrollForward }.first { it }
            isBottomSettling = false
        }
    }

    val historyPaging = rememberChatHistoryPaging(
        scrollState = scrollState,
        entries = timelineEntries,
        messageStartIndex = messageStartIndex + pageStart,
        messageCount = pageMessages.size,
        hasEarlier = hasEarlierOnPage,
        loadState = historyLoadState,
        enabled = historyPagingEnabled(pageStreaming, historyWhileStreaming, editTargetMessageId != null),
        // 输出中可以往上翻更早的记录（只前插不可变的旧前缀），但不自动释放旧页，免得打断阅读或和尾部写入抢。
        canReleasePages = !pageStreaming && !isTailRendering && !isBottomSettling,
        keepBottomAnchored = keepBottomAnchored,
        onBottomAnchorChanged = onBottomAnchorChanged,
        onLoadEarlier = onLoadEarlierMessages,
        onViewportChanged = onHistoryViewportChanged,
    )

    val shouldFollowBottom by rememberUpdatedState(
        resolveBottomFollowEnabled(
            isStreaming = pageStreaming,
            keepBottomAnchored = keepBottomAnchored,
            isUserDragging = isUserDragging,
            isBottomSettling = isBottomSettling,
        )
    )
    val currentBottomItemIndex by rememberUpdatedState(bottomItemIndex)
    val bottomFollowDecisions = remember(scrollState) {
        Channel<BottomFollowDecision>(Channel.CONFLATED)
    }

    // Timeline rows can be inserted while the answer is streaming. Only jump on initial
    // anchoring. Subsequent appends use the same bounded frame clock, including full blocks.
    LaunchedEffect(
        keepBottomAnchored,
        isUserDragging,
        pageStreaming,
    ) {
        if (shouldRequestInitialBottom(
                isStreaming = pageStreaming,
                keepBottomAnchored = keepBottomAnchored,
                isUserDragging = isUserDragging,
            )
        ) {
            scrollState.requestScrollToItem(bottomItemIndex)
        }
    }

    // 流式输出及渲染收尾期间发布最新的跟底距离。历史消息中的步骤/思考展开同样会改变
    // 列表高度，但那是用户主动查看内容，不能被误判成尾部文字增长。
    LaunchedEffect(scrollState) {
        snapshotFlow {
            val layoutInfo = scrollState.layoutInfo
            val sentinel = layoutInfo.visibleItemsInfo.firstOrNull { item ->
                item.key == ChatBottomSentinelKey
            }
            BottomFollowLayout(
                enabled = shouldFollowBottom,
                bottomItemIndex = currentBottomItemIndex,
                sentinelBottom = sentinel?.let { it.offset + it.size },
                // 输入器高度属于滚动内容的 bottom inset，而不是滚动容器高度。
                // 跟底目标应是 afterContentPadding 之前的正文边界。
                viewportEnd = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding,
                lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index,
            )
        }
            .distinctUntilChanged()
            .collect { layout ->
                val decision = resolveBottomFollowDecision(
                    enabled = layout.enabled,
                    bottomItemIndex = layout.bottomItemIndex,
                    sentinelBottom = layout.sentinelBottom,
                    viewportEnd = layout.viewportEnd,
                    lastVisibleIndex = layout.lastVisibleIndex,
                )
                bottomFollowDecisions.trySend(decision)
            }
    }

    // 一个持续存在的帧时钟从当前屏幕位置追向最新目标。新字符继续到达时只更新目标，
    // 不取消并重启动画，因此速度连续；用户开始拖动后，enabled=false 会立即停止跟随。
    LaunchedEffect(scrollState, bottomFollowDecisions) {
        var remainingDistancePx = 0f
        var requestIndex: Int? = null
        var previousFrameNanos = 0L

        fun accept(decision: BottomFollowDecision) {
            remainingDistancePx = decision.scrollByPx.toFloat()
            requestIndex = decision.requestIndex
        }

        while (currentCoroutineContext().isActive) {
            if (remainingDistancePx <= 0f && requestIndex == null) {
                accept(bottomFollowDecisions.receive())
                previousFrameNanos = 0L
            }
            while (true) {
                val latest = bottomFollowDecisions.tryReceive().getOrNull() ?: break
                accept(latest)
            }

            if (!shouldFollowBottom) {
                remainingDistancePx = 0f
                requestIndex = null
                continue
            }

            if (remainingDistancePx <= 0f && requestIndex == null) continue

            val frameNanos = withFrameNanos { it }
            val elapsedSeconds = if (previousFrameNanos == 0L) {
                1f / 60f
            } else {
                ((frameNanos - previousFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            }
            previousFrameNanos = frameNanos

            while (true) {
                val latest = bottomFollowDecisions.tryReceive().getOrNull() ?: break
                accept(latest)
            }
            if (!shouldFollowBottom) continue
            val distance = if (requestIndex != null) {
                val layout = scrollState.layoutInfo
                val last = layout.visibleItemsInfo.lastOrNull()
                if (last == null || !scrollState.canScrollForward || last.key == ChatBottomSentinelKey) {
                    requestIndex = null
                    continue
                }
                hiddenTailDistance(last.offset, last.size, layout.viewportEndOffset - layout.afterContentPadding, densityScale)
            } else remainingDistancePx
            if (distance <= 0f) continue
            val step = smoothBottomFollowStep(
                distancePx = distance,
                elapsedSeconds = elapsedSeconds,
                density = densityScale,
            )
            var consumedStep = 0f
            try {
                scrollState.scroll {
                    consumedStep = scrollBy(step)
                }
                if (consumedStep <= 0f) requestIndex = null
                remainingDistancePx = if (consumedStep > 0f) {
                    (remainingDistancePx - consumedStep).coerceAtLeast(0f)
                } else {
                    0f
                }
            } catch (cancelled: CancellationException) {
                if (!currentCoroutineContext().isActive) throw cancelled
                requestIndex = null
                remainingDistancePx = 0f
            }
        }
    }

    // 键盘弹出、输入框变高时，列表底部留白（afterContentPadding = 输入器高度）跟着变大，而 LazyColumn
    // 按顶部定位、不会自己上移。生成中有跟底逻辑兜着；空闲的对话（已完成的任务）以前什么都不做，
    // 一弹键盘，贴着输入框的最后几行就被输入框压住。留白变大多少就把列表往上推多少，原来贴着
    // 输入框的内容仍在它上方。留白变小（收键盘）时 LazyColumn 到底会自己回收空白，不用管。
    val currentIsUserDragging by rememberUpdatedState(isUserDragging)
    LaunchedEffect(scrollState) {
        var previous = -1
        snapshotFlow { scrollState.layoutInfo.afterContentPadding }
            .collect { padding ->
                val grow = if (previous < 0) 0 else padding - previous
                previous = padding
                if (grow > 0 && !shouldFollowBottom && !currentIsUserDragging) {
                    scrollState.dispatchRawDelta(grow.toFloat())
                }
            }
    }

    val chrome = LocalEtaChrome.current
    val chromeRange = with(androidx.compose.ui.platform.LocalDensity.current) { 140.dp.toPx() }
    val chromeScroll = remember(chrome, chromeRange) {
        if (chrome == null) Modifier else Modifier.nestedScroll(chrome.connection(chromeRange))
    }
    LaunchedEffect(chrome) { chrome?.reset() }
    // 滚动层保持整屏，输入器作为后绘制浮层；输入器高度进入列表的
    // afterContentPadding，确保跟到底部时最后一行停在输入器上方。
    val find = LocalChatFind.current
    val findId = find?.pending
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(findId, messageStartIndex, historyLoadState, pageStart, timelineEntries, isStreaming, editTargetMessageId) {
        val id = findId ?: return@LaunchedEffect
        onBottomAnchorChanged(false)
        val target = visibleMessages.indexOfFirst { it.id == id }
        if (target < 0 && hasEarlierMessages && !isStreaming && editTargetMessageId == null &&
            historyLoadState != ConversationHistoryLoadState.Failed) {
            if (historyLoadState == ConversationHistoryLoadState.Idle) {
                onHistoryViewportChanged(false)
                onLoadEarlierMessages()
            }
            return@LaunchedEffect
        }
        val index = timelineEntries.indexOfFirst { it is AgentTimelineEntry.Message && it.key == id }
        if (index >= 0) {
            scrollState.scrollToItem(index + earlierMessagesItemCount)
            find.highlight = id
        } else {
            // A completed turn may hide intermediate assistant text under its summary.
            val collapsed = rawTimelineEntries.takeWhile { it.key != id }.lastOrNull {
                it is AgentTimelineEntry.Message && it.message is UserMessageUi
            }?.key
            val group = timelineEntries.indexOfFirst { it.key == collapsed }
            val fold = timelineEntries.getOrNull(group + 1) as? AgentTimelineEntry.TurnProcess
            if (target >= 0 && group >= 0 && fold != null && !fold.expanded) {
                expandedTurns = expandedTurns + fold.key
                return@LaunchedEffect
            }
            EtaToastCenter.show(context, R.string.find_chat_unavailable)
            find.open = true
        }
        find.pending = null
    }
    LaunchedEffect(find?.highlight) {
        if (find?.highlight != null) {
            kotlinx.coroutines.delay(1800)
            find.highlight = null
        }
    }
    Box(modifier.clipToBounds()) {
        val separation = when (preset) {
            io.github.mangi.eta.data.model.AppearanceThemePreset.CELADON -> 18.dp
            io.github.mangi.eta.data.model.AppearanceThemePreset.TIDE -> 8.dp
            io.github.mangi.eta.data.model.AppearanceThemePreset.MULBERRY -> 20.dp
            else -> 12.dp
        }
        LazyColumn(
            state = scrollState,
            verticalArrangement = Arrangement.spacedBy(separation),
            modifier = Modifier
                .align(Alignment.TopCenter).widthIn(max = if (preset == io.github.mangi.eta.data.model.AppearanceThemePreset.MULBERRY) 600.dp else 640.dp).fillMaxSize()
                .scrollEndHaptic()
                .nestedScroll(historyPaging.scrollConnection)
                .then(chromeScroll)
                .overScrollVertical(),
            contentPadding = PaddingValues(
                top = LocalTopBarInset.current + 16.dp,
                bottom = bottomInset + 16.dp,
            ),
            overscrollEffect = null,
        ) {
            if (hasEarlierOnPage) {
                item(key = ChatHistoryBoundaryKey) {
                    AgentHistoryLoadStatus(
                        state = historyLoadState,
                        enabled = historyPagingEnabled(pageStreaming, historyWhileStreaming, editTargetMessageId != null),
                        onRetry = historyPaging.retry,
                    )
                }
            }
            itemsIndexed(
                items = timelineEntries,
                key = { _, entry -> entry.key },
                contentType = { _, entry -> entry.contentType() },
            ) { index, entry ->
                val sent = (entry as? AgentTimelineEntry.Message)?.message is io.github.mangi.eta.ui.model.UserMessageUi
                val fresh = remember(entry.key) { entry.key in freshTimelineKeys }
                val startsTurn = index > 0 && sent
                val padding = if (startsTurn) Modifier.padding(top = 12.dp) else Modifier
                // Historical rows never animate placement or exit. Avoid a lazy animation
                // node and a tween per row recreated at each viewport boundary.
                val arrival = if (!fresh || sent) padding else {
                    val motion = io.github.mangi.eta.ui.theme.EtaTheme.motion
                    padding.animateItem(
                        fadeInSpec = tween(durationMillis = motion.medium, easing = motion.emphasizedDecelerate),
                        placementSpec = null, fadeOutSpec = null,
                    ).etaRiseIn(true)
                }
                val itemModifier = if (find?.highlight == entry.key) {
                    arrival.background(io.github.mangi.eta.ui.theme.EtaTheme.colors.accentSoft)
                } else arrival
                when (entry) {
                    is AgentTimelineEntry.Message -> {
                        val message = entry.message
                        WithAnswerRevisions(if (revisions.isEmpty()) null else revisions[message.id]) {
                            ChatMessageItem(
                                message = message,
                                sentFromComposer = fresh && sent,
                                completionAnswer = if (message is SystemNoticeMessageUi && message.code == SystemNoticeCode.RunPerformance) {
                                    val answerId = remember(message.detail) {
                                        runCatching { org.json.JSONObject(message.detail.orEmpty()).optString("answer_id") }.getOrNull()
                                    }
                                    messageIndex[answerId]
                                } else null,
                                assistantOverlay = assistantOverlay,
                                retainedStreamingState = (message as? AgentMessageUi)
                                    ?.takeIf { it.isStreaming || streamingMarkdownStates.containsKey(it.id) }
                                    ?.let { agentMessage ->
                                        streamingMarkdownCache.getOrCreate(agentMessage.id)
                                    },
                                onSuggestionClick = onSuggestionClick,
                                onRunTraceClick = onRunTraceClick,
                                onOpenBrowser = onOpenBrowser,
                                showBrowserShortcut = message is ToolActivityMessageUi &&
                                    message.toolName == "browser_use" &&
                                    message.id == currentBrowserMessageId,
                                showCopyAction = message !is AgentMessageUi || message.id == latestAnswerId,
                                // 停止 / 报错提示只有最新一轮的那条给「重试」，更早的只留复制，和回答一致。
                                showMessageActions = (if (message is SystemNoticeMessageUi) message.id == latestAnswerId
                                    else message.id in finalResultMessageIds) ||
                                    (message is AgentMessageUi && message.characterEditable) ||
                                    (branchOverride != null && message.id in branchOverride),
                                messageActionsEnabled = messageActionsEnabled,
                                showBranchAction = !assistantOverlay && message.id in branchMessageIds,
                                // 电脑会话和桌面一样：每一轮完成的回复下都有分支按钮，不只最后一条。
                                showBranchButton = !assistantOverlay && branchOverride != null && message.id in branchOverride,
                                branchEnabled = if (branchOverride != null) branchActionsEnabled else messageActionsEnabled,
                                onBranchMessage = onBranchMessage,
                                isEditing = message.id == editTargetMessageId,
                                onEditMessage = onEditMessage,
                                onDeleteMessage = onDeleteMessage,
                                onRegenerateMessage = onRegenerateMessage,
                                onSelectReplyCandidate = onSelectReplyCandidate,
                                onEditGeneratedImage = if (!assistantOverlay) onEditGeneratedImage else null,
                                modifier = itemModifier,
                            )
                        }
                    }

                    is AgentTimelineEntry.TurnProcess -> TurnProcessRow(
                        summary = entry.summary,
                        expanded = entry.expanded,
                        onClick = { expandedTurns = if (entry.expanded) expandedTurns - entry.key else expandedTurns + entry.key },
                        modifier = itemModifier,
                    )

                    is AgentTimelineEntry.WorkProcess -> {
                        entry.messages.forEach { message ->
                            if (message is ThinkingMessageUi && message.isStreaming) {
                                streamingMarkdownCache.getOrCreate(message.id)
                            }
                        }
                        AgentWorkProcess(
                            id = entry.key,
                            active = entry.key == activeWorkProcessKey,
                            messages = entry.messages,
                            assistantOverlay = assistantOverlay,
                            onOpenBrowser = onOpenBrowser,
                            currentBrowserMessageId = currentBrowserMessageId,
                            retainedStreamingStates = streamingMarkdownStates,
                            modifier = itemModifier,
                        )
                    }
                }
            }
            if (pendingReplyMessageId != null) {
                item(key = ChatPendingReplyKey, contentType = ChatPendingReplyKey) {
                    PendingReplyIndicator(
                        pendingMessageId = pendingReplyMessageId,
                        assistantOverlay = assistantOverlay,
                        modifier = Modifier.animateItem(
                            fadeInSpec = tween(
                                durationMillis = io.github.mangi.eta.ui.theme.EtaTheme.motion.medium,
                                easing = io.github.mangi.eta.ui.theme.EtaTheme.motion.emphasizedDecelerate,
                            ),
                            placementSpec = null,
                            // 首个助手输出到达时立即让位，不和新出现的正文叠在一起。
                            fadeOutSpec = null,
                        ),
                    )
                }
            }
            item(key = ChatBottomSentinelKey) {
                // 新一轮停在顶部时，哨兵临时垫高一屏，让那条消息能滚到顶部。
                val pinSpace = if (pinnedKey != null) with(LocalDensity.current) {
                    (scrollState.layoutInfo.viewportSize.height).toDp()
                } else 0.dp
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp + pinSpace),
                )
            }
        }

        var unread by remember(scrollState) { mutableStateOf(false) }
        LaunchedEffect(isAtBottom, keepBottomAnchored, pageStreaming) {
            if (isAtBottom || keepBottomAnchored) unread = false
            else if (pageStreaming) unread = true
        }
        val farFromBottom by remember(scrollState) { derivedStateOf {
            val info = scrollState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            if (last == null) false else {
                val viewport = info.viewportEndOffset - info.viewportStartOffset
                val average = info.visibleItemsInfo.map { it.size }.average().coerceAtLeast(1.0)
                val remaining = (info.totalItemsCount - last.index - 1) * average + last.offset + last.size - info.viewportEndOffset
                remaining > viewport
            }
        } }
        val etaAccent = EtaTheme.colors.accent
        AnimatedVisibility(
            visible = !keepBottomAnchored && !isAtBottom && farFromBottom,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = bottomInset + 12.dp),
            // 回到底部按钮：淡入并带一点回弹地从 0.8 倍弹出。
            enter = fadeIn(uiMotion.inkIn()) + scaleIn(uiMotion.pop(), initialScale = 0.8f),
            exit = fadeOut(uiMotion.contentOut()) + scaleOut(uiMotion.contentOut(), targetScale = 0.86f),
        ) {
            IconButton(
                modifier = Modifier.etaGlass(CircleShape, elevation = EtaElevation.E2, useLocalBackdrop = false).drawWithContent {
                    drawContent()
                    if (unread) drawCircle(etaAccent, 3.dp.toPx(), androidx.compose.ui.geometry.Offset(size.width - 3.dp.toPx(), 3.dp.toPx()))
                },
                onClick = {
                    onBottomAnchorChanged(true)
                    coroutineScope.launch {
                        scrollState.animateScrollToItem(bottomItemIndex)
                    }
                },
                backgroundColor = Color.Transparent,
                minWidth = 44.dp,
                minHeight = 44.dp,
            ) {
                Icon(
                    imageVector = EtaSymbols.ArrowDownward,
                    contentDescription = stringResource(R.string.ui_back_to_bottom_32282e),
                    modifier = Modifier.size(20.dp),
                    tint = EtaTheme.colors.textPrimary,
                )
            }
        }
    }
}

private data class BottomFollowLayout(
    val enabled: Boolean,
    val bottomItemIndex: Int,
    val sentinelBottom: Int?,
    val viewportEnd: Int,
    val lastVisibleIndex: Int?,
)

internal data class BottomFollowDecision(
    val scrollByPx: Int = 0,
    val requestIndex: Int? = null,
)

internal fun resolveBottomFollowDecision(
    enabled: Boolean,
    bottomItemIndex: Int,
    sentinelBottom: Int?,
    viewportEnd: Int,
    lastVisibleIndex: Int?,
): BottomFollowDecision {
    if (!enabled) return BottomFollowDecision()
    val overflow = sentinelBottom?.minus(viewportEnd)
    return when {
        overflow != null && overflow > 0 -> BottomFollowDecision(scrollByPx = overflow)
        sentinelBottom == null &&
            lastVisibleIndex != null &&
            lastVisibleIndex < bottomItemIndex -> BottomFollowDecision(requestIndex = bottomItemIndex)
        else -> BottomFollowDecision()
    }
}

internal fun hiddenTailDistance(offset: Int, size: Int, viewportEnd: Int, density: Float): Float =
    maxOf(8f * density, offset.toFloat() + size - viewportEnd)

internal fun smoothBottomFollowStep(
    distancePx: Float,
    elapsedSeconds: Float,
    density: Float,
): Float {
    if (distancePx <= 0f || elapsedSeconds <= 0f) return 0f
    if (distancePx <= BOTTOM_FOLLOW_SNAP_DISTANCE_PX) return distancePx

    val frameSeconds = elapsedSeconds.coerceAtMost(BOTTOM_FOLLOW_MAX_FRAME_SECONDS)
    val easedStep = distancePx * (1f - exp(-frameSeconds / BOTTOM_FOLLOW_RESPONSE_SECONDS))
    val speedLimitedStep = BOTTOM_FOLLOW_MAX_SPEED_DP_PER_SECOND * density * frameSeconds
    return min(distancePx, min(easedStep.coerceAtLeast(BOTTOM_FOLLOW_MIN_STEP_PX), speedLimitedStep))
}

internal sealed interface AgentTimelineEntry {
    val key: String

    data class Message(
        val message: AgentChatMessageUi,
    ) : AgentTimelineEntry {
        override val key: String = message.id
    }

    data class WorkProcess(
        override val key: String,
        val messages: List<AgentChatMessageUi>,
    ) : AgentTimelineEntry

    /** 已完成一轮的过程摘要行（[foldFinishedTurns]）。 */
    data class TurnProcess(
        override val key: String,
        val summary: TurnProcessSummary,
        val expanded: Boolean,
    ) : AgentTimelineEntry
}

/**
 * 投影层只替换真正变化的消息实例；工作过程分组若成员实例全部未变，就复用上一版条目，
 * 让已结束的分组在正文流式刷新时保持参数同一性并跳过重组。
 */
internal fun List<AgentChatMessageUi>.toTimelineEntries(
    previous: List<AgentTimelineEntry> = emptyList(),
): List<AgentTimelineEntry> = buildList {
    val previousWorkByMessageId = previous.asSequence()
        .filterIsInstance<AgentTimelineEntry.WorkProcess>()
        .flatMap { entry -> entry.messages.asSequence().map { it.id to entry } }
        .toMap()
    val workMessages = mutableListOf<AgentChatMessageUi>()

    fun flushWorkProcess() {
        if (workMessages.isEmpty()) return
        // 历史页可能从同一工作过程的中间开始；前插补齐后保留已显示分组的身份和滚动锚点。
        val messageIds = workMessages.mapTo(HashSet()) { it.id }
        val previousEntry = workMessages.firstNotNullOfOrNull { previousWorkByMessageId[it.id] }
            ?.takeIf { entry -> entry.messages.all { it.id in messageIds } }
        val key = previousEntry?.key ?: "work-${workMessages.first().id}"
        val reusable = previousEntry?.takeIf { entry ->
            entry.messages.size == workMessages.size &&
                entry.messages.indices.all { index -> entry.messages[index] === workMessages[index] }
        }
        add(reusable ?: AgentTimelineEntry.WorkProcess(key = key, messages = workMessages.toList()))
        workMessages.clear()
    }

    this@toTimelineEntries.forEach { message ->
        if (message is ThinkingMessageUi && !message.isVisible) {
            return@forEach
        }
        if (message.isWorkProcessMessage()) {
            workMessages += message
        } else {
            flushWorkProcess()
            add(AgentTimelineEntry.Message(message))
        }
    }
    flushWorkProcess()
}

private fun AgentTimelineEntry.contentType(): Any = when (this) {
    is AgentTimelineEntry.WorkProcess -> AgentTimelineEntry.WorkProcess::class
    is AgentTimelineEntry.TurnProcess -> AgentTimelineEntry.TurnProcess::class
    is AgentTimelineEntry.Message -> message::class
}

private fun AgentChatMessageUi.isWorkProcessMessage(): Boolean =
    this is ThinkingMessageUi ||
        this is ToolSummaryMessageUi ||
        (this is ToolActivityMessageUi && toolName != ImageGenToolCatalog.TOOL_NAME)

/**
 * 一轮对话（两条用户消息之间）里最后一条终态结果——Agent 正文，或停止、报错、空结果、中断这类系统提示——
 * 视为最终结果，其余为中间步骤。停止 / 报错的那一轮因此也有操作行，可以直接「重试」（上游 54378acd）。
 * 流式传输期间当前轮次尚未结束，最后一轮不标记，等传输结束后操作行才出现；
 * 之前已结束轮次的最终结果不受影响。
 */
internal fun resolveFinalResultMessageIds(
    messages: List<AgentChatMessageUi>,
    isStreaming: Boolean = false,
    boundaryIds: Set<String> = emptySet(),
): Set<String> {
    val ids = LinkedHashSet<String>()
    var lastResultMessageId: String? = null
    messages.forEach { message ->
        when {
            message is UserMessageUi || message.id in boundaryIds -> {
                lastResultMessageId?.let(ids::add)
                lastResultMessageId = null
            }
            message is AgentMessageUi -> lastResultMessageId = message.id
            message is SystemNoticeMessageUi && message.isTurnTerminalNotice() -> lastResultMessageId = message.id
            else -> Unit
        }
    }
    if (!isStreaming) {
        lastResultMessageId?.let(ids::add)
    }
    return ids
}

/** 压缩、执行统计、通用小胶囊不是这一轮的结果；角色扮演「改写失败」只针对那条回复，不抢整轮的操作行。 */
internal fun SystemNoticeMessageUi.isTurnTerminalNotice(): Boolean =
    code !in NON_RESULT_NOTICE_CODES && !id.startsWith("rewrite-result-")

private val NON_RESULT_NOTICE_CODES = setOf(
    SystemNoticeCode.ContextCompaction,
    SystemNoticeCode.RunPerformance,
    SystemNoticeCode.Marker,
)

/** 多选时替换输入框：玻璃栏放在输入框的位置，同一个采样源、同样的底部留白。 */
@Composable
private fun MessageSelectionBottomBar(messages: List<AgentChatMessageUi>, selected: Set<String>, showFade: Boolean) {
    val selection = LocalMessageSelection.current ?: return
    val context = androidx.compose.ui.platform.LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val requestDelete = LocalMessageDelete.current
    val userName = stringResource(R.string.message_selection_user)
    val assistantName = LocalRoleplayChat.current?.characterName ?: stringResource(R.string.app_name)
    val copied = androidx.compose.ui.res.pluralStringResource(R.plurals.message_selection_copied, selected.size, selected.size)
    val shareTitle = stringResource(R.string.message_selection_share)
    fun text() = selectionPlainText(messages, selected, userName, assistantName)
    var imagePreview by remember(selected) {
        mutableStateOf<List<io.github.mangi.eta.ui.export.ConversationLongImage.Block>?>(null)
    }
    val changed = stringResource(R.string.chat_long_image_selection_changed)
    imagePreview?.let { blocks ->
        io.github.mangi.eta.ui.export.LongImagePreviewSheet(blocks, userName, assistantName) { imagePreview = null }
    }
    ChatComposerSurface(showFade = showFade) {
        EtaButton(
            text = stringResource(R.string.chat_long_image_preview),
            onClick = {
                val blocks = io.github.mangi.eta.ui.export.ConversationLongImage.project(messages, selected)
                if (blocks.isEmpty() || blocks.size != selected.size ||
                    messages.count { it.id in selected } != selected.size) EtaToastCenter.show(context, changed)
                else imagePreview = blocks
            },
            enabled = selected.isNotEmpty(), kind = EtaButtonKind.Ghost,
            modifier = Modifier.fillMaxWidth(),
        )
        MessageSelectionBar(selected.size,
            onCopy = {
                clipboard.setText(androidx.compose.ui.text.AnnotatedString(text()))
                EtaToastCenter.show(context, copied)
                selection.clear()
            },
            onShare = {
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(android.content.Intent.EXTRA_TEXT, text())
                runCatching { context.startActivity(android.content.Intent.createChooser(send, shareTitle)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                selection.clear()
            },
            onDelete = requestDelete?.let { request -> { request(selected) } },
            onCancel = selection::clear,
            modifier = Modifier.padding(horizontal = 12.dp).padding(top = 8.dp, bottom = 12.dp).navigationBarsPadding(),
        )
    }
}

@Composable
private fun AgentChatBottomBar(
    showFade: Boolean,
    messageBackdrop: LayerBackdrop?,
    input: String,
    modelPickerState: AgentModelPickerUiState,
    isCompacting: Boolean,
    contextUsage: AgentContextUsageUi,
    showContextUsage: Boolean,
    isStreaming: Boolean,
    reasoningEffort: ReasoningEffort,
    availableReasoningEfforts: List<ReasoningEffort>,
    pendingImages: List<PendingImageUi>,
    pendingFileReferences: List<PendingFileReferenceUi>,
    queuedMessages: List<QueuedMessageUi>,
    inputSyncVersion: Int,
    focusInputRequest: String?,
    onInputFocusHandled: () -> Unit,
    messageEdit: MessageEditUiState?,
    onSubmit: (String) -> Unit,
    onInterruptAndSubmit: (String) -> Unit,
    onSteerQueuedMessage: (String) -> Unit,
    onRecallQueuedMessage: (String, String) -> Unit,
    onRemoveQueuedMessage: (String) -> Unit,
    onReasoningEffortChange: (ReasoningEffort) -> Unit,
    onCompactContext: () -> Unit,
    canCompactContext: Boolean,
    onModelSelected: (String) -> Unit,
    onStop: () -> Unit,
    onAttachImage: (String) -> Unit,
    onRemoveImage: (String) -> Unit,
    onAttachFiles: (List<String>) -> Unit,
    onAttachFolder: (String) -> Unit,
    onAttachFilePath: (String) -> Unit,
    onRemoveFileReference: (String) -> Unit,
    onCancelMessageEdit: () -> Unit,
    backgroundCompacting: Boolean = false,
    placeholderOverride: String? = null,
    browserSession: AgentBrowserSession? = null,
    browserSnapshot: BrowserSessionSnapshot = BrowserSessionSnapshot(),
    isStreamingReplyText: Boolean = false,
    isKeyboardVisible: Boolean = false,
    suppressedByCompanionPane: Boolean = false,
    onOpenBrowser: () -> Unit = {},
) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    if (browserSession != null) {
        // 浏览舞台悬浮在输入胶囊上方，和输入框同宽；本轮没用浏览器时完全不占位。
        ChatBrowserDockStage(
            session = browserSession,
            snapshot = browserSnapshot,
            isStreaming = isStreaming,
            isStreamingReplyText = isStreamingReplyText,
            isKeyboardVisible = isKeyboardVisible,
            hasInputDeckConflict = queuedMessages.isNotEmpty() ||
                pendingImages.isNotEmpty() ||
                pendingFileReferences.isNotEmpty() ||
                messageEdit != null,
            suppressedByCompanionPane = suppressedByCompanionPane,
            glassBackdrop = LocalEtaGlassBackdrop.current,
            onOpenFullBrowser = onOpenBrowser,
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
        )
    }
    ChatComposerSurface(showFade = showFade) {
        AgentChatInputBar(
            input = input,
            modelPickerState = modelPickerState,
            isCompacting = isCompacting,
            contextUsage = contextUsage,
            showContextUsage = showContextUsage,
            isStreaming = isStreaming,
            reasoningEffort = reasoningEffort,
            availableReasoningEfforts = availableReasoningEfforts,
            pendingImages = pendingImages,
            pendingFileReferences = pendingFileReferences,
            queuedMessages = queuedMessages,
            inputSyncVersion = inputSyncVersion,
            focusInputRequest = focusInputRequest,
            onInputFocusHandled = onInputFocusHandled,
            isEditingMessage = messageEdit != null,
            editHasLaterTurns = messageEdit?.hasLaterTurns == true,
            preserveFollowingMessages = messageEdit?.preserveFollowingMessages == true,
            onSubmit = onSubmit,
            onInterruptAndSubmit = onInterruptAndSubmit,
            onSteerQueuedMessage = onSteerQueuedMessage,
            onRecallQueuedMessage = onRecallQueuedMessage,
            onRemoveQueuedMessage = onRemoveQueuedMessage,
            onReasoningEffortChange = onReasoningEffortChange,
            onCompactContext = onCompactContext,
            canCompactContext = canCompactContext,
            onModelSelected = onModelSelected,
            onStop = onStop,
            onAttachImage = onAttachImage,
            onRemoveImage = onRemoveImage,
            onAttachFiles = onAttachFiles,
            onAttachFolder = onAttachFolder,
            onAttachFilePath = onAttachFilePath,
            onRemoveFileReference = onRemoveFileReference,
            onCancelMessageEdit = onCancelMessageEdit,
            placeholderOverride = placeholderOverride,
            modifier = Modifier.fillMaxWidth(),
            backgroundCompacting = backgroundCompacting,
        )
    }
    }
}

/** 窗口宽度达到这个值时，浏览器以右侧伴随栏出现（与上游宽屏停靠阈值一致）。 */
internal val BrowserCompanionMinWindowWidth = 840.dp

/** 聊天区（不含左侧常驻会话栏）够宽时才放伴随浏览器。 */
internal fun isBrowserCompanionSupported(chatAreaWidth: Dp): Boolean = chatAreaWidth >= BrowserCompanionMinWindowWidth

/** 伴随栏取聊天区的 44%，限制在 380–540dp，聊天至少留 460dp。 */
internal fun browserCompanionPaneWidth(chatAreaWidth: Dp): Dp = (chatAreaWidth * 0.44f).coerceIn(380.dp, 540.dp)

private const val BOTTOM_FOLLOW_RESPONSE_SECONDS = 0.085f
private const val BOTTOM_FOLLOW_MAX_FRAME_SECONDS = 0.05f
private const val BOTTOM_FOLLOW_MAX_SPEED_DP_PER_SECOND = 720f
private const val BOTTOM_FOLLOW_MIN_STEP_PX = 0.5f
private const val BOTTOM_FOLLOW_SNAP_DISTANCE_PX = 0.75f

internal fun resolveKeepBottomAnchored(
    current: Boolean,
    isUserDragging: Boolean,
    isAtBottom: Boolean,
    suppressAutoReanchor: Boolean = false,
): Boolean = when {
    isUserDragging -> isAtBottom
    suppressAutoReanchor -> current
    isAtBottom -> true
    else -> current
}

internal fun resolveBottomFollowEnabled(
    isStreaming: Boolean,
    keepBottomAnchored: Boolean,
    isUserDragging: Boolean,
    isBottomSettling: Boolean = false,
): Boolean = (isStreaming || isBottomSettling) && keepBottomAnchored && !isUserDragging

internal fun shouldRequestInitialBottom(
    isStreaming: Boolean,
    keepBottomAnchored: Boolean,
    isUserDragging: Boolean,
): Boolean = isStreaming && keepBottomAnchored && !isUserDragging

@Composable
private fun EmptyChatState(showSuggestions: Boolean, onSuggestionClick: (String) -> Unit, modifier: Modifier = Modifier,
    onContentBottom: (Float) -> Unit = {}) {
    HomeEmptyState(showSuggestions, onSuggestionClick, modifier, onContentBottom)
}

/**
 * 往上翻时能不能取更早的记录：编辑消息时不取。输出中能不能取由调用方决定：
 * 手机对话（上游 72a08c84 起只前插不可变旧前缀，不碰流式尾部）和电脑会话都允许。
 */
internal fun historyPagingEnabled(isStreaming: Boolean, whileStreaming: Boolean, editing: Boolean): Boolean =
    (!isStreaming || whileStreaming) && !editing


@Composable
private inline fun WithAnswerRevisions(
    revisions: io.github.mangi.eta.ui.artifact.Revisions?,
    crossinline content: @Composable () -> Unit,
) {
    if (revisions == null) content()
    else CompositionLocalProvider(io.github.mangi.eta.ui.artifact.LocalRevisions provides revisions) { content() }
}
