package io.github.mangi.eta.agent.overlay

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.graphics.toArgb
import io.github.mangi.eta.data.model.AppearanceGlowIntensity
import io.github.mangi.eta.data.model.AppearanceGlowStyle
import io.github.mangi.eta.ui.theme.EtaAurora
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AmbientGlowTest {
    private fun perimeter(width: Float, height: Float, radius: Float, density: Float = 2f) =
        screenEdgePath(width, height, ScreenCornerRadii(radius, radius, radius, radius), density)

    @Test
    fun continuousEdgeEnclosesTheWholeDisplay() {
        val path = perimeter(720f, 1560f, 80f)
        val bounds = RectF().also { path.computeBounds(it, true) }
        assertEquals(3f, bounds.left, 1f)
        assertEquals(717f, bounds.right, 1f)
        assertEquals(3f, bounds.top, 1f)
        assertEquals(1557f, bounds.bottom, 1f)
    }

    @Test
    fun edgeUsesDisplayDensityForItsInset() {
        for (density in listOf(1f, 2f, 3f)) {
            val path = perimeter(1080f, 2400f, 120f, density)
            val bounds = RectF().also { path.computeBounds(it, true) }
            assertEquals(1.5f * density, bounds.left, 1f)
            assertEquals(1080f - 1.5f * density, bounds.right, 1f)
        }
    }

    @Test
    fun runningBorderDoesNotPaintTheCameraArea() {
        val bitmap = Bitmap.createBitmap(720, 1560, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.GREEN; style = Paint.Style.STROKE; strokeWidth = 3f }
        Canvas(bitmap).drawPath(perimeter(720f, 1560f, 80f), paint)
        assertEquals(0, bitmap.getPixel(360, 34))
        assertTrue(bitmap.getPixel(3, 780) != 0)
        bitmap.recycle()
    }

    @Test
    fun renderFrames() {
        val density = 2f
        val width = 720
        val height = 1560
        val colors = listOf(EtaAurora.honey, EtaAurora.peach, EtaAurora.rose, EtaAurora.lavender, EtaAurora.honey)
            .map { it.toArgb() }.toIntArray()
        val cutout = RectF(width / 2f - 18f, 26f, width / 2f + 18f, 62f)
        val edge = Path().apply {
            val inset = 1.5f * density
            addRoundRect(RectF(inset, inset, width - inset, height - inset), 80f, 80f, Path.Direction.CW)
        }
        val intensity = AppearanceGlowIntensity.SOFT
        val out = File("build/reports/ambient-glow").apply { mkdirs() }

        fun frame(name: String, withCutout: Boolean = true, draw: Canvas.() -> Unit) {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(0xFFF4F1EC.toInt())
            val card = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
            for (i in 0 until 5) canvas.drawRoundRect(RectF(40f, 180f + i * 220f, width - 40f, 360f + i * 220f), 36f, 36f, card)
            if (withCutout) canvas.drawOval(cutout, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF000000.toInt() })
            canvas.draw()
            File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            // 画了东西：至少有一些像素不是底色或卡片色。
            var lit = 0
            for (y in 0 until height step 4) for (x in 0 until width step 4) {
                val p = bitmap.getPixel(x, y)
                if (p != 0xFFF4F1EC.toInt() && p != 0xFFFFFFFF.toInt() && p != 0xFF000000.toInt()) lit++
            }
            assertTrue("$name drew nothing", lit > 0)
        }

        fun Canvas.paintEdge() {
            val (halo, line) = strokePaints(edgeShader(colors, width.toFloat(), height.toFloat(), 40f), 0, intensity, density, 1f)
            drawPath(edge, halo); drawPath(edge, line)
        }
        frame("1-background-edge") { paintEdge() }
        frame("2-operating-edge") { paintEdge() }
        frame("3-start-sweep") { drawStartSweep(edge, width.toFloat(), 0.35f, colors, intensity, density) }
        frame("4-end-pulse") { drawEndPulse(edge, width.toFloat(), height.toFloat(), 0.5f, colors, intensity, density) }
        frame("5-no-cutout-edge", withCutout = false) { paintEdge() }
    }

    @Test
    fun endPulseIsInvisibleAtBothEndpoints() {
        val bitmap = Bitmap.createBitmap(300, 660, Bitmap.Config.ARGB_8888)
        for (phase in listOf(0f, 1f)) {
            Canvas(bitmap).drawEndPulse(perimeter(300f, 660f, 30f), 300f, 660f, phase,
                intArrayOf(android.graphics.Color.RED, android.graphics.Color.BLUE), AppearanceGlowIntensity.SOFT, 2f)
            assertEquals(0, bitmap.getPixel(3, 330))
        }
        bitmap.recycle()
    }

    @Test
    fun flatAndRoundedScreensBothKeepAClosedEdge() {
        for (radius in listOf(0f, 40f, 120f)) {
            val measure = android.graphics.PathMeasure(perimeter(720f, 1560f, radius), false)
            assertTrue("radius=$radius", measure.isClosed)
            assertTrue(measure.length > 2 * 1560f)
        }
    }
}
