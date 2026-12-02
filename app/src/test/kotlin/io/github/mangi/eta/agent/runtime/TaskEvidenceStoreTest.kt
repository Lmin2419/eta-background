package io.github.mangi.eta.agent.runtime

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import io.github.mangi.eta.agent.model.AgentModelClient
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TaskEvidenceStoreTest {
    @get:Rule val temporary = TemporaryFolder()
    private val root get() = temporary.root.resolve("evidence")
    private fun output(store: TaskEvidenceStore, run: String = "one", path: String = "/sdcard/Documents/notes.md",
                       text: String = "hello", mode: String = "overwrite", ok: Boolean = true,
                       sensitive: Boolean = false, epoch: Long = store.generation()) {
        val content = JSONObject().put("ok", ok).put("tool","write_file").put("environment","android").put("path",path).put("mode",mode)
            .put("size_bytes",text.toByteArray().size).put("bytes_written",text.toByteArray().size)
        store.recordFile(run, epoch, AgentModelClient.ToolCall("id","write_file",JSONObject().put("content",text).toString()),
            AgentModelClient.ToolResult(content.toString(), sensitive = sensitive))
    }

    @Test fun filesBelongToTheirRunAndSurviveReopening() {
        val store = TaskEvidenceStore(root)
        output(store)
        output(store, "two", text = "different")
        output(store, path = "/sdcard/Download/notes.md", text = "second")
        val restored = TaskEvidenceStore(root)
        assertEquals(setOf("hello","second"), restored.list("one").documents.map { it.snapshot!!.readText() }.toSet())
        assertEquals("different", restored.list("two").documents.single().snapshot!!.readText())
        assertTrue(restored.list("../one").documents.isEmpty())
        output(restored, mode = "append")
        assertNull(restored.list("one").documents.single { it.relativePath == "Documents/notes.md" }.snapshot)
    }

    @Test fun rejectedSensitiveAndPrivatePathsNeverCreateAnEntry() {
        val store = TaskEvidenceStore(root)
        output(store, ok = false)
        output(store, sensitive = true)
        for (p in listOf("/data/private.txt", "/sdcard/Documents/../private.txt", "/sdcard/Download/.secret",
            "/sdcard/Documents/sub/../notes.md", "content://example/notes.md")) output(store, path = p)
        assertEquals(0, store.usage().items)
    }

    @Test fun lastFrameIsScaledAndStoredAsWebpAndClearInvalidatesPendingWriters() {
        val store = TaskEvidenceStore(root)
        val epoch = store.generation()
        val bitmap = Bitmap.createBitmap(1600, 800, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.RED)
            store.saveScreenshot("one", epoch, bitmap)
            bitmap.eraseColor(Color.BLUE)
            store.saveScreenshot("one", epoch, bitmap)
        } finally { bitmap.recycle() }
        val file = TaskEvidenceStore(root).list("one").screenshot!!
        assertEquals("WEBP", file.readBytes().copyOfRange(8,12).decodeToString())
        val decoded = BitmapFactory.decodeFile(file.absolutePath)
        assertEquals(1280, decoded.width)
        assertEquals(640, decoded.height)
        assertTrue(Color.blue(decoded.getPixel(40,40)) > 220)
        decoded.recycle()
        assertNull(store.list("two").screenshot)
        store.clear()
        output(store, epoch = epoch)
        assertEquals(io.github.mangi.eta.core.StorageUsage(0,0), store.usage())
        output(store)
        assertNotNull(store.list("one").documents.single().snapshot)
    }

    @Test fun oldestRunsAreEvictedAndTheirCardsRemainReadable() {
        val store = TaskEvidenceStore(root, quota = 100)
        output(store, "one", text = "a".repeat(60))
        root.listFiles()!!.single().setLastModified(1)
        output(store, "two", text = "b".repeat(60))
        assertTrue(store.usage().bytes <= 100)
        assertTrue(store.list("one").documents.isEmpty())
        assertEquals("b".repeat(60), store.list("two").documents.single().snapshot!!.readText())
    }

    @Test fun navigationsAndGeneratedImagesUseConfirmedResultsOnly() {
        val store = TaskEvidenceStore(root)
        fun record(tool: String, value: JSONObject) = store.recordOutput("a", store.generation(), tool, AgentModelClient.ToolResult(value.toString()))
        val nav = JSONObject().put("ok",true).put("tool","browser_use").put("action","navigate")
        record("browser_use", nav.put("url","https://example.org/guide"))
        record("browser_use", nav.put("url","https://user@example.org/"))
        record("browser_use", nav.put("url","https://example.org/?access_token=example"))
        val ids = org.json.JSONArray().put(JSONObject().put("id","img_1234_abcd1234")).put(JSONObject().put("id","../../escape"))
        record("generate_image", JSONObject().put("ok",true).put("images",ids))
        assertEquals("https://example.org/guide", store.list("a").openedUrl)
        assertEquals(listOf("img_1234_abcd1234"), store.list("a").images)
        assertTrue(store.list("b").images.isEmpty())
    }
}
