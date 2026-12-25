package io.github.mangi.eta.agent.document

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.components.Stage3TestPanel
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w384dp-h640dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DocumentPageSource38Test {
    @Test fun singleLineCanContinueAndSwitchingFilesResetsHistoryEvenAtSamePosition() {
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = host.get()
        fun draft(name: String, text: String) = DocumentShelf.allocate(name).also {
            val bytes = text.toByteArray()
            DocumentShelf.copy(activity, it, bytes.inputStream(), bytes.size.toLong())
        }
        val body = "a".repeat(15_997)
        val first = draft("first.txt", body + "tail")
        val second = draft("second.txt", "second")
        val third = draft("third.txt", "third")
        val source = mutableStateOf(DocumentCitation(first.absolutePath, highlight = false))
        val panel = Stage3TestPanel(activity, blur = false) {
            DocumentPreview(source.value, owner = null, draft = true, onClose = {})
        }
        fun awaitText(expected: String) {
            repeat(120) {
                panel.advance(2)
                if (panel.nodes().any { node ->
                        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == expected }
                    }) return
                Thread.sleep(5)
            }
            error("Missing " + expected.take(32))
        }
        fun controls(label: Int) = panel.nodes().filter {
            activity.getString(label) in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }
        try {
            awaitText("L1 $body")
            panel.click(controls(R.string.doc_next).first())
            awaitText("tail")
            source.value = DocumentCitation(second.absolutePath, highlight = false)
            awaitText("L1 second")
            assertTrue(controls(R.string.doc_previous).isEmpty())
            source.value = DocumentCitation(third.absolutePath, highlight = false)
            awaitText("L1 third")
            assertTrue(controls(R.string.doc_previous).isEmpty())
        } finally {
            panel.close()
            listOf(first, second, third).forEach { DocumentShelf.discardDraft(activity, it) }
            host.pause().stop().destroy()
        }
    }
}
