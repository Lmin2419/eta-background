package io.github.mangi.eta.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import io.github.mangi.eta.ui.theme.EtaTheme

internal data class ConversationPaneMotion(
    val progress: Float,
    val foregroundOffset: Float,
    val panelOffset: Float,
)

internal fun conversationPaneMotion(offset: Float, paneWidth: Float): ConversationPaneMotion {
    val width = paneWidth.takeIf { it.isFinite() && it > 0f } ?: 0f
    val displacement = if (offset.isFinite()) offset.coerceIn(0f, width) else 0f
    return ConversationPaneMotion(
        progress = if (width > 0f) displacement / width else 0f,
        foregroundOffset = displacement,
        panelOffset = displacement - width,
    )
}

/** Reveal the newly selected conversation without retaining a second editor during the transition. */
@Composable
internal fun Modifier.conversationSwitchMotion(selectedId: String?): Modifier {
    val motion = EtaTheme.motion
    if (motion.reduceMotion) return this
    val opacity = remember { Animatable(1f) }
    val previousSelection = remember { mutableStateOf(selectedId) }
    LaunchedEffect(selectedId) {
        if (previousSelection.value != selectedId) {
            previousSelection.value = selectedId
            opacity.snapTo(0.72f)
            opacity.animateTo(1f, tween(motion.short, easing = motion.standard))
        }
    }
    val fading by remember { derivedStateOf { opacity.value < 1f } }
    return if (fading) graphicsLayer { alpha = opacity.value } else this
}
