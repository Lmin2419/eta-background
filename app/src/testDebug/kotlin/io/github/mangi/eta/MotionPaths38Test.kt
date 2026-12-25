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
import androidx.compose.foundation.background
import io.github.mangi.eta.ui.components.ChatMessageItem
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.theme.EtaTheme
import top.yukonga.miuix.kmp.basic.Text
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
class MotionPaths38Test {
    @org.junit.Before fun init() = io.github.mangi.eta.ui.app.DeviceModeScreens.initEnvironment()
    @org.junit.After fun drain() = io.github.mangi.eta.ui.components.flushMainLooperAfterTest()

    @Test fun openAndReturn() {
        for (dark in listOf(false, true)) {
            val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            var deep by mutableStateOf(false)
            var image by mutableStateOf(false)
            val p = mutableFloatStateOf(0f)
            lateinit var row: FlightSource
            val panel = Stage3TestPanel(host.get(), dark, reduceMotion = false) {
                if (image) SampleFrame(motionScenes1.first { it.name == "image" }) { p.floatValue }
                else EtaLevelHost(deep, destination = "one", captureRows = true,
                    baseColor = EtaTheme.colors.groupedCanvas, topColor = EtaTheme.colors.canvas, base = {
                        row = rememberFlightSource("one")
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            listOf("上周计划", "本周进展", "联调记录").forEachIndexed { index, title ->
                                Box(Modifier.fillMaxWidth().height(64.dp)
                                    .then(if (index == 1) Modifier.onGloballyPositioned { row.coords = it }
                                        else Modifier)
                                    .background(EtaTheme.colors.surfaceRaised, EtaTheme.shapes.radiusLg)
                                    .padding(horizontal = 16.dp), contentAlignment = androidx.compose.ui.Alignment.CenterStart) {
                                    Text(title, color = EtaTheme.colors.textPrimary, style = EtaTheme.type.rowTitle)
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                    }) {
                    Column {
                        Text("本周进展", Modifier.padding(start = 52.dp, top = 40.dp, bottom = 16.dp),
                            color = EtaTheme.colors.textPrimary, style = EtaTheme.type.rowTitle)
                        ChatMessageItem(AgentMessageUi("answer", "已整理 3 项进展。\n周一，完成界面初稿。\n周三，核对配色。\n周五，完成联调。", renderMarkdown = false),
                            {}, {}, {}, false, showCopyAction = false)
                    }
                }
            }
            try {
                panel.advance(8)
                val frame = panel.bitmap()
                val sheet = Bitmap.createBitmap(frame.width * 4, frame.height * 4, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(sheet)
                for (path in listOf("row", "image")) {
                    image = path == "image"
                    panel.advance(6)
                    for (opening in listOf(true, false)) {
                        if (!image && opening) row.open("one", "本周进展")
                        repeat(16) { i ->
                            if (image) p.floatValue = (if (opening) i else 15 - i) / 15f
                            else if (i == 1) deep = opening
                            panel.advance(if (i == 15) 40 else 1)
                            frame.eraseColor(0)
                            panel.draw(frame)
                            canvas.drawBitmap(frame, (i % 4 * frame.width).toFloat(), (i / 4 * frame.height).toFloat(), null)
                        }
                        val file = File("build/reports/eta-stage3/motion/38-$path-$opening-$dark.png")
                        file.parentFile?.mkdirs()
                        file.outputStream().use { assertTrue(sheet.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                        sheet.eraseColor(0)
                    }
                }
                sheet.recycle()
                frame.recycle()
            } finally { panel.close(); host.pause().stop().destroy() }
        }
    }
}
