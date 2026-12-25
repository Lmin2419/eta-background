package io.github.mangi.eta.ui.ask

import io.github.mangi.eta.agent.runtime.AgentConversationIdentity
import io.github.mangi.eta.agent.runtime.AgentRunArchiveStore
import io.github.mangi.eta.agent.runtime.AgentRuntimeWire
import io.github.mangi.eta.data.db.TestDatabaseRule
import io.github.mangi.eta.ui.app.AgentAppState
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AskHistory38Test {
    @get:Rule val database = TestDatabaseRule()

    @Test fun openingAgainDoesNotDuplicateTheQuestionOrPutTheAnswerInTheDraft() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).declareActionUnbindable(AgentRuntimeWire.ACTION_BIND)
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.Main.immediate)
        fun await(done: () -> Boolean) {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12)
            while (!done() && System.nanoTime() < deadline) {
                ShadowLooper.idleMainLooper(10, TimeUnit.MILLISECONDS)
                Thread.sleep(1)
            }
            assertTrue(done())
        }
        try {
            val reply = AskReply("ask-1", "翻译").finished("春天", false)
            val source = AgentConversationIdentity.ASK_CARD_SOURCE
            val expected = AgentConversationIdentity.archiveConversationId(source, reply.id)
            assertFalse(expected.startsWith(AgentConversationIdentity.EXTERNAL_ARCHIVE_PREFIX))
            // 小卡里接着问的那句也在同一个会话里，选中的原文只跟着第一句。
            val followUp = AskReply("ask-2", "再文艺一点", thread = reply.id).finished("春日", false)
            AgentRunArchiveStore.add(app, reply.archive("spring", 1_000))
            AgentRunArchiveStore.add(app, followUp.archive("spring", 1_001))
            val state = AgentAppState(app, scope)
            repeat(2) {
                var opened: Boolean? = null
                scope.launch { opened = state.openArchivedConversation(source, reply.id) }
                await { opened != null }
                assertTrue(opened == true)
                await { state.conversationPaneState.selectedConversationId == expected &&
                    state.homeState.isConversationLoaded && !state.isLoadingConversation }
                val result = state.homeState
                assertEquals("", result.input)
                assertEquals(listOf("翻译\n\nspring", "再文艺一点"), result.messages.filterIsInstance<UserMessageUi>().map { it.content })
                assertEquals(listOf("春天", "春日"), result.messages.filterIsInstance<AgentMessageUi>().map { it.content })
                assertEquals(listOf("user", "assistant", "user", "assistant"), result.history.map { it.role })
                assertEquals("春日", result.history.last().content)
            }
        } finally {
            scope.cancel()
            await { job.isCompleted }
        }
    }
}
