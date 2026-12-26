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
    setOnKeyListener { _, code, event ->
        if (code != KeyEvent.KEYCODE_BACK) return@setOnKeyListener false
        if (event.action == KeyEvent.ACTION_DOWN) down = true
        if (event.action == KeyEvent.ACTION_UP) {
            if (down && !event.isCanceled) close()
            down = false
        }
        true
    }
    return AutoCloseable { setOnKeyListener(null) }
}
