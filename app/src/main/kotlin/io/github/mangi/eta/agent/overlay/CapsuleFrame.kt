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
        val text = paint(context)
        val chrome = RING_INSET_DP + RING_DP + 8 + 16 + MARGIN_SIDE_DP * 2 + 12
        val tail = trailing?.let { text.measureText(it) + 10 * density } ?: 0f
        return ceil(text.measureText(label) + tail + chrome * density).toInt()
            .coerceIn(ceil(96 * density).toInt(), ceil(340 * density).toInt())
            .coerceAtMost(availablePx)
    }

    /** 脚注字号（13sp 中等粗细）下这句话多宽。窗口定宽用。 */
    fun textWidthPx(context: Context, text: String?): Int = if (text == null) 0 else ceil(paint(context).measureText(text)).toInt()

    private fun paint(context: Context) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13f * context.resources.displayMetrics.density * context.resources.configuration.fontScale.coerceAtLeast(1f)
        typeface = Typeface.create(Typeface.DEFAULT, 500, false)
    }
}

/** 胶囊窗口的三档：收起、往下冒出一行字（只有灵动岛有）、展开成卡片。 */
internal enum class CapsuleLevel { Small, Line, Card }

/**
 * 胶囊窗口的大小：按 [CapsuleLevel] 分档，动画只在窗口里面画（2026122203 定的规矩）。
 * 要变大时马上变大，要变小时等里面的动画走完再变小——先变小会把还在缩的药丸切掉一截。
 * 窗口里透明的地方也会挡住下面应用的触摸，所以不能一直停在大的那一档。
 */
internal class CapsuleFrame(
    private val handler: Handler = Handler(Looper.getMainLooper()),
    private val size: (CapsuleLevel) -> IntSize,
    private val apply: (IntSize) -> Unit,
) {
    /** 从点开那一刻起，到收起的动画走完为止。 */
    var open = false
        private set
    /** 正冒着一行字。 */
    private var line = false
    /** 手指按在岛上，多半马上要点开。 */
    private var primed = false
    /** 应用全屏了，胶囊收着：窗口只剩一像素高，什么都不挡，但还能知道状态栏什么时候回来。 */
    private var tucked = false
    var current = IntSize.Zero
        private set
    private val level get() = if (open || primed) CapsuleLevel.Card else if (line) CapsuleLevel.Line else CapsuleLevel.Small
    private val wanted get() = size(level).let { if (tucked) IntSize(it.width, 1) else it }
    private val shrink = Runnable { move(wanted) }
    private val unprime = Runnable { primed = false; fit() }

    /**
     * 新窗口，返回初始大小。[open] 要和界面这会儿的样子一致：窗口被拆掉重建（回到 PANG、息屏、折叠）时
     * 卡片可能还开着，这时按收起档建窗口，整张卡片就会被塞进一小块里，剩一个白方框（2026-12-22 真机反馈）。
     */
    fun start(open: Boolean = false): IntSize {
        stop()
        this.open = open
        current = size(level)
        return current
    }

    fun stop() {
        handler.removeCallbacks(shrink)
        handler.removeCallbacks(unprime)
        open = false
        primed = false
        line = false
        tucked = false
    }

    /**
     * 手指刚按下：先把窗口放到展开那么高。真正点开时窗口已经就位，动画第一帧不用等系统重排。
     * 按了没点开（滑走了），过一会儿再缩回去。
     */
    fun prime() {
        if (open || tucked) return
        primed = true
        fit()
        handler.removeCallbacks(unprime)
        handler.postDelayed(unprime, PRIME_MS)
    }

    fun open() {
        open = true
        primed = false
        handler.removeCallbacks(unprime)
        fit()
    }

    /** 收起的动画走完了。 */
    fun settled() {
        open = false
        fit()
        // 应用全屏时等岛缩回去的动画走完（[fit] 里定了时）；平时动画已经走完，马上变小。
        if (!tucked) { handler.removeCallbacks(shrink); move(wanted) }
    }

    /** 应用进了全屏 / 退出全屏。 */
    fun tuck(hidden: Boolean) {
        if (tucked == hidden) return
        tucked = hidden
        fit()
    }

    /** 冒出一行字 / 收回去。 */
    fun line(showing: Boolean) {
        if (line == showing) return
        line = showing
        fit()
    }

    /** 内容变了（换了一句话、多了一个任务）：按现在这一档重新算。 */
    fun fit() {
        val next = wanted
        val room = IntSize(maxOf(current.width, next.width), maxOf(current.height, next.height))
        move(room)
        // 连续流式更新不能一直推迟收窗，透明处会挡住底下的应用。
        // shrink 在执行时重新读取 wanted；反向展开则取消。
        if (next == room) handler.removeCallbacks(shrink)
        else if (!handler.hasCallbacks(shrink)) handler.postDelayed(shrink, SHRINK_DELAY_MS)
    }

    private fun move(next: IntSize) {
        if (next == current) return
        current = next
        apply(next)
    }

    companion object {
        /** 药丸宽度的动画约 300ms 收尾，留一点余量。 */
        const val SHRINK_DELAY_MS = 450L
        const val PRIME_MS = 900L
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
