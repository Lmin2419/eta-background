package io.github.mangi.eta.agent.voice

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.ui.markdown.LocalMarkdownBodyStyle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.mangi.eta.ui.theme.EtaElevation
import io.github.mangi.eta.ui.theme.etaElevation
import io.github.mangi.eta.ui.components.EtaBrandMark
import io.github.mangi.eta.ui.theme.EtaTheme
import io.github.mangi.eta.ui.theme.EtaColors
import io.github.mangi.eta.ui.model.UserMessageUi
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.components.AgentConversationMessages
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import kotlin.math.abs
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.anim.folmeSpring
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
)

internal sealed interface EtaVoiceStatus {
    data object InputRequest : EtaVoiceStatus
    data object Reasoning : EtaVoiceStatus
    data object Completed : EtaVoiceStatus
    data class RunningTool(val name: String) : EtaVoiceStatus
    data class Failed(val detail: String?) : EtaVoiceStatus
    data object Stopped : EtaVoiceStatus
}

internal data class EtaVoicePanelColors(
    val content: Color,
    val input: Color,
    val focusedInput: Color,
    val inputPrimary: Color,
    val inputSecondary: Color,
    val inputTertiary: Color,
    val tertiary: Color,
    val panelStroke: Color,
    val chipStroke: Color,
    val scrim: Color,
)

internal fun etaVoicePanelColors(palette: EtaColors) = EtaVoicePanelColors(
    content = palette.surfaceRaised, input = palette.surface, focusedInput = palette.surface,
    inputPrimary = palette.textPrimary, inputSecondary = palette.textSecondary,
    inputTertiary = palette.textTertiary, tertiary = palette.textTertiary,
    panelStroke = palette.outline, chipStroke = palette.outline, scrim = palette.scrim,
)

@Composable
private fun rememberEtaVoicePanelColors(): EtaVoicePanelColors {
    val palette = EtaTheme.colors
    return remember(palette) { etaVoicePanelColors(palette) }
}

