package io.github.mangi.eta.ui.app

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.AgentRuntimeWire
import io.github.mangi.eta.data.db.EtaDatabase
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
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN-w900dp-h760dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AdaptiveConversationRootTest {
    @Test fun foldSwitchAndBackKeepTheRightDraft() = exercise(reduceMotion = false)
    @Test fun reducedMotionKeepsTheSameNavigationAndEditor() = exercise(reduceMotion = true)

    private fun exercise(reduceMotion: Boolean) {
        val app = RuntimeEnvironment.getApplication()
        DeviceModeScreens.initEnvironment()
        shadowOf(app).declareActionUnbindable(AgentRuntimeWire.ACTION_BIND)
        val preferences = app.getSharedPreferences("eta_hub", Context.MODE_PRIVATE)
        preferences.edit().putBoolean(Onboarding.PREF_SEEN, true).commit()
        val titles = mapOf("a" to "徒步计划", "b" to "周末菜谱")
        val chats = titles.mapValues { (id, title) -> AgentChatHomeUiState(
            messages = listOf(UserMessageUi("m-$id", title + "正文")), input = "", isStreaming = false, thinkingEnabled = false)
        }
        runBlocking { AgentConversationStore.save(app, "a", chats, titles, titles.mapValues { 100L }) }
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var width by mutableStateOf(840.dp)
        val panel = Stage3TestPanel(controller.get(), reduceMotion = reduceMotion, blur = false) {
            Box(Modifier.width(width)) { AgentAppRoot(requestedConversationId = "a") }
        }
        fun editors() = panel.nodes().filter { node ->
            node.config.contains(SemanticsActions.SetText) && generateSequence(node) { it.parent }.any {
                it.config.getOrNull(SemanticsProperties.TestTag) == "composer-draft-field"
            }
        }
        fun row(title: String) = panel.nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == title } &&
                it.boundsInRoot.left < 320 && it.boundsInRoot.height > 0
        }
        fun waitFor(label: String, check: () -> Boolean) {
            val end = System.nanoTime() + 12_000_000_000L
            while (!check()) {
                check(System.nanoTime() < end) { "Missing $label at $width" }
                panel.advance(3)
                Thread.sleep(5)
            }
        }
        fun field() = editors().single()
        fun draft() = field().config[SemanticsProperties.EditableText].text
        fun edit(value: String) {
            assertTrue(field().config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(value)))
            panel.advance(8)
        }
        fun select(title: String, expectedDraft: String) {
            waitFor(title) { row(title) != null }
            panel.click(checkNotNull(row(title)))
            panel.advance(20)
            waitFor("draft for $title") { editors().size == 1 && draft() == expectedDraft }
        }
        try {
            waitFor("two panes") { editors().size == 1 && row(titles.getValue("b")) != null }
            val editorId = field().id
            assertTrue(field().boundsInRoot.left >= 320)
            edit("第一份草稿")
            width = 839.dp
            panel.advance(20)
            assertNull(row(titles.getValue("b")))
            assertEquals(editorId, field().id)
            assertEquals("第一份草稿", draft())
            width = 840.dp
            panel.advance(20)
            assertEquals(editorId, field().id)
            select(titles.getValue("b"), "")
            edit("第二份草稿")
            select(titles.getValue("a"), "第一份草稿")
            val newLabel = app.getString(R.string.eta_new_session)
            val newChat = panel.nodes().first { newLabel in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
            panel.click(newChat)
            waitFor("new draft") { editors().size == 1 && draft().isEmpty() }
            edit("新建草稿")
            controller.get().onBackPressedDispatcher.onBackPressed()
            panel.advance(20)
            waitFor("return from new draft") { editors().size == 1 && draft() == "第一份草稿" }
            width = 411.dp
            panel.advance(20)
            controller.get().onBackPressedDispatcher.onBackPressed()
            panel.advance(25)
            waitFor("hub") { editors().isEmpty() }
            // 30 号：窄屏首页不再列对话，点左上 ≡ 从侧栏里选。
            val menuLabel = app.getString(R.string.sidebar_open)
            panel.click(panel.nodes().first { menuLabel in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() })
            panel.advance(20)
            select(titles.getValue("b"), "第二份草稿")
            panel.advance(30)
            assertNull(row(titles.getValue("a")))
            width = 840.dp
            panel.advance(25)
            panel.capture("adaptive-chat-840-reduced-$reduceMotion")
        } finally {
            panel.close()
            controller.pause().stop().destroy()
            EtaDatabase.closeForTests()
        }
    }
}
