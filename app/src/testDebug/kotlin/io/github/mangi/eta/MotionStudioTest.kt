package io.github.mangi.eta

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import io.github.mangi.eta.ui.components.Stage3TestPanel
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w320dp-h160dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MotionStudioTest {
    @Test fun contactSheets() {
        for (dark in listOf(false, true)) {
            val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            var active by mutableStateOf(scenes.first())
            val p = mutableFloatStateOf(0f)
            var composed = 0
            var measured = 0
            val panel = Stage3TestPanel(host.get(), dark, reduceMotion = false) {
                SideEffect { composed++ }
                Box(Modifier.layout { m, c ->
                    measured++
                    val child = m.measure(c)
                    layout(child.width, child.height) { child.place(0, 0) }
                }) { SampleFrame(active) { p.floatValue } }
            }
            try {
                for (scene in scenes) {
                    active = scene
                    panel.advance(4)
                    val curve = scene.curve()
                    val frame = panel.bitmap()
                    val sheet = Bitmap.createBitmap(frame.width * 4, frame.height * 3, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(sheet)
                    val before = composed to measured
                    repeat(12) { i ->
                        p.floatValue = curve.getValueFromNanos(curve.durationNanos * i / 11)
                        panel.advance()
                        panel.draw(frame)
                        canvas.drawBitmap(frame, (i % 4 * frame.width).toFloat(), (i / 4 * frame.height).toFloat(), null)
                    }
                    assertEquals(scene.name, before, composed to measured)
                    val file = File("build/reports/eta-stage3/motion/${scene.name}-$dark.png")
                    file.parentFile.mkdirs()
                    file.outputStream().use { assertTrue(sheet.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                    sheet.recycle()
                    frame.recycle()
                }
            } finally { panel.close(); host.pause().stop().destroy() }
        }
    }
}
