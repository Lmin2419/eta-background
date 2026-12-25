package io.github.mangi.eta.data.library

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import io.github.mangi.eta.agent.imagegen.GeneratedImageActivityPayload
import io.github.mangi.eta.agent.imagegen.GeneratedImageStore
import org.robolectric.annotation.GraphicsMode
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
            // 没变的对话不重新扫：缓存里改过的标题原样留着；对话一有新消息就重新扫。
            cache.writeText(cache.readText().replace("Demo", "Kept"))
            assertEquals("Kept", repository().observe().first { !it.scanning }.entries.single().title)
            dao.insertMessages(listOf(ConversationMessageEntity("later", "fixture", 1, "user", "谢谢")))
            assertEquals("Demo", repository().observe().first { !it.scanning }.entries.single().title)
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

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun realManagedSyntheticPhotoDecodesAndCacheDoesNotOwnTheOriginal() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val name = "library-photo-${java.util.UUID.randomUUID()}.db"
        val id = "fixture-${java.util.UUID.randomUUID()}"
        val source = File(GeneratedImageStore.storageDir(app), "$id.png")
        val picture = Bitmap.createBitmap(768, 512, Bitmap.Config.ARGB_8888)
        try {
            Canvas(picture).apply {
                drawColor(Color.RED)
                drawRect(384f, 0f, 768f, 512f, Paint().apply { color = Color.BLUE })
            }
            source.outputStream().use { assertTrue(picture.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally { picture.recycle() }
        EtaDatabase.openForTests(app, name)
        try {
            val db = EtaDatabase.get(app)
            val dao = db.conversationDao()
            dao.insertConversations(listOf(ConversationEntity("photo", "Fixture", false, createdAt = 1, updatedAt = 2)))
            val payload = GeneratedImageActivityPayload(images = listOf(
                GeneratedImageActivityPayload.GeneratedImageItem(id, source.absolutePath))).encode()
            dao.insertMessages(listOf(ConversationMessageEntity("image", "photo", 0, "tool", payload)
                .copy(toolName = "generate_image", toolStatus = "Success")))
            val repository = LibraryRepository(app, db, File(folder.root, "index-photo"))
            val entry = repository.observe().first { !it.scanning }.entries.single()
            assertEquals(LibraryKind.IMAGE, entry.kind)
            val thumbs = File(folder.root, "photo-thumbs")
            val loader = LibraryPreviewLoader(app, repository, thumbs)
            val preview = loader.load(entry, "Other") as LibraryPreview.Photo
            try {
                assertEquals(384, preview.bitmap.width)
                assertEquals(256, preview.bitmap.height)
                assertEquals(Color.RED, preview.bitmap.getPixel(50, 50))
                assertEquals(Color.BLUE, preview.bitmap.getPixel(300, 50))
                assertEquals(source.absolutePath, preview.source)
                // Exercise the actual rendering fixture, rather than a text placeholder.
                val target = File("build/reports/eta-stage3/library39/photo-synthetic.png")
                target.parentFile!!.mkdirs()
                target.outputStream().use { assertTrue(preview.bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally { preview.bitmap.recycle() }
            assertEquals(1, thumbs.listFiles()!!.count { it.extension == "png" })
            loader.retainActive(emptyList())
            assertTrue(thumbs.listFiles()!!.none { it.extension == "png" })
            assertTrue(source.isFile)
        } finally {
            source.delete()
            EtaDatabase.closeForTests(app)
            app.deleteDatabase(name)
        }
    }
}
