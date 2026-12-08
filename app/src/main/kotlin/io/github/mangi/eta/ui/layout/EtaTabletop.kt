package io.github.mangi.eta.ui.layout

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.*
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker

/** Window coordinates keep the keyboard and the crease independent of status bar insets. */
@Composable
internal fun tabletopHinge(): android.graphics.Rect? {
    val activity = LocalActivity.current ?: return null
    val layout = remember(activity) { WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity) }
    val info by layout.collectAsState(initial = null)
    return info?.displayFeatures?.filterIsInstance<FoldingFeature>()?.firstOrNull {
        it.state == FoldingFeature.State.HALF_OPENED && it.orientation == FoldingFeature.Orientation.HORIZONTAL
    }?.bounds
}
