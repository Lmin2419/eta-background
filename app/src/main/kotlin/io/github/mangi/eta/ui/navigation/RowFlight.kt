package io.github.mangi.eta.ui.navigation

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text

/** Scoped to the hub instance. A notification or a different conversation cannot reuse a tap. */
internal class RowFlight {
    var id: String? = null
    var title = ""
    var anchor: Rect? = null
    var owner: FlightSource? = null
    fun visibleIn(host: LayoutCoordinates?, destination: String?, preview: Boolean): Rect? {
        if (!preview || destination == null || destination != id || host?.isAttached != true) return null
        val row = owner?.coords?.takeIf { it.isAttached } ?: return null
        // Local bounds account for side rails, split panes, scroll and clipping.
        if (host.findRootCoordinates() !== row.findRootCoordinates()) return null
        val full = host.localBoundingBoxOf(row, clipBounds = false)
        val original = anchor ?: return null
        if (!PageGrowth.same(original, row.boundsInRoot()) ||
            !PageGrowth.same(full, host.localBoundingBoxOf(row, clipBounds = true))) return null
        return full.takeIf { PageGrowth.usable(it, Rect(0f, 0f, host.size.width.toFloat(), host.size.height.toFloat())) }
    }
    fun clear() { owner = null; anchor = null; id = null; title = "" }
}

internal val LocalRowFlight = staticCompositionLocalOf<RowFlight?> { null }

internal class FlightSource(private val flight: RowFlight?) {
    var coords: LayoutCoordinates? = null
    fun open(id: String, title: String) {
        flight?.clear()
        val rect = coords?.takeIf { it.isAttached }?.boundsInRoot() ?: return
        if (!rect.isFinite || rect.isEmpty) return
        flight?.apply { anchor = rect; this.id = id; this.title = title; owner = this@FlightSource }
    }
}

@Composable
internal fun rememberFlightSource(key: Any?): FlightSource {
    val flight = LocalRowFlight.current
    val source = remember(flight, key) { FlightSource(flight) }
    DisposableEffect(source) {
        onDispose { if (flight != null && flight.owner === source) flight.clear() }
    }
    return source
}

internal fun GraphicsLayerScope.rowFrame(rect: Rect, fraction: Float) {
    if (size.width <= 0 || size.height <= 0) return
    val rest = 1f - fraction.coerceIn(0f, 1f)
    transformOrigin = TransformOrigin(0f, 0f)
    translationX = rect.left * rest
    translationY = rect.top * rest
    scaleX = 1f + rest * (rect.width / size.width - 1f)
    scaleY = 1f + rest * (rect.height / size.height - 1f)
}

internal fun rowBodyAlpha(progress: Float, delay: Float) =
    ((progress - delay) / (1f - delay)).coerceIn(0f, 1f)

@Composable
internal fun RowFlightTitle(label: String, origin: Rect, progress: () -> Float) {
    Text(label, Modifier.padding(end = 58.dp).graphicsLayer {
        val p = (progress() / .74f).coerceIn(0f, 1f)
        translationX = (origin.left + 16f * density) * (1 - p) + 52f * density * p
        translationY = (origin.center.y - size.height / 2) * (1 - p) + 40f * density * p
        alpha = PageGrowth.title(progress())
    }.clearAndSetSemantics { }, maxLines = 1, overflow = TextOverflow.Ellipsis,
        style = EtaTheme.type.rowTitle, color = EtaTheme.colors.textPrimary)
}
