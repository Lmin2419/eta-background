package io.github.mangi.eta.agent.overlay

import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** 这一份界面是胶囊的哪一半，见 [CapsuleCardWindow]。 */
internal enum class CapsulePart {
    /** 一个窗口从头管到尾：收起、张开、缩回去。卓易通以外的手机都是它。 */
    Whole,
    /** 一直挂着的那一个，从不张开。 */
    Rest,
    /** 还是挂着的那一个，但正被卡片盖着：圆环停下，也不提醒、不变淡、不退场，等卡片收起来接着来。 */
    Covered,
    /** 盖在上面的卡片：一出现就是收起的样子，和下面那个一模一样，然后张开。 */
    Card,
}

internal val LocalCapsulePart = compositionLocalOf { CapsulePart.Whole }

/**
 * 卓易通里点开胶囊用的第二个窗口（2026122607）。
 *
 * 平常的做法是张开前把窗口放大一次、收完再缩回去（[CapsuleFrame]）。卓易通的窗口由鸿蒙去摆，大小和画面不是同时到：
 * 窗口先变大，旧画面被拉满整个窗口，过一下才换成新画面，点开和收起都会闪过一个大框（2026-12-26 用户真机反馈）。
 * 所以那里不改窗口大小：收起的样子一直挂着，点开时在它正上方盖一个够大的窗口，收完再拿走。
 * 盖上和拿走的那一刻两个窗口画得一样，中间早一点晚一点都看不出来。
 */
internal class CapsuleCardWindow(private val onOutside: () -> Unit) {
    /** 第一帧画好了：从这时起才张开，也从这时起算盖住了下面那个。 */
    var ready by mutableStateOf(false)
        private set
    var view: View? = null
        private set
    var params: WindowManager.LayoutParams? = null
        private set
    /** 看得见的几块（窗口坐标）。其余是透明的，点在上面等于点在卡片外面。 */
    var areas: List<IntRect> = emptyList()
    private var manager: WindowManager? = null
    val showing: Boolean get() = view != null

    /** [open]：换任务时重建，直接是张开的样子，不再张开一遍。 */
    fun show(manager: WindowManager, open: Boolean, params: WindowManager.LayoutParams, create: () -> View): Boolean {
        if (view != null) return true
        ready = open
        val created = create()
        created.setOnTouchListener { touched, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_OUTSIDE -> { onOutside(); false }
                // 走到这里说明没点在任何按钮上。performClick 只用来告诉读屏「这里点了一下」。
                MotionEvent.ACTION_DOWN -> outside(event).also { if (it) { touched.performClick(); onOutside() } }
                else -> false
            }
        }
        if (runCatching { manager.addView(created, params) }.isFailure) return false
        this.manager = manager
        this.params = params
        view = created
        return true
    }

    private fun outside(event: MotionEvent): Boolean =
        areas.isNotEmpty() && areas.none { it.contains(IntOffset(event.x.roundToInt(), event.y.roundToInt())) }

    /** 界面外面包一层。[wanted]：还想让它开着。[onSettled]：收完了，可以拿走。 */
    @Composable
    fun Content(wanted: Boolean, onSettled: () -> Unit, content: @Composable () -> Unit) {
        val settled by rememberUpdatedState(onSettled)
        CompositionLocalProvider(LocalCapsulePart provides CapsulePart.Card, content = content)
        // 收起的动画走完会来说一声；还没张开就反悔、动画没跑起来时没人说，到点也要拿走，不然透明的地方一直挡着点击。
        if (!wanted) LaunchedEffect(Unit) { delay(GONE_AFTER_MS); settled() }
        LaunchedEffect(Unit) {
            // 第一帧排版、第二帧画出来，然后才张开：张开的头几帧不和第一次排版抢时间。
            repeat(2) { withFrameNanos { } }
            ready = true
            settled()
        }
    }

    /** 内容比窗口高时才放大。矮了不缩：多出来的透明处点一下就收起。 */
    fun fit(size: IntSize) {
        val layout = params ?: return
        if (size.height <= layout.height && size.width <= layout.width) return
        layout.width = maxOf(size.width, layout.width)
        layout.height = maxOf(size.height, layout.height)
        update()
    }

    fun setFlags(flags: Int) {
        val layout = params ?: return
        if (layout.flags == flags) return
        layout.flags = flags
        update()
    }

    private fun update() { runCatching { manager?.updateViewLayout(view, params) } }

    fun remove() {
        view?.let { runCatching { manager?.removeView(it) } }
        view = null
        params = null
        manager = null
        areas = emptyList()
        ready = false
    }

    private companion object { const val GONE_AFTER_MS = 600L }
}
