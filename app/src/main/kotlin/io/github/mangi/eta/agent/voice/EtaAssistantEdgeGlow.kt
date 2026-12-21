package io.github.mangi.eta.agent.voice

import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PathMeasure
import android.graphics.PorterDuff
import android.graphics.Shader
import android.view.RoundedCorner
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import io.github.mangi.eta.agent.overlay.ScreenCornerRadii
import io.github.mangi.eta.agent.overlay.screenEdgePath
import io.github.mangi.eta.agent.overlay.segmentOf
import io.github.mangi.eta.agent.overlay.strokePaints
import io.github.mangi.eta.data.model.AppearanceGlowIntensity
import io.github.mangi.eta.ui.theme.EtaGlow
import io.github.mangi.eta.ui.theme.GlowStops
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/*
 * 长按电源键唤起时的光效（2026122107 重做）。
 *
 * 以前从电源键那里推出一大团圆形光晕、右边缘拖一道线、底部铺三团光：光晕边缘看得出是个圆，颜色混在一起发灰，像屏幕脏了。
 * 现在和任务流光用同一种语言——贴着屏幕圆角走的细光：
 * 1. 电源键那一点先亮起一小粒光；
 * 2. 两道光从那里沿屏幕边缘分头走：往下的一道绕过右下角、沿底边走到正中，往上的一道走一小段就淡掉；
 * 3. 光到底边后，屏幕下半圈留一道柔和的边光，底部铺一层很淡的同色光托住面板，听写时慢慢呼吸。
 * 颜色取流光配色（EtaGlow）的浅、中、主三档，不用最深那档（叠在浅色页面上发灰）；换配色当场重画。
 * 减弱动效时直接画第 3 步的静止样子。横屏不走电源键那段，只有第 3 步。
 *
 * 第 3 步的边光带模糊描边，每帧现画很贵（CI 上把语音入口的测试从 1.5 秒拖到 45 秒超时）：
 * 按尺寸和配色画一次进位图（只画下半屏那一条），之后每帧只按呼吸改透明度贴上去。
 */

/** 电源键在屏幕右边缘的高度（从上往下的比例）。 */
private const val POWER_BUTTON_HEIGHT_RATIO = 0.358f
private const val IGNITE_SECONDS = 0.16f
private const val FLOW_START_SECONDS = 0.04f
private const val FLOW_SECONDS = 0.46f
/** 往下那道光走到右下角附近的时刻；麦克风波纹等它到了再起。 */
internal const val ASSISTANT_EDGE_ARRIVAL_MS = 300L
private const val SETTLE_START_SECONDS = 0.26f
private const val SETTLE_SECONDS = 0.44f
private const val ENTRANCE_SECONDS = 0.80f
/** 常驻边光从底边沿两侧往上走到屏幕高度的哪里。 */
private const val REST_TOP_RATIO = 0.55f
/** 常驻边光在侧边上从这里起才到全亮。 */
private const val REST_FULL_RATIO = 0.78f
private const val BAND_HEIGHT_DP = 150f
private const val BAND_ALPHA = 0.42f
private const val BREATH_SECONDS = 3.4f
private const val FALLBACK_CORNER_DP = 28f

