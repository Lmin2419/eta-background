package io.github.mangi.eta.agent.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.unit.IntSize
import io.github.mangi.eta.R
import kotlin.math.ceil

/**
 * 电脑任务胶囊的窗口（2026122203 从 DesktopLinkService 拆出来）。
 *
 * 窗口尺寸分「收起」「展开」两档，动画只在窗口里面画：展开前先一次放到展开档，收起的动画走完再一次缩回去。
 * 以前高度用 WRAP_CONTENT、宽度在点击那一下直接跳变，动画的每一帧系统都要重排整个窗口，
 * 新旧两帧的大小对不上，真机上又卡、字又有重影。什么时候变大变小由 [CapsuleFrame] 管，手机任务的胶囊也用它。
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
    private val frame = CapsuleFrame(size = ::sizeFor, apply = ::resize)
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
            frame.stop()
            return
        }
        if (view != null) { frame.fit(); return }
        val initial = frame.start()
        val created = createView(context) {
            DesktopTaskCapsule(
                tasks = tasks.value,
                expanded = expanded.value,
                onToggleExpanded = ::toggle,
                onOpenTask = { id -> collapse(); onOpen(id) },
                onOpenList = { collapse(); onOpen(null) },
                onCollapsedSettled = ::onCollapsedSettled,
            )
        }
        created.setOnTouchListener { _, event ->
            // 点胶囊外面：收起列表（触摸照常交给下面的应用）。
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) collapse()
            false
        }
        val layout = WindowManager.LayoutParams(
            initial.width,
            initial.height,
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
            resizeInOneFrame()
        }
        runCatching { windowManager.addView(created, layout) }.onSuccess { view = created; params = layout }
    }

    private fun toggle() {
        if (expanded.value) { collapse(); return }
        frame.open()
        expanded.value = true
    }

    private fun collapse() {
        expanded.value = false
    }

    private fun onCollapsedSettled() {
        if (!expanded.value) frame.settled()
    }

    private fun resize(size: IntSize) {
        val view = view ?: return
        val params = params ?: return
        params.width = size.width
        params.height = size.height
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun sizeFor(open: Boolean): IntSize {
        val fontScale = context.resources.configuration.fontScale
        val current = tasks.value
        val height = if (open) expandedHeightDp(current.size, fontScale) else CapsuleMetrics.collapsedHeightDp(fontScale)
        val width = if (open) minOf(availableWidthPx(), px(CapsuleMetrics.EXPANDED_WIDTH_DP)) else
            CapsuleMetrics.collapsedWidthPx(context, current.singleOrNull()?.title
                ?: context.getString(R.string.desktop_capsule_many, current.size), null, availableWidthPx())
        return IntSize(width, minOf(px(height), (context.resources.displayMetrics.heightPixels - statusBarHeightPx()).coerceAtLeast(1)))
    }

    private fun availableWidthPx(): Int = (context.resources.displayMetrics.widthPixels - px(16)).coerceAtLeast(1)

    private fun statusBarHeightPx(): Int = runCatching {
        windowManager.currentWindowMetrics.windowInsets
            .getInsetsIgnoringVisibility(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()).top
    }.getOrNull()?.takeIf { it > 0 } ?: px(28)

    private fun px(dp: Int): Int = ceil(dp * context.resources.displayMetrics.density).toInt()

    companion object {
        /** 展开档：标题行（比收起时高 8dp）、任务行（最多 [DESKTOP_CAPSULE_MAX_ROWS] 行）、「打开电脑会话列表」和间距。 */
        fun expandedHeightDp(taskCount: Int, fontScale: Float): Int {
            val rows = taskCount.coerceIn(1, DESKTOP_CAPSULE_MAX_ROWS)
            val row = ceil(maxOf(CAPSULE_ROW_DP.toFloat(), 22f * fontScale.coerceAtLeast(1f))).toInt()
            return CapsuleMetrics.collapsedHeightDp(fontScale) + 8 + (rows + 1) * row + 4 + 8
        }
    }
}
