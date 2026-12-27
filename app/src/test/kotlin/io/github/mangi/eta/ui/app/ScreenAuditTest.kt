package io.github.mangi.eta.ui.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.components.flushMainLooperAfterTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h700dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenAuditTest {
    @Test fun catchesEachFaultAndAcceptsTheSameControlsAfterRepair() {
        DeviceModeScreens.initEnvironment()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val broken = mutableStateOf(true)
        val panel = Stage3TestPanel(controller.get(), dark = true, blur = false) {
            val bad = broken.value
            val text = TextStyle(color = if (bad) Color.Black else Color.White, fontSize = 16.sp)
            Box(Modifier.fillMaxSize().background(if (bad) Color.White else Color.Black)) {
                BasicText("Title", Modifier.offset(8.dp, if (bad) 2.dp else 40.dp), style = text)
                BasicText("Notice", Modifier.offset(8.dp, if (bad) 2.dp else 72.dp), style = text)
                BasicText("Camera", Modifier.offset(if (bad) 176.dp else 220.dp, if (bad) 18.dp else 42.dp), style = text)
                BasicText("Body", Modifier.offset(8.dp, 100.dp), style = text.copy(color = if (bad) Color.LightGray else Color.White))
                Box(Modifier.offset(8.dp, 130.dp).size(100.dp, if (bad) 9.dp else 32.dp).clipToBounds()) {
                    BasicText("Cropped", style = text)
                }
                Box(Modifier.offset(20.dp, 180.dp).size(110.dp, 60.dp).clickable(role = Role.Button) {}) {
                    BasicText(if (bad) "Send\nX" else "Send", style = text)
                }
                Box(Modifier.offset(if (bad) 40.dp else 180.dp, 180.dp).size(100.dp, 60.dp)
                    .clickable(role = Role.Button) {}.semantics { if (bad) contentDescription = "Stop" }) {
                    BasicText("Stop", style = text)
                }
                val configuration = object : ViewConfiguration by LocalViewConfiguration.current {
                    override val minimumTouchTargetSize = DpSize(20.dp, 20.dp)
                }
                CompositionLocalProvider(LocalViewConfiguration provides configuration) {
                    Box(Modifier.offset(20.dp, 270.dp).size(if (bad) 20.dp else 48.dp).clickable(role = Role.Button) {}.semantics {
                        if (!bad) contentDescription = "Back"
                    })
                }
                BasicText("Gesture", Modifier.offset(10.dp, if (bad) 350.dp else 325.dp), style = text)
            }
        }
        try {
            val restricted = listOf(Rect(0f, 0f, 411f, 16f), Rect(170f, 16f, 230f, 38f), Rect(0f, 350f, 411f, 380f))
            panel.advance(8)
            val faults = auditScreen(panel.root(), true, restricted)
            assertEquals(faults.toString(), ScreenFault.entries.toSet(), faults.issues.map { it.fault }.toSet())
            assertEquals(setOf("Title", "Notice", "Camera", "Gesture"),
                faults.issues.filter { it.fault == ScreenFault.SystemArea }.map { it.label }.toSet())
            broken.value = false
            panel.advance(4)
            val fixed = auditScreen(panel.root(), true, restricted)
            assertTrue(fixed.toString(), fixed.issues.isEmpty())
            assertEquals(listOf("Title", "Notice", "Camera", "Body", "Cropped", "Send", "Stop", "Back", "Gesture"), fixed.readingOrder)
        } finally {
            panel.close()
            controller.pause().stop().destroy()
            flushMainLooperAfterTest()
        }
    }
}