@Composable
internal fun EtaAssistantEdgeGlow(
    active: Boolean,
    onEntranceFinished: () -> Unit,
    modifier: Modifier = Modifier,
    strength: Float = 1f,
) {
    val motion = io.github.mangi.eta.ui.theme.EtaTheme.motion
    var firstWakeComplete by remember { mutableStateOf(false) }
    val entranceFinished by rememberUpdatedState(onEntranceFinished)
    val opacity = animateFloatAsState(
        targetValue = if (active || !firstWakeComplete) 1f else 0f,
        animationSpec = tween(if (active || !firstWakeComplete) motion.micro else motion.short, easing = motion.standard),
        label = "assistant_edge_glow",
    )
    var seconds by remember { mutableFloatStateOf(0f) }
    val clock = remember { longArrayOf(0L) }
    LaunchedEffect(active, motion.reduceMotion) {
        if (motion.reduceMotion) {
            seconds = ENTRANCE_SECONDS
            if (!firstWakeComplete) { firstWakeComplete = true; entranceFinished() }
            return@LaunchedEffect
        }
        if (!active && firstWakeComplete) return@LaunchedEffect
        while (isActive) {
            withFrameNanos { now ->
                if (clock[0] == 0L) clock[0] = now
                seconds = (now - clock[0]) / 1_000_000_000f
                if (!firstWakeComplete && seconds >= ENTRANCE_SECONDS) {
                    firstWakeComplete = true
                    entranceFinished()
                }
            }
            if (!active && firstWakeComplete) break
        }
    }
    val view = LocalView.current
    val cornerRadius = remember(view) { screenCornerRadius(view) }
    val geometry = remember { arrayOfNulls<WakeGeometry>(1) }
    val restCache = remember { RestGlowCache() }
    androidx.compose.runtime.DisposableEffect(restCache) { onDispose { restCache.release() } }
    Canvas(modifier.fillMaxSize()) {
        val alpha = (opacity.value * strength).coerceIn(0f, 1f)
        if (alpha <= 0f) return@Canvas
        val stops = EtaGlow.stops
        val radius = cornerRadius ?: (FALLBACK_CORNER_DP * density)
        val geo = geometry[0]?.takeIf { it.matches(size.width, size.height, radius) }
            ?: WakeGeometry(size.width, size.height, radius, density).also { geometry[0] = it }
        val wakeEntry = !motion.reduceMotion && size.height > size.width
        val settle = if (wakeEntry) easeOut(((seconds - SETTLE_START_SECONDS) / SETTLE_SECONDS).coerceIn(0f, 1f)) else 1f
        val breath = if (motion.reduceMotion) 1f else 0.84f + 0.16f * sin(2f * PI.toFloat() * seconds / BREATH_SECONDS)

        if (wakeEntry && seconds < IGNITE_SECONDS) {
            // 1. 电源键那一点亮起一小粒光（只有几十 dp，不是一大团）。
            val ignite = sin(PI.toFloat() * seconds / IGNITE_SECONDS)
            val dot = 26f * density
            val center = Offset(size.width, size.height * POWER_BUTTON_HEIGHT_RATIO)
            drawCircle(
                brush = Brush.radialGradient(listOf(stops.light, stops.mid.copy(alpha = 0.55f), Color.Transparent), center, dot),
                radius = dot,
                center = center,
                alpha = alpha * ignite,
            )
        }
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            if (settle > 0f) restCache.draw(native, geo, stops, alpha * settle * breath, density)
            if (wakeEntry && seconds < FLOW_START_SECONDS + FLOW_SECONDS) native.drawFlows(geo, stops, seconds, alpha, density)
        }
    }
}

/** 屏幕圆角半径（像素）；系统不报时返回 null，由调用处按常见机型估。 */
private fun screenCornerRadius(view: View): Float? {
    val insets = view.rootWindowInsets ?: return null
    return listOf(RoundedCorner.POSITION_BOTTOM_LEFT, RoundedCorner.POSITION_BOTTOM_RIGHT)
        .mapNotNull { insets.getRoundedCorner(it)?.radius?.takeIf { radius -> radius > 0 } }
        .maxOrNull()?.toFloat()
}

private fun easeOut(t: Float): Float = 1f - (1f - t) * (1f - t) * (1f - t)

