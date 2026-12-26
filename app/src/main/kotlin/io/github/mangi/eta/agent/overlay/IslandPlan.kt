package io.github.mangi.eta.agent.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.ui.unit.IntSize
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.config.Prefs
import kotlin.math.abs
import kotlin.math.roundToInt

/** 岛的左右边，从窗口中线量起（左边是负数）。 */
internal data class IslandSpan(val left: Int, val right: Int) {
    val width: Int get() = right - left
    /** 以中线对称的窗口要多宽才装得下。总是偶数：三档窗口的中线才落在同一个像素上。 */
    val windowWidth: Int get() = 2 * maxOf(abs(left), abs(right))
}

/**
 * 灵动岛的尺寸（2026122206）：状态栏里一颗围着摄像头的黑色小岛，左右两翼一样宽，左边圆环、右边步数；
 * 点开时卡片停在状态栏下面。状态栏里永远只有这颗小岛，时间和系统图标不会被盖住。
 *
 * 所有位置都从「窗口中线」量起。摄像头在正中时中线就是它；内屏的摄像头偏右时，中线往左让，卡片才放得下。
 * 中线从收起到展开都不变，窗口只改大小不改位置，内容在屏幕上就不会跳。
 *
 * @param windowCenterX 窗口中线在屏幕上的位置
 * @param top 岛的上边在屏幕上的位置
 * @param holeX 摄像头圆心，从窗口中线量起
 * @param holeY 摄像头圆心，从岛的上边量起；圆环和步数都和它对齐
 * @param gap 给摄像头空出来的宽度（两边各多留一点）
 * @param band 岛的高度
 * @param dropTop 滴下来的那一块停在哪，从岛的上边量起：在状态栏下面，和岛之间留一条缝
 * @param covered 状态栏在岛的上面一层，点岛等于点状态栏（纯血鸿蒙的卓易通，见 [CapsulePlacement]）。这时岛下面一直挂着
 * 一句短话，整句都在状态栏下面，点它展开
 */
