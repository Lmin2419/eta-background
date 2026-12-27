package io.github.mangi.eta.agent.voice

import android.os.Build
import androidx.compose.ui.graphics.Brush
import io.github.mangi.eta.ui.app.LocalAppearanceSettings
import io.github.mangi.eta.ui.layout.tabletopInputArea
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.contextmenu.data.ProcessTextKey
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuComponent
import androidx.compose.foundation.text.contextmenu.modifier.filterTextContextMenuComponents
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import io.github.mangi.eta.ui.voice.LocalSpeechPlayback
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.withStyle
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.ChatMessageItem
import io.github.mangi.eta.ui.components.SecretMask
import io.github.mangi.eta.agent.model.AgentFileReferencePromptCodec
import io.github.mangi.eta.ui.components.EtaPawPair
import io.github.mangi.eta.ui.components.PawMood
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.mangi.eta.ui.theme.EtaShapes
import top.yukonga.miuix.kmp.basic.Text
import io.github.mangi.eta.ui.components.EtaAnimatedVisibility
import io.github.mangi.eta.ui.components.EtaIconButton
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.markdown.LocalMarkdownBodyStyle
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.theme.EtaElevation
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.etaElevation
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon

internal enum class EtaVoicePhase {
    READY,
    PROCESSING,
    ERROR,
}

internal const val ASSISTANT_EXIT_DURATION_MS = 220

internal data class EtaVoiceUiState(
    val messages: List<AgentChatMessageUi> = emptyList(),
    val phase: EtaVoicePhase = EtaVoicePhase.READY,
    val status: EtaVoiceStatus = EtaVoiceStatus.InputRequest,
    val interruptible: Boolean = false,
    val interruptHint: Boolean = false,
)

internal sealed interface EtaVoiceStatus {
    data object InputRequest : EtaVoiceStatus
    data object Reasoning : EtaVoiceStatus
    data object Completed : EtaVoiceStatus
    data class RunningTool(val name: String) : EtaVoiceStatus
    data class Failed(val detail: String?) : EtaVoiceStatus
    data object Stopped : EtaVoiceStatus
}

/** Presentation-only slice; the full conversation remains available through Open conversation. */
internal fun recentAssistantRounds(messages: List<AgentChatMessageUi>): List<AgentChatMessageUi> {
    val start = messages.indices.filter { messages[it] is UserMessageUi }.takeLast(3).firstOrNull() ?: 0
    return messages.subList(start, messages.size)
}

// Foundation 的外部选词操作直接从 Service 启动 Activity，缺少 NEW_TASK；保留复制、粘贴等本地菜单。
internal fun allowPanelTextAction(item: TextContextMenuComponent) = item.key !is ProcessTextKey

