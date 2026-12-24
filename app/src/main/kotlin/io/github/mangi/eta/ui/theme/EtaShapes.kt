package io.github.mangi.eta.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.data.model.AppearanceThemePreset

/** The five fixed radii. Use percent rounding only for full pills. */
object EtaShapes {
    val xs = 6.dp
    val sm = 10.dp
    val md = 14.dp
    val lg = 20.dp
    val xl = 28.dp

    val radiusXs = RoundedCornerShape(xs)
    val radiusSm = RoundedCornerShape(sm)
    val radiusMd = RoundedCornerShape(md)
    val radiusLg = RoundedCornerShape(lg)
    val radiusXl = RoundedCornerShape(xl)
    val radiusFull = RoundedCornerShape(percent = 50)
    val radiusWindow = radiusXl
    val userBubble = radiusLg

    /** Concentric corners use the actual inset. Never invert the curve when padding is wider. */
    internal fun insetRadius(outer: Dp, inset: Dp): Dp = (outer - inset.coerceAtLeast(0.dp)).coerceAtLeast(0.dp)
    val insetCard = RoundedCornerShape(insetRadius(lg, sm))
    val insetPanel = RoundedCornerShape(insetRadius(xl, md))

    // Preset arguments remain until the other branches migrate the call sites.
    internal fun composerRadius(@Suppress("UNUSED_PARAMETER") preset: AppearanceThemePreset) = xl
    internal fun cardRadius(@Suppress("UNUSED_PARAMETER") preset: AppearanceThemePreset) = lg
    internal fun messageBubble(@Suppress("UNUSED_PARAMETER") preset: AppearanceThemePreset) = userBubble
}
