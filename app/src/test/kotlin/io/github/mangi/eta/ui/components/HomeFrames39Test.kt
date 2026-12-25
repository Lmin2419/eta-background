package io.github.mangi.eta.ui.components

import android.app.Application
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.ui.app.hub.ChatHubActions
import io.github.mangi.eta.ui.app.hub.HubBadges
import io.github.mangi.eta.ui.app.hub.HubTab
import io.github.mangi.eta.ui.app.hub.MainHub
import io.github.mangi.eta.ui.app.hub.PangHome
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

/** A02/A03 consecutive real shared-editor scenes. IME visibility is not simulated as a system window. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeFrames39Test {
    @Test fun light() = render("light", false, 1f)
    @Test fun dark() = render("dark", true, 1f)
    @Test @Config(qualifiers = "zh-rCN-w250dp-h896dp-mdpi")
    fun cover() = render("cover", false, 1f)
    @Test fun largeText() = render("font200", false, 2f)

    private fun render(variant: String, dark: Boolean, scale: Float) {
        SettingsDataStore.init(RuntimeEnvironment.getApplication())
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val relay = HomeDraftRelay()
        val home = mutableStateOf(true)
        val prompts = mutableListOf<String>()
        val actions = ChatHubActions({ home.value = false }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
            onOpenPermissions = {}, onSendPrompt = { prompts += it; home.value = false })
        val panel = Stage3TestPanel(host.get(), dark, fontScale = scale, reduceMotion = false, blur = false) {
            HomeDraftHost(relay, home.value, true, if (home.value) 0 else 1,
                if (!home.value) "talk" else null) { arriving ->
                EtaLevelHost(deep = !home.value, composerArrival = arriving, topColor = EtaTheme.colors.canvas, base = {
                    MainHub(HubTab.Chat, {}, HubBadges()) { PangHome("PANG", actions) }
                }) {
                    Stage3ChatFixture(prompts.mapIndexed { i, text -> UserMessageUi("sent-$i", text) },
                        onSubmit = { prompts += it })
                }
            }
        }
        fun editor() = panel.nodes().single { it.config.contains(SemanticsActions.SetText) }
        val draft = "帮我整理这周的安排"
        try {
            panel.advance(30)
            val bounds = editor().boundsInRoot
            val down = SystemClock.uptimeMillis()
            panel.touch(MotionEvent.ACTION_DOWN, bounds.left + 6f, bounds.top + 6f, down)
            panel.advance(2)
            panel.touch(MotionEvent.ACTION_UP, bounds.left + 6f, bounds.top + 6f, down)
            panel.advance(4)
            assertTrue(editor().config[SemanticsProperties.Focused])
            assertTrue(editor().config[SemanticsActions.SetText].action!!(AnnotatedString(draft)))
            panel.advance(4)
            assertTrue(editor().config[SemanticsActions.SetSelection].action!!(2, 2, false))
            panel.advance(4)
            assertEquals(TextRange(2), editor().config[SemanticsProperties.TextSelectionRange])
            val id = editor().id
            val state = checkNotNull(relay.home).state
            panel.captureMotion39("home-chat/$variant/send", change = {
                assertTrue(editor().config[SemanticsActions.OnImeAction].action!!.invoke())
            }, afterFrame = { index ->
                if (index <= 16) {
                    assertEquals("editor replaced during frame $index", id, editor().id)
                    assertTrue("focus lost during frame $index", editor().config[SemanticsProperties.Focused])
                    assertFalse(checkNotNull(relay.trip).from.isEmpty)
                }
            })
            panel.advance(16)
            assertEquals(listOf(draft), prompts)
            assertSame(state, checkNotNull(relay.chat).state)
            // The host state transition models return, not a platform predictive-back drag.
            panel.captureMotion39("home-chat/$variant/return", change = { home.value = true })
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
