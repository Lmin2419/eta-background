package io.github.mangi.eta.data.db

import android.app.Application
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.repository.AgentMemoryRepository
import io.github.mangi.eta.data.repository.ConversationSearchRepository
import io.github.mangi.eta.data.repository.EtaBackupRepository
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.ui.screens.tasks.loadCompletedTasks
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BoundedDataPathsTest {
    @get:Rule val isolated = TestDatabaseRule()
    private val app get() = RuntimeEnvironment.getApplication()

    @Test fun completedTasksLoadOnlyTheLatestTwenty() = runBlocking {
        val db = EtaDatabase.get(app)
        db.openHelper.writableDatabase.execSQL("""
            WITH RECURSIVE nums(x) AS (VALUES(1) UNION ALL SELECT x+1 FROM nums WHERE x<3000)
            INSERT INTO runtime_archive_runs(archive_run_id,run_id,handoff_id,handoff_source,handoff_payload,
                dismiss_entry_surface,ok,content,reasoning_content,transcript_json,user_image_previews_json,created_at)
            SELECT 'a'||x,'r'||x,'h'||x,'fixture','{}',0,1,'body','','[]','[]',x FROM nums
        """)
        assertEquals((3000 downTo 2981).map { "r$it" }, loadCompletedTasks(app).map { it.runId })
    }

    @Test fun streamedBackupAndSearchKeepEveryMessage() = runBlocking {
        SettingsDataStore.init(app)
        SettingsDataStore.setSelection(null, null)
        SettingsDataStore.setOfficialModelCatalogRevision(0)
        ProviderRepository.init(app)
        AgentMemoryRepository.init(app)
        val dao = EtaDatabase.get(app).conversationDao()
        dao.insertConversations(listOf(ConversationEntity("c", "fixture", false, createdAt = 1, updatedAt = 2)))
        // Increase the fixture via the test process environment, without changing the code under test.
        val count = if (System.getenv("ETA_LARGE_FIXTURE") == "1") 200 else 2
        val payload = "a".repeat(1024 * 1024 - 4)
        fun text(i: Int) = payload + "tail-of-message-$i"
        for (i in 0 until count) {
            dao.insertMessages(listOf(ConversationMessageEntity("m$i", "c", i, "assistant", text(i))))
        }
        val file = File.createTempFile("roundtrip", ".json", app.cacheDir)
        try {
            val exported = file.outputStream().buffered().use { EtaBackupRepository.export(app, it) }
            assertEquals(count, exported.messageCount)
            assertTrue(file.length() >= count * 1024L * 1024L)
            dao.deleteMessages()
            dao.deleteConversations()
            assertEquals(0, dao.messageCount("c"))
            val imported = file.inputStream().buffered().use { EtaBackupRepository.import(app, it) }
            assertEquals(count, imported.messageCount)
            for (i in 0 until count) {
                val row = dao.messagesPage("c", 1, i).single()
                assertEquals("m$i", row.id)
                assertTrue("message $i differs", row.content == text(i))
            }
            val needle = "aaaatail-of-message-" + (count - 1)
            assertEquals(setOf("c"), ConversationSearchRepository.search(app, needle, emptyList()))
            assertTrue(ConversationSearchRepository.search(app, "missing-needle", emptyList()).isEmpty())
        } finally {
            file.delete()
        }
        Unit
    }
}
