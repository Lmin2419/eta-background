package io.github.mangi.eta.agent.overlay

import android.content.Context
import android.view.WindowInsets
import android.view.WindowManager
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 眼前的应用是不是全屏（状态栏被它藏起来了）。
 *
 * 不能看悬浮窗自己收到的 WindowInsets：系统只把「比它更靠上」的窗口的占位告诉它，无障碍浮层在状态栏上面，
 * 收到的信息里根本没有状态栏，读出来永远是「不可见」。2026122206 就是这样把胶囊一直收着，三星上完全看不到。
 * 所以直接向系统要整块屏幕的占位；系统不会主动通知变化，切换窗口时看一次，另外每秒看一次。
 *
 * 拿不准就当没有全屏：全屏时多露一颗小岛没什么，平时看不见才是大事。
 */
internal object StatusBarWatch {
    private const val POLL_MS = 1_000L
    /** 切换应用时状态栏会闪一下，过这么久还藏着才算。 */
    private const val SETTLE_MS = 250L

    private val changes = MutableStateFlow(0)
    /** 这条路确实见到过显示着的状态栏，才相信它说的「藏起来了」。 */
    @Volatile private var trusted = false
    @VisibleForTesting internal var insetsForTest: (() -> WindowInsets)? = null
    /** 问系统要等它回话，展开动画正好也在这时候放：不占主线程。 */
    @VisibleForTesting internal var dispatcher: CoroutineDispatcher = Dispatchers.Default

    /** 无障碍服务看到窗口变了：马上重看一次，不等下一秒。 */
    fun windowsChanged() = changes.update { it + 1 }

    /** 信息里有状态栏、而且是藏着的。没有状态栏这一项时两个都读成 0 和「不可见」，不算。 */
    fun hiddenIn(insets: WindowInsets): Boolean =
        insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top > 0 &&
            !insets.isVisible(WindowInsets.Type.statusBars())

    fun hidden(context: Context): Boolean = runCatching {
        val metrics = if (insetsForTest == null) context.getSystemService(WindowManager::class.java).maximumWindowMetrics else null
        val insets = insetsForTest?.invoke() ?: checkNotNull(metrics).windowInsets
        runCatching { OverlaySignalHistory.local.maximum(insets, metrics?.bounds) }
        if (insets.isVisible(WindowInsets.Type.statusBars())) trusted = true
        trusted && hiddenIn(insets)
    }.getOrDefault(false)

    /** 一直看着，直到协程取消。藏起来要连看两次都是，回来马上算。 */
    suspend fun watch(context: Context, onChange: (hidden: Boolean) -> Unit) {
        while (true) {
            val seen = changes.value
            var now = withContext(dispatcher) { hidden(context) }
            if (now) { delay(SETTLE_MS); now = withContext(dispatcher) { hidden(context) } }
            onChange(now)
            withTimeoutOrNull(POLL_MS) { changes.first { it != seen } }
        }
    }

    @VisibleForTesting internal fun resetForTest() { trusted = false; insetsForTest = null; dispatcher = Dispatchers.Default }
}

/** 应用是不是全屏，见 [StatusBarWatch]。刚出现时先当没有全屏。 */
@Composable
internal fun rememberFullscreen(): Boolean {
    val context = LocalContext.current
    var hidden by remember { mutableStateOf(false) }
    LaunchedEffect(context) { StatusBarWatch.watch(context) { hidden = it } }
    return hidden
}
