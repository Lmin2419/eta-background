package io.github.mangi.eta.ui.app

import android.app.Application
import android.view.PixelCopy
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.data.db.TestDatabaseRule
import io.github.mangi.eta.ui.screens.memory.MemoryPreview
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w300dp-h770dp-mdpi")
class BlankStates37Test {
    @get:Rule val database = TestDatabaseRule()

    @Test fun emptyMemoryHasOneNamedEditorActionEvenOnNarrowCover() {
        PageCrawler.initEnvironment()
        var starts = 0
        val edit = RuntimeEnvironment.getApplication().getString(R.string.memory_mode_edit)
        val shot = DeviceModeScreens.capture("refine37-empty-memory", deviceMode = false, act = { panel ->
            panel.click(panel.nodes().single { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == edit }
            })
            panel.advance(8)
        }) {
            DeviceModeScreens.SettingsProviders { MemoryPreview("   ") { starts++ } }
        }
        shot.bitmap.recycle()
        assertEquals(PixelCopy.SUCCESS, shot.result)
        assertEquals(1, starts)
    }
}
