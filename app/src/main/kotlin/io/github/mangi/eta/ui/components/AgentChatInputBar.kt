package io.github.mangi.eta.ui.components

import android.view.KeyEvent
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.input.KeyboardType
import io.github.mangi.eta.agent.document.DocumentIntake
import io.github.mangi.eta.agent.voice.EtaSpeechPhase
import io.github.mangi.eta.ui.components.composer.rememberReferenceEditor
import androidx.compose.runtime.SideEffect
import io.github.mangi.eta.ui.components.coui.rememberEtaMenuAnchor
import io.github.mangi.eta.ui.components.coui.etaMenuAnchor
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.animation.animateContentSize

import io.github.mangi.eta.ui.voice.rememberSpeechPermission
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.EtaElevation
import io.github.mangi.eta.ui.theme.etaElevation
import androidx.compose.foundation.layout.heightIn
import io.github.mangi.eta.ui.voice.SpeechInputFeedback
import io.github.mangi.eta.ui.voice.rememberSpeechInput
import androidx.compose.ui.text.TextRange
import io.github.mangi.eta.ui.components.EtaAnimatedContent as AnimatedContent
import io.github.mangi.eta.ui.components.EtaAnimatedVisibility as AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.*
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.repository.SpeechSettingsRepository
import io.github.mangi.eta.ui.model.AgentContextUsageUi
import io.github.mangi.eta.ui.model.AgentModelPickerUiState
import io.github.mangi.eta.ui.model.PendingFileReferenceUi
import io.github.mangi.eta.ui.model.PendingImageUi
import io.github.mangi.eta.ui.model.QueuedMessageUi
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.ListPopupDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.LocalDismissState
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val SendButtonVisualSize = ChatInputActionIconSize
private val SendIconSize = 16.dp
private val StopIconSize = 10.dp
private val ThinkingIconSize = 21.dp

/**
 * 电脑会话对输入器的定制：执行中的占位文字，以及发送时直接插队的入口。
 * 本机会话不提供，输入器保持原样。
 */
internal data class RemoteComposer(
    val workingHint: String,
    /** 空闲时的占位文字（「给电脑发消息…」），不再显示本机的「给 PANG 发消息」。 */
    val idleHint: String? = null,
    val steerLabel: String = "",
    /** 发送时直接插队的入口；为空时不显示（插队改在排队条上点）。 */
    val onSteerSubmit: ((String) -> Unit)? = null,
    /** 输入内容每次变化时回调，用来按会话保存草稿。 */
    val onDraftChange: (String) -> Unit = {},
    /** 输入框上方的内嵌内容：运行状态条、审批与提问卡片。 */
    val onBrowseDesktopFiles: (() -> Unit)? = null,
    val aboveInput: (@Composable () -> Unit)? = null,
)

internal val LocalRemoteComposer = androidx.compose.runtime.staticCompositionLocalOf<RemoteComposer?> { null }

