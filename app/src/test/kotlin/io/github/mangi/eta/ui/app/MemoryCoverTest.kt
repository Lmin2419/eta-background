package io.github.mangi.eta.ui.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import io.github.mangi.eta.data.db.TestDatabaseRule
import io.github.mangi.eta.ui.components.EtaAppOverlayHost
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.flushMainLooperAfterTest
import io.github.mangi.eta.ui.model.AgentMemoryUiState
import io.github.mangi.eta.ui.screens.memory.AgentMemoryScreen
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "zh-rCN-w360dp-h300dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MemoryCoverTest {
    @get:Rule val database = TestDatabaseRule()

    @Test fun settingsAndEditableDocumentRemainReachableInShortWindows() {
        PageCrawler.initEnvironment()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(controller.get(), fontScale = 2f, blur = false) {
            EtaAppOverlayHost { AgentMemoryScreen(AgentMemoryUiState(isLoading = false)) {} }
        }
        try {
            panel.advance(40)
            fun editor() = panel.nodes().single { it.config.contains(SemanticsProperties.EditableText) }
            val scroll = panel.nodes().firstOrNull { it.config.contains(SemanticsActions.ScrollBy) }
            assertTrue(checkNotNull(scroll).config[SemanticsActions.ScrollBy].action!!.invoke(0f, 1800f))
            panel.advance(40)
            assertTrue("Editor still hidden after scrolling: " + editor().boundsInRoot, editor().boundsInRoot.height >= 44f)
            panel.capture("memory-cover-editor")
        } finally {
            panel.close()
            controller.pause().stop().destroy()
            flushMainLooperAfterTest()
        }
    }
}