@Composable
internal fun EtaVoicePanel(
    speechLevel: () -> Float,
    state: EtaVoiceUiState,
    input: String,
    speech: EtaSpeechState,
    recognitionEnabled: Boolean?,
    entranceComplete: Boolean,
    onEntranceFinished: () -> Unit,
    onContentReady: () -> Unit,
    onInputFocus: () -> Unit,
    onMicrophone: (holdToTalk: Boolean) -> Unit,
    onCancelSpeech: () -> Unit,
    onFinishSpeech: () -> Unit,
    onDownloadModel: () -> Unit,
    onOpenSpeechSettings: () -> Unit,
    onKeyboard: () -> Unit,
    inputFocusRequestKey: Int,
    canOpenConversation: Boolean,
    handoffRunning: Boolean,
    exitRequested: Boolean,
    onExitFinished: () -> Unit = {},
    onInputChange: (String) -> Unit,
    onSuggestionClick: (String) -> Unit,
    onSubmit: () -> Unit,
    onStop: () -> Unit,
    onClose: () -> Unit,
    onOpenConversation: () -> Unit,
) {
    val colors = EtaTheme.colors
    val motion = EtaTheme.motion
    // 收听结束保留最后一帧的字，原位褪完再把同一轮交给消息区。中途又开口则直接掉头。
    val transcriptInk = remember { Animatable(if (speech.active) 1f else 0f) }
    var transcript by remember { mutableStateOf(input) }
    var listening by remember { mutableStateOf(speech) }
    LaunchedEffect(speech, input) {
        if (speech.active) {
            transcript = input
            listening = speech
        }
    }
    // A cancelled follow-up has the same last user turn, even if its words
    // happen to match a new transcription. Only hand off an appended turn.
    var previousQuestion by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(speech.active) {
        if (speech.active) {
            previousQuestion = (state.messages.lastOrNull { it is UserMessageUi } as? UserMessageUi)?.id
        }
        transcriptInk.animateTo(if (speech.active) 1f else 0f, tween(motion.micro, easing = motion.standard))
    }
    val holdingTranscript = !speech.active && transcriptInk.value > 0f && !motion.reduceMotion
    val recentState = remember(state, holdingTranscript, previousQuestion) {
        val messages = state.messages
        val index = if (holdingTranscript && state.status != EtaVoiceStatus.InputRequest)
            messages.indexOfLast { it is UserMessageUi } else -1
        val submitting = index >= 0 && (messages[index] as UserMessageUi).id != previousQuestion
        state.copy(messages = recentAssistantRounds(if (submitting) messages.subList(0, index) else messages))
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    var composerHeightPx by remember(density) { mutableIntStateOf(with(density) { 160.dp.roundToPx() }) }
    // 面板上沿离屏幕底边多高：只有光在绘制时读它，跟着面板走。
    val panelHeight = remember { mutableIntStateOf(0) }
    val glowEnabled = LocalAppearanceSettings.current.runtimeGlowEnabled
    val entryProgress = remember { Animatable(0f) }
    val entryAlpha = remember { Animatable(0f) }
    val mist = remember { Animatable(if (glowEnabled) motion.voiceFirstLight else 0f) }
    // 光刚落到底部，面板就从里面长出来；没有光可等时马上出来。打字模式也一样，不再等光走完。
    var risen by remember { mutableStateOf(motion.reduceMotion || !glowEnabled) }
    LaunchedEffect(Unit) { if (!risen) { delay(motion.micro.toLong()); risen = true } }
    val contentVisible = recognitionEnabled != null && (risen || entranceComplete)
    val contentReady by rememberUpdatedState(onContentReady)
    val entranceDone by rememberUpdatedState(entranceComplete)
    val riseFromPx = with(density) { if (motion.reduceMotion) 0f else 64.dp.toPx() }
    val exitProgress = remember { Animatable(1f) }
    val exitFinished by rememberUpdatedState(onExitFinished)
    val handoff = remember { Animatable(0f) }
    val exitOffsetPx = with(density) { if (motion.reduceMotion || handoffRunning) 0f else 40.dp.toPx() }
    LaunchedEffect(handoffRunning, motion.reduceMotion) {
        val target = if (handoffRunning) 1f else 0f
        if (motion.reduceMotion) handoff.snapTo(target)
        else handoff.animateTo(target, tween(motion.medium, easing = motion.standard))
    }
    LaunchedEffect(exitRequested, handoffRunning) {
        if (exitRequested) {
            keyboard?.hide()
            // 主会话通知 ready 且铺满屏幕后才交接。早到的 ready 不能把面板截在半路。
            if (handoffRunning) snapshotFlow { handoff.value }.first { it == 1f }
            exitProgress.animateTo(0f, tween(if (handoffRunning) motion.voiceHandoffExit else motion.exitDuration(motion.long),
                easing = motion.accelerate))
            exitFinished()
        }
    }

    LaunchedEffect(exitRequested) {
        if (!exitRequested) mist.animateTo(1f, tween(motion.long, easing = motion.standard))
    }

    LaunchedEffect(contentVisible, exitRequested) {
        if (!contentVisible || exitRequested) return@LaunchedEffect
        coroutineScope {
            launch { entryAlpha.animateTo(1f, motion.inkIn()) }
            launch { entryProgress.animateTo(1f, motion.unfold()) }
        }
        // 焦点会主动唤起 IME；必须等面板停稳、光也走完，不能在还在动时交出输入焦点。
        snapshotFlow { entranceDone }.first { it }
        contentReady()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .filterTextContextMenuComponents(::allowPanelTextAction)
            .graphicsLayer {
                alpha = if (handoffRunning && exitRequested) {
                    (exitProgress.value / motion.voiceInkThreshold).coerceIn(0f, 1f)
                } else exitProgress.value
            }
            .drawBehind {
                // 底下的页面不压灰：从上到下慢慢起一层页面底色的雾，面板和光落在干净的底上，上半屏照样看得清。
                val fog = colors.canvas
                val amount = mist.value
                drawRect(Brush.verticalGradient(
                    0.18f to fog.copy(alpha = 0f),
                    0.45f to fog.copy(alpha = 0.34f * amount),
                    0.70f to fog.copy(alpha = 0.80f * amount),
                    1f to fog.copy(alpha = 0.96f * amount),
                ))
                val p = handoff.value
                // 若新窗口先画好，先遮实它。完全交接前不能看见第二份消息。
                if (handoffRunning && exitRequested) drawRect(colors.canvas)
                if (p > 0f) {
                    val x = (1f - p) * 12.dp.toPx()
                    val top = (1f - p) * (size.height - panelHeight.intValue + 8.dp.toPx())
                    drawRoundRect(colors.surfaceRaised, Offset(x, top),
                        Size(size.width - 2 * x, size.height - top), CornerRadius((1f - p) * EtaShapes.xl.toPx()))
                }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClose,
                ),
        )

        if (glowEnabled) EtaAssistantGlow(
            active = (speech.active || !entranceComplete) && !exitRequested && !handoffRunning,
            onEntranceFinished = onEntranceFinished,
            level = speechLevel,
            panelHeight = { panelHeight.intValue },
        )
        else LaunchedEffect(entranceComplete) {
            // Text entry must not wait for an animation that the user has disabled.
            if (!entranceComplete) onEntranceFinished()
        }

        if (contentVisible) BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = entryAlpha.value * if (handoffRunning && exitRequested) {
                        ((exitProgress.value - motion.voiceInkThreshold) /
                            (1f - motion.voiceInkThreshold)).coerceIn(0f, 1f)
                    } else 1f
                    translationY = (1f - entryProgress.value) * riseFromPx + (1f - exitProgress.value) * exitOffsetPx
                },
        ) {
            val imeInsets = WindowInsets.ime
            val navigationInsets = WindowInsets.navigationBars
            val keyboardVisible by remember(density, imeInsets, navigationInsets) {
                derivedStateOf { imeInsets.getBottom(density) > navigationInsets.getBottom(density) }
            }
            val navigationBottom = WindowInsets.navigationBars.getBottom(density)
            val statusTop = WindowInsets.statusBars.getTop(density)
            val imeOverlap = if (state.messages.isEmpty()) 0
                else (imeInsets.getBottom(density) - navigationBottom).coerceAtLeast(0)
            val maxContentHeightPx = with(density) {
                (maxHeight - 16.dp).toPx() - statusTop - navigationBottom - composerHeightPx
            }.coerceAtLeast(with(density) { 220.dp.toPx() })
            AssistantPanel(
                state = recentState,
                speechLevel = speechLevel,
                onComposerMeasured = { composerHeightPx = it },
                onPanelMeasured = { panelHeight.intValue = it },
                input = if (holdingTranscript) transcript else input,
                speech = if (holdingTranscript) listening else speech,
                transcriptInk = { transcriptInk.value },
                recognitionEnabled = recognitionEnabled == true,
                inputFocusRequestKey = inputFocusRequestKey,
                onInputFocus = onInputFocus,
                onMicrophone = onMicrophone,
                onCancelSpeech = onCancelSpeech,
                onFinishSpeech = onFinishSpeech,
                onDownloadModel = onDownloadModel,
                onOpenSpeechSettings = onOpenSpeechSettings,
                onKeyboard = onKeyboard,
                canOpenConversation = canOpenConversation,
                handoffRunning = handoffRunning,
                handoffProgress = handoff.value,
                baseContentHeightPx = assistantBaseHeightPx(
                    messages = recentState.messages,
                    fontScale = density.fontScale,
                    maxHeightPx = maxContentHeightPx,
                    density = density.density,
                ),
                maxContentHeightPx = maxContentHeightPx,
                imeOverlapPx = imeOverlap,
                onInputChange = onInputChange,
                onSuggestionClick = { suggestion ->
                    keyboard?.hide()
                    onSuggestionClick(suggestion)
                },
                keyboardVisible = keyboardVisible,
                onSubmit = {
                    keyboard?.hide()
                    onSubmit()
                },
                onStop = onStop,
                onClose = onClose,
                onOpenConversation = onOpenConversation,
            )
        }
    }
}

