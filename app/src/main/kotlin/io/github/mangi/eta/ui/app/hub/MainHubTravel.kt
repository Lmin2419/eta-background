package io.github.mangi.eta.ui.app.hub

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.*
import io.github.mangi.eta.ui.theme.EtaTheme

internal fun hubPosition(x: Float, width: Int, count: Int, rtl: Boolean): Float {
    if (count <= 1 || width <= 0 || !x.isFinite()) return 0f
    val ltr = x * count / width - .5f
    return (if (rtl) count - 1f - ltr else ltr).coerceIn(0f, count - 1f)
}

internal class HubTravel(initial: Int) {
    val position = Animatable(initial.toFloat())
    var finger by mutableStateOf<Float?>(null)
    val value get() = finger ?: released ?: position.value
    var released by mutableStateOf<Float?>(null)
    var tapped by mutableStateOf<Int?>(null)
    fun release() {
        released = finger
        finger = null
    }
}

internal val LocalHubTravel = staticCompositionLocalOf<HubTravel?> { null }

@Composable
internal fun rememberHubTravel(index: Int, count: Int): HubTravel {
    val motion = EtaTheme.motion
    val travel = remember(count) { HubTravel(index) }
    val held by remember(travel) { derivedStateOf { travel.finger != null } }
    LaunchedEffect(travel, index, held, motion.reduceMotion) {
        if (!held) {
            travel.released?.let { travel.position.snapTo(it) }
            travel.released = null
            if (motion.reduceMotion) travel.position.snapTo(index.toFloat())
            else travel.position.animateTo(index.toFloat(), motion.settle())
        }
    }
    return travel
}
