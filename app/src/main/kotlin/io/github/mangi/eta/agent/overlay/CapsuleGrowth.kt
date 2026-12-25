package io.github.mangi.eta.agent.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.dp

/** One reversible path. Distances below are local to the fully laid out card, in pixels. */
internal object CapsuleGrowth {
    fun width(progress: Float): Float {
        val t = (progress / .45f).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    fun height(progress: Float) = ((progress - .15f) / .85f).coerceIn(0f, 1f)

    /** 手机药丸的旧行退完，标题区刚好展开到全高。两份文字共用一个交接点，反拖也不叠字。 */
    fun headerOpacity(growth: Float, expanded: Boolean): Float {
        val distance = if (expanded) growth - .5f else .5f - growth
        val p = (distance / .12f).coerceIn(0f, 1f)
        return p * (2f - p)
    }

    fun fit(edge: Float, top: Float, height: Float): Float =
        ((edge - top).coerceAtLeast(0f) / height.coerceAtLeast(1f)).coerceAtMost(1f)

    /** 一行露出六成（字已经在边里面）才开始显，露全了正好显全。 */
    fun opacity(fit: Float) = ((fit - .6f) / .4f).coerceIn(0f, 1f)

    /** 末排按钮的底色占满整行，等下沿越过整行后，在卡片底部留白里淡入。 */
    fun actionOpacity(edge: Float, bottom: Float, viewport: Float): Float = when {
        viewport <= 0f -> 0f
        // 小窗下按钮可能需要滚动才能看见。完全展开后交给滚动容器裁剪。
        edge >= viewport -> 1f
        else -> fit(edge, bottom, viewport - bottom)
    }

    /** 只收一点点，看着是原位淡入，不是从很小的字放大出来。 */
    fun scale(fit: Float) = .94f + .06f * opacity(fit)
}

internal class Reveal(val edge: () -> Float) {
    var origin: LayoutCoordinates? = null
    var height by mutableFloatStateOf(0f)
}

internal val LocalReveal = staticCompositionLocalOf<Reveal?> { null }

@Composable
internal fun RevealRegion(
    edge: (Float) -> Float,
    content: @Composable (Modifier) -> Unit,
) {
    val latest = androidx.compose.runtime.rememberUpdatedState(edge)
    val region = remember {
        lateinit var reveal: Reveal
        reveal = Reveal { latest.value(reveal.height) }
        reveal
    }
    CompositionLocalProvider(LocalReveal provides region) {
        content(Modifier.onPlaced { region.origin = it; region.height = it.size.height.toFloat() })
    }
}

@Composable
internal fun Modifier.revealRow(anchored: Boolean = false): Modifier = revealLayer(anchored, lastAction = false)

@Composable
internal fun Modifier.revealLastActions(): Modifier = revealLayer(anchored = false, lastAction = true)

/** Store the offset at placement. Only layers read the moving edge, never measure or layout. */
@Composable
private fun Modifier.revealLayer(anchored: Boolean, lastAction: Boolean): Modifier {
    val region = LocalReveal.current ?: return this
    val page = LocalPagePlace.current
    var own by remember(region, page) { mutableFloatStateOf(Float.POSITIVE_INFINITY) }
    return onPlaced { row ->
        (if (page == null) region.origin else page.origin)?.takeIf { it.isAttached }?.let { own = it.localPositionOf(row, Offset.Zero).y }
    }.graphicsLayer {
        val top = if (page == null) own else page.top + own
        val turned = page?.opacity(own, size.height, CARD_FOOT_DP.dp.toPx()) ?: 1f
        if (lastAction) {
            alpha = turned * CapsuleGrowth.actionOpacity(region.edge(), top + size.height, region.height)
            return@graphicsLayer
        }
        val fit = CapsuleGrowth.fit(region.edge(), top, size.height)
        if (anchored) {
            // Reveal a centred line after its baseline and descenders fit. Never move its semantics or ink.
            alpha = ((fit - .84f) / .16f).coerceIn(0f, 1f)
        } else {
            alpha = turned * CapsuleGrowth.opacity(fit)
            transformOrigin = TransformOrigin(.5f, 0f)
            scaleX = CapsuleGrowth.scale(fit)
            scaleY = scaleX
        }
    }
}

/** 卡片最后一行到下沿的留白。 */
internal const val CARD_FOOT_DP = 16