/** Presentation-only slice; the full conversation remains available through Open conversation. */
internal fun recentAssistantRounds(messages: List<AgentChatMessageUi>): List<AgentChatMessageUi> {
    val start = messages.indices.filter { messages[it] is UserMessageUi }.takeLast(3).firstOrNull() ?: 0
    return messages.subList(start, messages.size)
}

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
    val colors = rememberEtaVoicePanelColors()
    val motion = EtaTheme.motion
    val recentState = remember(state) { state.copy(messages = recentAssistantRounds(state.messages)) }
    val keyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    var composerHeightPx by remember(density) { mutableIntStateOf(with(density) { 160.dp.roundToPx() }) }
    val entryProgress = remember { Animatable(0f) }
    val entryAlpha = remember { Animatable(0f) }
    val scrimProgress = remember { Animatable(0f) }
    val contentVisible = recognitionEnabled != null && (recognitionEnabled || entranceComplete)
    val contentReady by rememberUpdatedState(onContentReady)
    // 面板从底部的光里升上来（2026122107）：语音 24dp、打字 16dp；减弱动效时不移动。
    val textEntryOffsetPx = with(density) {
        when {
            motion.reduceMotion -> 0f
            recognitionEnabled == false -> 16.dp.toPx()
            else -> 24.dp.toPx()
        }
    }
    val exitProgress = remember { Animatable(1f) }
    val exitFinished by rememberUpdatedState(onExitFinished)
    val screenHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp
    val exitOffsetPx = with(density) { (if (motion.reduceMotion) 0.dp else if (handoffRunning) -screenHeight * 0.65f else 28.dp).toPx() }
    LaunchedEffect(exitRequested) {
        if (exitRequested) {
            keyboard?.hide()
            exitProgress.animateTo(0f, tween(if (handoffRunning) motion.long else motion.exitDuration(380), easing = motion.accelerate))
            exitFinished()
        }
    }

    LaunchedEffect(exitRequested) {
        if (exitRequested) return@LaunchedEffect
        if (!motion.reduceMotion) delay(motion.short.toLong())
        scrimProgress.animateTo(1f, tween(motion.medium, easing = motion.emphasizedDecelerate))
    }

    LaunchedEffect(contentVisible, exitRequested) {
        if (!contentVisible || exitRequested) return@LaunchedEffect
        coroutineScope {
            launch {
                entryAlpha.animateTo(1f, tween(
                    durationMillis = motion.long,
                    easing = motion.emphasizedDecelerate,
                ))
            }
            launch {
                entryProgress.animateTo(1f,
                    if (motion.reduceMotion) androidx.compose.animation.core.snap() else spring(dampingRatio = motion.dampingRatio, stiffness = motion.stiffness))
            }
        }
        // 焦点会主动唤起 IME；必须等显现和位移都结束，不能在仍透明时交出输入焦点。
        contentReady()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = exitProgress.value }
            .drawBehind {
                // 蒙层上淡下浓（2026122107）：整屏一样的灰盖在浅色页面上显得脏，上面留得更亮，面板那里最暗。
                val scrim = colors.scrim
                val alpha = scrim.alpha * scrimProgress.value
                drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to scrim.copy(alpha = alpha * 0.4f),
                    0.55f to scrim.copy(alpha = alpha * 0.75f),
                    1f to scrim.copy(alpha = alpha),
                ))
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

        val glowAppearance = io.github.mangi.eta.ui.app.LocalAppearanceSettings.current
        if (glowAppearance.runtimeGlowEnabled) EtaAssistantEdgeGlow(
            active = (speech.active || !entranceComplete) && !exitRequested,
            onEntranceFinished = onEntranceFinished,
            // 流光亮度开关已删，固定柔和档（和任务流光一致），不读旧设置。
            strength = io.github.mangi.eta.data.model.AppearanceGlowIntensity.SOFT.wakeAlpha,
        )
        else LaunchedEffect(entranceComplete) {
            // Text entry must not wait for an animation that the user has disabled.
            if (!entranceComplete) onEntranceFinished()
        }


        if (contentVisible) BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = entryAlpha.value
                    translationY = (1f - entryProgress.value) * textEntryOffsetPx +
                        (1f - exitProgress.value) * exitOffsetPx
                    if (handoffRunning && exitRequested && !motion.reduceMotion) {
                        scaleX = 0.4f + 0.6f * exitProgress.value
                        scaleY = 0.4f + 0.6f * exitProgress.value
                    }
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
                input = input,
                speech = speech,
                recognitionEnabled = recognitionEnabled == true,
                inputFocusRequestKey = inputFocusRequestKey,
                onInputFocus = onInputFocus,
                onMicrophone = onMicrophone,
                onCancelSpeech = onCancelSpeech,
                onFinishSpeech = onFinishSpeech,
                onDownloadModel = onDownloadModel,
                onOpenSpeechSettings = onOpenSpeechSettings,
                onKeyboard = onKeyboard,
                colors = colors,
                canOpenConversation = canOpenConversation,
                handoffRunning = handoffRunning,
                baseContentHeightPx = assistantBaseHeightPx(
                    messages = state.messages,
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
private fun BoxScope.AssistantPanel(
    state: EtaVoiceUiState,
    speechLevel: () -> Float,
    onComposerMeasured: (Int) -> Unit,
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
    colors: EtaVoicePanelColors,
    canOpenConversation: Boolean,
    handoffRunning: Boolean,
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
    val minimumContentHeightPx = with(density) { 140.dp.toPx() }.coerceAtMost(maxContentHeightPx)
    val dragHandleHeightPx = with(density) { 38.dp.toPx() }
    val contentFitSlackPx = with(density) { 12.dp.toPx() }
    val mediumHeightPx = baseContentHeightPx +
        (maxContentHeightPx - baseContentHeightPx) * 0.58f
    val hasMessages = state.messages.isNotEmpty()
    val latestMessageId = state.messages.lastOrNull()?.id
    val targetHeightPx = if (hasMessages) {
        if (settledHeightPx <= 0f) baseContentHeightPx
        else settledHeightPx.coerceIn(minimumContentHeightPx, maxContentHeightPx)
    } else {
        0f
    }
    val motion = EtaTheme.motion
    val height = remember { Animatable(targetHeightPx) }
    val animatedHeightPx = height.value
    LaunchedEffect(targetHeightPx, draggedHeightPx == null, settleSequence) {
        if (draggedHeightPx != null) return@LaunchedEffect
        height.animateTo(targetHeightPx, if (motion.reduceMotion) androidx.compose.animation.core.snap()
            else spring(dampingRatio = motion.dampingRatio, stiffness = motion.stiffness))
    }
    val messageRevealProgress = animateFloatAsState(
        targetValue = if (hasMessages) 1f else 0f,
        animationSpec = if (hasMessages) {
            tween(motion.medium, easing = motion.emphasizedDecelerate)
        } else {
            tween(motion.micro, easing = motion.standard)
        },
        label = "assistant_message_reveal",
    )
    val currentAnimatedHeight = rememberUpdatedState(animatedHeightPx)
    val sheetHeightPx = draggedHeightPx ?: animatedHeightPx
    val visibleSheetHeightPx = (sheetHeightPx - imeOverlapPx * 0.42f)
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

    LaunchedEffect(hasMessages, minimumContentHeightPx, maxContentHeightPx) {
        settledHeightPx = if (hasMessages) {
            if (settledHeightPx <= 0f) baseContentHeightPx
            else settledHeightPx.coerceIn(minimumContentHeightPx, maxContentHeightPx)
        } else {
            autoExpandSuppressed = false
            fittedReplyId = null
            0f
        }
    }
    LaunchedEffect(state.phase, latestMessageId) {
        if (state.phase == EtaVoicePhase.PROCESSING) fittedReplyId = null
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
                if (nextHeight != null) settledHeightPx = nextHeight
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

    val messageRevealOffsetPx = with(density) { if (motion.reduceMotion) 0f else 8.dp.toPx() }
    val sheetShape = EtaTheme.shapes.radiusXl
    Column(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            // IME 已由系统逐帧插值；布局阶段直接消费，避免组合阶段旧值或二次动画造成追赶。
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom))
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .offset(y = with(density) { sheetTranslationPx.toDp() })
            .etaElevation(EtaElevation.E3, sheetShape)
            .clip(sheetShape)
            .drawBehind {
                drawRect(
                    colors.content.copy(
                        alpha = colors.content.alpha,
                    ),
                )
            }
            .border(
                width = 1.dp,
                color = colors.panelStroke,
                shape = sheetShape,
            ),
    ) {
        if (!hasMessages) Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.Center) {
            EtaBrandMark(Modifier.align(Alignment.CenterStart).padding(start = 16.dp).size(24.dp))
            Box(Modifier.size(36.dp, 4.dp).clip(CircleShape).background(colors.tertiary))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(with(density) { visibleSheetHeightPx.toDp() })
                .nestedScroll(nestedScrollConnection),
        ) {
            DragHandle(
                colors = colors,
                handoffReady = handoffReady,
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
            Box(
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer {
                        alpha = messageRevealProgress.value
                        translationY = (1f - messageRevealProgress.value) * messageRevealOffsetPx
                    },
            ) {
                if (hasMessages) {
                    CompositionLocalProvider(LocalMarkdownBodyStyle provides EtaTheme.type.body) {
                    AgentConversationMessages(
                        visibleMessages = state.messages,
                        scrollState = listState,
                        isStreaming = state.phase == EtaVoicePhase.PROCESSING,
                        bottomInset = 8.dp,
                        keepBottomAnchored = keepBottomAnchored,
                        onBottomAnchorChanged = { keepBottomAnchored = it },
                        assistantOverlay = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                    }
                }
            }
        }
        EtaAssistantSuggestions(
            onSuggestionClick = onSuggestionClick,
            colors = colors,
            visible = !hasMessages && state.phase == EtaVoicePhase.READY && !speech.active,
        )
        AssistantComposer(
            state = state,
            speechLevel = speechLevel,
            canOpenConversation = canOpenConversation,
            onOpenConversation = onOpenConversation,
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
            keyboardVisible = keyboardVisible,
            colors = colors,
            onInputChange = onInputChange,
            onSubmit = onSubmit,
            onStop = onStop,
            modifier = Modifier
                .fillMaxWidth().onSizeChanged { onComposerMeasured(it.height) }
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = 10.dp,
                ),
        )
    }
}