internal data class IslandPlan(
    val windowCenterX: Int, val top: Int, val holeX: Int, val holeY: Int,
    val gap: Int, val band: Int, val dropTop: Int, val cardWidth: Int, val density: Float, val covered: Boolean = false,
    /** 旧系统拿不到局部触摸接口，收起的岛另用一扇窄窗口。与状态栏是否盖住它无关。 */
    val compactWindow: Boolean = false,
) {
    private fun px(dp: Int): Int = (dp * density).roundToInt()

    /** 刚冒出来时只有摄像头那么大。 */
    val seed: IslandSpan get() = IslandSpan(holeX - gap / 2, holeX + gap / 2)
    val card: IslandSpan get() = IslandSpan(-cardWidth / 2, cardWidth - cardWidth / 2)

    /** 一翼多宽：放得下圆环，也放得下 [tail] 宽的字。两边取同一个数，岛才始终以摄像头为中心。 */
    fun wing(tail: Int, attention: Boolean = false): Int {
        val extra = if (attention && !covered) px(WING_INSET_DP) else 0
        return minOf(px(TAIL_MAX_DP), maxOf(px(RING_DP), tail) + extra) + px(WING_INSET_DP)
    }

    fun small(wing: Int): IslandSpan = IslandSpan(holeX - gap / 2 - wing, holeX + gap / 2 + wing)

    /** 滴下来的一块 [width] 宽，尽量在摄像头正下方，两边不超出卡片的范围。 */
    fun under(width: Int): IslandSpan {
        val fitted = width.coerceAtMost(cardWidth)
        val left = (holeX - fitted / 2).coerceIn(card.left, card.right - fitted)
        return IslandSpan(left, left + fitted)
    }

    /** 滴下来的那句话最多多宽，不算两边留的空。一直挂着的要短，别挡住下面应用的标题栏。 */
    val lineRoom: Int get() = if (covered) px(HINT_MAX_DP) else cardWidth - 2 * px(LINE_SIDE_DP)

    companion object {
        const val RING_DP = 20
        const val WING_INSET_DP = 8
        /** 步数最多多宽（「12/20」大约 36dp）：再宽就会碰到时间和系统图标。 */
        const val TAIL_MAX_DP = 44
        /** 一句话左右、上下各留多少。 */
        const val LINE_SIDE_DP = 18
        const val LINE_PAD_DP = 8
        /** 只给手指多留一点余地，短话的字和黑底仍按原大小画。 */
        const val LINE_TOUCH_DP = 44
        /** 一直挂着的那句话最多多宽：十来个字。 */
        private const val HINT_MAX_DP = 144
        /** 弹簧到头会冲过一点点再回来，窗口比卡片四周多留这么多，不切到它。 */
        const val SLACK_DP = 6
        private const val CARD_WIDTH_DP = 344
        /** 卡片离屏幕两边至少留多少。 */
        private const val CARD_SIDE_DP = 12
        private const val AIR_DP = 5
        private const val EDGE_DP = 2
        private const val DROP_GAP_DP = 6

        /**
         * [statusBar] 是状态栏的高度。摄像头太靠边、两翼放不下时返回 null，胶囊改放状态栏下面。
         * [covered]：状态栏在岛的上面一层，会抢走点击。滴下来的那句话紧贴着岛，不再往下空一条缝，少占一点屏幕。
         */
        fun of(hole: CameraHole, screenWidth: Int, density: Float, statusBar: Int, covered: Boolean = false): IslandPlan? {
            fun px(dp: Int) = (dp * density).roundToInt()
            val reach = hole.width / 2 + px(AIR_DP + TAIL_MAX_DP + WING_INSET_DP)
            if (hole.centerX < reach || screenWidth - hole.centerX < reach) return null
            val wanted = maxOf(hole.height + 2 * px(5), px(34))
            val room = hole.centerY - wanted / 2 - px(EDGE_DP)
            // 孔贴着顶边（水滴屏）时岛的上边不能跑出屏幕：上边停在顶边，下边照样包住孔。
            val top = if (room >= 0) hole.centerY - wanted / 2 else px(EDGE_DP)
            val band = if (room >= 0) wanted else maxOf(wanted, hole.centerY + hole.height / 2 + px(5) - top)
            val card = minOf(px(CARD_WIDTH_DP), screenWidth - 2 * px(CARD_SIDE_DP)).coerceAtLeast(2).let { it - it % 2 }
            val low = px(CARD_SIDE_DP) + card / 2
            val high = screenWidth - px(CARD_SIDE_DP) - card / 2
            val center = if (low >= high) screenWidth / 2 else hole.centerX.coerceIn(low, high)
            return IslandPlan(windowCenterX = center, top = top, holeX = hole.centerX - center, holeY = hole.centerY - top,
                gap = hole.width + 2 * px(AIR_DP), band = band, dropTop = maxOf(band + if (covered) 0 else px(DROP_GAP_DP), statusBar + px(2) - top),
                cardWidth = card, density = density, covered = covered)
        }
    }
}

/**
 * 胶囊摆在哪：围着摄像头（[island] 不为空），或者状态栏下面居中的药丸。
 * 岛盖在状态栏上，只有无障碍浮层能在那里接到点击；悬浮窗权限画的窗口在状态栏下面一层，点不到，所以退回药丸。
 *
 * 纯血鸿蒙的卓易通里没有无障碍，悬浮窗照样画得到鸿蒙的状态栏后面（2026-12-26 用户真机照片）：也做成围着摄像头的岛。
 * 状态栏抢走了点击，点岛没反应（同一天的真机反馈），所以下面一直挂着一句能点的话（[IslandPlan.covered]）。
 */
