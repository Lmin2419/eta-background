package io.github.mangi.eta.data.library

import android.app.Application
import io.github.mangi.eta.data.db.ConversationEntity
import io.github.mangi.eta.data.db.ConversationMessageEntity
import io.github.mangi.eta.data.db.EtaDatabase
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LibraryRepository39Test {
    @get:Rule val folder = TemporaryFolder()

    @Test fun realRoomIndexFollowsTrashAndRecreationWithoutTouchingExports() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val name = "library-${java.util.UUID.randomUUID()}.db"
        EtaDatabase.openForTests(app, name)
        try {
            val db = EtaDatabase.get(app)
            val dao = db.conversationDao()
            dao.insertConversations(listOf(ConversationEntity("fixture", "Fixture", false, createdAt = 1, updatedAt = 2)))
            val message = ConversationMessageEntity("message", "fixture", 0, "assistant",
                "```html\n<html><title>Demo</title><p>${"x".repeat(20_000)}</p></html>\n```")
            dao.insertMessages(listOf(message))
            val cache = File(folder.root, "index")
            val saved = File(folder.root, "saved.html").apply { writeText("user's separately saved file") }
            fun repository() = LibraryRepository(app, db, cache)
            val entries = repository().observe().first { !it.scanning }.entries
            val entry = entries.single()
            assertEquals("Demo", entry.title)
            assertEquals(LibraryKind.WEB, entry.kind)
            assertTrue(repository().original(entry, entry.latest) is LibraryOriginal.Card)
            assertTrue(cache.exists())
            val image = LibraryEntry("fixture", LibraryKind.IMAGE, "", 2, listOf(LibraryReference("image-ref", 1, 0)))
            val thumbs = File(folder.root, "thumbs").apply { mkdir() }
            val key = MessageDigest.getInstance("SHA-256").digest("fixture:image-ref:0".encodeToByteArray())
                .joinToString("") { "%02x".format(it) }
            val liveThumb = File(thumbs, "$key-fixture.png").apply { writeText("fake thumbnail fixture") }
            val staleThumb = File(thumbs, "unreferenced-fixture.png").apply { writeText("fake stale fixture") }
            val loader = LibraryPreviewLoader(app, repository(), thumbs)
            loader.retainActive(listOf(image))
            assertTrue(liveThumb.isFile)
            assertFalse(staleThumb.exists())
            loader.retainActive(emptyList())
            assertFalse(liveThumb.exists())
            cache.writeText("damaged")
            assertEquals(entries, repository().observe().first { !it.scanning }.entries)
            val impossible = File(File(folder.root, "not-directory").apply { writeText("fixture") }, "index")
            assertEquals(entries, LibraryRepository(app, db, impossible).observe().first { !it.scanning }.entries)
            dao.moveToTrash("fixture", 3)
            assertTrue(repository().observe().first { !it.scanning }.entries.isEmpty())
            assertNull(repository().original(entry, entry.latest))
            assertEquals("user's separately saved file", saved.readText())
            assertEquals(40, db.openHelper.readableDatabase.version)
        } finally {
            EtaDatabase.closeForTests(app)
            app.deleteDatabase(name)
        }
    }
}
