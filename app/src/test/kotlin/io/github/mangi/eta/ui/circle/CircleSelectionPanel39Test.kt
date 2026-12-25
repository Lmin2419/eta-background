package io.github.mangi.eta.ui.circle

import android.app.Application
import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.graphics.createBitmap
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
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
        val panel = Stage3TestPanel(host.get(), dark, scale) {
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
            fun label(id: Int) = panel.nodes().first { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == host.get().getString(id) }
            }
            panel.click(label(R.string.circle39_select))
            val box = requireNotNull(selected)
            assertTrue(kotlin.math.abs(box.left - expected.left) <= 2)
            assertTrue(kotlin.math.abs(box.top - expected.top) <= 2)
            assertTrue(kotlin.math.abs(box.right - expected.right) <= 2)
            assertTrue(kotlin.math.abs(box.bottom - expected.bottom) <= 2)
            panel.click(label(R.string.circle39_cancel))
            assertTrue(cancelled)
        } finally {
            panel.close()
            bitmap.recycle()
            host.pause().stop().destroy()
        }
    }
}
