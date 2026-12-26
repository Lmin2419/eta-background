package io.github.mangi.eta.agent.overlay

import android.content.Context
import android.graphics.Point
import android.graphics.Rect
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.WindowManager
import androidx.compose.ui.unit.IntSize
import io.github.mangi.eta.agent.device.HarmonyContainer
import io.github.mangi.eta.config.Prefs
import kotlin.math.roundToInt

/** 屏幕上摄像头那块看不见东西的地方，单位像素，从屏幕左上角量起。圆孔的宽和高相等。 */
internal data class CameraHole(val centerX: Int, val centerY: Int, val width: Int, val height: Int) {
    fun encode(): String = "$centerX,$centerY,$width,$height"

    companion object {
        fun decode(raw: String?): CameraHole? {
            val parts = raw?.split(',')?.mapNotNull(String::toIntOrNull) ?: return null
            if (parts.size != 4 || parts.any { it <= 0 }) return null
            return CameraHole(parts[0], parts[1], parts[2], parts[3])
        }

        /**
         * 系统报的摄像头位置。[rect] 是上边那块「刘海区」，常常一直画到屏幕顶边、比孔大一圈；
         * [shape] 是厂商给的精确轮廓，有就优先用。孔太宽（老式大刘海）、太靠下时不认，返回 null。
         */
        fun detect(rect: Rect?, shape: RectF?, screen: IntSize, density: Float): CameraHole? {
            if (rect == null || rect.isEmpty || screen.width <= 0) return null
            val area = RectF(rect)
            val exact = shape?.takeIf { it.width() > 0f && it.height() > 0f && RectF.intersects(it, area) } ?: area
            val width = exact.width()
            if (width < 8 * density || width > screen.width * 0.4f || exact.bottom > screen.height * 0.15f) return null
            // 从屏幕顶边一直画到孔底的长条：孔在最下面，是个圆。
            val round = exact.height() > width * 1.2f
            val height = if (round) width else exact.height()
            val centerY = if (round) exact.bottom - width / 2f else exact.centerY()
            return CameraHole(exact.centerX().roundToInt(), centerY.roundToInt(), width.roundToInt(), height.roundToInt())
        }

        /** 系统没报摄像头时，校正从这里起步：正中间、离顶边 24dp、直径 26dp。 */
        fun guess(screen: IntSize, density: Float): CameraHole =
            CameraHole(screen.width / 2, (24 * density).roundToInt(), (26 * density).roundToInt(), (26 * density).roundToInt())

        /**
         * 纯血鸿蒙的容器不一定报摄像头在哪，按状态栏的高度估：正中间，圆心在四分之三处，直径六成。
         * 比例是从用户真机照片上量的（2026-12-26），差一点可以在校正页里挪。
         */
        fun behindHarmonyBar(screen: IntSize, statusBar: Int): CameraHole {
            val size = (statusBar * 0.62f).roundToInt().coerceAtLeast(1)
            return CameraHole(screen.width / 2, (statusBar * 0.75f).roundToInt().coerceAtLeast(1), size, size)
        }
    }
}

/** 摄像头在哪：用户校正过就用校正的，没有就用系统报的。折叠屏两块屏尺寸不同、横竖屏位置也不同，各记各的。 */
internal object CameraHoles {
    data class Screen(val size: IntSize, val rotation: Int) {
        val key: String get() = "${size.width}x${size.height}_$rotation"
    }

    @Suppress("DEPRECATION")
    fun screen(context: Context): Screen? {
        val display = mainDisplay(context) ?: return null
        val size = Point().also(display::getRealSize)
        return Screen(IntSize(size.x, size.y), display.rotation)
    }

    fun detected(context: Context, screen: Screen? = screen(context)): CameraHole? {
        val cutout = runCatching { mainDisplay(context)?.cutout }.getOrNull() ?: return null
        val shape = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { cutout.cutoutPath?.let { path -> RectF().also { path.computeBounds(it, true) } } }.getOrNull()
        } else null
        return CameraHole.detect(cutout.boundingRectTop, shape, screen?.size ?: return null, context.resources.displayMetrics.density)
    }

    fun corrected(screen: Screen?): CameraHole? = screen?.let { CameraHole.decode(Prefs.cameraHole(it.key)) }

    fun current(context: Context): CameraHole? {
        val screen = screen(context) ?: return null
        return corrected(screen) ?: automatic(context, screen)
    }

    /** 没校正过时用哪个位置：系统报的；鸿蒙容器没报就按状态栏估一个。 */
    fun automatic(context: Context, screen: Screen): CameraHole? = detected(context, screen)
        ?: if (HarmonyContainer.active(context)) CameraHole.behindHarmonyBar(screen.size, CapsulePlacement.statusBarHeight(
            context.getSystemService(WindowManager::class.java), context.resources.displayMetrics.density)) else null

    /** 这块屏幕校正过没有。 */
    fun isCorrected(context: Context): Boolean = corrected(screen(context)) != null

    /** 这块屏幕的校正页还没打开过：卡片里提醒一下。看过、觉得挺准的人不必非动一下。 */
    fun needsCheck(context: Context): Boolean = screen(context)?.let { !Prefs.cameraHoleChecked(it.key) } ?: false

    /** [hole] 传 null 就是恢复自动识别。 */
    fun save(screen: Screen, hole: CameraHole?): Boolean = Prefs.setCameraHole(screen.key, hole?.encode())

    private fun mainDisplay(context: Context): Display? =
        context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
}