@Composable
private fun BoxWithConstraintsScope.AssistantPanel(
    state: EtaVoiceUiState,
    speechLevel: () -> Float,
    transcriptInk: () -> Float,
    onComposerMeasured: (Int) -> Unit,
    onPanelMeasured: (Int) -> Unit,
    input: String,
    speech: EtaSpeechState,
    recognitionEnabled: Boolean,
    inputFocusRequestKey: Int,
    onInputFocus: () -> Unit,
    onMicrophone: (holdToTalk: Boolean) -> Unit,
    onCancelSpeech: () -> Unit,
    onFinishSpeech: () -> Unit,
    onDownloadModel: () -> Unit,
    onOpenSpeechSettings: () -> Unit,
    onKeyboard: () -> Unit,
    canOpenConversation: Boolean,
    handoffRunning: Boolean,
    handoffProgress: Float,
    baseContentHeightPx: Float,
    maxContentHeightPx: Float,
    imeOverlapPx: Int,
    onInputChange: (String) -> Unit,
    onSuggestionClick: (String) -> Unit,
    keyboardVisible: Boolean,
    onSubmit: () -> Unit,
    onStop: () -> Unit,
    onClose: () -> Unit,
    onOpenConversation: () -> Unit,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    var settledHeightPx by remember { mutableFloatStateOf(baseContentHeightPx) }
    var draggedHeightPx by remember { mutableStateOf<Float?>(null) }
    var autoExpandSuppressed by remember { mutableStateOf(false) }
    var dismissPullPx by remember { mutableFloatStateOf(0f) }
    var handoffPullPx by remember { mutableFloatStateOf(0f) }
    var thresholdHapticSent by remember { mutableStateOf(false) }
    val panelScope = rememberCoroutineScope()
    var releaseJob by remember { mutableStateOf<Job?>(null) }
    var settleSequence by remember { mutableIntStateOf(0) }
    var keepBottomAnchored by remember { mutableStateOf(true) }
    var fittedReplyId by remember { mutableStateOf<String?>(null) }
    // 满高时把手与状态栏之间的空间有限，需在扣除触摸 slop 后仍能完成过顶手势。
    val handoffThresholdPx = with(density) { 24.dp.toPx() }
    val dismissThresholdPx = with(density) { 92.dp.toPx() }
    val autoSettleTolerancePx = with(density) { 8.dp.toPx() }
    val overflowTolerancePx = with(density) { 16.dp.toPx() }
    val minimumContentHeightPx = with(density) { 136.dp.toPx() }.coerceAtMost(maxContentHeightPx)
    val dragHandleHeightPx = with(density) { HEADER_HEIGHT.toPx() }
    val contentFitSlackPx = with(density) { 12.dp.toPx() }
    val readingLimit = (maxContentHeightPx * EtaTheme.motion.voiceAutoFraction).coerceAtLeast(baseContentHeightPx)
    val mediumHeightPx = baseContentHeightPx +
        (maxContentHeightPx - baseContentHeightPx) * 0.58f
    val hasMessages = state.messages.isNotEmpty()
    val latestMessageId = state.messages.lastOrNull()?.id
    val targetHeightPx = if (hasMessages) {
        if (settledHeightPx <= 0f || (!autoExpandSuppressed && state.phase == EtaVoicePhase.PROCESSING && settledHeightPx < baseContentHeightPx)) baseContentHeightPx
        else settledHeightPx.coerceIn(minimumContentHeightPx, maxContentHeightPx)
    } else {
        0f
    }
    val motion = EtaTheme.motion
    // Same local row width as VoiceMessages below. The new question is handed over
    // only after the transcript fades; don't expose a two-line bubble in a one-line
    // initial viewport while the outer height animation is still starting.
    val messageWidth = (minOf(maxWidth, PANEL_MAX_WIDTH) - 8.dp).coerceAtLeast(0.dp)
    val firstQuestion = remember(state.messages) {
        state.messages.filterNot { it is ThinkingMessageUi || it is ToolActivityMessageUi }
            .singleOrNull() as? UserMessageUi
    }
    val firstFrameFloor = if (state.phase == EtaVoicePhase.PROCESSING &&
        !autoExpandSuppressed && !keyboardVisible && imeOverlapPx == 0 && draggedHeightPx == null) {
        firstQuestionViewportHeight(firstQuestion, messageWidth)
            .coerceAtMost(minOf(baseContentHeightPx, maxContentHeightPx))
    } else 0f
    val height = remember { Animatable(targetHeightPx) }
    val animatedHeightPx = height.value
    LaunchedEffect(targetHeightPx, draggedHeightPx == null, settleSequence) {
        if (draggedHeightPx != null) return@LaunchedEffect
        height.animateTo(targetHeightPx, motion.calm())
    }
    val currentAnimatedHeight = rememberUpdatedState(animatedHeightPx)
    // 首帧给把手和第一行留足空间，切回全新输入时不保留一个空列表。
    val sheetHeightPx = if (!hasMessages) 0f else draggedHeightPx ?:
        animatedHeightPx.coerceAtLeast(maxOf(firstFrameFloor,
            if (motion.reduceMotion) targetHeightPx else minimumContentHeightPx))
    val handoffHeight = sheetHeightPx + (maxContentHeightPx - sheetHeightPx) * handoffProgress
    val visibleSheetHeightPx = (handoffHeight - imeOverlapPx * 0.42f)
        .coerceAtLeast(if (hasMessages) with(density) { 140.dp.toPx() }.coerceAtMost(sheetHeightPx) else 0f)
        .coerceAtMost(
            (maxContentHeightPx - imeOverlapPx).coerceAtLeast(0f),
        )
    val nearFullscreen = sheetHeightPx >= maxContentHeightPx * 0.88f
    // 接管只认把手发起的过顶拉取：列表滚动与惯性 fling 不再触发，避免读回复时误入本体。
    val handoffReady = canOpenConversation && nearFullscreen && handoffPullPx >= handoffThresholdPx
    // 过顶拉取的橡皮筋位移要肉眼可见，用户才知道继续拉会进入本体。
    val sheetTranslationPx = dismissPullPx * 0.28f - (handoffPullPx * 0.36f)
        .coerceAtMost(with(density) { 40.dp.toPx() })

    LaunchedEffect(hasMessages, minimumContentHeightPx, maxContentHeightPx, baseContentHeightPx) {
        settledHeightPx = if (hasMessages) {
            if (settledHeightPx <= 0f || (!autoExpandSuppressed && settledHeightPx < baseContentHeightPx)) baseContentHeightPx
            else settledHeightPx.coerceIn(minimumContentHeightPx, maxContentHeightPx)
        } else {
            autoExpandSuppressed = false
            fittedReplyId = null
            0f
        }
    }
    LaunchedEffect(state.phase, latestMessageId) {
        if (state.phase == EtaVoicePhase.PROCESSING) {
            fittedReplyId = null
            if (!autoExpandSuppressed && state.messages.lastOrNull() is UserMessageUi) settledHeightPx = baseContentHeightPx
        }
    }
    // 回复中按真实溢出逐级升高；回复结束且全部条目可测量时交给一次性内容拟合。
    LaunchedEffect(hasMessages, state.phase, latestMessageId, keyboardVisible, baseContentHeightPx, maxContentHeightPx, listState) {
        if (!hasMessages || keyboardVisible) return@LaunchedEffect
        snapshotFlow {
            !autoExpandSuppressed &&
                fittedReplyId != latestMessageId &&
                draggedHeightPx == null &&
                !handoffRunning &&
                keepBottomAnchored &&
                abs(currentAnimatedHeight.value - settledHeightPx) <= autoSettleTolerancePx &&
                run {
                    val measuredHeightPx = measuredConversationHeightPx(listState)
                    if (state.phase != EtaVoicePhase.PROCESSING && measuredHeightPx != null) {
                        false
                    } else if (measuredHeightPx != null) {
                        measuredHeightPx > listState.layoutInfo.viewportSize.height + overflowTolerancePx
                    } else {
                        listState.canScrollBackward || listState.canScrollForward
                    }
                }
        }
            .distinctUntilChanged()
            .collect { overflowAtRest ->
                if (!overflowAtRest) return@collect
                val nextHeight = when {
                    settledHeightPx < baseContentHeightPx - autoSettleTolerancePx -> baseContentHeightPx
                    settledHeightPx < mediumHeightPx - autoSettleTolerancePx -> mediumHeightPx
                    settledHeightPx < maxContentHeightPx - autoSettleTolerancePx -> maxContentHeightPx
                    else -> null
                }
                if (nextHeight != null) {
                    // Cap only streaming growth. The finished reply must fit the same anchors as manual drag.
                    val limit = if (state.phase == EtaVoicePhase.PROCESSING) readingLimit else maxContentHeightPx
                    if (settledHeightPx < limit) settledHeightPx = minOf(nextHeight, limit)
                }
            }
    }
    // 完成排版后本轮只拟合一次；列表的旧滚动偏移不能把它再次推回高档。
    LaunchedEffect(hasMessages, state.phase, latestMessageId, keyboardVisible, maxContentHeightPx, listState) {
        if (!hasMessages || state.phase == EtaVoicePhase.PROCESSING || keyboardVisible) return@LaunchedEffect
        snapshotFlow {
            if (autoExpandSuppressed || fittedReplyId == latestMessageId ||
                draggedHeightPx != null || handoffRunning ||
                !keepBottomAnchored ||
                abs(currentAnimatedHeight.value - settledHeightPx) > autoSettleTolerancePx
            ) return@snapshotFlow null
            val contentHeightPx = measuredConversationHeightPx(listState) ?: return@snapshotFlow null
            (dragHandleHeightPx + contentHeightPx + contentFitSlackPx)
                .coerceIn(minimumContentHeightPx, maxContentHeightPx)
        }
            .distinctUntilChanged()
            .collectLatest { fittedHeightPx ->
                val targetHeightPx = fittedHeightPx ?: return@collectLatest
                delay(500)
                fittedReplyId = latestMessageId
                if (abs(settledHeightPx - targetHeightPx) > autoSettleTolerancePx) {
                    settledHeightPx = targetHeightPx
                }
            }
    }
    LaunchedEffect(handoffReady) {
        if (handoffReady && !thresholdHapticSent) {
            thresholdHapticSent = true
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        } else if (!handoffReady) {
            thresholdHapticSent = false
        }
    }

    fun settlePanel(target: Float, handoff: Boolean = false) {
        val current = draggedHeightPx ?: height.value
        releaseJob?.cancel()
        releaseJob = panelScope.launch {
            // 从松手处续接动画，避免先跳回上一次停靠高度、再向新位置展开。
            height.snapTo(current)
            settledHeightPx = target
            draggedHeightPx = null
            settleSequence++ // 同一帧内完成的短拖动也必须重新吸附到原停靠点。
            dismissPullPx = 0f
            handoffPullPx = 0f
            if (handoff) onOpenConversation()
        }
    }

    fun triggerHandoff() {
        if (handoffRunning || !canOpenConversation) return
        settlePanel(maxContentHeightPx, handoff = true)
    }

    fun stopAutoExpand() {
        if (autoExpandSuppressed) return
        autoExpandSuppressed = true
        if (settledHeightPx > currentAnimatedHeight.value + autoSettleTolerancePx) {
            settledHeightPx = currentAnimatedHeight.value.coerceIn(minimumContentHeightPx, maxContentHeightPx)
        }
    }

    fun dragBy(deltaY: Float, allowHandoff: Boolean = false): Float {
        if (handoffRunning || state.messages.isEmpty()) return 0f
        val current = draggedHeightPx ?: currentAnimatedHeight.value
        val requested = current + handoffPullPx - dismissPullPx - deltaY
        val minimumDragHeightPx = minOf(baseContentHeightPx, settledHeightPx)
        return when {
            requested > maxContentHeightPx -> {
                draggedHeightPx = maxContentHeightPx
                dismissPullPx = 0f
                handoffPullPx = if (allowHandoff) requested - maxContentHeightPx else 0f
                if (allowHandoff) deltaY else current - maxContentHeightPx
            }
            requested < minimumDragHeightPx -> {
                draggedHeightPx = minimumDragHeightPx
                dismissPullPx = minimumDragHeightPx - requested
                handoffPullPx = 0f
                deltaY
            }
            else -> {
                draggedHeightPx = requested
                dismissPullPx = 0f
                handoffPullPx = 0f
                deltaY
            }
        }
    }

    fun finishDrag(commit: Boolean = true, allowHandoff: Boolean = false) {
        if (handoffRunning) return
        val current = draggedHeightPx ?: currentAnimatedHeight.value
        when {
            commit && dismissPullPx >= dismissThresholdPx -> onClose()
            // 松手可能与最后一个位移在同一帧内到达，直接读取状态，不依赖重组后的派生值。
            commit && allowHandoff && canOpenConversation &&
                current >= maxContentHeightPx && handoffPullPx >= handoffThresholdPx -> triggerHandoff()
            else -> {
                val anchors = floatArrayOf(
                    minOf(baseContentHeightPx, settledHeightPx),
                    baseContentHeightPx,
                    mediumHeightPx,
                    maxContentHeightPx,
                )
                settlePanel(anchors.minBy { kotlin.math.abs(it - current) })
            }
        }
    }

    // 局部函数引用的相等判断不包含捕获值，不能直接作为结构相等 State 的回调值。
    val stopAutoExpandState = rememberUpdatedState { stopAutoExpand() }
    val startDragState = rememberUpdatedState {
        releaseJob?.cancel()
        stopAutoExpand()
        dismissPullPx = 0f
        handoffPullPx = 0f
        draggedHeightPx = currentAnimatedHeight.value
    }
    val dragByState = rememberUpdatedState { deltaY: Float, allowHandoff: Boolean ->
        dragBy(deltaY, allowHandoff)
    }
    val finishDragState = rememberUpdatedState { commit: Boolean, allowHandoff: Boolean ->
        finishDrag(commit, allowHandoff)
    }
    val nestedScrollConnection = remember(
        baseContentHeightPx,
        maxContentHeightPx,
        canOpenConversation,
        listState,
    ) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                stopAutoExpandState.value()
                val current = draggedHeightPx ?: currentAnimatedHeight.value
                val shouldResize = (available.y < 0f && current < maxContentHeightPx) ||
                    (available.y > 0f && current > minOf(baseContentHeightPx, settledHeightPx) &&
                        !listState.canScrollBackward)
                return if (shouldResize) {
                    Offset(0f, dragByState.value(available.y, false))
                } else {
                    Offset.Zero
                }
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
                stopAutoExpandState.value()
                val current = draggedHeightPx ?: currentAnimatedHeight.value
                val atLowerEdge = available.y > 0f && current <= minOf(baseContentHeightPx, settledHeightPx)
                return if (atLowerEdge) {
                    Offset(0f, dragByState.value(available.y, false))
                } else {
                    Offset.Zero
                }
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                stopAutoExpandState.value()
                finishDragState.value(true, false)
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                stopAutoExpandState.value()
                finishDragState.value(true, false)
                return Velocity.Zero
            }
        }
    }

    // 浮层消息内边距 16dp，对话页 20dp。消息列表每边只需外留 4dp，
    // 从首帧就按对话页的行宽居中排版。卡片仍留 12dp，展开只改变底板和高度。
    val sheetShape = EtaTheme.shapes.radiusXl
    val colors = EtaTheme.colors
    Column(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .widthIn(max = PANEL_MAX_WIDTH).fillMaxWidth()
            .onSizeChanged { onPanelMeasured(it.height) }
            // IME 已由系统逐帧插值；布局阶段直接消费，避免组合阶段旧值或二次动画造成追赶。
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .offset(y = with(density) { sheetTranslationPx.toDp() })
            .etaElevation(if (handoffRunning) EtaElevation.E0 else EtaElevation.E3, sheetShape)
            .clip(sheetShape)
            .background(colors.surfaceRaised)
            // 点到面板的留白不算点在外面，不能把面板关掉。
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // 旧系统窗口先扣掉系统栏。长回复已占满时，先量会增高的听写栏，
                // 消息区只取剩余高度，避免停止按钮被挤成零高。
                .then(if (Build.VERSION.SDK_INT < 33) Modifier.weight(1f, fill = false) else Modifier)
                .height(with(density) { visibleSheetHeightPx.toDp() })
                .graphicsLayer { alpha = if (hasMessages) 1f else 0f }
                .nestedScroll(nestedScrollConnection),
        ) {
            DragHandle(
                handoffReady = handoffReady,
                canOpenConversation = canOpenConversation,
                onOpenConversation = onOpenConversation,
                modifier = Modifier.pointerInput(baseContentHeightPx, maxContentHeightPx) {
                    // 回复完成会改变接管资格；更新回调而不重启正在进行的手势。
                    detectVerticalDragGestures(
                        onDragStart = { startDragState.value() },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            dragByState.value(dragAmount, true)
                        },
                        onDragEnd = { finishDragState.value(true, true) },
                        onDragCancel = { finishDragState.value(false, false) },
                    )
                },
            )
            if (hasMessages) {
                VoiceMessages(state, speech.active, listState, onSuggestionClick,
                    Modifier.weight(1f).requiredWidth(messageWidth).testTag("voice-message-viewport"))
                LaunchedEffect(listState) {
                    snapshotFlow { listState.isScrollInProgress }.collect { dragging ->
                        if (!dragging) keepBottomAnchored = !listState.canScrollForward
                    }
                }
            }
        }
        EtaAnimatedVisibility(!hasMessages && state.phase == EtaVoicePhase.READY && !speech.active && input.isBlank()) {
            EtaAssistantSuggestions(onSuggestionClick, Modifier.padding(top = 12.dp))
        }
        AssistantComposer(
            state = state,
            speechLevel = speechLevel,
            transcriptInk = transcriptInk,
            input = input,
            speech = speech,
            recognitionEnabled = recognitionEnabled,
            inputFocusRequestKey = inputFocusRequestKey,
            onInputFocus = onInputFocus,
            onMicrophone = onMicrophone,
            onCancelSpeech = onCancelSpeech,
            onFinishSpeech = onFinishSpeech,
            onDownloadModel = onDownloadModel,
            onOpenSpeechSettings = onOpenSpeechSettings,
            onKeyboard = onKeyboard,
            onInputChange = onInputChange,
            onSubmit = onSubmit,
            onStop = onStop,
            modifier = Modifier.fillMaxWidth().tabletopInputArea().onSizeChanged { onComposerMeasured(it.height) }
                .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        )
    }
}

