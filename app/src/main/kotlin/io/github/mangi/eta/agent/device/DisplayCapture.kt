package io.github.mangi.eta.agent.device

import android.content.res.Resources
import android.graphics.Point
import android.view.WindowManager
import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.get
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import io.github.mangi.eta.agent.device.adb.WirelessAdb
import io.github.mangi.eta.agent.media.AgentImageCodec
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.runtime.AgentRuntimeService
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/** 主屏的旧版截取路径。窗口遮挡和排除规则与截取途径无关。 */
internal object DisplayCapture {
    data class Result(
        val source: String,
        val image: AgentModelClient.ModelImage? = null,
        val code: String? = null,
        val note: String = "",
    )

    fun allowed(pkg: String?, relevant: Boolean, excluded: Set<String>): Boolean =
        pkg !in excluded && !(excluded.isNotEmpty() && pkg.isNullOrBlank() && relevant)

    private fun blocked(service: AgentAccessibilityService?, excluded: Set<String>): Boolean {
        if (excluded.isEmpty()) return false
        val windows = service?.windows?.takeIf { it.isNotEmpty() } ?: return true
        try {
            return windows.any { window ->
                val root = window.root
                val name = root?.packageName?.toString()
                root?.recycle()
                !allowed(name, window.type == AccessibilityWindowInfo.TYPE_APPLICATION ||
                    window.isActive || window.isFocused, excluded)
            }
        } finally { windows.forEach { it.recycle() } }
    }

    private fun overlay(collapse: Boolean): DisplayOverlay? {
        val task = FutureTask { AgentRuntimeService.displayOverlay(collapse) }
        Handler(Looper.getMainLooper()).post(task)
        return try { task.get(500, TimeUnit.MILLISECONDS) } finally { task.cancel(false) }
    }

    fun capture(
        context: Context?,
        service: AgentAccessibilityService?,
        excluded: Set<String>,
        root: (() -> ByteArray?)?,
    ): Result {
        val unavailable = Result("accessibility", code = "WINDOW_SCREENSHOT_UNSUPPORTED")
        if (Looper.myLooper() == Looper.getMainLooper()) return unavailable
        val denied = Result("display", code = "EXCLUDED_WINDOW", note = "排除的窗口仍可见或无法确认，未提供截图")
        val busy = Result("display", code = "OVERLAY_BUSY", note = "现在看不清，先等一下")
        if (blocked(service, excluded)) return denied
        val initial = overlay(true) ?: return busy
        if (initial.folding) Thread.sleep(480)
        val before = if (initial.folding) overlay(false) ?: return busy else initial
        var source = "root"
        var bytes = root?.invoke()
        if (bytes == null && context != null) {
            source = "wireless_adb"
            bytes = runCatching { WirelessAdb.whenConnected(context) { it.screencap() } }.getOrNull()
        }
        val frame = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } ?: run {
            source = "accessibility"
            service?.screenshots?.captureDisplayForMasking() ?: return unavailable
        }
        try {
            if (blocked(service, excluded)) return denied
            if (context != null) {
                val manager = context.getSystemService(WindowManager::class.java)
                @Suppress("DEPRECATION")
                val size = Point().also { manager?.defaultDisplay?.getRealSize(it) }
                if (size.x != frame.width || size.y != frame.height) return busy
            }
            val after = overlay(false) ?: return busy
            if (after != before) return busy
            val masks = after.masks(frame.width, frame.height)
            val clean = after.mask(frame, masks)
            try {
                if (after.isBlack(clean)) {
                    return Result(source, code = "SCREEN_NOT_VISIBLE", note = "画面全黑，可能是受保护的页面，无法看到内容")
                }
                val image = AgentImageCodec.fromScreenBitmap(clean, source = "screen")
                val note = if (masks.isEmpty()) "" else masks.joinToString(
                    prefix = "PANG 自己的窗口挡住以下区域（原屏像素，左上右下），不要按这里操作：",
                ) { it.flattenToString() }
                return Result(source, image, note = note)
            } finally { if (clean !== frame) clean.recycle() }
        } finally { frame.recycle() }
    }
}

internal data class DisplayOverlay(
    val bounds: List<Rect> = emptyList(),
    val edge: Int = 0,
    val folding: Boolean = false,
) {
    fun masks(width: Int, height: Int): List<Rect> = buildList {
        addAll(bounds)
        if (edge > 0) {
            add(Rect(0, 0, width, edge))
            add(Rect(0, height - edge, width, height))
            add(Rect(0, 0, edge, height))
            add(Rect(width - edge, 0, width, height))
        }
    }.mapNotNull { Rect(it).takeIf { box -> box.intersect(0, 0, width, height) } }

    fun mask(frame: Bitmap, masks: List<Rect>): Bitmap {
        if (masks.isEmpty()) return frame
        val clean = if (frame.isMutable) frame else frame.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(clean)
        val paint = Paint().apply { color = FILL }
        masks.forEach { canvas.drawRect(it, paint) }
        return clean
    }

    /** 跳过状态栏、导航栏及已遮盖的区域。 */
    fun isBlack(frame: Bitmap): Boolean {
        val masks = masks(frame.width, frame.height)
        for (i in 6..94) for (j in 10..90) {
            val x = frame.width * i / 100
            val y = frame.height * j / 100
            if (masks.none { it.contains(x, y) } && frame[x, y] and 0x00f8f8f8 != 0) return false
        }
        return true
    }

    companion object {
        const val FILL = 0xffeeeeee.toInt()
        private var lastTouch = 0L
        private var pressing = false

        /** 只观察触摸，不消费事件，防止把用户仍在操作的卡片收掉。 */
        @Composable
        fun Watch(content: @Composable () -> Unit) {
            if (Build.VERSION.SDK_INT >= 34) return content()
            Box(Modifier.pointerInput(Unit) {
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            pressing = event.changes.any { it.pressed }
                            touched()
                        }
                    }
                } finally { pressing = false }
            }, propagateMinConstraints = true) { content() }
        }

        fun touched() { lastTouch = SystemClock.uptimeMillis() }

        fun snapshot(
            capsule: View?,
            card: View?,
            result: View?,
            glow: Boolean,
            expanded: Boolean,
            typing: Boolean,
            collapse: (() -> Unit)?,
        ): DisplayOverlay? {
            if (typing || pressing || result?.isShown == true) return null
            if (expanded) {
                if (collapse == null || SystemClock.uptimeMillis() - lastTouch < 30_000 ||
                    card?.isPressed == true || capsule?.isPressed == true) return null
                collapse()
                return DisplayOverlay(folding = true)
            }
            if (card?.isShown == true && card.height > 0) return null
            val rects = mutableListOf<Rect>()
            if (capsule?.isShown == true) {
                if (capsule.width < 1 || capsule.height < 1) return null
                val (x, y) = IntArray(2).also(capsule::getLocationOnScreen)
                rects += Rect(x, y, x + capsule.width, y + capsule.height)
            }
            val density = Resources.getSystem().displayMetrics.density
            return DisplayOverlay(rects, if (glow) (32 * density).toInt() else 0)
        }
    }
}
