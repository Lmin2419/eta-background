package io.github.mangi.eta.ui.circle

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonKind
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text

/** Edits an image already chosen by the user. Confirmation returns a selection, never sends a request. */
@Composable
internal fun CircleSelectionPanel(
    image: ImageBitmap?,
    onCancel: () -> Unit,
    onConfirm: (CircleBox) -> Unit,
    modifier: Modifier = Modifier,
    regions: List<CircleBox> = emptyList(),
) {
    val palette = EtaTheme.colors
    val rounding = EtaTheme.shapes.sm
    var chosen by remember(image) { mutableStateOf<CircleBox?>(null) }
    val trace = remember(image) { mutableStateListOf<CirclePoint>() }
    val currentRegions by rememberUpdatedState(regions)
    Column(modifier.fillMaxSize().background(palette.canvas).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.selection_assistant_title), style = EtaTheme.type.title1,
            color = palette.textPrimary)
        Text(stringResource(if (image == null) R.string.selection_assistant_unavailable else R.string.selection_assistant_instruction),
            style = EtaTheme.type.footnote, color = palette.textSecondary)
        if (image != null) {
            // Fit the whole source image without changing pixel mapping; the unused bands
            // share the page canvas rather than looking like additional image content.
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Image(image, stringResource(R.string.selection_assistant_image), Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit)
                Canvas(Modifier.fillMaxSize().testTag("circle39-canvas").pointerInput(image) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val fit = CircleImageFit(image.width, image.height, size.width.toFloat(), size.height.toFloat())
                        val initial = CirclePoint(down.position.x, down.position.y)
                        val before = chosen
                        val corner = before?.let { box ->
                            listOf(
                                CircleCorner.TopLeft to CirclePoint(box.left.toFloat(), box.top.toFloat()),
                                CircleCorner.TopRight to CirclePoint(box.right.toFloat(), box.top.toFloat()),
                                CircleCorner.BottomLeft to CirclePoint(box.left.toFloat(), box.bottom.toFloat()),
                                CircleCorner.BottomRight to CirclePoint(box.right.toFloat(), box.bottom.toFloat()),
                            ).minByOrNull { (_, source) ->
                                val point = fit.view(source)
                                (Offset(point.x, point.y) - down.position).getDistance()
                            }?.takeIf { (_, source) ->
                                val point = fit.view(source)
                                (Offset(point.x, point.y) - down.position).getDistance() <= 22.dp.toPx()
                            }?.first
                        }
                        trace.clear()
                        if (corner == null && fit.onImage(initial)) {
                            chosen = null
                            trace += initial
                        }
                        down.consume()
                        var stopped = false
                        var terminal = initial
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || event.changes.count { it.pressed } > 1) {
                                stopped = true
                                break
                            }
                            terminal = CirclePoint(change.position.x, change.position.y)
                            if (corner != null && before != null) {
                                chosen = fit.resize(before, corner, terminal) ?: chosen
                            } else if (trace.isNotEmpty() && trace.size < 2048) {
                                trace += terminal
                            }
                            change.consume()
                            if (!change.pressed) break
                        }
                        if (stopped) chosen = before
                        else if (corner == null && trace.isNotEmpty()) {
                            chosen = fit.selection(trace + terminal, 12.dp.toPx(), currentRegions)
                        }
                        trace.clear()
                    }
                }) {
                    if (size.width <= 0 || size.height <= 0) return@Canvas
                    val fit = CircleImageFit(image.width, image.height, size.width, size.height)
                    val box = chosen
                    val ink = palette.accent
                    if (box != null) {
                        val a = fit.view(CirclePoint(box.left.toFloat(), box.top.toFloat()))
                        val b = fit.view(CirclePoint(box.right.toFloat(), box.bottom.toFloat()))
                        val x0 = fit.left
                        val y0 = fit.top
                        val x1 = x0 + image.width * fit.scale
                        val y1 = y0 + image.height * fit.scale
                        val shade = palette.island.copy(alpha = .46f)
                        fun shadeArea(l: Float, t: Float, r: Float, btm: Float) {
                            if (r > l && btm > t) drawRect(shade, Offset(l, t), Size(r - l, btm - t))
                        }
                        shadeArea(x0, y0, x1, a.y)
                        shadeArea(x0, b.y, x1, y1)
                        shadeArea(x0, a.y, a.x, b.y)
                        shadeArea(b.x, a.y, x1, b.y)
                        // The supplied image can be any color. Use the existing contrasting
                        // primary-button pair behind the accent boundary and handle discs
                        // so neither a light nor a dark image can hide the corner controls.
                        val selectionSize = Size(b.x - a.x, b.y - a.y)
                        val selectionOrigin = Offset(a.x, a.y)
                        val radius = CornerRadius(rounding.toPx())
                        drawRoundRect(palette.onPrimaryButton, selectionOrigin, selectionSize,
                            radius, style = Stroke(4.dp.toPx()))
                        drawRoundRect(ink, selectionOrigin, selectionSize,
                            radius, style = Stroke(2.dp.toPx()))
                        for (p in listOf(Offset(a.x, a.y), Offset(b.x, a.y), Offset(a.x, b.y), Offset(b.x, b.y))) {
                            drawCircle(palette.onPrimaryButton, 9.dp.toPx(), p)
                            drawCircle(palette.primaryButton, 6.dp.toPx(), p)
                        }
                    }
                    if (trace.size > 1) {
                        val path = Path().apply {
                            moveTo(trace.first().x, trace.first().y)
                            trace.drop(1).forEach { lineTo(it.x, it.y) }
                        }
                        drawPath(path, ink, style = Stroke(2.dp.toPx()))
                    }
                }
            }
        } else Spacer(Modifier.weight(1f))
        EtaButton(stringResource(R.string.selection_assistant_select), {
            chosen?.let(onConfirm)
        }, modifier = Modifier.fillMaxWidth(), enabled = image != null && chosen != null,
            kind = EtaButtonKind.Primary)
        EtaButton(stringResource(R.string.selection_assistant_cancel), onCancel,
            modifier = Modifier.fillMaxWidth(), kind = EtaButtonKind.Ghost)
    }
}
