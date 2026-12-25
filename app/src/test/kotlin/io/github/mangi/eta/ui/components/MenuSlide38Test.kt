package io.github.mangi.eta.ui.components

import android.app.Application
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.components.coui.ETA_MENU_TAG
import io.github.mangi.eta.ui.components.coui.etaMenuAnchor
import io.github.mangi.eta.ui.components.coui.rememberEtaMenuAnchor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.yukonga.miuix.kmp.basic.Text

/** C18: dispatch one continuous touch stream through the real anchor and menu, not semantic clicks. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h896dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MenuSlide38Test {
    @Test fun slidingIntoEnabledItemSelectsOnceOnlyOnRelease() =
        verify("Ordinary action", expected = listOf("ordinary"))

    @Test fun slidingIntoDisabledItemNeverSelectsIt() =
        verify("Unavailable action", expected = emptyList())

    @Test fun slidingIntoDestructiveItemNeverInvokesItsCallback() =
        verify("Dangerous action", expected = emptyList())

    private fun verify(target: String, expected: List<String>) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val visible = mutableStateOf(false)
        val events = mutableListOf<String>()
        var dismissals = 0
        val panel = Stage3TestPanel(controller.get(), reduceMotion = false, blur = false) {
            EtaAppOverlayHost {
                val anchor = rememberEtaMenuAnchor()
                Box(Modifier.padding(start = 32.dp, top = 120.dp)
                    .width(240.dp).height(88.dp).testTag("slide-anchor")
                    .etaMenuAnchor(anchor)
                    .combinedClickable(onClick = {},
                        onLongClick = { anchor.open { visible.value = true } }),
                    contentAlignment = Alignment.Center) {
                    Text("Hold this message")
                }
                EtaContextMenu(visible.value, onDismiss = {
                    dismissals++
                    visible.value = false
                }, couiAnchor = anchor) {
                    EtaMenuItem("Ordinary action", onClick = { events += "ordinary" })
                    EtaMenuItem("Unavailable action", onClick = { events += "disabled" }, enabled = false)
                    // Synthetic counter only; never change data or trigger a real destructive operation.
                    EtaMenuItem("Dangerous action", onClick = { events += "destructive" }, destructive = true)
                }
            }
        }
        try {
            panel.advance(30)
            // The real EtaCouiOverlayRoot hosts this menu in the main Compose tree.
            // Stage3TestPanel.touch dispatches to that same root, so do not pick
            // an independently positioned popup/window by the text label alone.
            fun descendants(node: SemanticsNode): Sequence<SemanticsNode> =
                sequenceOf(node) + node.children.asSequence().flatMap(::descendants)
            fun mainNodes() = descendants(panel.root().semanticsOwner.unmergedRootSemanticsNode)
            val start = mainNodes().single {
                it.config.getOrNull(SemanticsProperties.TestTag) == "slide-anchor"
            }.boundsInRoot.center
            val downTime = SystemClock.uptimeMillis()
            panel.touch(MotionEvent.ACTION_DOWN, start.x, start.y, downTime)
            panel.advance(80)
            assertTrue("the menu opens while the original finger is still down", visible.value)
            val menu = mainNodes().single {
                it.config.getOrNull(SemanticsProperties.TestTag) == ETA_MENU_TAG
            }
            val targetPoint = descendants(menu).single { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == target }
            }.boundsInRoot.center
            if (expected.isNotEmpty()) panel.capture("menu38/c18-expanded")
            assertTrue("gesture must travel beyond normal touch slop", (targetPoint - start).getDistance() > 16f)

            // Intermediate points and final UP all use the same downTime: no second tap or semantic click.
            for (step in 1..8) {
                val point = start + (targetPoint - start) * (step / 8f)
                panel.touch(MotionEvent.ACTION_MOVE, point.x, point.y, downTime)
                panel.advance()
                assertTrue("dragging over a menu item must not invoke it before release", events.isEmpty())
            }
            panel.touch(MotionEvent.ACTION_UP, targetPoint.x, targetPoint.y, downTime)
            panel.advance(45)
            assertEquals(expected, events)
            if (expected.isNotEmpty()) {
                assertEquals("one accepted gesture dismisses the menu once", 1, dismissals)
                assertTrue(!visible.value)
            }
            panel.advance(20)
            assertEquals("no delayed duplicate actions", expected, events)
        } finally {
            panel.close()
            controller.pause().stop().destroy()
        }
    }
}