@Composable
private fun DragHandle(
    colors: EtaVoicePanelColors,
    handoffReady: Boolean,
    modifier: Modifier = Modifier,
) {
    // 把手是接管的唯一入口：拉到阈值时变宽并染成主色，配合触觉反馈提示松手进入本体。
    val handleWidth by animateDpAsState(
        targetValue = if (handoffReady) 52.dp else 36.dp,
        animationSpec = if (EtaTheme.motion.reduceMotion) androidx.compose.animation.core.snap() else tween(EtaTheme.motion.micro, easing = EtaTheme.motion.standard),
        label = "assistant_handle_width",
    )
    val handleColor by animateColorAsState(
        targetValue = if (handoffReady) MiuixTheme.colorScheme.primary else colors.tertiary,
        animationSpec = tween(EtaTheme.motion.micro, easing = EtaTheme.motion.standard),
        label = "assistant_handle_color",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .testTag("eta_assistant_drag_handle"),
        contentAlignment = Alignment.Center,
    ) {
        EtaBrandMark(Modifier.align(Alignment.CenterStart).padding(start = 16.dp).size(24.dp))
        Box(
            modifier = Modifier
                .size(width = handleWidth, height = 4.dp)
                .clip(CircleShape)
                .background(handleColor),
        )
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
    maxHeightPx: Float,
    density: Float,
): Float {
    if (messages.isEmpty()) return 0f
    // 回复增量只改变列表内容，不重新估算浮窗高度，避免与跟底滚动互相追赶。
    return (304f * density).coerceAtMost(maxHeightPx)
}
