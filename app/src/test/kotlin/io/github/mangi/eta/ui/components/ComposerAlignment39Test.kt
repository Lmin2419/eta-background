package io.github.mangi.eta.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import io.github.mangi.eta.R
import io.github.mangi.eta.data.datastore.SettingsDataStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The baseline naturally sits below a glyph's center; the offset must stay consistent as the editor grows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "zh-rCN-w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComposerAlignment39Test {
    @Test fun singleAndMultipleLineBaselinesStayOnTheSameButtonRelativeLine() {
        SettingsDataStore.init(RuntimeEnvironment.getApplication())
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(host.get(), reduceMotion = false, blur = false) { Stage3ChatFixture() }
        try {
            panel.advance(30)
            fun field() = panel.nodes().single { it.config.contains(SemanticsActions.SetText) }
            val label = host.get().getString(R.string.chat_send)
            val density = host.get().resources.displayMetrics.density
            val offsets = (1..6).map { count ->
                val value = (1..count).joinToString("\n") { "第 ${it} 行文字" }
                assertTrue(field().config[SemanticsActions.SetText].action!!(AnnotatedString(value)))
                panel.advance(40)
                val node = field()
                val layouts = mutableListOf<TextLayoutResult>()
                assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
                val layout = layouts.single()
                assertEquals(count, layout.lineCount)
                val button = panel.nodes().single {
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true &&
                        it.config.contains(SemanticsActions.OnClick)
                }.boundsInRoot
                val baseline = node.boundsInRoot.top + layout.getLineBaseline(count - 1)
                (baseline - button.center.y) / density
            }
            // Do not force a text baseline up onto the button center: compare the
            // same glyph's final baseline offset across the exact same fixture.
            offsets.drop(1).forEachIndexed { index, offset ->
                assertEquals("last line position for ${index + 2} lines; full offsets=$offsets",
                    offsets.first(), offset, 1.5f)
            }
            println("C23 39 baseline offsets (dp): $offsets")
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
