package io.github.mangi.eta.ui.components

import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.AnnotatedString
import io.github.mangi.eta.ui.components.coui.LocalChatCouiSource
import io.github.mangi.eta.ui.components.coui.LocalEtaCouiBackdrop
import io.github.mangi.eta.ui.export.ConversationLongImage
import io.github.mangi.eta.ui.export.LongImagePreviewSheet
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
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import io.github.mangi.eta.ui.theme.EtaTheme
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.browser.BrowserSessionSnapshot
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.ui.app.AgentConversationRevisionReducer
import io.github.mangi.eta.ui.app.LocalBlurEnabled
import io.github.mangi.eta.ui.model.ConversationHistoryLoadState
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.AgentContextUsageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.AgentModelPickerUiState
import io.github.mangi.eta.ui.model.LiveTurnUsageUi
import io.github.mangi.eta.ui.model.MessageEditUiState
import io.github.mangi.eta.ui.model.PendingFileReferenceUi
import io.github.mangi.eta.ui.model.PendingImageUi
import io.github.mangi.eta.ui.model.QueuedMessageUi
import io.github.mangi.eta.ui.model.SessionStatsPrefixState
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.model.latestContextUsage
import io.github.mangi.eta.ui.voice.SpeechAutoReadAloud
import io.github.mangi.eta.ui.voice.SpeechPlaybackHost
import kotlin.math.min
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop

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
    val windowWidthDp = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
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
    DisposableEffect(selection) { onDispose { selection.clear() } }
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
    val inlineEditor = messageEdit?.takeIf { edit -> messages.any { it.id == edit.targetMessageId && it is UserMessageUi } }
        ?.let { ChatInlineEditor(it.targetMessageId, input, it.preserveFollowingMessages, { text -> keepBottomAnchored = true; onSubmit(text) }, onCancelMessageEdit) }
    val latestAnswerId = remember(messages) { messages.lastOrNull { it is AgentMessageUi }?.id }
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
    val sharedSource = LocalChatCouiSource.current
    val ownSource = trackRenderSource("消息区(COUI)", if (sharedSource == null && LocalBlurEnabled.current)
        rememberEtaBackdrop(diagnosticName = "chat-messages") else null)
    val messageCouiBackdrop = sharedSource ?: ownSource
    // 07 第四期·采样源精简：Android 14+ 走 COUI 液态玻璃时，输入框和顶部控件都从 COUI 源采样，
    // 消息区不再额外录一份 Miuix 模糊层（只给 Android 13 及以下的旧玻璃用）。
    val couiGlassActive = messageCouiBackdrop != null && Build.VERSION.SDK_INT >= 34 && EtaCouiSupport.shaders
    val glassBackdrop = trackRenderSource("消息区(Miuix)",
        if (couiGlassActive) null else rememberEtaGlassBackdrop(EtaTheme.colors.canvas))
    val hinge = io.github.mangi.eta.ui.layout.tabletopHinge()
    var windowTop by remember { mutableFloatStateOf(0f) }
    BoxWithConstraints(modifier.fillMaxSize().onGloballyPositioned {
        windowTop = it.positionInWindow().y
    }) {
    val density = LocalDensity.current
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
            CompositionLocalProvider(LocalEtaGlassBackdrop provides glassBackdrop,
                LocalEtaCouiBackdrop provides messageCouiBackdrop) {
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

/** 多选时替换输入框：玻璃栏放在输入框的位置，同一个采样源、同样的底部留白。 */
@Composable
private fun MessageSelectionBottomBar(messages: List<AgentChatMessageUi>, selected: Set<String>, showFade: Boolean) {
    val selection = LocalMessageSelection.current ?: return
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val requestDelete = LocalMessageDelete.current
    val userName = stringResource(R.string.message_selection_user)
    val assistantName = LocalRoleplayChat.current?.characterName ?: stringResource(R.string.app_name)
    val copied = androidx.compose.ui.res.pluralStringResource(R.plurals.message_selection_copied, selected.size, selected.size)
    val shareTitle = stringResource(R.string.message_selection_share)
    fun text() = selectionPlainText(messages, selected, userName, assistantName)
    var imagePreview by remember(selected) {
        mutableStateOf<List<ConversationLongImage.Block>?>(null)
    }
    val changed = stringResource(R.string.chat_long_image_selection_changed)
    imagePreview?.let { blocks ->
        LongImagePreviewSheet(blocks, userName, assistantName) { imagePreview = null }
    }
    ChatComposerSurface(showFade = showFade) {
        EtaButton(
            text = stringResource(R.string.chat_long_image_preview),
            onClick = {
                val blocks = ConversationLongImage.project(messages, selected)
                if (blocks.isEmpty() || blocks.size != selected.size ||
                    messages.count { it.id in selected } != selected.size) EtaToastCenter.show(context, changed)
                else imagePreview = blocks
            },
            enabled = selected.isNotEmpty(), kind = EtaButtonKind.Ghost,
            modifier = Modifier.fillMaxWidth(),
        )
        MessageSelectionBar(selected.size,
            onCopy = {
                clipboard.setText(AnnotatedString(text()))
                EtaToastCenter.show(context, copied)
                selection.clear()
            },
            onShare = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, text())
                runCatching { context.startActivity(Intent.createChooser(send, shareTitle)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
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

@Composable
private fun EmptyChatState(showSuggestions: Boolean, onSuggestionClick: (String) -> Unit, modifier: Modifier = Modifier,
    onContentBottom: (Float) -> Unit = {}) {
    HomeEmptyState(showSuggestions, onSuggestionClick, modifier, onContentBottom)
}
