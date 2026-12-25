package io.github.mangi.eta.ui.components

import android.app.Application
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.DeviceModeScreens
import io.github.mangi.eta.ui.theme.EtaMotion
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS-w384dp-h640dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LoadingIndicator38Test {
    private val timing = EtaMotion()

    @Test fun shortRequestDisablesImmediatelyAndNeverShowsProgress() = checkPanel { panel, count ->
        assertEquals(300L, timing.skeletonDelayMillis)
        busy = true
        repeat(16) {
            panel.advance()
            assertEquals(0, count())
        }
        assertTrue(panel.nodes().any { it.config.contains(SemanticsProperties.Disabled) })
        busy = false
        repeat(40) {
            panel.advance()
            assertEquals(0, count())
        }
        assertFalse(panel.nodes().any { it.config.contains(SemanticsProperties.Disabled) })
    }

    @Test fun buttonAndRefreshStayVisibleWithoutDelayingContentOrInput() = checkPanel { panel, count ->
        assertEquals(400L, timing.skeletonMinimumMillis)
        val started = SystemClock.uptimeMillis()
        busy = true
        repeat(17) {
            panel.advance()
            assertEquals(0, count())
        }
        for (frame in 1..10) {
            panel.advance()
            if (count() > 0) break
        }
        val first = SystemClock.uptimeMillis()
        assertTrue(first - started >= timing.skeletonDelayMillis)
        panel.advance(3)
        assertEquals(2, count())
        busy = false
        panel.advance(3)
        assertTrue(panel.nodes().any { it.config.getOrNull(SemanticsProperties.TestTag) == "result" })
        assertFalse(panel.nodes().any { it.config.contains(SemanticsProperties.Disabled) })
        while (SystemClock.uptimeMillis() - first < timing.skeletonMinimumMillis - 16) {
            assertEquals(2, count())
            panel.advance()
        }
        panel.advance(10)
        assertEquals(0, count())
    }

    @Test fun secondRequestKeepsIndicatorAndDragRespondsImmediately() = checkPanel { panel, count ->
        busy = true
        panel.advance(26)
        assertEquals(2, count())
        busy = false
        panel.advance(6)
        busy = true
        repeat(28) {
            panel.advance()
            assertEquals(2, count())
        }
        busy = false
        panel.advance(6)
        assertEquals(0, count())
        refresh.connection.onPostScroll(Offset.Zero, Offset(0f, 16f), NestedScrollSource.UserInput)
        panel.advance(2)
        assertEquals(1, count())
    }

    private var busy by mutableStateOf(false)
    private lateinit var refresh: EtaPullRefreshState

    private fun checkPanel(check: (Stage3TestPanel, () -> Int) -> Unit) {
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val label = host.get().getString(R.string.task_visual_running)
        val panel = Stage3TestPanel(host.get(), reduceMotion = false) {
            Column {
                EtaButton("Save", {}, loading = busy)
                refresh = rememberEtaPullRefreshState(busy, {})
                EtaPullRefreshIndicator(refresh)
                if (!busy) EtaButton("Result", {}, Modifier.testTag("result"))
            }
        }
        try {
            panel.advance(10)
            check(panel) {
                panel.nodes().count { label in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
            }
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
