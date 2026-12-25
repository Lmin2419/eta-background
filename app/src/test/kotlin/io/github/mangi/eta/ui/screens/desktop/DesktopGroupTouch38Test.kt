package io.github.mangi.eta.ui.screens.desktop

import android.app.Application
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.remote.DesktopBridgeClient
import io.github.mangi.eta.agent.remote.DesktopSessionsState
import io.github.mangi.eta.agent.remote.DesktopWorkspace
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.ui.components.Stage3TestPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** C15/C16: the workspace header's expand action and trailing plus are real adjacent controls.
 * The app may scale its layout density on a cover display; measure the effective hit area in
 * system dp, not that scaled layout density. Use only an in-memory workspace and callbacks. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h714dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DesktopGroupTouch38Test {
    @Test fun adjacentWorkspaceControlsOnPhone() = verify("desktop-group-touch38-phone", 411)

    @Test
    @Config(qualifiers = "zh-rCN-w250dp-h714dp-mdpi")
    fun adjacentWorkspaceControlsOnCover() = verify("desktop-group-touch38-cover", 250)

    private fun verify(name: String, expectedWindowDp: Int) {
        SettingsDataStore.init(RuntimeEnvironment.getApplication())
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = host.get()
        val calls = mutableListOf<String>()
        val workspace = DesktopWorkspace("fixture", "示例工作区", "/fixture/empty")
        // Stage3TestPanel uses AgentAppTheme with the platform density and LocalWindowInfo;
        // don't provide an artificial layout Density or a simulated touch configuration here.
        val panel = Stage3TestPanel(activity, blur = false) {
            DesktopSessionsContent(
                configured = true,
                connection = DesktopBridgeClient.State.Connected("fixture", "0.9.0", 42),
                sessions = DesktopSessionsState(workspaces = listOf(workspace), loaded = true),
                approvals = emptyList(), creating = false,
                onBack = {}, onOpenSession = {}, onOpenSettings = {},
                onCreate = { calls += "create:${it?.id}" }, onRetry = {},
                onToggleGroup = { calls += "toggle:$it" },
            )
        }
        try {
            panel.advance(40)
            // Save the actual native-rendered component even if a later assertion fails.
            panel.capture(name)
            val addLabel = activity.getString(R.string.desktop_new_session_in, workspace.title)
            val icon = panel.nodes().first { addLabel in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
            val add = generateSequence(icon) { it.parent }.first { it.config.contains(SemanticsActions.OnClick) }
            val expanded = activity.getString(R.string.desktop_group_expanded)
            val collapsed = activity.getString(R.string.desktop_group_collapsed)
            val toggle = panel.nodes().single { node ->
                val state = node.config.getOrNull(SemanticsProperties.StateDescription)
                node.config.contains(SemanticsActions.OnClick) && (state == expanded || state == collapsed)
            }
            val addLayout = add.boundsInRoot
            val toggleLayout = toggle.boundsInRoot
            val addTouch = add.touchBoundsInRoot
            val toggleTouch = toggle.touchBoundsInRoot

            // Prove the fixture really has the requested width and compactWindowDensity is active
            // in the product row. Otherwise a cover test might accidentally pass on a phone layout.
            val systemDensity = activity.resources.displayMetrics.density
            val windowDp = (panel.root() as View).width / systemDensity
            val expectedRatio = if (expectedWindowDp == 250) 250f / 320f else 1f
            assertEquals("$name system width (dp)", expectedWindowDp.toFloat(), windowDp, 2f)
            assertEquals("$name toggle layout/system density ratio", expectedRatio, toggle.layoutInfo.density.density / systemDensity, 0.02f)
            assertEquals("$name plus layout/system density ratio", expectedRatio, add.layoutInfo.density.density / systemDensity, 0.02f)

            // Real pointer dispatch near the shared boundary; do not invoke semantics click actions.
            assertTrue("empty adjacent controls: toggle=$toggleLayout plus=$addLayout", !toggleLayout.isEmpty && !addLayout.isEmpty)
            assertTrue("overlapping layout: toggle=$toggleLayout plus=$addLayout", !toggleLayout.overlaps(addLayout))
            assertTrue("workspace controls should be in the same row", toggleLayout.top < addLayout.bottom && addLayout.top < toggleLayout.bottom)
            fun tap(x: Float, y: Float) {
                val down = SystemClock.uptimeMillis()
                panel.touch(MotionEvent.ACTION_DOWN, x, y, down)
                panel.advance(2)
                panel.touch(MotionEvent.ACTION_UP, x, y, down)
                panel.advance(4)
            }
            tap(toggleLayout.right - 1f, toggleLayout.center.y)
            assertEquals(listOf("toggle:fixture"), calls)
            tap(addLayout.left + 1f, addLayout.center.y)
            assertEquals(listOf("toggle:fixture", "create:fixture"), calls)

            // Actual allocated and effective rectangles must both be large enough; automatic hit
            // expansion alone is insufficient for adjacent controls, where it can steal a tap.
            val minimum = 44f * systemDensity
            val failures = mutableListOf<String>()
            for ((label, rect) in listOf("toggle layout" to toggleLayout, "plus layout" to addLayout,
                "toggle effective" to toggleTouch, "plus effective" to addTouch)) {
                if (rect.width + 1f < minimum || rect.height + 1f < minimum) {
                    failures += "$label ${rect.width / systemDensity} x ${rect.height / systemDensity} system dp"
                }
            }
            if (toggleTouch.overlaps(addTouch)) failures += "effective hit rectangles overlap: $toggleTouch / $addTouch"
            assertTrue("$name: ${failures.joinToString()}", failures.isEmpty())
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
