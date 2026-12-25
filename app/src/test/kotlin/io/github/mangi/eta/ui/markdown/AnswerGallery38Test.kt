package io.github.mangi.eta.ui.markdown

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import io.github.mangi.eta.AnswerScene38
import io.github.mangi.eta.answerSamples38
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h804dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AnswerGallery38Test {
    @Test fun compareArticles() {
        DeviceModeScreens.initEnvironment()
        assertEquals(20, answerSamples38.size)
        for (night in listOf(false, true)) {
            var index by mutableIntStateOf(0)
            val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
            val panel = Stage3TestPanel(activity.get(), dark = night, blur = false) {
                key(index) { AnswerScene38(index) }
            }
            try {
                val dir = File("build/reports/answers38", if (night) "dark" else "light").apply { mkdirs() }
                panel.advance(5)
                val bitmap = panel.bitmap()
                for (sample in answerSamples38.indices) {
                    index = sample
                    panel.advance(8)
                    panel.draw(bitmap)
                    assertTrue(panel.nodes().size >= 4)
                    File(dir, "${sample + 1}.png").outputStream().use {
                        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                    }
                }
                bitmap.recycle()
            } finally {
                panel.close()
                activity.pause().stop().destroy()
            }
        }
    }
}
