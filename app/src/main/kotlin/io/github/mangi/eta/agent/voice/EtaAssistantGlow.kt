package io.github.mangi.eta.agent.voice

import android.os.PowerManager
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.geometry.Size
import android.view.Surface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.union
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.EtaGlow
import io.github.mangi.eta.ui.theme.EtaTheme

/** 右侧实体键，随显示方向转到相应屏幕边缘。Android 没有通用的实体键位置 API。 */
internal fun voiceLaunchPoint(rotation: Int): Offset = when (rotation) {
    Surface.ROTATION_90 -> Offset(.358f, 0f)
    Surface.ROTATION_180 -> Offset(0f, .642f)
    Surface.ROTATION_270 -> Offset(.642f, 1f)
    else -> Offset(1f, .358f)
}

/** 只画一团连续的光，从电源键展开到底缘。静音时无帧时钟，随音量的变化与波形共用输入。 */
@Composable
internal fun EtaAssistantGlow(
    active: Boolean,
    onEntranceFinished: () -> Unit,
    modifier: Modifier = Modifier,
    strength: Float = 1f,
    level: () -> Float = { 0f },
    panelHeight: () -> Int = { 0 },
) {
    val motion = EtaTheme.motion
    val dark = EtaTheme.colors.isDark
    val context = LocalContext.current
    val saving = remember(context) { context.getSystemService(PowerManager::class.java).isPowerSaveMode }
    val origin = voiceLaunchPoint(LocalView.current.display?.rotation ?: Surface.ROTATION_0)
    val still = motion.reduceMotion || saving
    val density = LocalDensity.current
    val insets = WindowInsets.ime.union(WindowInsets.navigationBars)
    val landing = remember { Animatable(if (still) 1f else 0f) }
    val finished by rememberUpdatedState(onEntranceFinished)
    val awake by rememberUpdatedState(active)
    LaunchedEffect(Unit) {
        if (!still) {
            landing.animateTo(1f, tween(motion.long, easing = LinearEasing))
            // 光收住再交接输入焦点。短暂停留不用帧时钟，退出会取消等待。
            kotlinx.coroutines.delay(motion.short.toLong())
        }
        if (awake) finished()
    }
    val opacity = animateFloatAsState(if (active) 1f else 0f, motion.calm(), label = "voice-edge")
    val amplitude = animateFloatAsState(
        if (still || !active) 0f else level().coerceIn(0f, 1f), motion.calm(), label = "voice-level",
    )
    val tone = EtaGlow.stops.main
    // 归一化的渐变只在换配色时重建，变换画布即可复用着色器。
    val spot = remember(tone) {
        Brush.radialGradient(
            0f to tone, .3f to tone.copy(alpha = .76f), .6f to tone.copy(alpha = .3f),
            .8f to tone.copy(alpha = .08f), 1f to tone.copy(alpha = 0f),
            center = Offset.Zero, radius = 1f,
        )
    }
    Canvas(modifier.fillMaxSize()) {
        val p = landing.value.coerceIn(0f, 1f)
        val volume = amplitude.value
        val alpha = opacity.value * strength * (if (dark) .62f else .54f) * (if (saving) .5f else 1f)
        if (alpha <= 0f) return@Canvas
        val spreading = p * p * (3f - 2f * p)
        val x = size.width * (origin.x + (.5f - origin.x) * spreading * spreading)
        val from = origin.y * size.height
        val inset = insets.getBottom(density).coerceAtMost(panelHeight().coerceAtLeast(0))
        val bottom = size.height - inset - 8.dp.toPx()
        val y = from + (bottom - from) * (1f - (1f - p) * (1f - p))
        val radius = 36.dp.toPx()
        val rx = radius + (size.width.coerceAtMost(640.dp.toPx()) * .60f - radius) * spreading
        val ry = radius + (16.dp.toPx() * (1f + volume) - radius) * spreading
        withTransform({ translate(x, y); scale(rx, ry, Offset.Zero) }) {
            drawRect(spot, Offset(-1f, -1f), Size(2f, 2f),
                alpha = alpha * (.9f + volume * .1f))
        }
    }
}
