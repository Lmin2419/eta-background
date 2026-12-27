package io.github.mangi.eta.ui.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.ui.components.EtaButton
import io.github.mangi.eta.ui.components.EtaButtonPair
import io.github.mangi.eta.ui.components.EtaPreference
import io.github.mangi.eta.ui.components.EtaSwitch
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
    @Test fun thePermissionRowAndItsNamedToolSwitchKeepSeparateAccessibilityActions() {
        DeviceModeScreens.initEnvironment()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var opened = 0
        var enabled = false
        val panel = Stage3TestPanel(controller.get(), blur = false) {
            EtaPreference("Watch the screen", summary = "Manage permissions", onClick = { opened++ },
                endActions = { EtaSwitch(false, { enabled = it }, label = "Watch the screen") })
        }
        try {
            panel.advance(6)
            val audit = auditScreen(panel.root(), false, emptyList())
            assertTrue(audit.issues.toString(), audit.issues.none { it.fault == ScreenFault.DuplicateName })
            fun actions(n: SemanticsNode): List<SemanticsNode> =
                listOfNotNull(n.takeIf { it.config.contains(SemanticsActions.OnClick) }) + n.children.flatMap(::actions)
            val controls = actions(panel.root().semanticsOwner.rootSemanticsNode)
            assertEquals(2, controls.size)
            val toggle = controls.single { it.config.getOrNull(SemanticsProperties.Role) == Role.Switch }
            assertEquals(listOf("Watch the screen"), toggle.config[SemanticsProperties.ContentDescription])
            assertTrue(toggle.config[SemanticsActions.OnClick].action!!.invoke())
            assertTrue(enabled)
            assertEquals(0, opened)
            assertTrue(controls.single { it.id != toggle.id }.config[SemanticsActions.OnClick].action!!.invoke())
            assertEquals(1, opened)
        } finally {
            panel.close()
            controller.pause().stop().destroy()
            flushMainLooperAfterTest()
        }
    }

    @Test fun translatedActionsStackOnlyWhenTheLabelsNeedMoreSpace() {
        DeviceModeScreens.initEnvironment()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val width = mutableStateOf(250.dp)
        val pressed = mutableListOf<String>()
        val panel = Stage3TestPanel(controller.get(), fontScale = 1.3f, blur = false) {
            EtaButtonPair(Modifier.width(width.value), first = {
                EtaButton("Connect", { pressed += "first" })
            }) {
                EtaButton("Paste and connect", { pressed += "second" })
            }
        }
        try {
            fun label(value: String) = panel.nodes().first {
                it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == value }
            }
            panel.advance(8)
            val first = label("Connect")
            val second = label("Paste and connect")
            assertTrue(first.boundsInRoot.bottom < second.boundsInRoot.top)
            val audit = auditScreen(panel.root(), false, emptyList())
            assertTrue(audit.issues.toString(), audit.issues.isEmpty())
            panel.click(first)
            panel.click(second)
            assertEquals(listOf("first", "second"), pressed)
            width.value = 410.dp
            panel.advance(4)
            assertEquals(label("Connect").boundsInRoot.top, label("Paste and connect").boundsInRoot.top, 1f)
        } finally {
            panel.close()
            controller.pause().stop().destroy()
            flushMainLooperAfterTest()
        }
    }

    @Test fun catchesEachFaultAndAcceptsTheSameControlsAfterRepair() {
        DeviceModeScreens.initEnvironment()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val broken = mutableStateOf(true)
        val panel = Stage3TestPanel(controller.get(), dark = true, blur = false) {
            val bad = broken.value
            val text = TextStyle(color = if (bad) Color.Black else Color.White, fontSize = 16.sp)
            Box(Modifier.fillMaxSize().background(if (bad) Color.White else Color.Black)) {
                BasicText("Title", Modifier.offset(8.dp, if (bad) 2.dp else 40.dp), style = text)
                Box(Modifier.offset(8.dp, 40.dp).graphicsLayer { alpha = 0f }) {
                    BasicText("Hidden title", style = text)
                }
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
