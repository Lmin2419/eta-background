package io.github.mangi.eta.ui.theme

import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** Page, card, floating surface. Fill is applied by the caller inside the shadow. */
enum class EtaElevation {
    E0, E1, E2;

    // Floating windows still use this name. Keep one shadow recipe.
    companion object { @JvmField val E3 = E2 }
}

internal fun EtaColors.fillAt(level: EtaElevation) = when (level) {
    EtaElevation.E0 -> canvas
    EtaElevation.E1 -> surface
    EtaElevation.E2 -> surfaceRaised
}

/**
 * Keep the light source overhead, even in a pop-up close to the side of a wide window.
 * A card has a contact shadow only. In dark mode the fill does the work.
 */
@Composable
fun Modifier.etaElevation(level: EtaElevation, shape: Shape): Modifier {
    if (level == EtaElevation.E0) return this
    val colors = EtaTheme.colors
    if (colors.increasedContrast) return border(1.dp, colors.outline, shape)
    if (colors.isDark) return border(.5.dp, colors.surfaceEdge, shape)
    if (level == EtaElevation.E1) return etaDropShadow(shape, 2.dp, colors.shadow.copy(alpha = .055f), offsetY = 1.dp)
    return etaDropShadow(shape, 16.dp, colors.shadowFar, offsetY = 6.dp)
        .etaDropShadow(shape, 3.dp, colors.shadowNear, offsetY = 1.dp)
        .border(.5.dp, colors.surfaceEdge, shape)
}
