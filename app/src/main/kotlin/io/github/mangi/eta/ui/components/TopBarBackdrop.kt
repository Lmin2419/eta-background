package io.github.mangi.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.app.LocalBlurEnabled
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

@Composable
internal fun rememberTopBarBackdrop(base: Color = EtaTheme.colors.canvas): LayerBackdrop? {
    if (!LocalBlurEnabled.current || !isRuntimeShaderSupported()) return null
    return rememberLayerBackdrop(backgroundColor = base)
}

internal fun Modifier.captureForTopBar(backdrop: LayerBackdrop?): Modifier =
    if (backdrop == null) this else layerBackdrop(backdrop)

internal fun captureForTopBarModifier(backdrop: LayerBackdrop?): Modifier = Modifier.captureForTopBar(backdrop)

@Composable
internal fun topBarContainerColor(backdrop: LayerBackdrop?): Color =
    if (backdrop == null) EtaTheme.colors.canvas else Color.Transparent

internal val ChatScrollEdgeTail = 24.dp

/** Zero slope at both ends. Mirror the same samples for the composer and the bottom bar. */
internal fun fogOpacity(distanceFromBar: Float): Float {
    val t = distanceFromBar.coerceIn(0f, 1f)
    return 1f - t * t * (3f - 2f * t)
}

private fun fogBrush(color: Color, top: Boolean, start: Float = 0f, end: Float = Float.POSITIVE_INFINITY) = Brush.verticalGradient(
    (0..16).map { color.copy(alpha = fogOpacity((if (top) it else 16 - it) / 16f)) },
    startY = start, endY = end,
)

/** The band is outside the title's measured bounds, never behind its letters. */
internal fun Modifier.etaBarFog(color: Color, top: Boolean, visible: () -> Boolean = { true }) = drawWithCache {
    val height = ChatScrollEdgeTail.toPx()
    val origin = Offset(0f, if (top) size.height else -height)
    val brush = fogBrush(color, top, origin.y, origin.y + height)
    val band = Size(size.width, height)
    onDrawBehind {
        drawRect(color)
        if (visible()) drawRect(brush, origin, band)
    }
}

internal fun Modifier.etaBottomFog(color: Color) = etaBarFog(color, top = false)

/** Inside a sheet the scrolling body is clipped at the header. Leave the first row clear at rest. */
internal fun Modifier.etaSheetFog(color: Color, scrolled: () -> Boolean) = drawWithCache {
    val band = Size(size.width, minOf(size.height, ChatScrollEdgeTail.toPx()))
    val brush = fogBrush(color, top = true, end = band.height.coerceAtLeast(1f))
    onDrawWithContent {
        drawContent()
        if (scrolled()) drawRect(brush, size = band)
    }
}

@Composable
private fun FogBand(backdrop: LayerBackdrop?, color: Color, top: Boolean, modifier: Modifier = Modifier) {
    val brush = remember(color, top) { fogBrush(color, top) }
    val blur = if (backdrop == null || !LocalBlurEnabled.current || !isRuntimeShaderSupported()) Modifier else Modifier.progressiveTextureBlur(
        backdrop = backdrop, shape = RectangleShape, gradient = if (top) ProgressiveBlur.Top else ProgressiveBlur.Bottom,
        blurRadius = 12f, colors = BlurColors(blendColors = emptyList()),
    )
    Box(modifier.fillMaxWidth().height(ChatScrollEdgeTail).then(blur).background(brush))
}

@Composable
internal fun TopBarBackdrop(backdrop: LayerBackdrop?, color: Color = EtaTheme.colors.canvas, content: @Composable () -> Unit) {
    Box(Modifier.etaBarFog(color, top = true)) {
        CompositionLocalProvider(LocalEtaGlassBackdrop provides backdrop) { content() }
    }
}

@Composable
internal fun ChatScrollEdge(backdrop: LayerBackdrop?, content: @Composable () -> Unit) {
    val canvas = EtaTheme.colors.canvas
    Column {
        Box(Modifier.fillMaxWidth().background(canvas)) {
            CompositionLocalProvider(LocalEtaGlassBackdrop provides backdrop) { content() }
        }
        FogBand(backdrop, canvas, top = true)
    }
}

@Composable
internal fun BottomScrollEdge(backdrop: LayerBackdrop?, color: Color, modifier: Modifier = Modifier) =
    FogBand(backdrop, color, top = false, modifier = modifier)
