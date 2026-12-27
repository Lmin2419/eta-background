package io.github.mangi.eta.agent.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.IntSize
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.agent.remote.DesktopBridge
import io.github.mangi.eta.agent.remote.DesktopLinkSettings
import io.github.mangi.eta.agent.runtime.RuntimeDiagnostics
import kotlin.math.ceil

/**
 * 电脑任务胶囊的窗口（2026122203 从 DesktopLinkService 拆出来）。
 *
 * 窗口尺寸分「收起」「展开」两档，动画只在窗口里面画：展开前先一次放到展开档，收起的动画走完再一次缩回去。
 * 以前高度用 WRAP_CONTENT、宽度在点击那一下直接跳变，动画的每一帧系统都要重排整个窗口，
 * 新旧两帧的大小对不上，真机上又卡、字又有重影。什么时候变大变小由 [CapsuleFrame] 管，摆在哪由 [CapsulePlacement] 管，
 * 手机任务的胶囊也用它们。卓易通里改一次大小也会闪，卡片另开一个窗口，见 [CapsuleCardWindow]。
 */
internal class DesktopCapsuleWindow(
    private val context: Context,
    private val windowManager: WindowManager,
    private val windowType: Int,
    private val createView: (Context, @Composable () -> Unit) -> View,
    private val placement: () -> CapsulePlacement = { CapsulePlacement.resolve(context, windowManager, windowType) },
    private val onCalibrate: (() -> Unit)? = null,
    private val restored: Boolean = false,
    private val onHide: ((List<String>) -> Unit)? = null,
    private val onOpen: (sessionId: String?) -> Unit,
) {
    private val tasks = mutableStateOf<List<DesktopCapsuleTask>>(emptyList())
    private val expanded = mutableStateOf(false)
    private val frame = CapsuleFrame(size = ::sizeFor, apply = ::resize)
    private var view: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var place = CapsulePlacement(null, 0, 0)
    private var split = false
    private val card = CapsuleCardWindow(onOutside = ::collapse)
    /** 灵动岛的卡片展开后实际多高；没量到之前先给够。 */
    private var cardHeight = 0

    val covered: Boolean get() = showing && place.island?.covered == true
    val showing: Boolean get() = view != null

    /** 有任务就显示（或更新列表），没有就收掉。 */
    fun update(next: List<DesktopCapsuleTask>) {
        tasks.value = next
        if (next.isEmpty()) { remove(); return }
        if (view != null) { frame.fit(); card.fit(sizeFor(CapsuleLevel.Card)); return }
        place = placement()
        split = place.island?.compactWindow == true || HarmonyContainer.active(context)
        val initial = frame.start(expanded.value && !split)
        val created = createView(context) {
            val part = if (!split) CapsulePart.Whole else if (expanded.value && card.ready) CapsulePart.Covered else CapsulePart.Rest
            CompositionLocalProvider(LocalCapsulePart provides part, LocalRestoredCapsule provides restored) { Capsule(expanded.value && !split, onCard = false) }
        }
        OverlaySignalHistory.local.attach(created)
        created.setOnTouchListener { _, event ->
            // 点胶囊外面：收起列表（触摸照常交给下面的应用）。卡片另开窗口时由那个窗口管：点在卡片上，对这里来说也是外面。
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE && !split) collapse()
            false
        }
        val layout = layoutFor(initial, onCard = false)
        runCatching { windowManager.addView(created, layout) }.onSuccess {
            view = created
            params = layout
            RuntimeDiagnostics.desktopPlacement = place.diagnostic(windowType)
        }.onFailure { RuntimeDiagnostics.desktopPlacement = "add_failed" }
    }

    @Composable
    private fun Capsule(open: Boolean, onCard: Boolean) {
        // 每次点开重看一遍要不要提醒校正：任务跑着的时候校正过，提示就不再出现。
        val calibrate = remember(open) { onCalibrate?.takeIf { CameraHoles.needsCheck(context) } }
        // 只有普通安卓的岛看待处理事项。卓易通、药丸和系统通知沿用原来的内容。
        val pending = if (place.island?.covered == false) {
            val approvals by DesktopBridge.approvals.collectAsState()
            val questions by DesktopBridge.questions.collectAsState()
            val prefs by DesktopLinkSettings.state.collectAsState()
            remember(tasks.value, approvals, questions, prefs) {
                desktopIslandPrompt(tasks.value, approvals, questions, prefs)
            }
        } else null
        DesktopTaskCapsule(
            tasks = tasks.value,
            pending = pending,
            expanded = open,
            onToggleExpanded = ::toggle,
            onOpenTask = { id -> collapse(); onOpen(id) },
            onOpenList = { collapse(); onOpen(null) },
            onCollapsedSettled = ::onCollapsedSettled,
            island = place.forWindow(onCard).island,
            onIslandLine = { if (!onCard) frame.line(it) },
            onIslandPress = { if (!split) frame.prime() },
            onExpandedHeight = { px -> cardHeight = px; if (split) card.fit(sizeFor(CapsuleLevel.Card)) else if (expanded.value) frame.fit() },
            onTucked = { hidden -> if (hidden) collapse(); if (!onCard) frame.tuck(hidden) },
            onIslandTouchable = { if (onCard) card.areas = it },
            onHide = onHide?.let { hide -> { collapse(); hide(tasks.value.map { it.id }) } },
            onCalibrate = calibrate?.let { open -> { collapse(); open() } },
        )
    }

    private fun layoutFor(size: IntSize, onCard: Boolean) = WindowManager.LayoutParams(
        size.width,
        size.height,
        windowType,
        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).also(place.forWindow(onCard)::applyTo)

    private fun showCard(): Boolean = card.show(windowManager, open = false, layoutFor(sizeFor(CapsuleLevel.Card), onCard = true)) {
        createView(context) {
            card.Content(wanted = expanded.value, onSettled = ::onCollapsedSettled) { Capsule(expanded.value && card.ready, onCard = true) }
        }
    }

    /** 屏幕转了方向、折叠或展开：位置变了就换个地方重新画。 */
    fun refit() {
        if (view == null || placement() == place) return
        val current = tasks.value
        remove()
        update(current)
    }

    private fun remove() {
        collapse()
        card.remove()
        view?.let { runCatching { windowManager.removeView(it) } }
        view = null
        params = null
        frame.stop()
    }

    private fun toggle() {
        if (expanded.value) { collapse(); return }
        if (split) { if (!showCard()) return } else frame.open()
        expanded.value = true
    }

    private fun collapse() {
        expanded.value = false
    }

    private fun onCollapsedSettled() {
        if (expanded.value) return
        if (split) card.remove() else frame.settled()
    }

    private fun resize(size: IntSize) {
        val view = view ?: return
        val params = params ?: return
        params.width = size.width
        params.height = size.height
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun sizeFor(level: CapsuleLevel): IntSize {
        val fontScale = context.resources.configuration.fontScale
        val current = tasks.value
        val tallest = (context.resources.displayMetrics.heightPixels - place.y).coerceAtLeast(1)
        place.island?.let { island ->
            val room = maxOf(cardHeight, island.dropTop + px(expandedHeightDp(DESKTOP_CAPSULE_MAX_ROWS, fontScale) + CARD_EXTRA_DP))
            return island.windowSize(context, level, minOf(room, tallest))
        }
        val open = level == CapsuleLevel.Card
        val height = if (open) expandedHeightDp(current.size, fontScale) else CapsuleMetrics.collapsedHeightDp(fontScale)
        val width = if (open) minOf(availableWidthPx(), px(CapsuleMetrics.EXPANDED_WIDTH_DP)) else
            CapsuleMetrics.collapsedWidthPx(context, current.singleOrNull()?.title
                ?: context.getString(R.string.desktop_capsule_many, current.size), null, availableWidthPx())
        return IntSize(width, minOf(px(height), tallest))
    }

    private fun availableWidthPx(): Int = (context.resources.displayMetrics.widthPixels - px(16)).coerceAtLeast(1)

    private fun px(dp: Int): Int = ceil(dp * context.resources.displayMetrics.density).toInt()

    companion object {
        /** 岛的卡片比药丸的多一行说明和一行「校正摄像头」，没量到实际高度之前按最多的给。 */
        private const val CARD_EXTRA_DP = 80

        /** 展开档：标题行（比收起时高 8dp）、任务行（最多 [DESKTOP_CAPSULE_MAX_ROWS] 行）、「打开电脑会话列表」和间距。 */
        fun expandedHeightDp(taskCount: Int, fontScale: Float): Int {
            val rows = taskCount.coerceIn(1, DESKTOP_CAPSULE_MAX_ROWS)
            val row = ceil(maxOf(CAPSULE_ROW_DP.toFloat(), 22f * fontScale.coerceAtLeast(1f))).toInt()
            return CapsuleMetrics.collapsedHeightDp(fontScale) + 8 + (rows + 1) * row + 4 + 8
        }
    }
}
