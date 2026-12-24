package io.github.mangi.eta.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon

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
    val latestTrigger by rememberUpdatedState(trigger)
    var pressed by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) }
    // 固定尺寸：空间不够时让文字省略，按钮不变形（§2.3）。
    Box(modifier.requiredSize(48.dp)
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
internal fun ComposerButtonFace(icon: ImageVector, tone: ComposerButtonTone, pressed: Boolean = false, held: Boolean = false) {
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
        // 图标变形：旧图标缩小淡出，新图标带一点回弹地放大出现（麦克风 → 箭头 → 停止）。
        if (icon == EtaSymbols.Stop || icon == EtaSymbols.ArrowUpward) {
            ActionGlyph(StrokeKind.Send, icon == EtaSymbols.Stop, tint, Modifier.size(22.dp))
        } else AnimatedContent(icon, transitionSpec = {
            if (motion.reduceMotion) fadeIn(tween(motion.micro)) togetherWith fadeOut(tween(motion.micro))
            else (fadeIn(tween(motion.short)) + scaleIn(motion.pop(), initialScale = 0.5f)) togetherWith
                (fadeOut(tween(motion.micro)) + scaleOut(tween(motion.micro), targetScale = 0.5f))
        }, label = "composer_button_icon") { shown ->
            Icon(shown, null, Modifier.size(if (shown == EtaSymbols.Stop) 18.dp else 22.dp), tint = tint)
        }
    }
}