/**
 * Agent 输入器始终保持同一空间结构，聚焦、输入和执行过程只改变状态，不搬动操作入口。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AgentChatInputBar(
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
    queuedMessages: List<QueuedMessageUi> = emptyList(),
    inputSyncVersion: Int = 0,
    focusInputRequest: String? = null,
    onInputFocusHandled: () -> Unit = {},
    // 外部写入草稿（如系统分享）时可不弹键盘。
    focusInputOnSync: Boolean = true,
    isEditingMessage: Boolean,
    editHasLaterTurns: Boolean,
    preserveFollowingMessages: Boolean,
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
    onCancelMessageEdit: () -> Unit,
    /** 新对话在项目里时的占位文字（「在「项目名」中提问」）；null 用默认。 */
    placeholderOverride: String? = null,
    modifier: Modifier = Modifier,
    backgroundCompacting: Boolean = false,
) {
    val uiMotion = EtaTheme.motion
    val remoteComposer = LocalRemoteComposer.current
    val keyboard = LocalSoftwareKeyboardController.current
    val hapticFeedback = LocalHapticFeedback.current
    val focusRequester = remember { FocusRequester() }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    @OptIn(ExperimentalLayoutApi::class)
    val imeShown = WindowInsets.isImeVisible
    val inputMaxLines = chatInputMaxLines(io.github.mangi.eta.ui.layout.rememberWindowHeight(), imeShown)
    LaunchedEffect(focusInputRequest, windowFocused) {
        if (focusInputRequest != null && windowFocused) {
            focusRequester.requestFocus()
            keyboard?.show()
            onInputFocusHandled()
        }
    }
    val relay = LocalArrivingDraft.current?.takeIf { remoteComposer == null }
    val returning = LocalReturningDraft.current
    val incoming = relay?.trip?.source?.state
    val textFieldState = rememberSaveable(saver = TextFieldState.Saver) {
        incoming?.also {
            if (it.text.isEmpty() && input.isNotEmpty()) it.setTextAndPlaceCursorAtEnd(input)
        } ?: TextFieldState(input)
    }
    val arrival = if (incoming === textFieldState) remember(textFieldState) { DraftPlace(textFieldState) } else null
    val shortcuts = LocalChatHomeShortcuts.current
    var composerFocused by remember { mutableStateOf(false) }
    val refs = rememberReferenceEditor(
        textFieldState, composerFocused,
        enabled = remoteComposer == null && shortcuts.commands != null,
        incoming = relay?.trip?.source?.references?.buffer,
    )
    if (arrival != null) SideEffect { arrival.references = refs }
    if (remoteComposer != null) {
        val onDraftChange by rememberUpdatedState(remoteComposer.onDraftChange)
        LaunchedEffect(textFieldState) {
            snapshotFlow { textFieldState.text.toString() }.collect { onDraftChange(it) }
        }
    }
    val speechSettings by remember { SpeechSettingsRepository.settingsFlow() }.collectAsState(initial = null)
    val recognitionEnabled = speechSettings?.recognitionEnabled == true
    val dictation = rememberSpeechInput(
        onHoldResult = { recognized ->
            val spoken = recognized.trim()
            if (spoken.isEmpty()) return@rememberSpeechInput
            val draft = textFieldState.text.toString()
            val toSubmit = if (draft.isBlank()) {
                spoken
            } else {
                textFieldState.edit {
                    val range = selection
                    replace(range.min, range.max, spoken)
                    selection = TextRange(range.min + spoken.length)
                }
                textFieldState.text.toString().trim()
            }
            val send: (String) -> Unit = { text -> textFieldState.clearText(); onSubmit(text) }
            if (refs != null) refs.submit(toSubmit, send) else send(toSubmit)
        },
        onResult = { recognized ->
            textFieldState.edit {
                val range = selection
                replace(range.min, range.max, recognized)
                selection = TextRange(range.min + recognized.length)
            }
        },
    )
    val dictationState by dictation.state.collectAsState()
    var holdCancelling by remember { mutableStateOf(false) }
    val isHoldingSpeech =
        dictationState.active && dictationState.holdToTalk &&
            dictationState.phase != EtaSpeechPhase.RECOGNIZING
    LaunchedEffect(isHoldingSpeech) {
        if (!isHoldingSpeech) holdCancelling = false
    }
    LaunchedEffect(isEditingMessage, recognitionEnabled) { dictation.cancel() }
    val draftRequest = LocalChatDraftRequest.current?.value
    LaunchedEffect(draftRequest) {
        draftRequest?.let {
            textFieldState.setTextAndPlaceCursorAtEnd(it.text)
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }
    val commands = shortcuts.commands.takeIf { remoteComposer == null && !isEditingMessage }
    val commandMenu = refs?.menu ?: rememberChatCommandMenu(textFieldState, commands, composerFocused)
    val speechState by dictation.state.collectAsState()
    var microphoneHold by remember { mutableStateOf(false) }
    var microphoneTapRequest by remember { mutableStateOf(false) }
    val requestMicrophone = rememberSpeechPermission {
        if (microphoneHold) dictation.start(holdToTalk = true)
        else if (microphoneTapRequest) { microphoneTapRequest = false; dictation.start() }
    }
    val beginDictation = {
        if (!recognitionEnabled) shortcuts.onOpenSpeechSettings()
        else if (speechState.active) dictation.finish()
        else { microphoneTapRequest = true; requestMicrophone() }
    }
    val consumeHubDictation = shortcuts.consumeHubDictation
    // 用这次组合时的值，不能在协程里再读 speechSettings：它可能刚好在组合之后读完，那时 beginDictation 里的
    // recognitionEnabled 还是「没读到」的 false，开着语音识别也会被带到语音设置页。
    val speechSettingsLoaded = speechSettings != null
    LaunchedEffect(consumeHubDictation != null, windowFocused, speechSettingsLoaded) {
        if (remoteComposer == null && windowFocused && speechSettingsLoaded &&
            consumeHubDictation?.invoke() == true && !speechState.active) beginDictation()
    }
    var interruptArmed by remember { mutableStateOf(false) }
    var wasEditingMessage by remember { mutableStateOf(isEditingMessage) }
    var syncedVersion by remember { mutableIntStateOf(inputSyncVersion) }
    val documentState = if (pendingFileReferences.isEmpty()) emptyMap()
        else DocumentIntake.states.collectAsState().value
    val waitingForFile = pendingFileReferences.any { pending ->
        documentState[pending.reference.absolutePath]?.let { (it.unit == null && !it.attachmentOnly) || it.error != null } == true
    }
    val canSend = !waitingForFile && (textFieldState.text.isNotBlank() ||
        pendingImages.isNotEmpty() ||
        pendingFileReferences.isNotEmpty())
    var fileOrigin by remember(pendingFileReferences) { mutableStateOf<Rect?>(null) }
    val anchor = LocalDraftAnchor.current
    val submitCurrentDraft: (Boolean) -> Unit = { interrupt ->
        if (canSend && !isCompacting) {
            dictation.cancel()
            val submittedText = textFieldState.text.toString()
            val send: (String) -> Unit = { text ->
                textFieldState.clearText()
                hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                if (anchor != null) anchor.origin = fileOrigin ?: anchor.bounds
                if (interrupt) onInterruptAndSubmit(text) else onSubmit(text)
            }
            if (refs != null) refs.submit(submittedText, send) else send(submittedText)
        }
    }
    val density = LocalDensity.current
    val statusBarTopPx = WindowInsets.statusBars.getTop(density)
    var inputContainerTopPx by remember { mutableIntStateOf(0) }
    val thinkingPopupMaxHeight = with(density) {
        (inputContainerTopPx - statusBarTopPx).coerceAtLeast(0).toDp()
    }.minus(ChatInputPopupMargin * 2)
        .coerceAtLeast(ListPopupDefaults.MinPopupHeight)

    LaunchedEffect(isEditingMessage, inputSyncVersion) {
        // 编辑态与排队消息撤回由外部业务状态驱动；普通输入只保留在本地，避免每个字符把聊天舞台
        // 的消息流、滚动和 Markdown 一起带入重组。
        val versionChanged = inputSyncVersion != syncedVersion
        if (isEditingMessage || wasEditingMessage || versionChanged) {
            textFieldState.setTextAndPlaceCursorAtEnd(input)
            refs?.restore?.invoke(input)
        }
        if (isEditingMessage || (versionChanged && input.isNotEmpty() && focusInputOnSync)) {
            focusRequester.requestFocus()
            keyboard?.show()
        }
        wasEditingMessage = isEditingMessage
        syncedVersion = inputSyncVersion
    }

    val find = LocalChatFind.current
    if (find?.open == true) {
        ChatFindControls(find, modifier)
        return
    }
    Column(
        modifier = modifier.fillMaxWidth().then(if (commands == null && refs == null) Modifier else
            Modifier.onFocusChanged { composerFocused = it.hasFocus }.focusGroup()),
    ) {
        ConversationLiveTasks(shortcuts.conversationId, shortcuts.onOpenTasks)
        remoteComposer?.aboveInput?.invoke()
        if (recognitionEnabled) SpeechInputFeedback(dictation, holdCancelling = holdCancelling)
        AnimatedVisibility(
            visible = queuedMessages.isNotEmpty(),
            enter = fadeIn(uiMotion.inkIn()),
            exit = fadeOut(uiMotion.contentOut()) + shrinkVertically(uiMotion.contentOut()),
        ) {
            AgentChatQueueStrip(
                queuedMessages = queuedMessages,
                isStreaming = isStreaming,
                onSteer = onSteerQueuedMessage,
                onRecall = { id ->
                    val recall = { onRecallQueuedMessage(id, textFieldState.text.toString()) }
                    if (refs != null) refs.recall(recall) else recall()
                },
                onRemove = onRemoveQueuedMessage,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        AnimatedVisibility(
            visible = isEditingMessage,
            enter = fadeIn(uiMotion.inkIn()),
            exit = fadeOut(uiMotion.contentOut()) + shrinkVertically(uiMotion.contentOut()),
        ) {
            Text(
                text = if (preserveFollowingMessages) {
                    stringResource(R.string.chat_edit_preserve_following)
                } else if (editHasLaterTurns) {
                    stringResource(R.string.chat_edit_replace_later)
                } else {
                    stringResource(R.string.chat_edit_replace_message)
                },
                style = MiuixTheme.textStyles.footnote1,
                color = EtaTheme.colors.textTertiary,
                // 与输入框内正文同一起点（容器 10dp + 文本 8dp）。
                modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 8.dp),
            )
        }

        if (commandMenu != null) ChatCommandPanel(commandMenu)
        if (interruptArmed) Text(stringResource(R.string.eta_interrupt_release),
            style = EtaTheme.type.footnote, color = EtaTheme.colors.onPrimaryButton,
            modifier = Modifier.background(EtaTheme.colors.primaryButton, EtaTheme.shapes.radiusFull)
                .padding(horizontal = 12.dp, vertical = 6.dp))
        val draftField: @Composable () -> Unit = {
            val inputTextStyle = EtaTheme.type.body
            // 最后一行的中心贴着固定按钮热区的中心。正常字号 26sp 行高留下
            // 上下各 (48-26)/2；放大字体时由实际行高决定，不再额外挤正文。
            val textInset = with(LocalDensity.current) {
                ((ComposerActionTargetSize - inputTextStyle.lineHeight.toDp()) / 2).coerceAtLeast(0.dp)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ComposerActionTargetSize).testTag("composer-draft-field")
                    .padding(horizontal = 4.dp, vertical = if (arrival == null) textInset else 0.dp),
                // 单行时文字和两边的按钮在同一条中线上；多行时框跟着长高，按钮留在最后一行旁边。
                contentAlignment = Alignment.CenterStart,
            ) {
                // 占位文字与输入正文共用同一行高，首字输入时基线不跳动。
                val character = LocalRoleplayChat.current
                val draftHint = when {
                    isHoldingSpeech && holdCancelling ->
                        stringResource(R.string.speech_hold_release_to_cancel)
                    isHoldingSpeech -> stringResource(R.string.voice_release_to_send)
                    // 角色对话的占位文字跟随角色，避免“交给 Eta”打断沉浸感。
                    character != null && isStreaming ->
                        stringResource(R.string.chat_character_typing, character.characterName)
                    character != null -> stringResource(R.string.chat_character_input_hint, character.characterName)
                    // 电脑会话：执行的是电脑上的 Agent，不是 PANG 本机。
                    remoteComposer != null && isStreaming -> remoteComposer.workingHint
                    remoteComposer?.idleHint != null -> remoteComposer.idleHint
                    isStreaming -> stringResource(R.string.chat_eta_working)
                    !placeholderOverride.isNullOrBlank() -> placeholderOverride
                    else -> stringResource(R.string.eta_input_placeholder)
                }
                if (textFieldState.text.isBlank()) {
                    val hintColor by animateColorAsState(
                        targetValue = when {
                            isHoldingSpeech && holdCancelling -> StatusError
                            isHoldingSpeech -> MiuixTheme.colorScheme.primary
                            else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                        },
                        animationSpec = tween(uiMotion.short),
                        label = "input_hint_color",
                    )
                    Text(
                        text = draftHint,
                        style = inputTextStyle,
                        color = EtaTheme.colors.textTertiary,
                    )
                }
                val keys = Modifier
                        .focusRequester(focusRequester)
                        .onPreviewKeyEvent { event ->
                            val composing = textFieldState.composition != null
                            if (commandMenu?.handle(event, composing) == true) true
                            else if (!composing && !event.isShiftPressed && !event.isCtrlPressed &&
                                !event.isAltPressed && !event.isMetaPressed &&
                                (event.key == Key.Enter || event.key == Key.NumPadEnter) &&
                                event.nativeKeyEvent.flags and KeyEvent.FLAG_SOFT_KEYBOARD == 0) {
                                if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) submitCurrentDraft(false)
                                true
                            } else false
                        }
                if (relay != null && arrival != null) {
                    arrival.Anchor(relay, false, keys.onFocusChanged { composerFocused = it.hasFocus }
                        .onGloballyPositioned { anchor?.bounds = it.boundsInRoot() }, inputMaxLines, draftHint) { submitCurrentDraft(false) }
                } else BasicTextField(
                    state = textFieldState,
                    inputTransformation = refs?.input,
                    outputTransformation = refs?.output,
                    modifier = (refs?.semantics ?: Modifier).fillMaxWidth().animateContentSize(uiMotion.follow())
                        .onGloballyPositioned { anchor?.bounds = it.boundsInRoot() }.then(keys),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default, keyboardType = KeyboardType.Text),
                    textStyle = inputTextStyle.copy(color = MiuixTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(EtaTheme.colors.accent),
                    lineLimits = TextFieldLineLimits.MultiLine(
                        minHeightInLines = 1,
                        maxHeightInLines = inputMaxLines,
                    ),
                )
            }
        }
        // 34 号第 3 节：一块输入卡装下全部——附件在上面，下面一行是加号、文字、圆钮；和首页的输入卡同一块材质。
        val appear = if (arrival == null) Modifier else Modifier.onGloballyPositioned { arrival.card = it.boundsInRoot() }
            .graphicsLayer {
                alpha = if (returning != null) {
                    if (uiMotion.reduceMotion) 0f else returning.sourceAlpha(relay?.home, 2.dp.toPx())
                } else if (uiMotion.reduceMotion) 1f else relay?.trip?.destinationAlpha(arrival, 2.dp.toPx()) ?: 1f
            }
        Column(Modifier.fillMaxWidth().then(appear).composerCard().onGloballyPositioned { inputContainerTopPx = it.positionInWindow().y.roundToInt() }) {
            ComposerStripVisibility(pendingFileReferences.isNotEmpty()) {
                PendingFileReferenceStrip(pendingFileReferences, onRemoveFileReference,
                    Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 2.dp),
                    onBounds = { fileOrigin = it })
            }
            if (modelPickerState.selectedModel?.vision != true && pendingFileReferences.any {
                    documentState[it.reference.absolutePath]?.needsVision == true
                }) {
                val alternative = modelPickerState.providerGroups.firstNotNullOfOrNull { group ->
                    group.models.firstOrNull { it.vision }
                }
                val canSwitch = alternative != null && !modelPickerState.isChanging && !isStreaming
                Text(
                    if (canSwitch) stringResource(R.string.doc_switch_vision, alternative!!.displayName)
                    else stringResource(R.string.doc_vision),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                        .clickable(enabled = canSwitch) { alternative?.let { onModelSelected(it.id) } }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    color = EtaTheme.colors.attentionText, style = EtaTheme.type.footnote,
                )
            }
            ComposerStripVisibility(pendingImages.isNotEmpty()) {
                PendingImageStrip(pendingImages, onRemoveImage, Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 2.dp))
            }
            Row(Modifier.fillMaxWidth().testTag("composer-tool-row"), verticalAlignment = Alignment.Bottom) {
                if (isEditingMessage) {
                    EtaIconButton(onCancelMessageEdit) {
                        Icon(EtaSymbols.Close, stringResource(R.string.ui_cancel_edit_c698df), Modifier.size(22.dp), tint = EtaTheme.colors.textSecondary)
                    }
                } else {
                    AgentAttachmentPickerButton(
                        popupAnchorTopPx = inputContainerTopPx,
                        popupMaxHeight = thinkingPopupMaxHeight,
                        onAttachImage = onAttachImage,
                        onAttachFiles = onAttachFiles,
                        onAttachFolder = onAttachFolder,
                        onAttachFilePath = onAttachFilePath,
                        efforts = if (isStreaming) emptyList() else availableReasoningEfforts, effort = reasoningEffort,
                        onEffort = onReasoningEffortChange,
                        onCommand = if (commands != null) ({ textFieldState.setTextAndPlaceCursorAtEnd("/"); focusRequester.requestFocus(); keyboard?.show() }) else null,
                    )
                }
                Box(Modifier.weight(1f)) { draftField() }
                val action = resolveComposerAction(isStreaming, isCompacting, canSend)
                // 电脑会话执行中：主按钮是「加入排队」，旁边这个闪电直接插队，当前这一步结束就送达。
                val steerSubmit = remoteComposer?.onSteerSubmit
                if (remoteComposer != null && steerSubmit != null && action == ComposerAction.Queue) {
                    EtaIconButton(
                        onClick = {
                            if (canSend && !isCompacting) {
                                dictation.cancel()
                                val submittedText = textFieldState.text.toString()
                                textFieldState.clearText()
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                                steerSubmit(submittedText)
                            }
                        },
                    ) {
                        Icon(EtaSymbols.Bolt, contentDescription = remoteComposer.steerLabel, tint = EtaTheme.colors.textSecondary, modifier = Modifier.size(22.dp))
                    }
                }
                ComposerActionButton(
                    action = action,
                    label = when (action) {
                        ComposerAction.Stop -> stringResource(R.string.chat_stop)
                        ComposerAction.Queue -> stringResource(R.string.eta_queue_message)
                        ComposerAction.Microphone -> stringResource(if (speechState.active) R.string.speech_dictation_finish else R.string.speech_dictation)
                        ComposerAction.Disabled -> stringResource(if (isCompacting) R.string.context_compaction else R.string.chat_send)
                        else -> stringResource(if (isEditingMessage && preserveFollowingMessages) R.string.chat_save_message else if (isEditingMessage) R.string.eta_edit_resend else R.string.chat_send)
                    },
                    longPressLabel = stringResource(if (action == ComposerAction.Queue) R.string.eta_interrupt_send else R.string.eta_hold_to_talk),
                    onClick = {
                        when (action) {
                            ComposerAction.Stop -> onStop()
                            ComposerAction.Queue, ComposerAction.Send -> submitCurrentDraft(false)
                            ComposerAction.Microphone -> beginDictation()
                            ComposerAction.Disabled -> Unit
                        }
                    },
                    onHoldStart = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (action == ComposerAction.Queue) interruptArmed = true
                        else if (recognitionEnabled) { microphoneTapRequest = false; microphoneHold = true; requestMicrophone() }
                    },
                    onHoldEnd = { released ->
                        if (interruptArmed) { interruptArmed = false; if (released) submitCurrentDraft(true) }
                        if (microphoneHold) { microphoneHold = false; if (released) dictation.finish() else dictation.cancel() }
                    },
                    onAccessibleLongClick = {
                        if (action == ComposerAction.Queue) submitCurrentDraft(true) else beginDictation()
                    },
                )
            }
        }
    }
}

