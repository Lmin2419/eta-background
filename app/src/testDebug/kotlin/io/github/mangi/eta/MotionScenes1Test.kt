package io.github.mangi.eta

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.*
import io.github.mangi.eta.ui.navigation.*
import io.github.mangi.eta.ui.markdown.*
import io.github.mangi.eta.ui.components.Stage3TestPanel
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w360dp-h320dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MotionScenes1Test {
    @org.junit.Before fun init() = io.github.mangi.eta.ui.app.DeviceModeScreens.initEnvironment()

    @org.junit.After fun drain() = io.github.mangi.eta.ui.components.flushMainLooperAfterTest()

    @Test fun immediateBackAndScrolledOriginInSecondPane() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var deep by mutableStateOf(false)
        var offset by mutableIntStateOf(0)
        var flight: RowFlight? = null
        lateinit var row: FlightSource
        var pane: LayoutCoordinates? = null
        var entries = 0
        val panel = Stage3TestPanel(activity.get(), reduceMotion = false) {
            Row(Modifier.fillMaxSize()) {
                Spacer(Modifier.width(96.dp))
                Box(Modifier.weight(1f).onGloballyPositioned { pane = it }) {
                    EtaLevelHost(deep, destination = "one", captureRows = true, base = {
                        flight = LocalRowFlight.current
                        row = rememberFlightSource("one")
                        Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(0, (90 - offset).dp.roundToPx()) }.height(60.dp).fillMaxWidth()
                            .onGloballyPositioned { row.coords = it })
                    }) { DisposableEffect(Unit) { entries++; onDispose {} } }
                }
            }
        }
        try {
            panel.advance(5)
            row.open("one", "本周进展")
            val first = checkNotNull(flight?.visibleIn(pane, "one", true))
            assertEquals(0f, first.left, .5f)
            assertNull(flight?.visibleIn(pane, "two", true))
            assertNull(flight?.visibleIn(pane, "one", false))
            repeat(2) { row.open("one", "本周进展"); deep = true }
            panel.advance(3)
            deep = false
            panel.advance(45)
            assertEquals(1, entries)
            assertNull(flight?.id)
            offset = 48
            panel.advance(4)
            row.open("one", "本周进展")
            assertTrue(checkNotNull(flight?.visibleIn(pane, "one", true)).top < first.top)
            deep = true
            panel.advance(45)
            deep = false
            panel.advance(45)
            assertEquals(2, entries)
            assertNull(flight?.id)
        } finally { panel.close(); activity.pause().stop().destroy() }
    }

    @Test fun contactSheets() {
        for (dark in listOf(false, true)) {
            val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            var active by mutableStateOf(motionScenes1.first())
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
                for (scene in motionScenes1) {
                    active = scene
                    panel.advance(8)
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
                    val file = File("build/reports/eta-stage3/motion/chat-${scene.name}-$dark.png")
                    file.parentFile.mkdirs()
                    file.outputStream().use { assertTrue(sheet.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                    sheet.recycle()
                    frame.recycle()
                }
            } finally { panel.close(); host.pause().stop().destroy() }
        }
    }
    @Test fun onlyLastParagraphRecomposesWhenAppendingToThirtyThousandCharacters() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val prefix = ("正文".repeat(1000) + "\n\n").repeat(15)
        val parser = StreamingGfmParserSession()
        val counts = mutableMapOf<Int, Int>()
        val coordinator = SmoothTextRevealCoordinator()
        coordinator.onParagraphCommit = { key ->
            counts[key] = counts.getOrDefault(key, 0) + 1
        }
        var suffix by mutableStateOf("最后")
        val panel = Stage3TestPanel(activity.get(), reduceMotion = false) {
            val style = rememberMarkdownStyle(MarkdownTone.Answer)
            val document = remember(suffix, style) {
                parser.parse(prefix + suffix, isComplete = false, style = style.inline).document
            }
            MarkdownContent(document, style, reveal = coordinator)
        }
        try {
            panel.advance(5)
            assertEquals(16, counts.size)
            assertTrue(prefix.length in counts)
            val before = counts.toMap()
            suffix += "一段"
            panel.advance(4)
            assertEquals(setOf(prefix.length), counts.keys.filter { counts[it] != before[it] }.toSet())
        } finally { panel.close(); activity.pause().stop().destroy() }
    }
}
