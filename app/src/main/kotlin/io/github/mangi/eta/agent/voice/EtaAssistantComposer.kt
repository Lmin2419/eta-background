package io.github.mangi.eta.agent.voice

import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaAnimatedVisibility
import io.github.mangi.eta.ui.components.EtaIconButton
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.flow.first
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

/** 刚开始听就点到按钮（唤醒时手指还没抬稳）不算「说完了」。 */
private const val FINISH_GUARD_MS = 400L

/**
 * 面板底部的输入条（2026122205 重做，34 号第 2 节）：打字和说话是同一条。
 * 说话时文字框原地换成波形，说的话用大一号的字写在上面；右边那颗黑色圆钮始终是同一颗，按住说话时不会被换掉。
 */
@Composable
internal fun AssistantComposer(
    state: EtaVoiceUiState,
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
    onInputChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    speechLevel: () -> Float = { 0f },
) {
    val colors = EtaTheme.colors
    val processing = state.phase == EtaVoicePhase.PROCESSING
    val canSubmit = input.isNotBlank() && !processing
    val startedAt = remember(speech.active) { SystemClock.uptimeMillis() }
    val action = when {
        speech.phase == EtaSpeechPhase.RECOGNIZING -> ComposerButton.CancelSpeech
        speech.active -> ComposerButton.FinishSpeech
        processing -> ComposerButton.StopTask
        canSubmit || !recognitionEnabled -> ComposerButton.Send
        else -> ComposerButton.Speak
    }
    Column(modifier) {
        if (recognitionEnabled) EtaSpeechFeedback(speech, onDownloadModel, onOpenSpeechSettings)
        EtaAnimatedVisibility(speech.active) {
            SpeechTranscript(speech, input, large = state.messages.isEmpty())
        }
        Row(
            Modifier.fillMaxWidth()
                .background(if (colors.isDark) colors.controlFill else colors.surfaceSunken, EtaTheme.shapes.radiusXl)
                .padding(4.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            if (speech.active) {
                EtaIconButton(onKeyboard) {
                    Icon(EtaSymbols.Keyboard, stringResource(R.string.voice_use_keyboard), Modifier.size(22.dp), tint = colors.textSecondary)
                }
                Box(Modifier.weight(1f).height(48.dp).padding(start = 4.dp, end = 10.dp), contentAlignment = Alignment.Center) {
                    AssistantWaveform(speech.phase != EtaSpeechPhase.RECOGNIZING, speechLevel, Modifier.fillMaxWidth().height(28.dp))
                }
            } else {
                AssistantTextField(input, onInputChange, enabled = !processing, inputFocusRequestKey, onInputFocus,
                    onSend = { if (canSubmit) onSubmit() }, Modifier.weight(1f))
            }
            AssistantTrailingButton(
                action = action,
                enabled = speech.active || recognitionEnabled || canSubmit || processing,
                onClick = when (action) {
                    ComposerButton.CancelSpeech -> onCancelSpeech
                    ComposerButton.FinishSpeech -> { { if (SystemClock.uptimeMillis() - startedAt >= FINISH_GUARD_MS) onFinishSpeech() } }
                    ComposerButton.StopTask -> onStop
                    ComposerButton.Send -> onSubmit
                    ComposerButton.Speak -> { { onMicrophone(false) } }
                },
                onHoldStart = { onMicrophone(true) },
                onHoldEnd = onFinishSpeech,
                onHoldCancel = onCancelSpeech,
            )
        }
    }
}

/** 说话时输入条上面那块：一行小字说明状态，下面是正在认出来的话；太长时停在最后几行。 */
@Composable
private fun SpeechTranscript(speech: EtaSpeechState, text: String, large: Boolean) {
    val colors = EtaTheme.colors
    val scroll = rememberScrollState()
    LaunchedEffect(text) { withFrameNanos { }; scroll.scrollTo(scroll.maxValue) }
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = if (large) 8.dp else 4.dp, bottom = if (large) 18.dp else 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.Image(painterResource(R.drawable.ic_eta_mark), null, Modifier.size(18.dp))
            Text(stringResource(when {
                speech.phase == EtaSpeechPhase.RECOGNIZING -> R.string.voice_recognizing
                speech.holdToTalk -> R.string.voice_release_to_send
                else -> R.string.voice_listening
            }), Modifier.padding(start = 8.dp), color = colors.textSecondary, style = EtaTheme.type.subhead,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            text.ifBlank { stringResource(R.string.voice_say_something) },
            Modifier.fillMaxWidth().padding(top = if (large) 10.dp else 6.dp).heightIn(max = if (large) 128.dp else 80.dp).verticalScroll(scroll),
            color = if (text.isBlank()) colors.textTertiary else colors.textPrimary,
            style = if (large) EtaTheme.type.title3 else EtaTheme.type.body,
        )
    }
}

