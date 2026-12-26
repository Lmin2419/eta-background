package io.github.mangi.eta.core.compat

import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

internal fun Context.animationScale(): Float = if (Build.VERSION.SDK_INT >= 33) ValueAnimator.getDurationScale()
else Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f).coerceAtLeast(0f)

internal fun View.installOverlayBack(close: () -> Unit): AutoCloseable? {
    if (Build.VERSION.SDK_INT >= 33) {
        val dispatcher = findOnBackInvokedDispatcher() ?: return null
        val callback = OnBackInvokedCallback { close() }
        dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback)
        return AutoCloseable { dispatcher.unregisterOnBackInvokedCallback(callback) }
    }
    var down = false
    fun handleBack(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK) return false
        if (event.action == KeyEvent.ACTION_DOWN) down = true
        if (event.action == KeyEvent.ACTION_UP) {
            val shouldClose = down && !event.isCanceled
            down = false
            if (shouldClose) close()
        }
        return true
    }
    setOnKeyListener { _, _, event -> handleBack(event) }
    // Compose 子视图获焦后会跳过父视图的 OnKeyListener。只接手子视图未消费的按键。
    val fallback = View.OnUnhandledKeyEventListener { _, event -> handleBack(event) }
    addOnUnhandledKeyEventListener(fallback)
    return AutoCloseable {
        removeOnUnhandledKeyEventListener(fallback)
        setOnKeyListener(null)
    }
}