/** 输入卡里的附件条：出现时直接到位，收起时淡掉并收拢。 */
@Composable
private fun ComposerStripVisibility(visible: Boolean, content: @Composable () -> Unit) {
    val motion = EtaTheme.motion
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.inkIn()),
        exit = fadeOut(motion.contentOut()) + shrinkVertically(motion.contentOut()),
    ) { content() }
}

/** 待发图片：一排圆角缩略图，右上角小叉移除。 */
@Composable
private fun PendingImageStrip(
    images: List<PendingImageUi>,
    onRemoveImage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val previewer = LocalChatImagePreviewer.current
    val owner = remember(images) { Any() }
    val bounds = remember(owner) { mutableMapOf<String, Rect>() }
    val viewLabel = stringResource(R.string.chat_view_image)
    var previousCount by remember { mutableIntStateOf(images.size) }
    LaunchedEffect(images.size) {
        if (images.size > previousCount && images.isNotEmpty()) {
            listState.animateScrollToItem(images.lastIndex)
        }
        previousCount = images.size
    }
    LazyRow(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(
            items = images,
            key = { it.id },
        ) { image ->
            val index = images.indexOfFirst { it.id == image.id }
            DisposableEffect(bounds, image.id) {
                onDispose { bounds.remove(image.id) }
            }
            Box(
                modifier = etaAnimateItem()
                    .size(64.dp)
                    .onGloballyPositioned { bounds[image.id] = it.boundsInWindow() }
                    .graphicsLayer { alpha = if (previewer?.isPresenting(owner, index) == true) 0f else 1f }
                    .clip(EtaTheme.shapes.radiusMd)
                    .background(MiuixTheme.colorScheme.surfaceContainer),
            ) {
                rememberDataUrlBitmap(image.dataUrl)?.let { bitmap ->
                    Image(
                        bitmap = bitmap,
                        contentDescription = stringResource(R.string.chat_image_attachment),
                        modifier = Modifier.fillMaxSize().clickable(enabled = previewer != null, onClickLabel = viewLabel) {
                            previewer?.open(images.map { it.dataUrl }, index, owner,
                                { page -> images.getOrNull(page)?.let { bounds[it.id] } }, 12.dp)
                        },
                        contentScale = ContentScale.Crop,
                    )
                }
                // 可见圆点保持小巧，触控区放大到右上角 44dp，避免误触缩略图。
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(44.dp)
                        .clickable(interactionSource = null, indication = null) { onRemoveImage(image.id) },
                    contentAlignment = Alignment.TopEnd,
                ) {
                    Box(
                        modifier = Modifier
                            .padding(4.dp)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(EtaTheme.colors.toastBackground),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = EtaSymbols.Close,
                            contentDescription = stringResource(R.string.ui_remove_image_089db3),
                            modifier = Modifier.size(11.dp),
                            tint = EtaTheme.colors.toastForeground,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 输入框最多长到几行。平常 8 行；矮窗口（小折叠外屏约 400dp 高、横屏手机）5 行，键盘弹出时再减到 3 行，
 * 不然键盘加输入框就把对话全盖住了。
 */
internal fun chatInputMaxLines(windowHeight: Dp, imeVisible: Boolean): Int = when {
    windowHeight >= 560.dp -> 8
    imeVisible -> 3
    else -> 5
}

/** 思考强度的短名（关、快速、标准、深入）：输入框的「思考 · …」、模型预设的说明共用。 */
@Composable
internal fun reasoningEffortLevelText(effort: ReasoningEffort): String = stringResource(when (effort) {
    ReasoningEffort.OFF -> R.string.eta_effort_off
    ReasoningEffort.MINIMAL, ReasoningEffort.LOW -> R.string.eta_effort_quick
    ReasoningEffort.HIGH, ReasoningEffort.XHIGH, ReasoningEffort.MAX -> R.string.eta_effort_deep
    else -> R.string.eta_effort_standard
})
