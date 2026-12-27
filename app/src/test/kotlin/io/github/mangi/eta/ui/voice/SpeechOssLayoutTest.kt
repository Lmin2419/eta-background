package io.github.mangi.eta.ui.voice

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.ImeAction
import io.github.mangi.eta.data.db.TestDatabaseRule
import io.github.mangi.eta.data.model.SpeechOssConfig
import io.github.mangi.eta.testing.awaitFor
import io.github.mangi.eta.ui.app.PageCrawler
import io.github.mangi.eta.ui.app.ScreenFault
import io.github.mangi.eta.ui.app.auditScreen
import io.github.mangi.eta.ui.components.EtaAppOverlayHost
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.flushMainLooperAfterTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "zh-rCN-w360dp-h780dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SpeechOssLayoutTest {
    @get:Rule val database = TestDatabaseRule()

    @Test fun endpointDisplaysTheEntireUrlWithoutHorizontalScrolling() {
        PageCrawler.initEnvironment()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(controller.get(), fontScale = 1.3f, blur = false) {
            EtaAppOverlayHost { SpeechOssScreen {} }
        }
        try {
            val url = SpeechOssConfig().endpoint
            fun field() = panel.nodes().singleOrNull {
                it.config.getOrNull(SemanticsProperties.EditableText)?.text == url
            }
            assertTrue("Endpoint not loaded", awaitFor(15_000, { field() != null }) { panel.advance(3) })
            panel.advance(20)
            val input = checkNotNull(field())
            val results = mutableListOf<TextLayoutResult>()
            assertTrue(input.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results))
            val layout = results.single()
            assertEquals(url, layout.layoutInput.text.text)
            assertEquals(ImeAction.Next, input.config[SemanticsProperties.ImeAction])
            assertTrue(layout.lineCount > 1 && !layout.hasVisualOverflow)
            assertTrue(layout.size.height <= input.boundsInRoot.height + 1f)
            val issues = auditScreen(panel.root(), false, emptyList()).issues
            assertTrue(issues.toString(), issues.none { it.label == url && it.fault == ScreenFault.Clipped })
            panel.capture("speech-oss-endpoint-360-130")
        } finally {
            panel.close()
            controller.pause().stop().destroy()
            flushMainLooperAfterTest()
        }
    }
}
