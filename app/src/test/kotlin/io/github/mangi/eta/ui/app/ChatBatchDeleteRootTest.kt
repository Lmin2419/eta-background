package io.github.mangi.eta.ui.app

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.AgentModelClient.ConversationMessage
import io.github.mangi.eta.agent.runtime.AgentRuntimeWire
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.repository.ConversationBranchRepository
import io.github.mangi.eta.ui.app.hub.Onboarding
import io.github.mangi.eta.ui.components.Stage3TestPanel
import io.github.mangi.eta.ui.model.*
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
class ChatBatchDeleteRootTest {
    @Test fun cancelThenFailThenRetryDeletesOnlySelectedAndLeavesIndependentBranchIntact() {
        val app = RuntimeEnvironment.getApplication()
        DeviceModeScreens.initEnvironment()
        shadowOf(app).declareActionUnbindable(AgentRuntimeWire.ACTION_BIND)
        app.getSharedPreferences("eta_hub", Context.MODE_PRIVATE).edit().putBoolean(Onboarding.PREF_SEEN, true).commit()
        val history = listOf(ConversationMessage("user", "旧问题甲", messageId = "user-run1"),
            ConversationMessage("assistant", "保留的答复", messageId = "assistant-run1-1", reasoningContent = "独立的推理记录"),
            ConversationMessage("user", "保留的问题", messageId = "user-run2"),
            ConversationMessage("assistant", "旧答复乙", messageId = "assistant-run2-1"))
        val messages = history.map {
            if (it.role == "user") UserMessageUi(it.messageId, it.content)
            else AgentMessageUi("${it.messageId}-0", it.content)
        }
        val source = AgentChatHomeUiState(messages, history, history, input = "", isStreaming = false, thinkingEnabled = false)
        val title = "批量测试"
        val db = EtaDatabase.get(app)
        runBlocking {
            AgentConversationStore.save(app, "s", mapOf("s" to source), mapOf("s" to title), mapOf("s" to 1L))
            ConversationBranchRepository.create(db, "s", messages.last().id, "copy", "合成分支", 2)
        }
        fun load(id: String) = runBlocking { checkNotNull(AgentConversationStore.loadConversation(app, id)) }
        val branch = load("copy")
        val before = load("s")
        fun assertSourceRecords(expected: AgentChatHomeUiState) {
            val actual = load("s")
            assertEquals(expected.messages, actual.messages)
            assertEquals(expected.history, actual.history)
            assertEquals(expected.journal, actual.journal)
        }
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val panel = Stage3TestPanel(controller.get(), blur = false) { AgentAppRoot(requestedConversationId = "s") }
        fun text(label: String) = panel.nodes().lastOrNull { it.boundsInRoot.height > 1 &&
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { s -> s.text == label } }
        fun waitFor(label: String, condition: () -> Boolean) {
            val end = System.nanoTime() + 15_000_000_000L
            while (!condition()) {
                check(System.nanoTime() < end) { "Missing $label. " + panel.nodes().flatMap {
                    it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { item -> item.text } }.takeLast(60) }
                panel.advance(3)
                Thread.sleep(3)
            }
        }
        fun click(label: String) {
            waitFor(label) { text(label) != null }
            panel.click(checkNotNull(text(label)))
            panel.advance(20)
        }
        fun clickDeleteIcon() {
            val node = panel.nodes().first { app.getString(R.string.chat_delete_selected) in
                it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
            panel.click(node)
            panel.advance(25)
        }
        val count = app.resources.getQuantityString(R.plurals.message_selection_count, 2, 2)
        val summary = app.resources.getQuantityString(R.plurals.chat_delete_count, 2, 2)
        try {
            waitFor("loaded") { text(history.last().content) != null }
            panel.click(panel.nodes().first { app.getString(R.string.eta_more) in
                it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() })
            panel.advance(20)
            click(app.getString(R.string.message_selection_start))
            click(history.first().content)
            click(history.last().content)
            waitFor("two selected") { text(count) != null }
            clickDeleteIcon()
            waitFor("confirmation") { text(summary) != null }
            click(app.getString(R.string.action_cancel))
            assertNotNull(text(count))
            assertSourceRecords(before)

            db.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_selected BEFORE DELETE ON conversation_messages " +
                "WHEN OLD.id = 'assistant-run2-1-0' BEGIN SELECT RAISE(ABORT, 'synthetic failure'); END")
            clickDeleteIcon()
            click(app.getString(R.string.action_delete))
            waitFor("retry") { text(app.getString(R.string.chat_delete_write_failed)) != null }
            assertSourceRecords(before)
            assertEquals(branch, load("copy"))
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_selected")
            click(app.getString(R.string.action_retry))
            waitFor("edited timeline") { text(history.first().content) == null && text(history.last().content) == null &&
                text(history[1].content) != null && text(history[2].content) != null }
            val saved = load("s")
            assertEquals(messages.subList(1, 3), saved.messages)
            assertEquals(history.subList(1, 3), saved.history)
            assertEquals(history.subList(1, 3), saved.journal)
            assertEquals(branch, load("copy"))

            panel.click(panel.nodes().first { app.getString(R.string.eta_more) in
                it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() })
            panel.advance(20)
            click(app.getString(R.string.message_selection_start))
            click(history[1].content)
            clickDeleteIcon()
            click(app.getString(R.string.action_delete))
            waitFor("mapping explanation") { text(app.getString(R.string.chat_delete_unmapped)) != null }
            assertNull(text(app.getString(R.string.action_delete)))
            click(app.getString(R.string.action_close))
            assertNotNull(text(app.resources.getQuantityString(R.plurals.message_selection_count, 1, 1)))
            assertSourceRecords(saved)
            assertEquals(branch, load("copy"))
        } finally {
            panel.close()
            controller.pause().stop().destroy()
            EtaDatabase.closeForTests()
        }
    }
}
