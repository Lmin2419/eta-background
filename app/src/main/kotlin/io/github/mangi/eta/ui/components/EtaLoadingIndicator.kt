package io.github.mangi.eta.ui.components

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlinx.coroutines.delay

/** 只延长指示器的显示。实际内容、操作权限和手势直接跟随请求，离开页面时取消等待。 */
@Composable
internal fun rememberLoadingIndicator(loading: Boolean): Boolean {
    var shown by remember { mutableStateOf(false) }
    if (!loading && !shown) return false
    val motion = EtaTheme.motion
    if (!shown) {
        LaunchedEffect(motion.skeletonDelayMillis) {
            delay(motion.skeletonDelayMillis)
            shown = true
        }
    } else {
        // 从首次显示算起。连续请求只取消隐藏，不让同一个指示器闪灭或重复等待。
        val start = remember { SystemClock.uptimeMillis() }
        if (!loading) {
            LaunchedEffect(motion.skeletonMinimumMillis) {
                val elapsed = SystemClock.uptimeMillis() - start
                delay((motion.skeletonMinimumMillis - elapsed).coerceAtLeast(0L))
                shown = false
            }
        }
    }
    return shown
}
