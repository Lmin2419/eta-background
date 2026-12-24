package io.github.mangi.eta.ui.navigation

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.*

/** Scoped to the hub instance. A notification or a different conversation cannot reuse a tap. */
internal class RowFlight {
    var bounds: Rect? = null
    var id: String? = null
    var title = ""
    var owner: Any? = null
    fun clear() { owner = null; bounds = null; id = null; title = "" }
}

internal val LocalRowFlight = staticCompositionLocalOf<RowFlight?> { null }

internal class FlightSource(private val flight: RowFlight?) {
    var coords: LayoutCoordinates? = null
    fun open(id: String, title: String) {
        val rect = coords?.takeIf { it.isAttached }?.boundsInRoot() ?: return
        if (!rect.isFinite || rect.isEmpty) return
        flight?.apply { this.id = id; this.title = title; owner = this@FlightSource; bounds = rect }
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
