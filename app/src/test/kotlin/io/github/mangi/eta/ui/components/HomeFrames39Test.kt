package io.github.mangi.eta.ui.components

import android.app.Application
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalFocusManager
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
        var observedReturn: DraftTrip? = null
        var clearFocus: () -> Unit = {}
        val actions = ChatHubActions({ home.value = false }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
            onOpenPermissions = {}, onSendPrompt = { prompts += it; home.value = false })
        val panel = Stage3TestPanel(host.get(), dark, fontScale = scale, reduceMotion = false, blur = false) {
            val focusManager = LocalFocusManager.current
            SideEffect { clearFocus = { focusManager.clearFocus() } }
            HomeDraftHost(relay, home.value, true, if (home.value) 0 else 1,
                if (!home.value) "talk" else null) { arriving ->
                val returning = LocalReturningDraft.current
                SideEffect { if (returning != null) observedReturn = returning }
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
            // Match the app's committed return: clear the chat focus, then change the host.
            // This is not a platform predictive-back gesture or a device IME recording.
            var traveled = false
            panel.captureMotion39("home-chat/$variant/return", change = {
                clearFocus()
                home.value = true
            }, afterFrame = { frame ->
                assertEquals("single actual editor during return frame $frame", 1,
                    panel.nodes().count { it.config.contains(SemanticsActions.SetText) })
                val returning = observedReturn
                val target = relay.home
                if (returning != null && target != null && !returning.landed) {
                    assertNotSame("chat draft never becomes home draft", returning.source.state, target.state)
                    val source = returning.sourceAlpha(target, 2f)
                    val destination = returning.destinationAlpha(target, 2f)
                    assertTrue("the two separated endpoint cards cannot both be visible", source <= .01f || destination <= .01f)
                    if (returning.move.value > 0f && returning.move.value < 1f && returning.surface != target.card) traveled = true
                }
            })
            assertTrue("a real reverse trip traverses the different editor card positions", traveled)
            panel.advance(16)
            assertNull("the return releases the relay after both page and card land", relay.trip)
            assertNotSame(state, checkNotNull(relay.home).state)
            assertEquals("", checkNotNull(relay.home).state.text.toString())
            assertEquals(listOf(draft), prompts)
            // Programmatic reversal before the outgoing chat is disposed, with a genuine
            // unsent draft and selection. Do not conflate this with predictive Back.
            if (variant == "font200") {
                val nextBounds = editor().boundsInRoot
                val nextDown = SystemClock.uptimeMillis()
                panel.touch(MotionEvent.ACTION_DOWN, nextBounds.left + 6f, nextBounds.top + 6f, nextDown)
                panel.advance(2)
                panel.touch(MotionEvent.ACTION_UP, nextBounds.left + 6f, nextBounds.top + 6f, nextDown)
                panel.advance(4)
                assertTrue(editor().config[SemanticsProperties.Focused])
                assertTrue(editor().config[SemanticsActions.SetText].action!!(AnnotatedString("第二次合成问题")))
                panel.advance(4)
                assertTrue(editor().config[SemanticsActions.OnImeAction].action!!.invoke())
                panel.advance(50)
                val chatDraft = checkNotNull(relay.chat).state
                val unsent = "留在原对话的未发送草稿"
                assertTrue(editor().config[SemanticsActions.SetText].action!!(AnnotatedString(unsent)))
                panel.advance(4)
                assertTrue(editor().config[SemanticsActions.SetSelection].action!!(2, 2, false))
                panel.advance(4)
                clearFocus()
                home.value = true
                panel.advance(4)
                panel.capture("home39/font200-reverse-pending-draft")
                assertEquals(1, panel.nodes().count { it.config.contains(SemanticsActions.SetText) })
                assertNotSame(chatDraft, checkNotNull(relay.home).state)
                assertEquals(unsent, chatDraft.text.toString())
                assertEquals(TextRange(2), chatDraft.selection)
                home.value = false
                panel.advance(12)
                panel.capture("home39/font200-reverse-resumed-chat")
                assertEquals(1, panel.nodes().count { it.config.contains(SemanticsActions.SetText) })
                assertSame(chatDraft, checkNotNull(relay.chat).state)
                assertEquals(unsent, chatDraft.text.toString())
                assertEquals(TextRange(2), chatDraft.selection)
                assertEquals(listOf(draft, "第二次合成问题"), prompts)
            }
        } finally {
            panel.close()
            host.pause().stop().destroy()
        }
    }
}
