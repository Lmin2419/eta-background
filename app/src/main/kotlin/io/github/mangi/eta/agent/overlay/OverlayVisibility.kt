package io.github.mangi.eta.agent.overlay

import android.app.KeyguardManager
import android.view.ViewTreeObserver
import android.view.WindowInsetsController
import kotlinx.coroutines.flow.MutableStateFlow
import android.content.Context
import android.content.res.Configuration
import android.graphics.Point
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.Surface
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.mangi.eta.agent.device.HarmonyContainer
import org.json.JSONArray
import org.json.JSONObject

internal val LocalRestoredCapsule = staticCompositionLocalOf { false }

/**
 * 亮屏时锁屏可能仍盖在最前面。容器有时只报 UNKNOWN，仍要单独核对锁屏。
 * 卓易通不看安卓这边的锁：真正的锁屏归鸿蒙管，会盖住所有应用；容器自己的锁没人去解，一直报「锁着」时岛就再也出不来。
 */
internal fun Context.canShowTaskOverlay(): Boolean {
    val state = getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)?.state
    return (state == Display.STATE_ON || state == Display.STATE_UNKNOWN) &&
        (HarmonyContainer.active(this) || getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false)
}

internal data class DisplaySignals(
    val width: Int, val height: Int, val rotation: Int, val orientation: Int,
    val windowWidth: Int, val windowHeight: Int,
) {
    fun hide(covered: Boolean, harmony: Boolean): Boolean = (covered || harmony) &&
        ((height > 0 && width > height) || rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270 ||
            orientation == Configuration.ORIENTATION_LANDSCAPE || (windowHeight > 0 && windowWidth > windowHeight))

    companion object {
        @Suppress("DEPRECATION")
        fun read(context: Context): DisplaySignals {
            val size = Point()
            val rotation = runCatching {
                context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
                    ?.also { it.getRealSize(size) }?.rotation
            }.getOrNull()
            // 读窗口所在屏的边界，药丸自己永远宽大于高。
            val bounds = runCatching { context.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds }.getOrNull()
            return DisplaySignals(size.x, size.y, rotation ?: -1, context.resources.configuration.orientation,
                bounds?.width() ?: 0, bounds?.height() ?: 0)
        }
    }
}

/**
 * 只管悬浮层，不动任务、通知、连接或确认。主线程使用。
 * 鸿蒙应用转成横屏时，容器不一定告诉我们。有任务在跑就每秒自己看一次，变了才叫服务重画；[clear] 以后停下。
 */
internal class OverlayOrientation(
    private val context: Context,
    private val sample: () -> DisplaySignals = { DisplaySignals.read(context) },
    private val onChanged: () -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private var pending: DisplaySignals? = null
    private var covered = false
    private var blocked = false
    private var restored = false
    private val poll = object : Runnable {
        override fun run() {
            if (!HarmonyContainer.active(context)) return
            val wide = read().hide(covered, harmony = true)
            if (wide && !blocked) { check(covered); onChanged() } else if (!wide && blocked && pending == null) check(covered)
            // check 里可能已经排过下一次，只留一份。
            handler.removeCallbacks(this)
            handler.postDelayed(this, POLL_MS)
        }
    }
    private val settle = Runnable {
        val before = pending ?: return@Runnable
        pending = null
        val current = read()
        if (before != current || current.hide(covered, HarmonyContainer.active(context))) {
            check(covered)
        } else {
            blocked = false
            restored = true
            onChanged()
        }
    }

    fun check(behindBar: Boolean = false): Boolean {
        covered = behindBar
        val harmony = HarmonyContainer.active(context)
        if (!covered && !harmony && !blocked) return false
        if (harmony && !handler.hasCallbacks(poll)) handler.postDelayed(poll, POLL_MS)
        val current = read()
        if (current.hide(covered, harmony)) {
            blocked = true
            cancelPending()
        } else if (blocked && pending != current) {
            cancelPending()
            pending = current
            handler.postDelayed(settle, DisplayRotationWatcher.SETTLE_MS)
        }
        return blocked
    }

    fun takeRestored(): Boolean = restored.also { restored = false }

    private fun read(): DisplaySignals = sample().also {
        OverlaySignalHistory.local.record(OverlaySignalHistory.Signal.Display,
            it.width, it.height, it.rotation, it.orientation, it.windowWidth, it.windowHeight)
    }

    private fun cancelPending() {
        pending = null
        handler.removeCallbacks(settle)
    }

    fun clear() {
        cancelPending()
        handler.removeCallbacks(poll)
        blocked = false
        restored = false
    }

    internal companion object { const val POLL_MS = 1_000L }
}

