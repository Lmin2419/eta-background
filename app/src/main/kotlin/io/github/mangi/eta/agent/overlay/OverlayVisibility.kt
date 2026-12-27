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

/** 亮屏时锁屏可能仍盖在最前面。容器有时只报 UNKNOWN，仍要单独核对锁屏。 */
internal fun Context.canShowTaskOverlay(): Boolean {
    val state = getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)?.state
    return (state == Display.STATE_ON || state == Display.STATE_UNKNOWN) &&
        getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false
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

/** 只管悬浮层，不动任务、通知、连接或确认。主线程使用。 */
internal class OverlayOrientation(
    private val context: Context,
    private val sample: () -> DisplaySignals = { DisplaySignals.read(context) },
    private val restore: () -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private var pending: DisplaySignals? = null
    private var covered = false
    private var blocked = false
    private var restored = false
    private val settle = Runnable {
        val before = pending ?: return@Runnable
        pending = null
        val current = sample()
        if (before != current || current.hide(covered, HarmonyContainer.active(context))) {
            check(covered)
        } else {
            blocked = false
            restored = true
            restore()
        }
    }

    fun check(behindBar: Boolean = false): Boolean {
        covered = behindBar
        val harmony = HarmonyContainer.active(context)
        if (!covered && !harmony && !blocked) return false
        val current = sample()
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

    private fun cancelPending() {
        pending = null
        handler.removeCallbacks(settle)
    }

    fun clear() {
        cancelPending()
        blocked = false
        restored = false
    }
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
    enum class Signal { WindowBars, VisibleFrame, WindowInsets, MaximumBars, MaximumBounds }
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
