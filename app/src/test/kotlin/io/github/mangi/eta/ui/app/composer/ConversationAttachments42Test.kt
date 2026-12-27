package io.github.mangi.eta.ui.app.composer

import android.app.Application
import io.github.mangi.eta.agent.model.AgentFileReference
import io.github.mangi.eta.agent.model.AgentFileReferenceKind
import io.github.mangi.eta.agent.model.AgentFileReferencePromptCodec
import io.github.mangi.eta.data.db.ConversationEntity
import io.github.mangi.eta.data.db.ConversationMessageEntity
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.db.TestDatabaseRule
import io.github.mangi.eta.ui.model.UserMessageUi
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 36], application = Application::class)
class ConversationAttachments42Test {
    @get:Rule val database = TestDatabaseRule()

    @Test fun onlyCurrentConversationUserFilesOutsideLoadedPageAreOffered() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val dao = EtaDatabase.get(context).conversationDao()
        dao.insertConversations(listOf("here", "other").map { ConversationEntity(it, it, false, createdAt = 1L, updatedAt = 1L) })
        fun prompt(name: String, request: String = "附件") = AgentFileReferencePromptCodec.format(
            request,
            listOf(AgentFileReference(name, File(context.cacheDir, name).absolutePath, AgentFileReferenceKind.File)),
        )
        val file = File(context.cacheDir, "older.zip").apply { writeText("zip") }
        dao.insertMessages(listOf(
            ConversationMessageEntity("old", "here", 0, "user", prompt(file.name, "文".repeat(18000))),
            ConversationMessageEntity("edit", "here", 1, "user", prompt("edited.txt")),
            ConversationMessageEntity("out", "here", 2, "assistant", prompt("assistant.txt")),
            ConversationMessageEntity("else", "other", 0, "user", prompt("other.txt")),
            ConversationMessageEntity("plain", "here", 3, "user", prompt("plain.txt")),
        ) + (4..140).map { ConversationMessageEntity("m$it", "here", it, "user", "ordinary") })
        val sources = ReferenceSources("here", null, emptyList(), listOf(UserMessageUi("edit", "已编辑")), emptyList())
        suspend fun files(input: ReferenceSources) = ReferenceCatalog.load(context, input).filter { it.kind == ReferenceKind.File }
        val choices = files(sources)
        assertEquals(listOf("plain.txt", "older.zip"), choices.map { it.title })
        val payload = choices.last().payload
        assertTrue(ReferenceCatalog.available(context, sources, payload))
        assertTrue(files(sources.copy(conversationId = null)).isEmpty())
        dao.moveToTrash("here", 2L)
        assertTrue(files(sources).isEmpty())
        assertFalse(ReferenceCatalog.available(context, sources, payload))
    }
}
