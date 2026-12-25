package io.github.mangi.eta.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.EtaMotion
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon

internal val ComposerActionTargetSize = 48.dp

internal enum class ComposerAction { Microphone, Send, Stop, Queue, Disabled }

internal fun resolveComposerAction(streaming: Boolean, compacting: Boolean, hasContent: Boolean): ComposerAction = when {
    compacting -> if (streaming) ComposerAction.Stop else ComposerAction.Disabled
    streaming -> if (hasContent) ComposerAction.Queue else ComposerAction.Stop
    hasContent -> ComposerAction.Send
    else -> ComposerAction.Microphone
}

/** Long press arms an action; only an uncancelled release inside the target commits it. */
@Composable
internal fun ComposerActionButton(
    action: ComposerAction,
    label: String,
    longPressLabel: String,
    onClick: () -> Unit,
    onHoldStart: () -> Unit,
    onHoldEnd: (Boolean) -> Unit,
    onAccessibleLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val click by rememberUpdatedState(onClick)
    val holdStart by rememberUpdatedState(onHoldStart)
    val holdEnd by rememberUpdatedState(onHoldEnd)
    val accessibleLongClick by rememberUpdatedState(onAccessibleLongClick)
    val enabled = action != ComposerAction.Disabled
    val supportsHold = action == ComposerAction.Queue || action == ComposerAction.Microphone
    val haptics = rememberEtaHaptics()
    val trigger = { haptics.tick(); click() }
    // Only guard repeated submits. A deliberate stop, mic press or hold remains available immediately.
    val submit = rememberSinglePress(trigger)
    val latestTrigger by rememberUpdatedState(
        if (action == ComposerAction.Send || action == ComposerAction.Queue) submit else trigger,
    )
    var pressed by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) }
    // 固定尺寸：空间不够时让文字省略，按钮不变形（§2.3）。
    Box(modifier.requiredSize(ComposerActionTargetSize)
        .semantics {
            role = Role.Button
            contentDescription = label
            if (!enabled) disabled()
            onClick { if (enabled) latestTrigger(); enabled }
            if (enabled && supportsHold) onLongClick(longPressLabel) { accessibleLongClick(); true }
        }
        .onKeyEvent { event ->
            if (enabled && event.type == KeyEventType.KeyUp && (event.key == Key.Enter || event.key == Key.Spacebar)) {
                latestTrigger(); true
            } else false
        }.focusable(enabled)
        .pointerInput(action, enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                pressed = true
                try {
                    if (!supportsHold) {
                        waitForUpOrCancellation()?.let { it.consume(); latestTrigger() }
                    } else {
                        var settled = false
                        val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            waitForUpOrCancellation().also { settled = true }
                        }
                        if (settled) {
                            up?.let { it.consume(); latestTrigger() }
                        } else {
                            var released = false
                            try {
                                held = true
                                holdStart()
                                waitForUpOrCancellation()?.let { it.consume(); released = true }
                            } finally { holdEnd(released) }
                        }
                    }
                } finally { pressed = false; held = false }
            }
        }, contentAlignment = Alignment.Center) {
        // 34 号第 3 节：能发就是黑底箭头（排队也是发，下面的排队条会说明），在跑是黑底停止，没字时只是一个麦克风图标。
        ComposerButtonFace(
            icon = when (action) {
                ComposerAction.Send, ComposerAction.Queue, ComposerAction.Disabled -> EtaSymbols.ArrowUpward
                ComposerAction.Stop -> EtaSymbols.Stop
                ComposerAction.Microphone -> EtaSymbols.Mic
            },
            tone = when (action) {
                ComposerAction.Microphone -> if (held) ComposerButtonTone.Primary else ComposerButtonTone.Plain
                ComposerAction.Disabled -> ComposerButtonTone.Disabled
                else -> ComposerButtonTone.Primary
            },
            pressed = pressed, held = held,
        )
    }
}

internal enum class ComposerButtonTone { Primary, Plain, Disabled }

/**
 * 输入条右边那颗圆钮的样子，首页、对话页、唤醒面板共用一份（34 号第 3 节）：
 * 没事可做时只有图标；能发、能停时黑色圆底弹出来；按下缩一点，按住说话时反过来长大。
 */
