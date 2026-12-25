package io.github.mangi.eta.ui.components

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.DeviceModeScreens
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w250dp-h714dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CoverBack38Test {
    @Test fun backHasFortyFourSystemDpAndRespondsOnce() {
        DeviceModeScreens.initEnvironment()
        val label = RuntimeEnvironment.getApplication().getString(R.string.action_back)
        var backs = 0
        DeviceModeScreens.capture("cover-back38", deviceMode = false, act = { panel ->
            val icon = panel.nodes().first { node ->
                label in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            }
            val target = generateSequence(icon) { it.parent }.first { it.config.contains(SemanticsActions.OnClick) }
            val bounds = target.boundsInRoot
            assertTrue(bounds.toString(), bounds.width >= 44f && bounds.height >= 44f)
            panel.click(target)
            assertEquals(1, backs)
            panel.click(target)
            assertEquals("double tap", 1, backs)
            panel.advance(20)
            panel.click(target)
            assertEquals("later intentional tap", 2, backs)
        }) { MiuixScaffoldPage("设置", { backs++ }) {} }.bitmap.recycle()
    }
}
