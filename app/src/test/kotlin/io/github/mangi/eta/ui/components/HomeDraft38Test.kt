package io.github.mangi.eta.ui.components

import android.app.Application
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.ui.app.hub.*
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.navigation.EtaLevelHost
import io.github.mangi.eta.ui.theme.EtaTheme
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeDraft38Test {
    @Test fun expandKeepsEditorSelectionAndFocus() = verify(false, false)
    @Test fun sendKeepsEditorAndMovesToTheBottom() = verify(true, true)
    @Test fun returnDuringTransferAndSendAgain() = verify(false, true, true)
    @Test fun reducedMotion() = verify(true, false, reduced = true)

    private fun verify(dark: Boolean, send: Boolean, interrupt: Boolean = false, reduced: Boolean = false) {
        SettingsDataStore.init(RuntimeEnvironment.getApplication())
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val relay = HomeDraftRelay()
        val home = mutableStateOf(true)
        val prompts = mutableListOf<String>()
        val actions = ChatHubActions({ home.value = false }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
            onSendPrompt = { prompts += it; home.value = false })
        val panel = Stage3TestPanel(host.get(), dark, reduceMotion = reduced, blur = false) {
            HomeDraftHost(relay, home.value, true, if (home.value) 0 else 1,
                if (!home.value && send) "talk" else null) { arriving ->
                EtaLevelHost(deep = !home.value, composerArrival = arriving, topColor = EtaTheme.colors.canvas, base = {
                    MainHub(HubTab.Chat, {}, HubBadges()) { PangHome("PANG", actions) }
                }) {
                    Stage3ChatFixture(prompts.mapIndexed { i, text -> UserMessageUi("sent-$i", text) },
                        onSubmit = { prompts += it })
                }
            }
        }
        fun editor() = panel.nodes().single { it.config.contains(SemanticsActions.SetText) }
        val name = when { interrupt -> "interrupt"; reduced -> "reduced"; dark -> "dark"; else -> "light" }
        val draft = "帮我整理这周的安排"
        fun start() {
            panel.advance(24)
            val bounds = editor().boundsInRoot
            assertTrue("editor needs the full touch height", bounds.height >= 44f)
            val down = SystemClock.uptimeMillis()
            panel.touch(MotionEvent.ACTION_DOWN, bounds.left + 6f, bounds.top + 6f, down)
            panel.advance(2)
            panel.touch(MotionEvent.ACTION_UP, bounds.left + 6f, bounds.top + 6f, down)
            panel.advance(4)
            assertTrue("real press must focus the field", editor().config[SemanticsProperties.Focused])
            assertTrue(editor().config[SemanticsActions.SetText].action!!(AnnotatedString(draft)))
            panel.advance(3)
            assertTrue(editor().config[SemanticsActions.SetSelection].action!!(2, 2, false))
            panel.advance(3)
            assertTrue(editor().config[SemanticsProperties.Focused])
        }
        try {
            start()
            if (interrupt) {
                assertTrue(editor().config[SemanticsActions.OnImeAction].action!!.invoke())
                panel.advance(5)
                home.value = true
                panel.advance(32)
                assertNull(relay.trip)
                assertEquals("", editor().config[SemanticsProperties.EditableText].text)
                start()
            }
            val before = editor()
            val id = before.id
            val top = before.boundsInRoot.top
            val state = relay.home!!.state
            panel.capture("home38/$name-source")
            if (send) assertTrue(before.config[SemanticsActions.OnImeAction].action!!.invoke())
            else panel.click(panel.nodes().first { it.config.getOrNull(SemanticsProperties.Text).orEmpty()
                .any { label -> label.text == "PANG" } })
            val tops = mutableListOf<Float>()
            repeat(16) { frame ->
                panel.advance()
                panel.capture("home38/$name-" + frame.toString().padStart(2, '0'))
                val field = editor()
                tops += field.boundsInRoot.top
                assertFalse("source must have a measured height", relay.trip!!.from.isEmpty)
                assertEquals("editor replaced at $frame", id, field.id)
                assertTrue("focus lost at $frame", field.config[SemanticsProperties.Focused])
                if (!send) {
                    assertEquals(draft, field.config[SemanticsProperties.EditableText].text)
                    assertEquals(TextRange(2), field.config[SemanticsProperties.TextSelectionRange])
                }
            }
            panel.advance(16)
            assertSame(state, relay.chat!!.state)
            assertTrue(editor().boundsInRoot.top > top)
            assertTrue(editor().boundsInRoot.width > 0)
            assertTrue(editor().boundsInRoot.height >= 44f)
            if (!reduced) {
                val bottom = editor().boundsInRoot.top
                assertTrue("field did not travel with its card: $tops", tops.any { it in (top + 8f)..(bottom - 8f) })
            }
            assertEquals(if (interrupt) 2 else if (send) 1 else 0, prompts.size)
            assertTrue(editor().config[SemanticsActions.SetText].action!!(AnnotatedString("换个时间")))
            panel.advance(3)
            assertTrue(editor().config[SemanticsActions.OnImeAction].action!!.invoke())
            assertEquals("换个时间", prompts.last())
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
