package io.github.mangi.eta.ui.circle

import android.app.Application
import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.graphics.createBitmap
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.theme.EtaTheme
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w360dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CircleSelectionPanel39Test {
    @Test fun actualTouchSelectionReturnsOnlyTheImageRectangle() = render(false, 1f, "light")

    @Test @Config(qualifiers = "zh-rCN-w250dp-h800dp-mdpi")
    fun coverLargeText() = render(true, 2f, "cover-large-dark")

    private fun render(dark: Boolean, scale: Float, name: String) {
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val bitmap = createBitmap(480, 640)
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width)
            bitmap.setPixel(x, y, if ((x / 40 + y / 40) % 2 == 0) Color.WHITE else Color.BLACK)
        val image = bitmap.asImageBitmap()
        var selected: CircleBox? = null
        var cancelled = false
        var density = 1f
        var fill = 0
        var rim = 0
        var canvasColor = 0
        var contrast = 0f
        val panel = Stage3TestPanel(host.get(), dark, scale) {
            density = LocalDensity.current.density
            val colors = EtaTheme.colors
            fill = colors.primaryButton.toArgb()
            rim = colors.onPrimaryButton.toArgb()
            canvasColor = colors.canvas.toArgb()
            val a = colors.primaryButton.luminance()
            val b = colors.onPrimaryButton.luminance()
            contrast = (maxOf(a, b) + .05f) / (minOf(a, b) + .05f)
            CircleSelectionPanel(image, { cancelled = true }, { selected = it })
        }
        try {
            panel.advance(8)
            val canvas = panel.nodes().single { it.config.getOrNull(SemanticsProperties.TestTag) == "circle39-canvas" }
            val bounds = canvas.boundsInRoot
            val fit = CircleImageFit(bitmap.width, bitmap.height, bounds.width, bounds.height)
            val expected = CircleBox(101, 163, 303, 401)
            fun gesture(action: Int, p: CirclePoint, time: Long) {
                val view = fit.view(p)
                panel.touch(action, bounds.left + view.x, bounds.top + view.y, time)
                panel.advance(1)
            }
            val time = SystemClock.uptimeMillis()
            gesture(MotionEvent.ACTION_DOWN, CirclePoint(101f, 163f), time)
            gesture(MotionEvent.ACTION_MOVE, CirclePoint(303f, 163f), time)
            gesture(MotionEvent.ACTION_MOVE, CirclePoint(303f, 401f), time)
            gesture(MotionEvent.ACTION_MOVE, CirclePoint(101f, 401f), time)
            gesture(MotionEvent.ACTION_UP, CirclePoint(101f, 163f), time)
            panel.advance(6)
            assertNull(selected)
            panel.capture("circle39/$name/selection")
            assertTrue("Handle theme pair contrast", contrast >= 4.5f)
            val rendered = panel.bitmap()
            try {
                panel.draw(rendered)
                fun near(actual: Int, expectedColor: Int): Boolean =
                    abs(Color.red(actual) - Color.red(expectedColor)) <= 12 &&
                        abs(Color.green(actual) - Color.green(expectedColor)) <= 12 &&
                        abs(Color.blue(actual) - Color.blue(expectedColor)) <= 12
                val corners = listOf(
                    Triple(CirclePoint(expected.left.toFloat(), expected.top.toFloat()), -1, -1),
                    Triple(CirclePoint(expected.right.toFloat(), expected.top.toFloat()), 1, -1),
                    Triple(CirclePoint(expected.left.toFloat(), expected.bottom.toFloat()), -1, 1),
                    Triple(CirclePoint(expected.right.toFloat(), expected.bottom.toFloat()), 1, 1),
                )
                for ((point, directionX, directionY) in corners) {
                    val view = fit.view(point)
                    val cx = (bounds.left + view.x).roundToInt()
                    val cy = (bounds.top + view.y).roundToInt()
                    assertTrue("Visible corner fill at $cx,$cy", near(rendered.getPixel(cx, cy), fill))
                    // Sample only the outward quadrant, where no selected white checker
                    // tile can be mistaken for a contrasting ring. Allow raster edge AA.
                    val extent = (11 * density).roundToInt().coerceAtLeast(5)
                    var rimPixels = 0
                    for (dx in 1..extent) for (dy in 1..extent) {
                        val radius = hypot(dx.toFloat(), dy.toFloat())
                        if (radius in (5.5f * density)..(10.5f * density) &&
                            near(rendered.getPixel(cx + directionX * dx, cy + directionY * dy), rim)) rimPixels++
                    }
                    assertTrue("Visible contrasting rim at $cx,$cy", rimPixels >= 2)
                }
                assertTrue("Fixture has vertical fit margin", fit.top >= 4f)
                val marginX = (bounds.left + bounds.width / 2).roundToInt()
                val marginY = (bounds.top + fit.top / 2).roundToInt()
                assertTrue("Unused fit margin uses page canvas", near(rendered.getPixel(marginX, marginY), canvasColor))
            } finally {
                rendered.recycle()
            }
            fun label(id: Int) = panel.nodes().first { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == host.get().getString(id) }
            }
            panel.click(label(R.string.selection_assistant_select))
            val box = requireNotNull(selected)
            assertTrue(kotlin.math.abs(box.left - expected.left) <= 2)
            assertTrue(kotlin.math.abs(box.top - expected.top) <= 2)
            assertTrue(kotlin.math.abs(box.right - expected.right) <= 2)
            assertTrue(kotlin.math.abs(box.bottom - expected.bottom) <= 2)
            // The new painted radii must not change the original 22dp touch hit target,
            // source coordinate mapping, or the explicit confirmation boundary.
            selected = null
            val resizeTime = SystemClock.uptimeMillis()
            gesture(MotionEvent.ACTION_DOWN, CirclePoint(303f, 401f), resizeTime)
            gesture(MotionEvent.ACTION_MOVE, CirclePoint(330f, 450f), resizeTime)
            gesture(MotionEvent.ACTION_UP, CirclePoint(330f, 450f), resizeTime)
            panel.advance(4)
            assertNull(selected)
            panel.capture("circle39/$name/resized")
            panel.click(label(R.string.selection_assistant_select))
            val resized = requireNotNull(selected)
            assertTrue(abs(resized.left - expected.left) <= 2)
            assertTrue(abs(resized.top - expected.top) <= 2)
            assertTrue(abs(resized.right - 330) <= 2)
            assertTrue(abs(resized.bottom - 450) <= 2)
            panel.click(label(R.string.selection_assistant_cancel))
            assertTrue(cancelled)
        } finally {
            panel.close()
            bitmap.recycle()
            host.pause().stop().destroy()
        }
    }
}