/** 一种尺寸算一次：屏幕边缘路径、电源键和底边正中在路径上的位置、常驻边光那一段。 */
private class WakeGeometry(val width: Float, val height: Float, val radius: Float, density: Float) {
    val edge: android.graphics.Path = screenEdgePath(width, height, ScreenCornerRadii(radius, radius, radius, radius), density)
    val measure = PathMeasure(edge, true)
    val length = measure.length
    private val pos = FloatArray(2)
    val power = nearest(width, height * POWER_BUTTON_HEIGHT_RATIO)
    private val bottom = nearest(width / 2f, height)
    /** 在电源键那里，沿路径增大的方向是不是往下走：是为 1，否则为 -1。 */
    val down: Float = run {
        measure.getPosTan(wrap(power), pos, null); val y0 = pos[1]
        measure.getPosTan(wrap(power + 4f), pos, null)
        if (pos[1] >= y0) 1f else -1f
    }
    /** 电源键 → 右下角 → 底边正中这条路的长度。 */
    val toBottom: Float = wrap((bottom - power) * down)
    /** 常驻边光：右侧边 [REST_TOP_RATIO] 处 → 右下角 → 底边 → 左下角 → 左侧边同一高度。 */
    val rest: android.graphics.Path = run {
        val right = nearest(width, height * REST_TOP_RATIO)
        val left = nearest(0f, height * REST_TOP_RATIO)
        span(right, wrap((left - right) * down))
    }

    fun matches(w: Float, h: Float, r: Float) = w == width && h == height && r == radius

    fun wrap(d: Float): Float = if (length <= 0f) 0f else ((d % length) + length) % length

    /** 从 [from] 起沿「往下」方向走 [distance] 的一段。 */
    fun span(from: Float, distance: Float): android.graphics.Path =
        if (down > 0f) segmentOf(measure, length, from, from + distance) else segmentOf(measure, length, from - distance, from)

    private fun nearest(x: Float, y: Float): Float {
        if (length <= 0f) return 0f
        var best = 0f
        var bestScore = Float.MAX_VALUE
        val steps = 480
        for (i in 0 until steps) {
            val d = length * i / steps
            measure.getPosTan(d, pos, null)
            val dx = pos[0] - x
            val dy = pos[1] - y
            val score = dx * dx + dy * dy
            if (score < bestScore) { bestScore = score; best = d }
        }
        return best
    }
}

/** 横向：两侧主色、正中最浅（亮在面板正下方）。 */
private fun horizontalColors(geo: WakeGeometry, stops: GlowStops): Shader {
    val colors = intArrayOf(stops.main.toArgb(), stops.mid.toArgb(), stops.light.toArgb(), stops.mid.toArgb(), stops.main.toArgb())
    return LinearGradient(0f, 0f, geo.width, 0f, colors, null, Shader.TileMode.CLAMP)
}

/**
 * 第 3 步画好的位图：屏幕下半那一条（从常驻边光起点往上留出模糊的余量到底边）。
 * 尺寸、圆角、配色变了才重画；离开时回收。
 */
private class RestGlowCache {
    private var bitmap: android.graphics.Bitmap? = null
    private var key: List<Any>? = null
    private var top = 0f
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    fun draw(canvas: android.graphics.Canvas, geo: WakeGeometry, stops: GlowStops, alpha: Float, density: Float) {
        if (alpha <= 0f) return
        val wanted = listOf(geo.width, geo.height, geo.radius, stops.light.toArgb(), stops.mid.toArgb(), stops.main.toArgb())
        if (bitmap == null || key != wanted) {
            release()
            val margin = AppearanceGlowIntensity.STANDARD.haloWidthDp * 3f * density
            top = (geo.height * REST_TOP_RATIO - margin).coerceAtLeast(0f)
            val w = geo.width.toInt().coerceAtLeast(1)
            val h = (geo.height - top).toInt().coerceAtLeast(1)
            bitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).also { target ->
                val offscreen = android.graphics.Canvas(target)
                offscreen.translate(0f, -top)
                offscreen.drawRestGlow(geo, stops, 1f, density)
            }
            key = wanted
        }
        paint.alpha = (alpha * 255).toInt().coerceIn(0, 255)
        canvas.drawBitmap(bitmap!!, 0f, top, paint)
    }

    fun release() {
        bitmap?.recycle()
        bitmap = null
        key = null
    }
}