@Composable
internal fun ComposerButtonFace(
    icon: ImageVector, tone: ComposerButtonTone, pressed: Boolean = false, held: Boolean = false,
    singleContour: Boolean = false,
) {
    val colors = EtaTheme.colors
    val motion = EtaTheme.motion
    val fill by animateColorAsState(when (tone) {
        ComposerButtonTone.Primary -> colors.primaryButton
        ComposerButtonTone.Plain -> colors.primaryButton.copy(alpha = 0f)
        ComposerButtonTone.Disabled -> colors.controlFill
    }, tween(motion.short), label = "composer_button_fill")
    // 圆底出现时从小一圈弹到位，消失时原路缩回；减弱动效时只换颜色。
    val disc by animateFloatAsState(if (tone == ComposerButtonTone.Plain && !motion.reduceMotion) 0.6f else 1f,
        motion.pop(), label = "composer_button_disc")
    val scale by animateFloatAsState(if (held) 1.16f else if (pressed) 0.92f else 1f,
        if (pressed) motion.pressDown() else motion.pressRelease(), label = "composer_button_scale")
    val tint = when (tone) {
        ComposerButtonTone.Primary -> colors.onPrimaryButton
        ComposerButtonTone.Plain -> colors.textSecondary
        ComposerButtonTone.Disabled -> colors.textQuiet
    }
    Box(Modifier.requiredSize(40.dp).graphicsLayer { scaleX = scale; scaleY = scale }, contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().graphicsLayer { scaleX = disc; scaleY = disc }.background(fill, CircleShape))
        if (icon == EtaSymbols.Mic || icon == EtaSymbols.Stop || icon == EtaSymbols.ArrowUpward) {
            ComposerActionInk(icon, tint, singleContour)
        } else AnimatedContent(icon, transitionSpec = {
            if (motion.reduceMotion) fadeIn(tween(motion.micro)) togetherWith fadeOut(tween(motion.micro))
            else (fadeIn(tween(motion.short)) + scaleIn(motion.pop(), initialScale = 0.5f)) togetherWith
                (fadeOut(tween(motion.micro)) + scaleOut(tween(motion.micro), targetScale = 0.5f))
        }, label = "composer_button_icon") { shown ->
            Icon(shown, null, Modifier.size(if (shown == EtaSymbols.Stop) 18.dp else 22.dp), tint = tint)
        }
    }
}

/** 话筒沿用原轮廓变化，箭头和停止方块同向移动。反向时从当前进度接着走。 */
@Composable
private fun ComposerActionInk(icon: ImageVector, tint: Color, singleContour: Boolean) {
    val motion = EtaTheme.motion
    val target = when (icon) {
        EtaSymbols.Mic -> -1f
        EtaSymbols.Stop -> 1f
        else -> 0f
    }
    if (motion.reduceMotion) {
        ActionStroke(StrokeKind.Composer, tint, Modifier.size(22.dp), null) { target }
        return
    }
    val phase = remember { Animatable(target) }
    LaunchedEffect(target) {
        if (phase.value == target) return@LaunchedEffect
        val toMic = target < 0f || phase.value < 0f
        phase.animateTo(target, if (toMic) motion.calm()
            else tween(EtaMotion.SendSwitchMillis, easing = LinearEasing))
    }
    if (singleContour) {
        // The voice panel is simultaneously growing. Keep its real button legible
        // as one centered morph; the phase/callback is still the same current action.
        ActionStroke(StrokeKind.Composer, tint, Modifier.size(22.dp), null) { phase.value }
        return
    }
    // 控制在 40dp 圆底内，移动半径加半个图标的距离，终点完全离开可见区。
    Box(Modifier.requiredSize(40.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
        val glyph = Modifier.size(22.dp)
        ActionStroke(StrokeKind.Composer, tint, glyph.graphicsLayer {
            val p = phase.value.coerceIn(0f, 1f)
            translationY = -31.dp.toPx() * p
            alpha = if (p >= 1f) 0f else 1f
        }, null) { phase.value.coerceIn(-1f, 0f) }
        ActionStroke(StrokeKind.Send, tint, glyph.graphicsLayer {
            val p = phase.value.coerceIn(0f, 1f)
            translationY = 31.dp.toPx() * (1f - p)
            alpha = if (p <= 0f) 0f else 1f
        }, null) { 1f }
    }
}