/** 电脑会话可以再次运行，空闲时马上忘掉这个会话的选择。 */
internal class HiddenCapsules {
    private val hidden = mutableSetOf<String>()
    fun hide(ids: Collection<String>) { hidden.addAll(ids) }
    fun update(active: Collection<String>, inApp: Boolean) {
        if (inApp) hidden.clear() else hidden.retainAll(active.toSet())
    }
    operator fun contains(id: String?) = id != null && id in hidden
}

/** 信号名称固定、值只允许数字。不记标题、任务 ID 或应用名。 */
internal class OverlaySignalHistory {
    enum class Signal { Display, WindowBars, VisibleFrame, WindowInsets, MaximumBars, MaximumBounds }
    private val last = mutableMapOf<Signal, List<Int>>()
    private val changes = ArrayDeque<JSONObject>()

    @Synchronized fun record(signal: Signal, vararg values: Int) {
        val state = values.toList()
        if (last[signal] == state) return
        last[signal] = state
        changes.addLast(JSONObject().put("time", System.currentTimeMillis()).put("signal", signal.name)
            .put("value", JSONArray(state)))
        while (changes.size > 50) changes.removeFirst()
    }

    @Synchronized fun snapshot() = JSONArray(changes.toList())

    fun maximum(insets: WindowInsets, bounds: Rect?) {
        val bars = WindowInsets.Type.statusBars()
        record(Signal.MaximumBars, if (insets.isVisible(bars)) 1 else 0,
            insets.getInsets(bars).top, insets.getInsetsIgnoringVisibility(bars).top)
        bounds?.let { record(Signal.MaximumBounds, it.width(), it.height()) }
    }

    fun attach(view: View) {
        val frame = Rect()
        fun read() {
            if (!view.isAttachedToWindow) return
            view.getWindowVisibleDisplayFrame(frame)
            record(Signal.VisibleFrame, frame.left, frame.top, frame.right, frame.bottom)
            val insets = view.rootWindowInsets ?: return
            record(Signal.WindowBars, if (insets.isVisible(WindowInsets.Type.statusBars())) 1 else 0)
            val occupied = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            record(Signal.WindowInsets, occupied.left, occupied.top, occupied.right, occupied.bottom)
        }
        // 不覆盖 Compose 安装的 insets 监听。
        val layout = ViewTreeObserver.OnGlobalLayoutListener { read() }
        val bars = WindowInsetsController.OnControllableInsetsChangedListener { _, _ -> read() }
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            private var controller: WindowInsetsController? = null
            override fun onViewAttachedToWindow(v: View) {
                v.viewTreeObserver.addOnGlobalLayoutListener(layout)
                controller = v.windowInsetsController
                controller?.addOnControllableInsetsChangedListener(bars)
                read()
            }
            override fun onViewDetachedFromWindow(v: View) {
                v.viewTreeObserver.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(layout)
                controller?.removeOnControllableInsetsChangedListener(bars)
                controller = null
            }
        })
    }

    companion object { val local = OverlaySignalHistory() }
}

/** 通知可能静默或尚在节流队列。手机挂窗前先同步腾位，不能靠通知到达顺序。 */
internal object CapsuleSeat {
    private var phone: Any? = null
    private var desktop: Any? = null
    private var yieldDesktop: (() -> Unit)? = null
    val occupied = MutableStateFlow(false)

    fun attach(owner: Any, hide: () -> Unit) {
        desktop = owner
        yieldDesktop = hide
        if (phone != null) hide()
    }

    fun detach(owner: Any) {
        if (desktop !== owner) return
        desktop = null
        yieldDesktop = null
    }

    fun claim(owner: Any) {
        phone = owner
        occupied.value = true
        yieldDesktop?.invoke()
    }

    fun release(owner: Any) {
        if (phone !== owner) return
        phone = null
        occupied.value = false
    }
}
