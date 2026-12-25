package io.github.mangi.eta.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent

/** Apply after the clip, only to the bitmap or chart marks. Never tint text or exported data. */
@Composable
internal fun Modifier.etaMediaShade(): Modifier {
    val shade = EtaTheme.colors.mediaShade
    if (shade.alpha == 0f) return this
    return drawWithContent {
        drawContent()
        drawRect(shade)
    }
}
