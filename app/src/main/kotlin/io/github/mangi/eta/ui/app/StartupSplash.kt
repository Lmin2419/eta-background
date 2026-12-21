package io.github.mangi.eta.ui.app

import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

internal fun ComponentActivity.installStartupSplash(
    onFirstFrame: () -> Unit = {},
    isContentReady: () -> Boolean,
) {
    StartupSplash(this, isContentReady, onFirstFrame).install()
}

private class StartupSplash(
    private val activity: ComponentActivity,
    private val isContentReady: () -> Boolean,
    private val onFirstFrame: () -> Unit,
) : DefaultLifecycleObserver, ViewTreeObserver.OnPreDrawListener {
    private val content = activity.findViewById<View>(android.R.id.content)

    fun install() {
        activity.lifecycle.addObserver(this)
        // 外观配置异步读取完成后才允许首帧，避免系统启动画面先退到空白窗口。
        content.viewTreeObserver.addOnPreDrawListener(this)
    }

    override fun onPreDraw(): Boolean {
        if (!isContentReady()) return false
        content.viewTreeObserver.removeOnPreDrawListener(this)
        // 31.2 启动计时：这一帧画完后（同一次遍历结束）排在队首记下「第一帧」。
        Handler(Looper.getMainLooper()).postAtFrontOfQueue(onFirstFrame)
        return true
    }

    override fun onDestroy(owner: LifecycleOwner) {
        if (content.viewTreeObserver.isAlive) {
            content.viewTreeObserver.removeOnPreDrawListener(this)
        }
        activity.lifecycle.removeObserver(this)
    }
}
