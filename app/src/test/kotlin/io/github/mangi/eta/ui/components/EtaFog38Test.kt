package io.github.mangi.eta.ui.components

import android.app.Application
import android.view.PixelCopy
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.theme.EtaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.basic.Text

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EtaFog38Test {
    @Before fun setUp() = DeviceModeScreens.initEnvironment()

    @Test fun monotoneAndMirrored() {
        val samples = (0..100).map { fogOpacity(it / 100f) }
        assertEquals(1f, samples.first())
        assertEquals(0f, samples.last())
        assertTrue(samples.zipWithNext().all { (a, b) -> a > b })
        samples.zip(samples.reversed()).forEach { (a, b) -> assertEquals(1f, a + b, .00001f) }
    }

    @Test fun inkNeverShowsThroughTitleWithoutBlur() {
        for (night in listOf(false, true)) {
            var expected = 0
            var y = 0
            val shot = DeviceModeScreens.capture("fog38-$night", dark = night, deviceMode = false) {
                val c = EtaTheme.colors
                expected = c.canvas.toArgb()
                Column(Modifier.fillMaxSize().background(c.canvas).padding(16.dp)) {
                    Box(Modifier.weight(1f)) {
                        Article()
                        ChatScrollEdge(null) {
                            Box(Modifier.fillMaxWidth().height(56.dp)
                                .onGloballyPositioned { y = it.boundsInWindow().center.y.toInt() }, Alignment.Center) {
                                Text("工作进展", color = c.textPrimary, style = EtaTheme.type.dialogTitle)
                            }
                        }
                        Column(Modifier.align(Alignment.BottomCenter)) {
                            BottomScrollEdge(null, c.canvas)
                            Box(Modifier.fillMaxWidth().background(c.canvas).padding(vertical = 8.dp)) {
                                EtaTextField(value = "下一步怎么安排？", onValueChange = {})
                            }
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        Column(Modifier.background(c.surfaceRaised).padding(16.dp)) {
                            Text("选择项目", color = c.textPrimary, style = EtaTheme.type.dialogTitle)
                            Box(Modifier.padding(top = 8.dp).etaSheetFog(c.surfaceRaised) { true }) { Article() }
                        }
                        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(64.dp).etaBottomFog(c.canvas),
                            Alignment.Center) { EtaButton("全部项目", onClick = {}) }
                    }
                }
            }
            assertEquals(PixelCopy.SUCCESS, shot.result)
            assertTrue(y > 0)
            for (dy in -16..16) assertEquals(expected, shot.bitmap.getPixel(60, y + dy))
            shot.bitmap.recycle()
        }
    }

    @Composable
    private fun Article() {
        Column(Modifier.fillMaxSize()) {
            repeat(7) {
                Text("本周工作进展已整理。项目进度、已完成的任务和接下来的安排都在这里。", style = EtaTheme.type.body,
                    color = EtaTheme.colors.textPrimary, modifier = Modifier.padding(bottom = 8.dp))
            }
        }
    }
}
