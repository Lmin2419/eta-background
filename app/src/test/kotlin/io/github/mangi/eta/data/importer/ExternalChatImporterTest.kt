package io.github.mangi.eta.data.importer

import android.app.Application
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.ui.app.AgentConversationStore
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ExternalChatImporterTest {
    private val chat = ExternalChatReader.Chat(ExternalChatReader.Source.CLAUDE, "fixture", "周末去哪", 1_000L, 5_000L, listOf(
        ExternalChatReader.Message("user", "周末去哪儿好？"), ExternalChatReader.Message("assistant", "**植物园**离你近。"),
    ))

    @Test fun importedChatKeepsItsTimeOpensAndCanContinue() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val name = "external-import-${java.util.UUID.randomUUID()}.db"
        EtaDatabase.openForTests(app, name)
        try {
            val db = EtaDatabase.get(app)
            val dao = db.conversationDao()
            assertTrue(ExternalChatImporter.write(db, chat, 9_000L))
            assertFalse("同一段不重复写", ExternalChatImporter.write(db, chat, 9_500L))
            assertFalse("没有文字的不写", ExternalChatImporter.write(db, chat.copy(id = "empty", messages = emptyList()), 9_000L))
            // 两边编号恰好相同也是两段对话；没有标题用第一句话，没有时间用现在。
            val other = chat.copy(source = ExternalChatReader.Source.CHATGPT, title = " ", createdAt = null, updatedAt = null)
            assertTrue(ExternalChatImporter.write(db, other, 9_000L))
            val rows = dao.conversationIdentities().associateBy { it.id }
            assertEquals(2, rows.size)
            val id = ExternalChatImporter.conversationId(chat)
            assertEquals(listOf("周末去哪", 1_000L, 5_000L), rows.getValue(id).let { listOf(it.title, it.createdAt, it.updatedAt) })
            assertEquals(listOf("周末去哪儿好？", 9_000L), rows.getValue(ExternalChatImporter.conversationId(other)).let { listOf(it.title, it.updatedAt) })
            val opened = requireNotNull(AgentConversationStore.loadConversation(app, id))
            assertEquals(listOf("周末去哪儿好？", "**植物园**离你近。"), opened.messages.map {
                when (it) { is UserMessageUi -> it.content; is AgentMessageUi -> it.content; else -> error("$it") }
            })
            assertEquals("接着聊时模型看得到之前的内容", listOf("user", "assistant"), opened.history.map { it.role })
            dao.moveToTrash(id, 10_000L)
            assertTrue("删掉之后可以再搬一次", ExternalChatImporter.write(db, chat, 11_000L))
            assertNotNull(dao.conversationMetadataRow(id))
        } finally {
            EtaDatabase.closeForTests(app)
            app.deleteDatabase(name)
        }
    }

    @Test fun wholeFileImportReportsProgressAndCountsKnownChats() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val name = "external-import-${java.util.UUID.randomUUID()}.db"
        EtaDatabase.openForTests(app, name)
        try {
            val file = (1..3).joinToString(",", "[", "]") {
                """{"uuid":"c$it","name":"Chat $it","chat_messages":[{"sender":"human","text":"hello $it"}]}"""
            }
            for ((expected, round) in listOf(3 to 0, 0 to 3)) {
                val preview = ExternalChatPreview.stage(app.cacheDir, file.byteInputStream())
                var added = 0
                val progress = mutableListOf<Int>()
                val receipt = ExternalChatImporter.importAll(EtaDatabase.get(app), preview, preview.items.map { it.key }.toSet(),
                    { added++ }, { progress += it })
                assertEquals(listOf(expected, round), listOf(receipt.imported, receipt.skipped))
                assertEquals(expected, added)
                assertEquals(listOf(1, 2, 3), progress)
            }
            assertEquals(3, EtaDatabase.get(app).conversationDao().conversationIdentities().size)
        } finally {
            EtaDatabase.closeForTests(app)
            app.deleteDatabase(name)
        }
    }
}
