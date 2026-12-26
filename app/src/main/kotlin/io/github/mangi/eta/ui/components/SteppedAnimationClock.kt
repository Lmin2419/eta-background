package io.github.mangi.eta.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.util.lerp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.flow.collectLatest

/** 装饰动画步进：约 30fps，与刷新率无关；屏幕低于 30Hz 时随屏逐帧推进，不再二次降频。 */
internal const val DecorativeStepNanos = 1_000_000_000L / 30

/**
 * 窗口内共享的装饰动画时钟。任一节点失效都会让整个窗口重绘，因此呼吸、扫光等运行期循环动画共用一个帧源：
 * 有订阅者时单个帧循环按帧时钟差值累计（随系统动画时长缩放），每跨过一个步进才发布新值，所有订阅者同帧失效；
 * 无订阅者即停表。系统移除动画（缩放为 0）时 [timeNanos] 为 null，订阅方显示静态值。
 */
@Stable
internal class SteppedAnimationClock {
    var timeNanos: Long? by mutableStateOf(0L)
        private set
    private var subscribers by mutableIntStateOf(0)
    var frameNanos: Long? by mutableStateOf(0L)
        private set
    private var smoothSubscribers = 0
    private var elapsedNanos = 0L
    private var remainder = 0L
    val hasSubscribers by derivedStateOf { subscribers > 0 }

    // 时长倍率只影响相位，不改变装饰动画的重画频率。低于 30Hz 时也只发一次。
    fun advance(delta: Long, scale: Float, fullRate: Boolean = true) {
        elapsedNanos += (delta / scale.toDouble()).toLong()
        if (fullRate) frameNanos = elapsedNanos
        remainder += delta
        if (remainder >= DecorativeStepNanos) {
            remainder %= DecorativeStepNanos
            timeNanos = elapsedNanos
        }
    }

    fun startOffset(clocked: Boolean): Long =
        (if (clocked) SystemClock.uptimeMillis() * 1_000_000L else 0L) - elapsedNanos

    @Composable
    fun Subscribe(fullRate: Boolean) {
        DisposableEffect(this, fullRate) {
            subscribers += 1
            if (fullRate && ++smoothSubscribers == 1) frameNanos = elapsedNanos
            onDispose {
                if (fullRate) smoothSubscribers -= 1
                subscribers -= 1
            }
        }
    }

    suspend fun run() {
        // 时长缩放是快照状态：系统切换「移除动画」时立即停表或恢复
        val durationScale = coroutineContext[MotionDurationScale]
        // 首次读取会启动系统缩放监听并写入状态，必须在 snapshotFlow 的只读快照之外先读一次
        durationScale?.scaleFactor
        snapshotFlow { durationScale?.scaleFactor ?: 1f }.collectLatest { scale ->
            if (scale <= 0f) {
                timeNanos = null
                frameNanos = null
                return@collectLatest
            }
            var lastFrame = withInfiniteAnimationFrameNanos { it }
            while (true) {
                val frame = withInfiniteAnimationFrameNanos { it }
                advance((frame - lastFrame).coerceAtLeast(0L), scale, smoothSubscribers > 0)
                lastFrame = frame
            }
        }
    }
}

internal val LocalSteppedAnimationClock = staticCompositionLocalOf<SteppedAnimationClock?> { null }

/** 每个 Compose 根（Activity、浮层）提供一个时钟。 */
@Composable
internal fun rememberSteppedAnimationClock(): SteppedAnimationClock {
    LocalSteppedAnimationClock.current?.let { return it }
    val view = LocalView.current
    val clock = remember(view) { SteppedAnimationClock() }
    if (clock.hasSubscribers && windowIsVisible(view)) {
        LaunchedEffect(clock) { clock.run() }
    }
    return clock
}

// 浮窗常常没有焦点，不能用焦点代替可见性。只在有动画时监听亮灭屏。
@Composable
private fun windowIsVisible(view: View): Boolean {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (!lifecycle.isAtLeast(Lifecycle.State.STARTED)) return false
    val context = view.context
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    var visible by remember(view) { mutableStateOf(false) }
    DisposableEffect(view) {
        fun update() {
            visible = view.isShown && view.windowVisibility == View.VISIBLE && power?.isInteractive != false
        }
        val layout = ViewTreeObserver.OnGlobalLayoutListener { update() }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = update()
        }
        val filter = IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        view.viewTreeObserver.addOnGlobalLayoutListener(layout)
        update()
        onDispose {
            context.unregisterReceiver(receiver)
            view.viewTreeObserver.removeOnGlobalLayoutListener(layout)
        }
    }
    return visible
}

@Stable
internal class LoopViewport(view: View) {
    var visible by mutableStateOf(false)
        private set
    val modifier = Modifier.onGloballyPositioned {
        val bounds = it.boundsInWindow()
        visible = !bounds.isEmpty && bounds.right > 0f && bounds.bottom > 0f &&
            bounds.left < view.width && bounds.top < view.height
    }
}

@Composable
internal fun rememberLoopViewport(): LoopViewport {
    val view = LocalView.current
    return remember(view) { LoopViewport(view) }
}

/**
 * 订阅共享时钟的循环相位 [0, 1)，系统关闭动画时为 null。只应在绘制阶段读取，避免逐步重组。
 */
@Composable
internal fun rememberSteppedPhase(
    periodMs: Int,
    fullRate: Boolean = false,
    clocked: Boolean = false,
): State<Float?> {
    if (EtaTheme.motion.reduceMotion) return remember { mutableStateOf<Float?>(null) }
    val clock = LocalSteppedAnimationClock.current ?: rememberSteppedAnimationClock()
    clock.Subscribe(fullRate)
    return remember(clock, periodMs, fullRate, clocked) {
        val offset = if (fullRate) clock.startOffset(clocked) else 0L
        derivedStateOf {
            val time = if (fullRate) clock.frameNanos else clock.timeNanos
            time?.let { steppedPhase(it + offset, periodMs) }
        }
    }
}

/** 往返呼吸，只在 [active] 时订阅时钟；返回值在绘制阶段读取，关闭动画时停在 [maxAlpha]。 */
@Composable
internal fun rememberDrawPhasePulse(
    active: Boolean,
    minAlpha: Float = 0.55f,
    maxAlpha: Float = 1f,
    halfPeriodMs: Int = EtaTheme.motion.activityPulse,
    easing: Easing = FastOutSlowInEasing,
): State<Float>? {
    if (!active || EtaTheme.motion.reduceMotion) return null
    val phase = rememberSteppedPhase(2 * halfPeriodMs)
    return remember(phase, minAlpha, maxAlpha, easing) {
        derivedStateOf { phase.value?.let { pulseAlpha(it, minAlpha, maxAlpha, easing) } ?: maxAlpha }
    }
}

internal fun steppedPhase(timeNanos: Long, periodMs: Int): Float {
    val periodNanos = periodMs * 1_000_000L
    return Math.floorMod(timeNanos, periodNanos).toFloat() / periodNanos
}

/** 往返呼吸：相位前半程渐亮、后半程渐暗，与 Reverse 模式的 tween 曲线一致。 */
internal fun pulseAlpha(phase: Float, minAlpha: Float, maxAlpha: Float = 1f, easing: Easing = FastOutSlowInEasing): Float {
    val forward = if (phase < 0.5f) phase * 2f else 2f - phase * 2f
    return lerp(minAlpha, maxAlpha, easing.transform(forward))
}