/** 有对话时面板顶上那一行的高度。 */
private val HEADER_HEIGHT = 48.dp
private val PANEL_MAX_WIDTH = 640.dp

/** 顶上一行：中间把手，右边打开完整对话。往上拉把手和点右边是同一件事。 */
@Composable
private fun DragHandle(
    handoffReady: Boolean,
    canOpenConversation: Boolean,
    onOpenConversation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 把手是接管的唯一入口：拉到阈值时变宽并染成主色，配合触觉反馈提示松手进入本体。
    val handleWidth by animateDpAsState(
        targetValue = if (handoffReady) 52.dp else 36.dp,
        animationSpec = if (EtaTheme.motion.reduceMotion) androidx.compose.animation.core.snap() else tween(EtaTheme.motion.micro, easing = EtaTheme.motion.standard),
        label = "assistant_handle_width",
    )
    val handleColor by animateColorAsState(
        targetValue = if (handoffReady) EtaTheme.colors.accent else EtaTheme.colors.outlineStrong,
        animationSpec = tween(EtaTheme.motion.micro, easing = EtaTheme.motion.standard),
        label = "assistant_handle_color",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(HEADER_HEIGHT)
            .testTag("eta_assistant_drag_handle"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = handleWidth, height = 4.dp)
                .clip(CircleShape)
                .background(handleColor),
        )
        if (canOpenConversation) EtaIconButton(onOpenConversation, Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)) {
            Icon(EtaSymbols.OpenInNew, stringResource(R.string.overlay_open_conversation), Modifier.size(20.dp),
                tint = EtaTheme.colors.textSecondary)
        }
    }
}

