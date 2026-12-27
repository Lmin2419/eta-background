package io.github.mangi.eta.ui.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.scheduler.ScheduledTaskHealthSnapshot
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.flushMainLooperAfterTest
import io.github.mangi.eta.ui.screens.scheduled.ScheduledTasksModel
import io.github.mangi.eta.ui.screens.scheduled.scheduledTasksContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "zh-rCN-w360dp-h780dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScheduledGuidanceLayoutTest {
    @Test fun batteryGuidanceDoesNotLeaveOneCharacterOnASeparateLineAtDoubleSize() {
        DeviceModeScreens.initEnvironment()
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = host.get()
        val model = ScheduledTasksModel(emptyList(), emptySet(),
            ScheduledTaskHealthSnapshot(true, false, true), 0L) { _, _ -> }
        val panel = Stage3TestPanel(activity, fontScale = 2f, blur = false) {
            LazyColumn { scheduledTasksContent(model, activity) {} }
        }
        try {
            panel.advance(10)
            val action = activity.getString(R.string.scheduled_health_battery_action)
            val labels = setOf(action, activity.getString(R.string.scheduled_health_battery_title),
                activity.getString(R.string.layout_scheduled_ed_health_battery_summary))
            val node = panel.nodes().first {
                it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == action }
            }
            val layouts = mutableListOf<TextLayoutResult>()
            assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
            assertEquals(1, layouts.single().lineCount)
            val audit = auditScreen(panel.root(), false, emptyList())
            assertTrue(audit.issues.toString(), audit.issues.none {
                it.label in labels && it.fault in setOf(ScreenFault.Orphan, ScreenFault.Clipped, ScreenFault.TextOverlap)
            })
        } finally {
            panel.close()
            host.pause().stop().destroy()
            flushMainLooperAfterTest()
        }
    }
}
