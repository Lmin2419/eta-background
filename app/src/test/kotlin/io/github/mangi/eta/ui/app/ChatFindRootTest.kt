package io.github.mangi.eta.ui.app

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.AgentRuntimeWire
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.model.AppearanceThemePreset
import io.github.mangi.eta.ui.app.hub.Onboarding
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.model.AgentChatHomeUiState
import io.github.mangi.eta.ui.model.UserMessageUi
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w411dp-h896dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatFindRootTest {
    @Test fun openOldResultInItsOriginalConversationAndKeepDraft() = checkOldResult(AppearanceThemePreset.CLASSIC)
    @Test fun openOldJournalResultInItsOriginalChapterAndKeepDraft() = checkOldResult(AppearanceThemePreset.MULBERRY)

    private fun checkOldResult(preset: AppearanceThemePreset) {
        val app = RuntimeEnvironment.getApplication()
        DeviceModeScreens.initEnvironment()
        shadowOf(app).declareActionUnbindable(AgentRuntimeWire.ACTION_BIND)
        app.getSharedPreferences("eta_hub", Context.MODE_PRIVATE).edit().putBoolean(Onboarding.PREF_SEEN, true).commit()
        val target = "研究海雀，记录第七天的风向。"
        val messages = List(640) { i -> UserMessageUi("a-$i", if (i == 7) target else "样本消息 $i") }
        val state = AgentChatHomeUiState(messages = messages, input = "", isStreaming = false, thinkingEnabled = false)
        val title = "观测记录"
        val other = "其他会话的海雀"
        runBlocking { AgentConversationStore.save(app, "a", mapOf("a" to state, "b" to state.copy(
            messages = listOf(UserMessageUi("b-only", other)))), mapOf("a" to title, "b" to "其他"), mapOf("a" to 1L, "b" to 2L)) }
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(controller.get(), blur = false) {
            CompositionLocalProvider(LocalAppearanceSettings provides LocalAppearanceSettings.current.copy(themePreset = preset)) {
                AgentAppRoot(requestedConversationId = "a")
            }
        }
        fun text(value: String) = panel.nodes().firstOrNull { it.boundsInRoot.height > 1 &&
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { label -> label.text == value } }
        fun waitFor(label: String, condition: () -> Boolean) {
            val end = System.nanoTime() + 15_000_000_000L
            while (!condition()) {
                check(System.nanoTime() < end) { "Missing $label: " + panel.nodes().flatMap {
                    it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }.take(3) }.take(50) }
                panel.advance(4)
                Thread.sleep(4)
            }
        }
        fun draft() = panel.nodes().single { node -> node.config.contains(SemanticsActions.SetText) &&
            generateSequence(node) { it.parent }.any { it.config.getOrNull(SemanticsProperties.TestTag) == "composer-draft-field" } }
        fun openSearch() {
            fun menu() = if (preset == AppearanceThemePreset.MULBERRY) panel.nodes().firstOrNull {
                it.config.getOrNull(SemanticsProperties.TestTag) == "themed-conversation-menu"
            } else text(title)
            waitFor("conversation menu anchor") { menu() != null }
            panel.click(checkNotNull(menu()))
            panel.advance(25)
            val label = app.getString(R.string.find_chat_messages)
            waitFor("menu") { text(label) != null }
            panel.click(checkNotNull(text(label)))
            panel.advance(25)
        }
        try {
            waitFor("latest message") { text("样本消息 639") != null }
            assertNull(text(target))
            assertTrue(draft().config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("未发送草稿")))
            openSearch()
            val input = panel.nodes().single { it.config.contains(SemanticsActions.SetText) &&
                app.getString(R.string.find_chat_hint) in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
            assertTrue(input.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("海雀")))
            waitFor("old match") { text(target) != null }
            assertNull(text(other))
            panel.click(checkNotNull(text(target)))
            panel.advance(30)
            val journal = preset == AppearanceThemePreset.MULBERRY
            waitFor("eighth message on the timeline") { text(target) != null && (journal || text("样本消息 8") != null) &&
                text(app.getString(R.string.find_chat_messages)) == null }
            if (journal) {
                assertNull(text("样本消息 8"))
                assertNotNull(text(app.getString(R.string.journal_chapter_position, 8, 640)))
            }
            assertNull(text("样本消息 639"))
            assertEquals("未发送草稿", draft().config[SemanticsProperties.EditableText].text)
        } finally {
            panel.close()
            controller.pause().stop().destroy()
            EtaDatabase.closeForTests()
        }
    }
}
