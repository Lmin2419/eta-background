package io.github.mangi.eta.agent.overlay

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil

/** 两种悬浮胶囊（手机任务、电脑任务）共用的尺寸：窗口按它定大小，画的时候按它留边。 */
internal object CapsuleMetrics {
    const val EXPANDED_WIDTH_DP = 360
    /** 药丸四周留给投影的空：上面少一点，贴近状态栏；下面多一点，投影是往下落的。 */
    const val MARGIN_TOP_DP = 4
    const val MARGIN_BOTTOM_DP = 10
    const val MARGIN_SIDE_DP = 10
    /** 圆环的直径，和它离药丸边缘的距离：40 高的药丸里正好四周等距。 */
    const val RING_DP = 22
    const val RING_INSET_DP = 9

    /** 收起时那一行的高度：平时 40dp，字号放大时跟着长（18sp 行高，中文实际多占 1dp 多，再留一点）。 */
    fun headerHeightDp(fontScale: Float): Float = maxOf(40f, 18f * fontScale.coerceAtLeast(1f) + 18f)

    fun collapsedHeightDp(fontScale: Float): Int = MARGIN_TOP_DP + MARGIN_BOTTOM_DP + ceil(headerHeightDp(fontScale)).toInt()

    /** 收起时窗口要多宽：按那句话量，至少装得下，最多不超过 [availablePx]。真正的药丸由界面自己贴着字画。 */
    fun collapsedWidthPx(context: Context, label: String, trailing: String?, availablePx: Int): Int {
        val density = context.resources.displayMetrics.density
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 13f * density * context.resources.configuration.fontScale.coerceAtLeast(1f)
            typeface = Typeface.create(Typeface.DEFAULT, 500, false)
        }
        val chrome = RING_INSET_DP + RING_DP + 8 + 16 + MARGIN_SIDE_DP * 2 + 12
        val tail = trailing?.let { text.measureText(it) + 10 * density } ?: 0f
        return ceil(text.measureText(label) + tail + chrome * density).toInt()
            .coerceIn(ceil(96 * density).toInt(), ceil(340 * density).toInt())
            .coerceAtMost(availablePx)
    }
}

/**
 * 胶囊窗口的大小：分「收起」「展开」两档，动画只在窗口里面画（2026122203 定的规矩）。
 * 要变大时马上变大，要变小时等里面的动画走完再变小——先变小会把还在缩的药丸切掉一截。
 * 窗口里透明的地方也会挡住下面应用的触摸，所以不能一直停在大的那一档。
 */
internal class CapsuleFrame(
    private val handler: Handler = Handler(Looper.getMainLooper()),
    private val size: (open: Boolean) -> IntSize,
    private val apply: (IntSize) -> Unit,
) {
    /** 从点开那一刻起，到收起的动画走完为止。 */
    var open = false
        private set
    var current = IntSize.Zero
        private set
    private val shrink = Runnable { move(size(open)) }

    /** 新窗口：从收起档开始，返回初始大小。 */
    fun start(): IntSize {
        stop()
        current = size(false)
        return current
    }

    fun stop() {
        handler.removeCallbacks(shrink)
        open = false
    }

    fun open() {
        open = true
        fit()
    }

    /** 收起的动画走完了。 */
    fun settled() {
        open = false
        handler.removeCallbacks(shrink)
        move(size(false))
    }

    /** 内容变了（换了一句话、多了一个任务）：按现在这一档重新算。 */
    fun fit() {
        val next = size(open)
        val room = IntSize(maxOf(current.width, next.width), maxOf(current.height, next.height))
        move(room)
        handler.removeCallbacks(shrink)
        if (next != room) handler.postDelayed(shrink, SHRINK_DELAY_MS)
    }

    private fun move(next: IntSize) {
        if (next == current) return
        current = next
        apply(next)
    }

    companion object {
        /** 药丸宽度的动画约 300ms 收尾，留一点余量。 */
        const val SHRINK_DELAY_MS = 450L
    }
}

/**
 * 窗口大小一变，居中的胶囊左边缘就跟着挪。系统默认会替它播一段「移动动画」，并且先把旧画面挪过去、再等新画面，
 * 收起时就会有大一号的影子闪一下（2026-12-22 真机反馈）。关掉以后系统把「换位置」和「换画面」放在同一帧里做。
 */
internal fun WindowManager.LayoutParams.resizeInOneFrame() {
    if (Build.VERSION.SDK_INT >= 34) {
        setCanPlayMoveAnimation(false)
        return
    }
    // Android 13 上同一个开关还没有公开方法；拿不到时只是退回系统默认的动画。
    runCatching {
        val flags = WindowManager.LayoutParams::class.java.getField("privateFlags")
        flags.setInt(this, flags.getInt(this) or PRIVATE_FLAG_NO_MOVE_ANIMATION)
    }
}

private const val PRIVATE_FLAG_NO_MOVE_ANIMATION = 0x40