internal data class CapsulePlacement(
    val island: IslandPlan?,
    val x: Int,
    val y: Int,
    val reason: Reason = Reason.BELOW,
) {
    enum class Reason {
        ACCESSIBILITY, HARMONY, UNRECOGNIZED, ANDROID_CHOSEN, BELOW, NO_CAMERA, TOO_NARROW,
    }

    fun diagnostic(windowType: Int): String = "added type=$windowType reason=${reason.name}"

    /** 窄窗口以摄像头为中心，展开的卡片仍以能放下整张卡片的中线为准。 */
    fun forWindow(onCard: Boolean): CapsulePlacement {
        val plan = island ?: return this
        if (onCard || !plan.compactWindow || plan.holeX == 0) return this
        return copy(island = plan.copy(windowCenterX = plan.windowCenterX + plan.holeX, holeX = 0), x = x + plan.holeX)
    }

    fun applyTo(params: WindowManager.LayoutParams) = with(params) {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        this.x = this@CapsulePlacement.x
        this.y = this@CapsulePlacement.y
        windowAnimations = 0
        format = PixelFormat.TRANSLUCENT
        resizeInOneFrame()
        if (island != null) {
            flags = flags or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
    }

    companion object {
        /** 两个服务都观察同一组本地设置，校正过的那块屏幕按自己的键刷新。 */
        fun affectedBy(key: String?, context: Context): Boolean = when (key) {
            Prefs.Keys.PHONE_SYSTEM, Prefs.Keys.CAPSULE_AROUND_CAMERA -> true
            else -> key?.startsWith(Prefs.Keys.CAMERA_HOLE_PREFIX) == true &&
                key == Prefs.Keys.CAMERA_HOLE_PREFIX + CameraHoles.screen(context)?.key
        }

        fun resolve(context: Context, windowManager: WindowManager?, windowType: Int): CapsulePlacement {
            val density = context.resources.displayMetrics.density
            val screen = CameraHoles.screen(context)
            val statusBar = statusBarHeight(windowManager, density)
            val covered = windowType != WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            fun below(reason: Reason) = CapsulePlacement(null, 0, statusBar, reason)
            if (!Prefs.capsuleAroundCamera()) return below(Reason.BELOW)
            if (covered && !HarmonyContainer.active(context)) {
                return below(if (HarmonyContainer.chosen == false) Reason.ANDROID_CHOSEN else Reason.UNRECOGNIZED)
            }
            val hole = screen?.let { CameraHoles.current(context) } ?: return below(Reason.NO_CAMERA)
            val plan = IslandPlan.of(hole, screen.size.width, density, statusBar, covered)
                ?: return below(Reason.TOO_NARROW)
            val compact = !covered && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU &&
                !LegacyIslandInsets.available(context)
            return CapsulePlacement(plan.copy(compactWindow = compact), plan.windowCenterX - screen.size.width / 2,
                plan.top, if (covered) Reason.HARMONY else Reason.ACCESSIBILITY)
        }

        fun statusBarHeight(windowManager: WindowManager?, density: Float): Int = runCatching {
            windowManager?.currentWindowMetrics?.windowInsets
                ?.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout())?.top
        }.getOrNull()?.takeIf { it > 0 } ?: (28 * density).toInt()
    }
}

/**
 * 岛的窗口多大。宽度从头到尾是同一个数（装得下卡片），只有高度分档：窗口居中摆，宽度一变左边缘就跟着挪，
 * 真机上点开的那一下整个岛会跳（2026-12-22 用户反馈）。上边和左边都不动，变高就看不出来。
 * 多出来的透明部分不接触摸，见 [limitTouches]。
 *
 * [IslandPlan.covered] 时例外：透明的地方会不会挡住鸿蒙应用的标题栏没人保证，所以收着时窗口只有岛和那句话那么宽。
 * 收起的两档一样大，换一句话、手指按下都不改窗口，只有点开和收完各改一次。
 */
internal fun IslandPlan.windowSize(context: Context, level: CapsuleLevel, cardHeight: Int): IntSize {
    fun px(dp: Int): Int = (dp * density).roundToInt()
    // 弹簧冲过一点点时不切到边。
    val slack = px(IslandPlan.SLACK_DP)
    if (compactWindow && level != CapsuleLevel.Card)
        return IntSize(small(wing(Int.MAX_VALUE)).width + 2 * slack, band + px(2))
    val widest = small(wing(Int.MAX_VALUE)).windowWidth
    val line = dropTop + maxOf(px(IslandPlan.LINE_TOUCH_DP),
        (22 * density * context.resources.configuration.fontScale.coerceAtLeast(1f)).roundToInt() +
            2 * px(IslandPlan.LINE_PAD_DP) + slack)
    if (covered && level != CapsuleLevel.Card)
        return IntSize(maxOf(under(lineRoom + 2 * px(IslandPlan.LINE_SIDE_DP)).windowWidth, widest) + 2 * slack, line)
    return IntSize(maxOf(cardWidth, widest) + 2 * slack, when (level) {
        CapsuleLevel.Small, CapsuleLevel.Line -> band + px(2)
        CapsuleLevel.Card -> cardHeight + slack
    })
}
