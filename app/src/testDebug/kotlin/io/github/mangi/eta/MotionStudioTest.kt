package io.github.mangi.eta

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.components.EtaSymbols
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Icon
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
    @Test fun iconIndex() {
        val symbols = EtaSymbols::class.java.declaredMethods
            .filter { it.name.startsWith("get") && it.parameterCount == 0 && it.returnType == ImageVector::class.java }
            .sortedBy { it.name }
            .map { it.invoke(EtaSymbols) as ImageVector }
        assertTrue("Incomplete icon index", symbols.size >= 210)
        val folder = File("build/reports/eta-stage3/motion").apply { mkdirs() }
        File(folder, "icon-index.txt").writeText(symbols.joinToString("\n") { it.name })
        for (dark in listOf(false, true)) {
            val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            var symbol by mutableStateOf(symbols.first())
            val panel = Stage3TestPanel(host.get(), dark) {
                Box(Modifier.fillMaxSize().background(EtaTheme.colors.canvas), contentAlignment = Alignment.Center) {
                    Icon(symbol, null, Modifier.size(24.dp), tint = EtaTheme.colors.textPrimary)
                }
            }
            try {
                panel.advance(4)
                val frame = panel.bitmap()
                val cols = 15
                val side = 48
                val sheet = Bitmap.createBitmap(cols * side, (symbols.size + cols - 1) / cols * side, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(sheet)
                val x = frame.width / 2
                val y = frame.height / 2
                val crop = android.graphics.Rect(x - side / 2, y - side / 2, x + side / 2, y + side / 2)
                symbols.forEachIndexed { index, image ->
                    symbol = image
                    panel.advance(2)
                    panel.draw(frame)
                    val left = index % cols * side
                    val top = index / cols * side
                    canvas.drawBitmap(frame, crop, android.graphics.Rect(left, top, left + side, top + side), null)
                    val bg = sheet.getPixel(left, top)
                    val ink = (0 until side * side).count { sheet.getPixel(left + it % side, top + it / side) != bg }
                    assertTrue(image.name, ink in 1 until side * side / 2)
                }
                File(folder, "icons-$dark.png").outputStream().use {
                    assertTrue(sheet.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
                frame.recycle()
                sheet.recycle()
            } finally { panel.close(); host.pause().stop().destroy() }
        }
    }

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
