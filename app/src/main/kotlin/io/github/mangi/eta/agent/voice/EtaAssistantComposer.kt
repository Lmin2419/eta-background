package io.github.mangi.eta.agent.voice

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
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
import io.github.mangi.eta.ui.components.ComposerButtonFace
import io.github.mangi.eta.ui.components.ComposerButtonTone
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
    transcriptInk: () -> Float = { 1f },
) {
    val colors = EtaTheme.colors
    val processing = state.phase == EtaVoicePhase.PROCESSING
    val canSubmit = input.isNotBlank() && !processing
    val startedAt = remember(speech.active) { SystemClock.uptimeMillis() }
    val action = when {
        speech.phase == EtaSpeechPhase.RECOGNIZING -> ComposerButton.CancelSpeech
        speech.active -> ComposerButton.FinishSpeech
        state.interruptible -> ComposerButton.Interrupt
        processing -> ComposerButton.StopTask
        canSubmit || !recognitionEnabled -> ComposerButton.Send
        else -> ComposerButton.Speak
    }
    Column(modifier) {
        if (state.interruptHint && state.interruptible) {
            Text(stringResource(R.string.voice_interruption_interrupt_info), Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                style = EtaTheme.type.footnote, color = colors.textSecondary)
        }
        if (recognitionEnabled) EtaSpeechFeedback(speech, onDownloadModel, onOpenSpeechSettings)
        if (speech.active) Box(Modifier.graphicsLayer { alpha = transcriptInk() }) { SpeechTranscript(speech, input) }
        Row(
            Modifier.fillMaxWidth()
                .then(if (speech.active || processing) Modifier else Modifier.background(
                    if (colors.isDark) colors.controlFill else colors.surfaceSunken, EtaTheme.shapes.radiusLg,
                ))
                .padding(4.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            // 任务等待只交给回答位置的小脚印，按钮的位置始终不变。
            val thinking = processing && input.isBlank() && !speech.active
            if (state.interruptible) {
                EtaIconButton(onStop) {
                    Icon(EtaSymbols.Stop, stringResource(R.string.action_stop), Modifier.size(20.dp), tint = colors.textSecondary)
                }
                Text(stringResource(R.string.voice_interruption_interrupt), Modifier.weight(1f).align(Alignment.CenterVertically)
                    .clickable(role = Role.Button) { onMicrophone(false) }
                    .padding(horizontal = 4.dp, vertical = 14.dp), color = colors.textSecondary, style = EtaTheme.type.subhead)
            } else if (speech.active || thinking) {
                if (speech.active) EtaIconButton(onKeyboard) {
                    Icon(EtaSymbols.Keyboard, stringResource(R.string.voice_use_keyboard), Modifier.size(22.dp), tint = colors.textSecondary)
                }
                Box(Modifier.weight(1f).height(48.dp).padding(start = 4.dp, end = 10.dp), contentAlignment = Alignment.Center) {
                    if (speech.active) AssistantWaveform(
                        speech.phase != EtaSpeechPhase.RECOGNIZING, speechLevel, Modifier.fillMaxWidth().height(28.dp),
                    )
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
                    ComposerButton.Interrupt, ComposerButton.Speak -> { { onMicrophone(false) } }
                },
                onHoldStart = { onMicrophone(true) },
                onHoldEnd = onFinishSpeech,
                onHoldCancel = onCancelSpeech,
            )
        }
    }
}

/** 听写只给完整行，识别中的长句保留末尾。 */
@Composable
private fun SpeechTranscript(speech: EtaSpeechState, text: String) {
    val colors = EtaTheme.colors
    val style = EtaTheme.type.title3.copy(lineBreak = LineBreak.Simple)
    val motion = EtaTheme.motion
    var displayed by remember { mutableStateOf(text) }
    LaunchedEffect(text) {
        // 引擎偶尔先撤销末尾几个字再送修订，保留这半拍，避免整行先收后放。
        if (displayed.length > text.length && displayed.startsWith(text) && !motion.reduceMotion) {
            kotlinx.coroutines.delay(motion.micro.toLong())
        }
        displayed = text
    }
    val limit = if (LocalDensity.current.fontScale > 1.4f) 6 else 5
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp)) {
        if (speech.phase == EtaSpeechPhase.RECOGNIZING || speech.holdToTalk) {
            Text(stringResource(if (speech.holdToTalk) R.string.voice_release_to_send else R.string.voice_recognizing),
                Modifier.padding(bottom = 8.dp), color = colors.textSecondary, style = EtaTheme.type.footnote,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val measurer = rememberTextMeasurer()
        val words = displayed.ifBlank { stringResource(R.string.voice_say_something) }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = constraints.maxWidth
            val tail = remember(words, style, width, limit, measurer) {
                val layout = measurer.measure(words, style, constraints = Constraints(maxWidth = width))
                if (layout.lineCount <= limit) words else words.substring(layout.getLineStart(layout.lineCount - limit))
            }
            Text(tail, Modifier.fillMaxWidth(), color = if (displayed.isBlank()) colors.textTertiary else colors.textPrimary,
                style = style, maxLines = limit, overflow = TextOverflow.Ellipsis)
        }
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
    Interrupt(EtaSymbols.Mic, R.string.voice_interruption_interrupt),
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
    val haptics = LocalHapticFeedback.current
    val label = stringResource(action.label)
    val currentClick by rememberUpdatedState(onClick)
    val currentHoldAvailable by rememberUpdatedState(action == ComposerButton.Speak)
    val currentHoldStart by rememberUpdatedState(onHoldStart)
    val currentHoldEnd by rememberUpdatedState(onHoldEnd)
    val currentHoldCancel by rememberUpdatedState(onHoldCancel)
    var pressed by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .size(48.dp)
            .testTag("voice-primary-action")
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
        ComposerButtonFace(action.icon, if (enabled) ComposerButtonTone.Primary else ComposerButtonTone.Disabled,
            pressed, held, singleContour = true)
    }
}
