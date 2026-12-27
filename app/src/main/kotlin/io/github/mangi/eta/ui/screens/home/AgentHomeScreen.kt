package io.github.mangi.eta.ui.screens.home

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.LaunchedEffect
import io.github.mangi.eta.ui.components.LocalCompactionHistorySummaries
import io.github.mangi.eta.ui.components.LocalRegenerateWithModel
import io.github.mangi.eta.ui.components.RegenerateWithModelSupport
import io.github.mangi.eta.ui.theme.EtaTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import io.github.mangi.eta.ui.components.ChatHomeShortcuts
import io.github.mangi.eta.ui.components.LocalChatHomeShortcuts
import io.github.mangi.eta.ui.components.AgentChatBody
import io.github.mangi.eta.ui.components.AgentConversationLoadState
import io.github.mangi.eta.ui.components.LocalRoleplayChat
import io.github.mangi.eta.ui.components.LocalAgentBrowserSession
import io.github.mangi.eta.agent.browser.BrowserSessionRegistry
import io.github.mangi.eta.ui.components.chatConversationCompositionKey
import io.github.mangi.eta.ui.model.AgentChatHomeUiState
import io.github.mangi.eta.ui.model.ConversationHistoryLoadState
import io.github.mangi.eta.ui.model.AgentHomeAction
import io.github.mangi.eta.ui.model.AgentModelPickerUiState
import io.github.mangi.eta.ui.model.roleplayChatUi

/**
 * AgentChatHome：首屏为聊天主舞台。
 *
 * 顶部入口统一由 [io.github.mangi.eta.ui.app.AgentAppShell] 提供，
 * 本 Screen 只负责消息流、Run trace、工具摘要和底部输入框。
 */
