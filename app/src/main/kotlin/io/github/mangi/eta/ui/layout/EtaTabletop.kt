package io.github.mangi.eta.ui.layout

import android.graphics.Rect
import android.os.Build
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import android.view.WindowManager
import kotlinx.coroutines.flow.catch
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker

/** Window coordinates keep the keyboard and the crease independent of status bar insets. */
@Composable
internal fun tabletopHinge(): Rect? {
    val activity = LocalActivity.current
    val base = LocalContext.current
    val display = LocalView.current.display
    // The voice panel lives in a Service. Only an actual UI context can report its display features.
    val host = remember(activity, base, display) {
        activity ?: display?.let {
            runCatching {
                if (Build.VERSION.SDK_INT >= 31)
                    base.createWindowContext(it, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
                else base.createDisplayContext(it).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
            }.getOrNull()
        }
    } ?: return null
    val layout = remember(host) {
        runCatching {
            val tracker = WindowInfoTracker.getOrCreate(host)
            (if (activity != null) tracker.windowLayoutInfo(activity) else tracker.windowLayoutInfo(host))
                .catch { /* Unsupported OEM overlay. Do not guess the position of the hinge. */ }
        }.getOrNull()
    } ?: return null
    val info by layout.collectAsState(initial = null)
    return info?.displayFeatures?.filterIsInstance<FoldingFeature>()?.firstOrNull {
        it.state == FoldingFeature.State.HALF_OPENED && it.orientation == FoldingFeature.Orientation.HORIZONTAL
    }?.bounds
}

/** Rows above the fold must leave enough height below it for input. Bounds are in window px. */
internal fun lowerReserve(windowHeight: Int, foldTop: Int, foldBottom: Int, minPane: Int): Int =
    if (foldTop >= minPane && foldBottom >= foldTop && foldBottom <= windowHeight - minPane)
        windowHeight - foldTop else 0

/** Use on a bottom-aligned input container with a weighted, scrollable reader above. */
@Composable
internal fun Modifier.tabletopInputArea(): Modifier {
    val hinge = tabletopHinge() ?: return this
    val density = LocalDensity.current
    val height = LocalWindowInfo.current.containerSize.height
    val bottom = WindowInsets.navigationBars.getBottom(density)
    val keyboard = WindowInsets.ime.getBottom(density)
    if (keyboard > bottom) return this
    val reserve = lowerReserve(height - bottom, hinge.top, hinge.bottom, with(density) { 152.dp.roundToPx() })
    if (reserve == 0) return this
    return heightIn(min = with(density) { reserve.toDp() })
        .padding(top = with(density) { hinge.height().toDp() })
}
