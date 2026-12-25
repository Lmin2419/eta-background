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
import kotlin.math.abs

/** C23: the real editor grows without stretching its send target or moving it away from the bottom. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "zh-rCN-w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComposerGeometry38Test {
    @Test fun oneThroughSixLinesKeepTheSameEditorAndBottomAlignedSend() {
        SettingsDataStore.init(RuntimeEnvironment.getApplication())
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        try {
            for (dark in listOf(false, true)) {
                val panel = Stage3TestPanel(controller.get(), dark, reduceMotion = false, blur = false) {
                    Stage3ChatFixture()
                }
                try {
                    panel.advance(30)
                    fun editor() = panel.nodes().single { it.config.contains(SemanticsActions.SetText) }
                    fun row() = panel.nodes().single { it.config.getOrNull(SemanticsProperties.TestTag) == "composer-tool-row" }
                    val id = editor().id
                    val density = controller.get().resources.displayMetrics.density
                    val sendLabel = controller.get().getString(R.string.chat_send)
                    var previousHeight = 0f
                    var oneLineHeight = 0f
                    var sendCenterY = Float.NaN
                    val cells = mutableListOf<String>()
                    for (lineCount in 1..6) {
                        val input = (1..lineCount).joinToString("\n") { "第 ${it} 行文字" }
                        assertTrue(editor().config[SemanticsActions.SetText].action!!(AnnotatedString(input)))
                        panel.advance(40)
                        val field = editor()
                        assertEquals(id, field.id)
                        assertEquals(input, field.config[SemanticsProperties.EditableText].text)
                        val bounds = row().boundsInRoot
                        val button = panel.nodes().single {
                            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(sendLabel) == true &&
                                it.config.contains(SemanticsActions.OnClick)
                        }.boundsInRoot
                        assertEquals("send touch width at ${lineCount} lines", 48f * density, button.width, 1f)
                        assertEquals("send touch height at ${lineCount} lines", 48f * density, button.height, 1f)
                        assertEquals("send stays at row bottom", bounds.bottom, button.bottom, 1f)
                        assertTrue("editor remains left of the send target", field.boundsInRoot.right <= button.left + 1f)
                        assertTrue("composer height must not shrink when a line is added", bounds.height >= previousHeight)
                        if (lineCount == 1) {
                            oneLineHeight = bounds.height
                            sendCenterY = button.center.y
                        } else {
                            assertEquals("send remains anchored at the bottom of the screen", sendCenterY, button.center.y, density)
                        }
                        val layouts = mutableListOf<TextLayoutResult>()
                        field.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
                        val layout = layouts.firstOrNull()
                        val lastBaselineDelta = layout?.let {
                            assertEquals("explicit lines should not wrap or clip", lineCount, it.lineCount)
                            val baseline = field.boundsInRoot.top + it.getLineBaseline(it.lineCount - 1)
                            (baseline - button.center.y) / density
                        }
                        cells += "${lineCount} lines: row=${bounds.height / density}dp, " +
                            "sendY=${button.center.y / density}dp, editorY=${field.boundsInRoot.center.y / density}dp, " +
                            "lastBaselineMinusSendCenterDp=${lastBaselineDelta ?: "not exposed"}"
                        panel.capture("editor38/${if (dark) "dark" else "light"}-$lineCount")
                        previousHeight = bounds.height
                    }
                    assertTrue("six lines should occupy visibly more room than one", previousHeight - oneLineHeight >= 60f * density)
                    println("C23 ${if (dark) "dark" else "light"}:\n" + cells.joinToString("\n"))
                    assertTrue(editor().config[SemanticsActions.SetText].action!!(AnnotatedString("回到一行")))
                    panel.advance(40)
                    assertEquals(id, editor().id)
                    assertTrue(abs(row().boundsInRoot.height - oneLineHeight) <= density)
                } finally {
                    panel.close()
                }
            }
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