@Composable
internal fun AgentHomeScreen(
    state: AgentChatHomeUiState,
    modelPickerState: AgentModelPickerUiState,
    conversationKey: String?,
    onAction: (AgentHomeAction) -> Unit,
    homeShortcuts: ChatHomeShortcuts = ChatHomeShortcuts(),
    isLoadingConversation: Boolean = false,
    conversationLoadFailed: Boolean = false,
    historyLoadState: ConversationHistoryLoadState = ConversationHistoryLoadState.Idle,
    isDrawerOpen: Boolean = false,
    focusInputRequest: String? = null,
    onInputFocusHandled: () -> Unit = {},
    isBranching: Boolean = false,
    /** 28.13：项目里新开的空白对话，用项目空白页代替默认空白页。 */
    emptyContent: (@Composable (Modifier) -> Unit)? = null,
    inputPlaceholderOverride: String? = null,
    modifier: Modifier = Modifier,
    newDraftGeneration: Int = 0,
) {
    // Keep a bounded set of lightweight viewport/composer states; task execution stays in Runtime.
    val savedConversations = rememberSaveableStateHolder()
    var recentKeys by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val savedKey = if (conversationKey == null && newDraftGeneration != 0) "new-draft/$newDraftGeneration"
        else chatConversationCompositionKey(conversationKey)
    SideEffect {
        val updated = (recentKeys - savedKey) + savedKey
        if (updated != recentKeys) {
            updated.dropLast(8).forEach(savedConversations::removeState)
            recentKeys = updated.takeLast(8)
        }
    }
    // 20 号方案 T3：同一个对话页里换了对话（「+」开新对话、换到别的对话）时新内容淡入，有「换了一个」的提示。
    // 草稿第一次发出去变成正式对话是同一段内容，不算换。
    val lastKey = remember { arrayOfNulls<String>(1) }
    val fadeIn = remember(savedKey) {
        val previous = lastKey[0]
        previous != null && previous != savedKey && !(isDraftCompositionKey(previous) && !isDraftCompositionKey(savedKey))
    }
    SideEffect { lastKey[0] = savedKey }
    val motion = EtaTheme.motion
    val contentAlpha = remember(savedKey) { Animatable(if (fadeIn) 0f else 1f) }
    LaunchedEffect(contentAlpha) {
        if (contentAlpha.value < 1f) contentAlpha.animateTo(1f, motion.inkIn())
    }
    savedConversations.SaveableStateProvider(savedKey) {
        key(savedKey) {
            if (!state.isConversationLoaded) {
                AgentConversationLoadState(
                    isLoading = isLoadingConversation,
                    failed = conversationLoadFailed,
                    onRetry = { onAction(AgentHomeAction.RetryConversationLoad) },
                    modifier = modifier,
                )
            } else {
                val browser = remember(conversationKey) {
                    BrowserSessionRegistry.get(conversationKey ?: BrowserSessionRegistry.MANUAL_SESSION_KEY)
                }
                // 老对话的压缩提示没存摘要正文，从 history 里按归档号反查（28.2）。
                val compactionSummaries = remember(state.history) {
                    io.github.mangi.eta.ui.components.extractCompactionHistoryIndex(state.history)
                }
                CompositionLocalProvider(
                    LocalChatHomeShortcuts provides homeShortcuts,
                    LocalRoleplayChat provides state.roleplayChatUi(),
                    LocalAgentBrowserSession provides browser,
                    LocalCompactionHistorySummaries provides compactionSummaries,
                    LocalRegenerateWithModel provides remember(modelPickerState, onAction) {
                        RegenerateWithModelSupport(modelPickerState) { id, modelId ->
                            onAction(AgentHomeAction.RegenerateWithModel(id, modelId))
                        }
                    },
                ) {
                    AgentChatBody(
                        messages = state.messages,
                        modelPickerState = modelPickerState,
                        isCompacting = state.isCompacting,
                        backgroundCompacting = state.backgroundCompacting,
                        isBranching = isBranching,
                        input = state.input,
                        isStreaming = state.isStreaming,
                        reasoningEffort = state.reasoningEffort,
                        availableReasoningEfforts = state.availableReasoningEfforts,
                        pendingImages = state.pendingImages,
                        pendingFileReferences = state.pendingFileReferences,
                        queuedMessages = state.queuedMessages,
                        inputSyncVersion = state.inputSyncVersion,
                        focusInputRequest = focusInputRequest,
                        onInputFocusHandled = onInputFocusHandled,
                        messageEdit = state.messageEdit,
                        onReasoningEffortChange = { onAction(AgentHomeAction.ReasoningEffortChanged(it)) },
                        onCompactContext = { onAction(AgentHomeAction.CompactContext) },
                        canCompactContext = state.canCompactContext,
                        onModelSelected = { onAction(AgentHomeAction.ModelSelected(it)) },
                        onSubmit = { text -> onAction(AgentHomeAction.SubmitMessage(text)) },
                        onInterruptAndSubmit = { text -> onAction(AgentHomeAction.InterruptAndSubmitMessage(text)) },
                        onSteerQueuedMessage = { id -> onAction(AgentHomeAction.SteerQueuedMessage(id)) },
                        onRecallQueuedMessage = { id, draft -> onAction(AgentHomeAction.RecallQueuedMessage(id, draft)) },
                        onRemoveQueuedMessage = { id -> onAction(AgentHomeAction.RemoveQueuedMessage(id)) },
                        onStop = { onAction(AgentHomeAction.StopRun) },
                        onAttachImage = { uri -> onAction(AgentHomeAction.ImageAttached(uri)) },
                        onRemoveImage = { id -> onAction(AgentHomeAction.RemoveImage(id)) },
                        onAttachFiles = { uris -> onAction(AgentHomeAction.FilesAttached(uris)) },
                        onAttachFolder = { uri -> onAction(AgentHomeAction.FolderAttached(uri)) },
                        onAttachFilePath = { path -> onAction(AgentHomeAction.FilePathAttached(path)) },
                        onRemoveFileReference = { id -> onAction(AgentHomeAction.RemoveFileReference(id)) },
                        onEditMessage = { id -> onAction(AgentHomeAction.EditMessage(id)) },
                        onCancelMessageEdit = { onAction(AgentHomeAction.CancelMessageEdit) },
                        onDeleteMessage = { id -> onAction(AgentHomeAction.DeleteMessage(id)) },
                        onRegenerateMessage = { id -> onAction(AgentHomeAction.RegenerateMessage(id)) },
                        onBranchMessage = { id -> conversationKey?.let { onAction(AgentHomeAction.BranchConversation(it, id)) } },
                        onSelectReplyCandidate = { id, index -> onAction(AgentHomeAction.SelectReplyCandidate(id, index)) },
                        onSuggestionClick = { prompt ->
                            onAction(AgentHomeAction.SubmitMessage(prompt))
                        },
                        onRunTraceClick = { onAction(AgentHomeAction.ExpandRunTrace) },
                        onOpenBrowser = { onAction(AgentHomeAction.OpenBrowser) },
                        hasEarlierMessages = state.hasEarlierMessages,
                        messageStartIndex = state.messageStartIndex,
                        earlierStatsPrefix = state.earlierStatsPrefix,
                        liveTurnUsage = state.liveTurnUsage,
                        historyWhileStreaming = true,
                        historyLoadState = historyLoadState,
                        onLoadEarlierMessages = { onAction(AgentHomeAction.LoadEarlierMessages) },
                        onHistoryViewportChanged = { onAction(AgentHomeAction.HistoryViewportChanged(it)) },
                        isDrawerOpen = isDrawerOpen,
                        emptyContent = emptyContent,
                        inputPlaceholderOverride = inputPlaceholderOverride,
                        modifier = modifier.graphicsLayer { alpha = contentAlpha.value },
                    )
                }
            }
        }
    }
}

/** 还没发出去的新对话（草稿）的组合键。 */
internal fun isDraftCompositionKey(key: String): Boolean =
    key.startsWith("new-draft/") || key == chatConversationCompositionKey(null)