/** 竖向透明度：[top] 以上全透明，到 [full] 全不透明（只取它的透明度，颜色来自横向渐变）。 */
private fun verticalFade(top: Float, full: Float, peak: Float = 1f): Shader = LinearGradient(
    0f, top, 0f, full,
    intArrayOf(android.graphics.Color.TRANSPARENT, android.graphics.Color.argb((peak * 255).toInt().coerceIn(0, 255), 0, 0, 0)),
    null, Shader.TileMode.CLAMP,
)

/** 第 3 步：下半圈边光 + 底部一层淡光。 */
private fun android.graphics.Canvas.drawRestGlow(geo: WakeGeometry, stops: GlowStops, alpha: Float, density: Float) {
    if (alpha <= 0f) return
    val edgeShader = ComposeShader(horizontalColors(geo, stops),
        verticalFade(geo.height * REST_TOP_RATIO, geo.height * REST_FULL_RATIO), PorterDuff.Mode.DST_IN)
    val (halo, line) = strokePaints(edgeShader, 0, AppearanceGlowIntensity.STANDARD, density, alpha)
    drawPath(geo.rest, halo)
    drawPath(geo.rest, line)
    val band = BAND_HEIGHT_DP * density
    val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = ComposeShader(horizontalColors(geo, stops),
            verticalFade(geo.height - band, geo.height, BAND_ALPHA), PorterDuff.Mode.DST_IN)
        this.alpha = (alpha * 255).toInt().coerceIn(0, 255)
    }
    drawRect(0f, geo.height - band, geo.width, geo.height, bandPaint)
}

/** 第 2 步：从电源键分头走的两道光。 */
private fun android.graphics.Canvas.drawFlows(geo: WakeGeometry, stops: GlowStops, seconds: Float, alpha: Float, density: Float) {
    val t = ((seconds - FLOW_START_SECONDS) / FLOW_SECONDS).coerceIn(0f, 1f)
    if (t <= 0f || t >= 1f || geo.length <= 0f) return
    // 沿右边缘从电源键往下：中间档 → 主色（最浅那档在浅色页面上看不见）。
    val shader = LinearGradient(0f, geo.height * POWER_BUTTON_HEIGHT_RATIO, 0f, geo.height,
        intArrayOf(stops.mid.toArgb(), stops.main.toArgb(), stops.main.toArgb()), null, Shader.TileMode.CLAMP)
    val travel = easeOut(t)
    // 往下：走到底边正中，最后两成里淡掉，交给常驻边光。
    val downHead = geo.toBottom * travel
    val downTail = min(downHead, geo.length * 0.11f)
    val downFade = (1f - ((t - 0.8f) / 0.2f).coerceIn(0f, 1f))
    if (downHead > 0f) {
        val segment = geo.span(geo.wrap(geo.power + geo.down * (downHead - downTail)), downTail)
        val (halo, line) = strokePaints(shader, 0, AppearanceGlowIntensity.STANDARD, density, alpha * downFade, haloScale = 1.25f)
        line.strokeWidth = (AppearanceGlowIntensity.STANDARD.lineWidthDp + 1f) * density
        drawPath(segment, halo)
        drawPath(segment, line)
    }
    // 往上：只走一小段，越走越淡。
    val upHead = geo.toBottom * 0.32f * travel
    val upTail = min(upHead, geo.length * 0.06f)
    val upFade = (1f - t) * (1f - t)
    if (upHead > 0f && upFade > 0f) {
        val start = geo.wrap(geo.power - geo.down * upHead)
        val segment = geo.span(start, upTail)
        val (halo, line) = strokePaints(shader, 0, AppearanceGlowIntensity.STANDARD, density, alpha * upFade)
        drawPath(segment, halo)
        drawPath(segment, line)
    }
}
