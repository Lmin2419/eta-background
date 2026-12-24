package io.github.mangi.eta

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.Box
import io.github.mangi.eta.ui.components.Stage3TestPanel
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w320dp-h288dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ControlScenesTest {
    @Test fun inspectContentAndMotion() {
        for (dark in listOf(false, true)) for (scene in motionScenes3) {
            val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            val p = mutableFloatStateOf(0f)
            var recomposed = 0
            var measured = 0
            val panel = Stage3TestPanel(host.get(), dark, reduceMotion = false) {
                SideEffect { recomposed++ }
                Box(Modifier.layout { measurable, bounds ->
                    measured++
                    val child = measurable.measure(bounds)
                    layout(child.width, child.height) { child.place(0, 0) }
                }) { SampleFrame(scene) { p.floatValue } }
            }
            try {
                panel.advance(10)
                val count = recomposed to measured
                val frame = panel.bitmap()
                val sheet = Bitmap.createBitmap(frame.width * 4, frame.height * 3, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(sheet)
                val fingerprints = mutableSetOf<Int>()
                val pixels = IntArray(frame.width * frame.height)
                repeat(12) { i ->
                    p.floatValue = i / 11f
                    panel.advance(2)
                    panel.draw(frame)
                    frame.getPixels(pixels, 0, frame.width, 0, 0, frame.width, frame.height)
                    fingerprints += pixels.contentHashCode()
                    assertTrue(scene.name, pixels.count { it != pixels[0] } > 100)
                    canvas.drawBitmap(frame, (i % 4 * frame.width).toFloat(), (i / 4 * frame.height).toFloat(), null)
                }
                val file = File("build/reports/eta-stage3/motion/controls-" + scene.name + "-$dark.png")
                file.parentFile.mkdirs()
                file.outputStream().use { assertTrue(sheet.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                frame.recycle()
                sheet.recycle()
                assertEquals(scene.name, count, recomposed to measured)
                assertTrue("static " + scene.name, fingerprints.size >= 8)
            } finally {
                panel.close()
                host.pause().stop().destroy()
            }
        }
    }
}