/**
 * First plain user row only, measured at the real assistant UserMessageBubble width.
 * The shared row reserves 16dp outer and 16dp inner horizontal padding, an 80% bubble,
 * 4dp outer + 12dp inner vertical padding, and the list has 8dp bottom padding.
 * Attachments, edited messages and masked rich text keep the normal lazy measurement path.
 */
@Composable
private fun firstQuestionViewportHeight(message: UserMessageUi?, messageWidth: Dp): Float {
    if (message == null || message.images.isNotEmpty() || message.isEdited ||
        message.content.length > 2048) return 0f
    val plain = remember(message.content) {
        val prompt = AgentFileReferencePromptCodec.parse(message.content)
        prompt.request.takeIf { it.isNotBlank() && prompt.references.isEmpty() && SecretMask.find(it).isEmpty() }
    } ?: return 0f
    val density = LocalDensity.current
    val style = EtaTheme.type.body
    val measurer = rememberTextMeasurer()
    return remember(plain, messageWidth, density, style, measurer) {
        with(density) {
            val width = (messageWidth.roundToPx() - 2 * 16.dp.roundToPx()).coerceAtLeast(0)
            val bubble = (width * .8f).roundToInt()
            val textWidth = (bubble - 2 * 16.dp.roundToPx()).coerceAtLeast(1)
            val text = measurer.measure(plain, style = style, constraints = Constraints(maxWidth = textWidth))
            // Same content-fit slack as the settled panel, for rounding and font metrics.
            (HEADER_HEIGHT.roundToPx() + text.size.height + 2 * 4.dp.roundToPx() +
                2 * 12.dp.roundToPx() + 8.dp.roundToPx() + 12.dp.roundToPx()).toFloat()
        }
    }
}

