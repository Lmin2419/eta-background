package io.github.mangi.eta.agent.overlay

import android.graphics.BlurMaskFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PathMeasure
import android.graphics.SweepGradient
import io.github.mangi.eta.data.model.AppearanceGlowIntensity

/** 手机任务的流光窗口正亮着时，电脑任务的流光让开，免得同一处画两个光圈。 */
internal object AmbientGlowRegistry {
    val phoneGlowShowing = kotlinx.coroutines.flow.MutableStateFlow(false)
}

/**
 * 运行流光只有一种：屏幕四周。只在 AI 拿着屏幕操作权（正在动你眼前的屏幕）时亮：接管时跑一遍开场流光，
 * 交还屏幕或任务结束时亮一下再暗下去。后台干活不亮，进度看流体云 / 实况通知（2026121102）。
 * 旧版的摄像头光圈、顶部光条设置仍能从偏好里读出，但不再使用。
 */
internal object AmbientGlowPolicy {
    const val START_SWEEP_MS = 1100
    const val END_PULSE_MS = 900
}

internal fun edgeShader(colors: IntArray, width: Float, height: Float, rotation: Float, centerX: Float = width / 2f, centerY: Float = height / 2f) =
    SweepGradient(centerX, centerY, colors, null).apply {
        setLocalMatrix(Matrix().apply { setRotate(rotation, centerX, centerY) })
    }

/** 外层柔光 + 内层亮线，共用一个渐变，看起来是一体的光带。 */
internal fun strokePaints(
    shader: android.graphics.Shader?,
    color: Int,
    intensity: AppearanceGlowIntensity,
    density: Float,
    alpha: Float,
    haloScale: Float = 1f,
): Pair<Paint, Paint> {
    val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = intensity.haloWidthDp * haloScale * density
        maskFilter = BlurMaskFilter(intensity.haloWidthDp * haloScale * 0.85f * density, BlurMaskFilter.Blur.NORMAL)
        if (shader != null) this.shader = shader else this.color = color
        this.alpha = (intensity.haloAlpha * alpha * 255).toInt().coerceIn(0, 255)
    }
    val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = intensity.lineWidthDp * density
        strokeCap = Paint.Cap.ROUND
        if (shader != null) this.shader = shader else this.color = color
        this.alpha = (intensity.lineAlpha * alpha * 255).toInt().coerceIn(0, 255)
    }
    return halo to line
}

/**
 * 开始提示：两道光从顶边正中（摄像头那里）分头沿屏幕边缘跑一圈，在底边会合后淡出。
 * [progress] 0→1。
 */
internal fun android.graphics.Canvas.drawStartSweep(
    edge: android.graphics.Path,
    width: Float,
    progress: Float,
    colors: IntArray,
    intensity: AppearanceGlowIntensity,
    density: Float,
) {
    if (progress <= 0f || progress >= 1f) return
    val measure = PathMeasure(edge, true)
    val length = measure.length
    if (length <= 0f) return
    val origin = topCenterDistance(measure, width)
    val head = progress * length / 2f
    val tail = minOf(head, length * 0.12f)
    val fade = (1f - progress).coerceIn(0f, 1f).let { kotlin.math.sqrt(it) }
    val shader = edgeShader(colors, width, width, 0f)
    val (halo, line) = strokePaints(shader, 0, intensity, density, fade)
    line.strokeWidth = (intensity.lineWidthDp + 0.5f) * density
    for (direction in intArrayOf(1, -1)) {
        val end = origin + direction * head
        val start = end - direction * tail
        val segment = segmentOf(measure, length, minOf(start, end), maxOf(start, end))
        drawPath(segment, halo)
        drawPath(segment, line)
    }
}

/** 结束提示：屏幕四周的细光亮起再暗下去一次（像呼吸一下）。[progress] 0→1。 */
internal fun android.graphics.Canvas.drawEndPulse(
    edge: android.graphics.Path,
    width: Float,
    height: Float,
    progress: Float,
    colors: IntArray,
    intensity: AppearanceGlowIntensity,
    density: Float,
) {
    if (progress <= 0f || progress >= 1f) return
    val alpha = kotlin.math.sin(progress * Math.PI).toFloat()
    val (halo, line) = strokePaints(edgeShader(colors, width, height, progress * 90f), 0, intensity, density, alpha)
    drawPath(edge, halo)
    drawPath(edge, line)
}

/** 路径上离顶边中点最近的位置（路径起点因机型而异，这里采样找）。 */
private fun topCenterDistance(measure: PathMeasure, width: Float): Float {
    val length = measure.length
    val pos = FloatArray(2)
    var best = 0f
    var bestScore = Float.MAX_VALUE
    val steps = 240
    for (i in 0 until steps) {
        val d = length * i / steps
        measure.getPosTan(d, pos, null)
        val score = kotlin.math.abs(pos[0] - width / 2f) + pos[1] * 4f
        if (score < bestScore) { bestScore = score; best = d }
    }
    return best
}

/** 取闭合路径上 [from, to] 一段，跨过起点时分两段拼起来。 */
private fun segmentOf(measure: PathMeasure, length: Float, from: Float, to: Float): android.graphics.Path {
    val out = android.graphics.Path()
    fun wrap(d: Float) = ((d % length) + length) % length
    val a = wrap(from)
    val b = wrap(to)
    if (to - from >= length) { measure.getSegment(0f, length, out, true); return out }
    if (a <= b) measure.getSegment(a, b, out, true)
    else { measure.getSegment(a, length, out, true); measure.getSegment(0f, b, out, true) }
    return out
}
