package io.github.mangi.eta.data.db

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.withTransaction
import io.github.mangi.eta.data.repository.ConversationSearchRepository
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MessageSearchIndexTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private fun chat(id: String) = ConversationEntity(id, "Title $id", false, createdAt = 0, updatedAt = 1)
    private fun message(id: String, chat: String, index: Int, content: String) = ConversationMessageEntity(id, chat, index, "user", content)

    @Test fun migrationFrom32KeepsBodiesAndIndexesLegacyRows() = inDatabase { db, name ->
        val dao = db.conversationDao()
        dao.insertConversations(listOf(chat("one"), chat("two")))
        val long = "x".repeat(16383) + "跨块命中"
        dao.insertMessages(listOf(message("m1", "one", 0, "旧的购物清单"), message("m2", "two", 0, long)))
        EtaDatabase.closeForTests(app)
        // v33 adds the search table and its three maintenance triggers. Later nullable columns stay; the v34/v35/v36 migrations accept them if already present.
        SQLiteDatabase.openDatabase(app.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { legacy ->
            for (trigger in listOf("search_after_insert", "search_after_update", "search_after_delete")) legacy.execSQL("DROP TRIGGER $trigger")
            legacy.execSQL("DROP TABLE message_search_fts")
            legacy.version = 32
        }
        EtaDatabase.openForTests(app, name)
        val migrated = EtaDatabase.get(app)
        assertEquals(36, migrated.openHelper.writableDatabase.version)
        assertEquals(listOf("旧的购物清单", long), migrated.conversationDao().messages().sortedBy { it.id }.map { it.content })
        assertEquals(setOf("one"), hits("购物"))
        assertEquals(setOf("two"), hits("跨块"))
    }

    @Test fun editsBackupReplacementDeletionAndArchivingStayConsistent() = inDatabase { db, _ ->
        val dao = db.conversationDao()
        dao.insertConversations(listOf(chat("left"), chat("right")))
        val row = message("unique", "left", 0, "alphaＸ 购物 AND (test)")
        dao.insertMessages(listOf(row, message("two", "right", 0, "甲乙 和 乙丙")))
        assertEquals(setOf("left"), hits("ALPHA"))
        assertEquals(setOf("left"), hits("购"))
        assertEquals(setOf("left"), hits("AND ("))
        assertTrue(hits("甲乙丙").isEmpty())
        dao.updateMessageContent("left", "unique", "已编辑")
        assertTrue(hits("购物").isEmpty())
        assertEquals(setOf("left"), hits("编辑"))
        dao.insertMessages(listOf(row.copy(content = "恢复备份")))
        assertTrue(hits("编辑").isEmpty())
        dao.updateArchivedAt("left", 123L)
        assertTrue(ConversationSearchRepository.titles(app, "备份").isEmpty())
        dao.updateArchivedAt("left", null)
        assertEquals(listOf("left"), ConversationSearchRepository.titles(app, "备份").map { it.id })
        dao.deleteMessagesFrom("left", 0)
        assertTrue(hits("备份").isEmpty())
        db.openHelper.readableDatabase.query("SELECT count(*) FROM message_search_fts WHERE lookup MATCH 'm756e69717565'").use {
            assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0))
        }
    }

    @Test fun tenThousandMessagesReturnCorrectResultsWithinBudget() = inDatabase { db, _ ->
        val dao = db.conversationDao()
        val phrases = listOf("每月采购清单", "路线规划", "weekly report", "記錄天氣", "read C++ notes")
        db.withTransaction {
            dao.insertConversations((0 until 100).map { chat("c$it") })
            for (batch in 0 until 100) {
                dao.insertMessages((0 until 100).map { n ->
                    message("m${batch}_$n", "c$batch", n, "${phrases[batch % phrases.size]} · ${batch * 100 + n}")
                })
            }
        }
        db.openHelper.readableDatabase.query("SELECT count(*) FROM message_search_fts").use {
            assertTrue(it.moveToFirst()); assertEquals(10000, it.getInt(0))
        }
        db.openHelper.readableDatabase.query("SELECT count(*) FROM message_search_fts WHERE terms MATCH 'overflow'").use {
            assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0))
        }
        val queries = listOf("采购", "路线", "EPORT", "天氣", "C++")
        suspend fun check(i: Int) {
            val result = ConversationSearchRepository.titles(app, queries[i]).map { it.id }.toSet()
            assertEquals((i until 100 step 5).map { "c$it" }.toSet(), result)
        }
        for (i in queries.indices) check(i)
        val elapsed = (0 until 40).map { iteration ->
            val start = System.nanoTime()
            check(iteration % queries.size)
            (System.nanoTime() - start) / 1_000_000.0
        }.sorted()
        val p95 = elapsed[37]
        println("Global search, 10000 messages, 5 queries, 40 measurements, p95Ms=$p95")
        assertTrue("p95 = $p95 ms", p95 < 100)
    }

    private suspend fun hits(query: String) = ConversationSearchRepository.search(app, query, emptyList())
    private fun inDatabase(block: suspend (EtaDatabase, String) -> Unit) = runBlocking(Dispatchers.IO) {
        val name = "search-${UUID.randomUUID()}.db"
        EtaDatabase.openForTests(app, name)
        try { block(EtaDatabase.get(app), name) }
        finally { EtaDatabase.closeForTests(app); app.deleteDatabase(name) }
    }
}
