package io.github.mangi.eta.agent.overlay

import android.content.Context
import android.graphics.Paint
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import io.github.mangi.eta.R
import kotlin.math.ceil

/**
 * 电脑任务胶囊的窗口（2026122203 从 DesktopLinkService 拆出来）。
 *
 * 窗口尺寸分「收起」「展开」两档，动画只在窗口里面画：展开前先一次放到展开档，收起的动画走完再一次缩回去。
 * 以前高度用 WRAP_CONTENT、宽度在点击那一下直接跳变，动画的每一帧系统都要重排整个窗口，
 * 新旧两帧的大小对不上，真机上又卡、字又有重影。手机任务的胶囊早就是分档的，见 AgentRuntimeService。
 *
 * 窗口里透明的地方也会挡住下面应用的触摸，所以不能一直停在展开档。
 */
internal class DesktopCapsuleWindow(
    private val context: Context,
    private val windowManager: WindowManager,
    private val windowType: Int,
    private val createView: (Context, @Composable () -> Unit) -> View,
    private val onOpen: (sessionId: String?) -> Unit,
) {
    private val tasks = mutableStateOf<List<DesktopCapsuleTask>>(emptyList())
    private val expanded = mutableStateOf(false)
    private val collapsedWidth = mutableIntStateOf(0)
    /** 窗口现在是不是展开档：从点开那一刻起，到收起的动画走完为止。 */
    private var windowOpen = false
    private var view: View? = null
    private var params: WindowManager.LayoutParams? = null

    val showing: Boolean get() = view != null

    /** 有任务就显示（或更新列表），没有就收掉。 */
    fun update(next: List<DesktopCapsuleTask>) {
        tasks.value = next
        if (next.isEmpty()) {
            view?.let { runCatching { windowManager.removeView(it) } }
            view = null
            params = null
            expanded.value = false
            windowOpen = false
            return
        }
        if (view != null) { fit(); return }
        collapsedWidth.intValue = collapsedWidthPx()
        val created = createView(context) {
            DesktopTaskCapsule(
                tasks = tasks.value,
                expanded = expanded.value,
                onToggleExpanded = ::toggle,
                onOpenTask = { id -> collapse(); onOpen(id) },
                onOpenList = { collapse(); onOpen(null) },
                collapsedWidthPx = collapsedWidth.intValue,
                onCollapsedSettled = ::onCollapsedSettled,
            )
        }
        created.setOnTouchListener { _, event ->
            // 点胶囊外面：收起列表（触摸照常交给下面的应用）。
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) collapse()
            false
        }
        val layout = WindowManager.LayoutParams(
            windowWidthPx(),
            windowHeightPx(),
            windowType,
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            // 和手机任务的胶囊同一个位置：状态栏下方居中。
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = statusBarHeightPx()
            windowAnimations = 0
        }
        runCatching { windowManager.addView(created, layout) }.onSuccess { view = created; params = layout }
    }

    private fun toggle() {
        if (expanded.value) { collapse(); return }
        windowOpen = true
        fit()
        expanded.value = true
    }

    private fun collapse() {
        expanded.value = false
    }

    private fun onCollapsedSettled() {
        if (expanded.value) return
        windowOpen = false
        fit()
    }

    private fun fit() {
        val view = view ?: return
        val params = params ?: return
        collapsedWidth.intValue = collapsedWidthPx()
        val width = windowWidthPx()
        val height = windowHeightPx()
        if (params.width == width && params.height == height) return
        params.width = width
        params.height = height
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun windowWidthPx(): Int = if (windowOpen) minOf(availableWidthPx(), px(EXPANDED_WIDTH_DP)) else collapsedWidthPx()

    private fun windowHeightPx(): Int {
        val fontScale = context.resources.configuration.fontScale
        val height = if (windowOpen) expandedHeightDp(tasks.value.size, fontScale) else collapsedHeightDp(fontScale)
        return minOf(px(height), (context.resources.displayMetrics.heightPixels - statusBarHeightPx()).coerceAtLeast(1))
    }

    /** 收起时按那句话的长度定宽（160–300dp），不超过屏幕宽度减两边 16dp。 */
    private fun collapsedWidthPx(): Int {
        val fontScale = context.resources.configuration.fontScale.coerceAtLeast(1f)
        val current = tasks.value
        val label = if (current.size == 1) context.getString(R.string.desktop_capsule_one, current.first().title)
            else context.getString(R.string.desktop_capsule_many, current.size)
        val paint = Paint().apply { textSize = 13f * context.resources.displayMetrics.density * fontScale }
        return (paint.measureText(label).toInt() + px(110))
            .coerceIn(px(160), px(300)).coerceAtMost(availableWidthPx())
    }

    private fun availableWidthPx(): Int = (context.resources.displayMetrics.widthPixels - px(32)).coerceAtLeast(1)

    private fun statusBarHeightPx(): Int = runCatching {
        windowManager.currentWindowMetrics.windowInsets
            .getInsetsIgnoringVisibility(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()).top
    }.getOrNull()?.takeIf { it > 0 } ?: px(28)

    private fun px(dp: Int): Int = ceil(dp * context.resources.displayMetrics.density).toInt()

    companion object {
        const val EXPANDED_WIDTH_DP = 360

        /** 收起档：上下各 6dp 外边距，中间那一行至少 40dp，字号放大时跟着长。手机任务的胶囊也用这个高度。 */
        fun collapsedHeightDp(fontScale: Float): Int = 12 + ceil(headerHeightDp(fontScale)).toInt()

        /** 行高 18sp 加上下 8dp；中文一行实际比行高多占 1dp 多，再留 2dp，不然大字号下边框底部会被切掉。 */
        fun headerHeightDp(fontScale: Float): Float = maxOf(40f, 18f * fontScale.coerceAtLeast(1f) + 18f)

        /** 展开档：再加任务行（最多 [DESKTOP_CAPSULE_MAX_ROWS] 行）和「打开电脑会话列表」，行距 2dp，底部 8dp。 */
        fun expandedHeightDp(taskCount: Int, fontScale: Float): Int {
            val rows = taskCount.coerceIn(1, DESKTOP_CAPSULE_MAX_ROWS)
            val row = ceil(maxOf(44f, 20f * fontScale.coerceAtLeast(1f))).toInt()
            return collapsedHeightDp(fontScale) + (rows + 1) * row + rows * 2 + 8
        }
    }
}