private fun measuredConversationHeightPx(listState: LazyListState): Float? {
    val layout = listState.layoutInfo
    if (layout.totalItemsCount == 0) return null
    val first = layout.visibleItemsInfo.firstOrNull() ?: return null
    val last = layout.visibleItemsInfo.lastOrNull() ?: return null
    if (first.index != 0 || last.index != layout.totalItemsCount - 1) return null
    return (last.offset + last.size - first.offset +
        layout.beforeContentPadding + layout.afterContentPadding).toFloat()
}

private fun assistantBaseHeightPx(
    messages: List<AgentChatMessageUi>,
    fontScale: Float,
    maxHeightPx: Float,
    density: Float,
): Float {
    if (messages.isEmpty()) return 0f
    // 首句一次让出三行。之后只按列表的实际溢出升高。
    val base = if (messages.last() is UserMessageUi) 148f else 208f
    return ((base + (fontScale - 1f).coerceAtLeast(0f) * 176f) * density).coerceAtMost(maxHeightPx)
}


/** 保留消息本身的 Markdown、来源及菜单。过程只在完整对话展开，防止脚印、工具环和胶囊同时动。 */
@Composable
private fun VoiceMessages(
    state: EtaVoiceUiState,
    listening: Boolean,
    list: LazyListState,
    onSuggestionClick: (String) -> Unit,
    modifier: Modifier,
) {
    val rows = remember(state.messages) {
        state.messages.filterNot { it is ThinkingMessageUi || it is ToolActivityMessageUi }
    }
    // 完成统计等提示可以排在回答之后，下一次发问时不沿用上轮的操作。
    val answer = rows.lastOrNull { it is UserMessageUi || it is AgentMessageUi } as? AgentMessageUi
    val playback = LocalSpeechPlayback.current?.state?.collectAsState()?.value
    // 用户向上读时不拉回，跟底时只补当前视口的溢出。
    val scrolling by rememberUpdatedState(state.phase == EtaVoicePhase.PROCESSING && answer != null)
    LaunchedEffect(list) {
        var following = true
        snapshotFlow {
            val info = list.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            val overflow = if (last == null) 0 else last.offset + last.size + info.afterContentPadding - info.viewportEndOffset
            Triple(list.isScrollInProgress, list.canScrollForward, overflow)
        }.collect { (dragging, hasNext, over) ->
            if (dragging) following = !hasNext
            else if (following && scrolling && hasNext && over > 0) {
                androidx.compose.runtime.withFrameNanos { }
                if (!list.isScrollInProgress && list.canScrollForward && scrolling) list.dispatchRawDelta(over.toFloat())
            }
        }
    }
    val waiting = state.phase == EtaVoicePhase.PROCESSING && answer == null && !listening
    val working = state.status is EtaVoiceStatus.RunningTool
    val motion = EtaTheme.motion
    val ink = remember(answer?.id) { Animatable(if (answer != null && !motion.reduceMotion) 0f else 1f) }
    LaunchedEffect(answer?.id) {
        if (ink.value == 0f) {
            ink.animateTo(1f, tween(motion.micro, delayMillis = motion.micro, easing = motion.standard))
        }
    }
    CompositionLocalProvider(LocalMarkdownBodyStyle provides EtaTheme.type.body) {
        LazyColumn(
            state = list, modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 8.dp),
        ) {
            items(rows, key = { it.id }) { message ->
                val part = playback?.sentence?.takeIf { message.id == playback.messageId }
                if (part != null && message is AgentMessageUi && part.end <= message.content.length &&
                    message.content.substring(part.start, part.end).trim() == part.text && plainSpeech(message)) {
                    Text(
                        buildAnnotatedString {
                            append(message.content.substring(0, part.start))
                            withStyle(SpanStyle(background = EtaTheme.colors.brand.copy(alpha = .16f))) {
                                append(message.content.substring(part.start, part.end))
                            }
                            append(message.content.substring(part.end))
                        },
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        style = EtaTheme.type.body, color = EtaTheme.colors.textPrimary,
                    )
                } else ChatMessageItem(message, onSuggestionClick, {}, {}, false,
                    modifier = Modifier.graphicsLayer { alpha = if (message === answer) ink.value else 1f },
                    assistantOverlay = true, showCopyAction = false,
                    showMessageActions = message === answer, messageActionsEnabled = state.phase != EtaVoicePhase.PROCESSING,
                )
            }
            if (waiting) item {
                val description = stringResource(R.string.chat_waiting_reply)
                Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    if (working) Text(stringResource(R.string.task_visual_running),
                        style = EtaTheme.type.footnote, color = EtaTheme.colors.textSecondary)
                    else EtaPawPair(PawMood.Thinking, Modifier.semantics { contentDescription = description }, size = 20.dp)
                }
            }
        }
    }
}

/** 富文本保留它的排版、来源和操作，不用原始 Markdown 覆盖屏幕。 */
private fun plainSpeech(message: AgentMessageUi): Boolean =
    message.images.isEmpty() && message.sources.isEmpty() && message.content.none { it in "\n|*`#[]_~<>" }
