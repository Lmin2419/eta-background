package io.github.mangi.eta.agent.runtime

import android.app.Application
import io.github.mangi.eta.agent.imagegen.GeneratedImageStore
import io.github.mangi.eta.core.StorageUsage
import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AppStorageTest {
    private val context = RuntimeEnvironment.getApplication()
    private val store = AppStorage(context)

    private fun file(root: File, path: String, size: Int) = File(root, path).apply {
        parentFile!!.mkdirs()
        writeBytes(ByteArray(size))
    }

    @Test fun clearsOnlyTheSelectedCategoryAndCountsActualBytes() {
        val evidence = file(context.filesDir, "evidence/test/screen.webp", 13)
        val image = file(GeneratedImageStore.storageDir(context), "img_test.png", 21)
        val staging = file(GeneratedImageStore.storageDir(context), ".inflight.tmp", 4)
        val shared = file(context.cacheDir, "shared_images/share.png", 6)
        val cache = file(context.cacheDir, "agent-runtime-transfer/image-old.bin", 9)
        assertTrue(cache.setLastModified(System.currentTimeMillis() - 7 * 60 * 60_000L))
        val active = file(context.cacheDir, "agent-runtime-transfer/image-active.bin", 7)
        val unknown = file(context.cacheDir, "agent-runtime-transfer/unrelated.bin", 5)
        assertTrue(unknown.setLastModified(cache.lastModified()))
        val journal = file(context.filesDir, "engine-journal.jsonl", 11)
        val previous = file(context.filesDir, "engine-journal.previous.jsonl", 17)
        val runs = file(context.filesDir, "run_digests.json", 8)
        val memory = file(context.filesDir, "memory/MEMORY.md", 31)
        val crash = LocalCrashLog(context)
        crash.fatalHandler(context.packageName) { _, _ -> }.uncaughtException(Thread.currentThread(), IllegalStateException())

        fun expect(category: StorageCategory, count: Int, bytes: Long) {
            assertEquals(StorageUsage(count, bytes), store.usage(category))
        }
        expect(StorageCategory.EVIDENCE, 1, 13)
        expect(StorageCategory.GENERATED, 1, 21)
        expect(StorageCategory.IMAGE_CACHE, 1, 9)
        expect(StorageCategory.LOGS, 3, 36)
        assertEquals(1, store.usage(StorageCategory.CRASHES).items)
        assertTrue(store.usage(StorageCategory.CRASHES).bytes > 0)
        store.clear(StorageCategory.IMAGE_CACHE)
        expect(StorageCategory.IMAGE_CACHE, 0, 0)
        assertFalse(cache.exists())
        assertTrue(image.exists() && evidence.exists() && active.exists() && unknown.exists())
        store.clear(StorageCategory.LOGS)
        expect(StorageCategory.LOGS, 0, 0)
        assertFalse(journal.exists() || previous.exists() || runs.exists())
        assertEquals(1, crash.records().size)
        store.clear(StorageCategory.CRASHES)
        expect(StorageCategory.CRASHES, 0, 0)
        assertTrue(File(context.filesDir, "crash/records.json").isFile)
        store.clear(StorageCategory.GENERATED)
        expect(StorageCategory.GENERATED, 0, 0)
        assertFalse(image.exists())
        assertTrue(evidence.exists() && staging.exists())
        store.clear(StorageCategory.EVIDENCE)
        expect(StorageCategory.EVIDENCE, 0, 0)
        assertFalse(evidence.exists())
        assertTrue(memory.exists() && active.exists() && shared.exists() && staging.exists())
        StorageCategory.entries.forEach(store::clear)
        assertTrue(memory.exists())
    }

    @Test fun evidenceCleanupCannotFollowLinksToOriginals() {
        val original = file(context.filesDir, "kept/notes.txt", 15)
        val evidenceDir = File(context.filesDir, "evidence").apply { mkdirs() }
        val link = File(evidenceDir, "linked-folder").toPath()
        assumeTrue("Host must support symbolic links", runCatching {
            Files.createSymbolicLink(link, original.parentFile!!.toPath())
        }.isSuccess)
        assertEquals(StorageUsage(0, 0), store.usage(StorageCategory.EVIDENCE))
        store.clear(StorageCategory.EVIDENCE)
        assertTrue(original.exists())
    }
}