@Composable
private fun AssistantTextField(
    input: String,
    onInputChange: (String) -> Unit,
    enabled: Boolean,
    focusRequestKey: Int,
    onInputFocus: () -> Unit,
    onSend: () -> Unit,
    modifier: Modifier,
) {
    val colors = EtaTheme.colors
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val windowInfo = LocalWindowInfo.current
    LaunchedEffect(focusRequestKey, enabled) {
        if (focusRequestKey < 0 || !enabled) return@LaunchedEffect
        // 输入栏挂载且浮窗取得焦点后再连接 IME，避免动画切换时请求落在尚不存在的输入框上。
        withFrameNanos { }
        snapshotFlow { windowInfo.isWindowFocused }.first { it }
        focusRequester.requestFocus()
        withFrameNanos { }
        keyboard?.show()
    }
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        value = input,
        onValueChange = onInputChange,
        modifier = modifier
            .onFocusChanged {
                if (it.isFocused && !focused) onInputFocus()
                focused = it.isFocused
            }
            .focusRequester(focusRequester),
        enabled = enabled,
        textStyle = EtaTheme.type.body.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { onSend() }),
        maxLines = 4,
        decorationBox = { field ->
            Box(Modifier.heightIn(min = 48.dp).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), contentAlignment = Alignment.CenterStart) {
                if (input.isEmpty()) Text(stringResource(R.string.voice_input_hint), color = colors.textTertiary,
                    style = EtaTheme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                field()
            }
        },
    )
}

private enum class ComposerButton(val icon: ImageVector, val label: Int) {
    Speak(EtaSymbols.Mic, R.string.voice_tap_to_speak),
    Send(EtaSymbols.ArrowUpward, R.string.voice_send),
    FinishSpeech(EtaSymbols.ArrowUpward, R.string.voice_finish_speech),
    CancelSpeech(EtaSymbols.Stop, R.string.action_stop),
    StopTask(EtaSymbols.Stop, R.string.action_stop),
}

/**
 * 输入条右边的圆钮。空闲时长按进入按住说话：松手发送，手指移出按钮取消；
 * 长按触发后不再派发点击，避免松手时又按旧状态开始一次新的录音。
 */
@Composable
private fun AssistantTrailingButton(
    action: ComposerButton,
    enabled: Boolean,
    onClick: () -> Unit,
    onHoldStart: () -> Unit,
    onHoldEnd: () -> Unit,
    onHoldCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = EtaTheme.colors
    val motion = EtaTheme.motion
    val haptics = LocalHapticFeedback.current
    val label = stringResource(action.label)
    val currentClick by rememberUpdatedState(onClick)
    val currentHoldAvailable by rememberUpdatedState(action == ComposerButton.Speak)
    val currentHoldStart by rememberUpdatedState(onHoldStart)
    val currentHoldEnd by rememberUpdatedState(onHoldEnd)
    val currentHoldCancel by rememberUpdatedState(onHoldCancel)
    var pressed by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) }
    // 按下缩一点；按住说话时反过来长大，松手弹回。
    val scale by animateFloatAsState(if (held) 1.16f else if (pressed) 0.92f else 1f,
        if (pressed) motion.pressDown() else motion.pressRelease(), label = "assistant_button_scale")
    val fill by animateColorAsState(if (enabled) colors.primaryButton else colors.controlFill, tween(motion.short), label = "assistant_button_fill")
    Box(
        modifier = modifier
            .size(48.dp)
            // 手势检测不产生无障碍动作；读屏用户只需要点击语义，按住说话依赖触摸时长不适合读屏。
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = label
                if (!enabled) disabled()
                onClick { if (enabled) currentClick(); enabled }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    var holding = false
                    try {
                        val down = awaitFirstDown()
                        down.consume()
                        pressed = true
                        // Pair distinguishes an actual cancellation (null Up) from timeout.
                        val early = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            waitForUpOrCancellation() to true
                        }
                        if (early != null) {
                            early.first?.let { it.consume(); currentClick() }
                        } else {
                            if (currentHoldAvailable) {
                                holding = true
                                held = true
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                currentHoldStart()
                            }
                            val up = waitForUpOrCancellation()
                            if (up != null && holding) {
                                up.consume()
                                holding = false
                                currentHoldEnd()
                            }
                        }
                    } finally {
                        pressed = false
                        held = false
                        // Native CANCEL, an out-of-bounds move, disable or detach never sends.
                        if (holding) currentHoldCancel()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(42.dp).graphicsLayer { scaleX = scale; scaleY = scale }.background(fill, CircleShape), contentAlignment = Alignment.Center) {
            androidx.compose.animation.AnimatedContent(action.icon, transitionSpec = {
                if (motion.reduceMotion) fadeIn(tween(motion.micro)) togetherWith fadeOut(tween(motion.micro))
                else (fadeIn(tween(motion.short)) + scaleIn(motion.pop(), initialScale = 0.5f)) togetherWith
                    (fadeOut(tween(motion.micro)) + scaleOut(tween(motion.micro), targetScale = 0.5f))
            }, label = "assistant_button_icon") { icon ->
                Icon(icon, null, Modifier.size(if (icon == EtaSymbols.Stop) 18.dp else 22.dp),
                    tint = if (enabled) colors.onPrimaryButton else colors.textQuiet)
            }
        }
    }
}
