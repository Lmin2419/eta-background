package io.github.mangi.eta.ui.components

import android.app.Application
import android.view.KeyEvent as AndroidKey
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import io.github.mangi.eta.ui.app.DeviceModeScreens
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatCommandPanelTest {
    @org.junit.Before fun initializeSettings() = DeviceModeScreens.initEnvironment()

    private val entries = listOf(
        ChatCommand(ChatCommandKind.Task, "a", "整理购物清单", "把本周需要买的东西列出来"),
        ChatCommand(ChatCommandKind.Skill, "a", "阅读笔记"),
        ChatCommand(ChatCommandKind.Character, "a", "小胖"),
    )
    private val roles = mutableListOf<String>()
    private val submitted = mutableListOf<String>()
    private var refreshes = 0
    private val source = ChatCommandSource({ refreshes++ }, { entries }, roles::add)

    @Test fun parserLeavesOrdinaryTextAloneAndMatchesAcrossLanguages() {
        assertEquals("", commandQuery("/"))
        listOf(" /a", "https://test", "/tmp/file", "/a\\b", "/ word", "/a\nb", "reply /").forEach {
            assertNull(it, commandQuery(it))
        }
        assertEquals(listOf(entries[0]), matchingCommands(entries, "整单"))
        val other = entries[0].copy(name = "My READING", id = "second")
        val same = entries[1].copy(name = "Reading")
        assertEquals(listOf(same, other), matchingCommands(listOf(other, same), "READ"))
        assertEquals(3, entries.map { it.key }.distinct().size)
    }

    @Test fun onlyInstalledAndEnabledSkillsAreSuggested() {
        val visible = io.github.mangi.eta.ui.model.SkillItemUi("id", "Notes", "", "builtin", true, true, emptyList())
        val catalog = chatCommands(emptyList(), listOf(visible, visible.copy(id = "off", enabled = false),
            visible.copy(id = "missing", installed = false)), emptyList())
        assertEquals(listOf("id"), catalog.map { it.id })
    }

    @Test fun hardwareAndTouchPickIntoTheDraftOrOpenTheSelectedCharacter() = withComposer { panel ->
        panel.type("/")
        assertTrue(panel.showing())
        assertEquals(1, refreshes)
        panel.key(AndroidKey.KEYCODE_DPAD_DOWN)
        panel.key(AndroidKey.KEYCODE_ENTER)
        assertTrue(panel.draft().contains("阅读笔记"))
        assertFalse(panel.showing())
        panel.type("/整单")
        panel.tap("整理购物清单")
        assertEquals(entries[0].draft, panel.draft())
        panel.type("/小")
        panel.tap("小胖")
        assertEquals(listOf("a"), roles)
        assertTrue(submitted.isEmpty())
    }

    @Test fun escapePreservesTheDraftAndPathsStayInTheEditor() = withComposer { panel ->
        panel.type("/")
        panel.key(AndroidKey.KEYCODE_ESCAPE)
        assertFalse(panel.showing())
        assertEquals("/", panel.draft())
        panel.type("/folder/file")
        assertFalse(panel.showing())
        assertEquals("/folder/file", panel.draft())
        panel.type("/阅读")
        assertTrue(panel.showing())
        panel.tap("关闭")
        assertFalse(panel.showing())
        assertTrue(submitted.isEmpty())
    }

    @Test fun remoteComposerNeverLoadsThePhoneCatalog() = withComposer(remote = true) { panel ->
        panel.type("/")
        assertEquals(0, refreshes)
        assertFalse(panel.showing())
        assertEquals("/", panel.draft())
    }

    @Test fun composingModifiersAndKeyUpAreLeftToTheEditor() {
        val menu = ChatCommandMenu(entries, 0, { fail() }, { fail() }, { fail() })
        fun enter(action: Int, meta: Int = 0) = KeyEvent(AndroidKey(0, 0, action, AndroidKey.KEYCODE_ENTER, 0, meta))
        assertFalse(menu.handle(enter(AndroidKey.ACTION_DOWN), composing = true))
        assertFalse(menu.handle(enter(AndroidKey.ACTION_DOWN, AndroidKey.META_SHIFT_ON), composing = false))
        assertFalse(menu.handle(enter(AndroidKey.ACTION_UP), composing = false))
    }

    @Test fun phoneLayoutInLightDarkAndLargeType() {
        for ((suffix, dark, scale) in listOf(Triple("light", false, 1f), Triple("dark", true, 1f), Triple("large", false, 2f))) {
            val shot = DeviceModeScreens.capture("commands-$suffix", dark, scale, deviceMode = false, act = { panel ->
                panel.type("/")
                assertTrue(panel.showing())
                assertTrue(panel.hasText("整理购物清单"))
            }) { Stage3ChatFixture(shortcuts = ChatHomeShortcuts(commands = source)) }
            assertEquals(0, shot.result)
            shot.bitmap.recycle()
        }
    }

    @Test fun physicalEnterSendsAndShiftEnterInsertsANewLine() = withComposer { panel ->
        panel.type("first")
        val view = panel.root() as View
        val now = android.os.SystemClock.uptimeMillis()
        for (action in listOf(AndroidKey.ACTION_DOWN, AndroidKey.ACTION_UP)) {
            view.dispatchKeyEvent(AndroidKey(now, now, action, AndroidKey.KEYCODE_ENTER, 0, AndroidKey.META_SHIFT_ON))
        }
        panel.advance(8)
        assertTrue(submitted.isEmpty())
        assertEquals("first\n", panel.field().config[SemanticsProperties.EditableText].text)
        panel.key(AndroidKey.KEYCODE_ENTER)
        assertEquals(listOf("first\n"), submitted)
    }

    private fun withComposer(remote: Boolean = false, block: (Stage3TestPanel) -> Unit) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(controller.get()) {
            CompositionLocalProvider(LocalRemoteComposer provides if (remote) RemoteComposer("Waiting") else null) {
                Stage3ChatFixture(shortcuts = ChatHomeShortcuts(commands = source), onSubmit = submitted::add)
            }
        }
        try { panel.advance(18); block(panel) }
        finally { panel.close(); controller.pause().stop().destroy() }
    }

    private fun Stage3TestPanel.field() = nodes().first { it.config.getOrNull(SemanticsActions.SetText) != null }
    private fun Stage3TestPanel.draft() = field().config[SemanticsProperties.EditableText].text
    private fun Stage3TestPanel.showing() = nodes().any { it.config.getOrNull(SemanticsProperties.TestTag) == "chat-command-panel" }
    private fun Stage3TestPanel.hasText(value: String) = nodes().any {
        it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == value } == true
    }
    private fun Stage3TestPanel.type(value: String) {
        field().config[SemanticsActions.RequestFocus].action!!.invoke()
        field().config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(value))
        advance(12)
    }
    private fun Stage3TestPanel.tap(value: String) {
        click(nodes().first { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == value } == true })
        advance(10)
    }
    private fun Stage3TestPanel.key(code: Int) {
        val view = root() as View
        view.dispatchKeyEvent(AndroidKey(AndroidKey.ACTION_DOWN, code))
        view.dispatchKeyEvent(AndroidKey(AndroidKey.ACTION_UP, code))
        advance(8)
    }
}
