package io.github.mangi.eta.agent.fastlane

import android.net.Uri
import org.robolectric.RuntimeEnvironment
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.nio.file.Files

/** 22 号方案第 0b 期：模型文件的状态、删除、从文件导入。 */
@RunWith(RobolectricTestRunner::class)
class LocalModelsTest {
    private lateinit var dir: File
    private val small = LocalModels.catalog.first()

    @Before fun setUp() {
        dir = Files.createTempDirectory("models").toFile()
    }

    @After fun tearDown() {
        LocalModels.useDirectoryForTest(null)
        dir.deleteRecursively()
    }

    @Test fun statesComeFromTheFilesOnDisk() {
        File(dir, small.file + ".part").writeBytes(ByteArray(1000))
        LocalModels.useDirectoryForTest(dir)
        assertEquals(LocalModels.State.Paused(1000, small.bytes), LocalModels.states.value[small.id])
        assertEquals(LocalModels.State.Missing, LocalModels.states.value[LocalModels.IMPORTED_ID])
        assertNull(LocalModels.file(small.id))

        // 只有校验过（有 .ok 标记）的文件才算就绪。
        File(dir, small.file).writeBytes(ByteArray(10))
        LocalModels.useDirectoryForTest(dir)
        assertNull(LocalModels.file(small.id))
        File(dir, small.file + ".ok").writeText(small.sha256)
        LocalModels.useDirectoryForTest(dir)
        assertEquals(LocalModels.State.Ready(10), LocalModels.states.value[small.id])
        assertEquals(File(dir, small.file), LocalModels.file(small.id))

        LocalModels.delete(small.id)
        assertEquals(LocalModels.State.Missing, LocalModels.states.value[small.id])
        assertTrue(dir.listFiles().orEmpty().none { it.name.startsWith(small.file) })
    }

    @Test fun importAcceptsOnlyGguf() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        LocalModels.useDirectoryForTest(dir)
        val source = Files.createTempDirectory("source").toFile()
        try {
            val text = File(source, "notes.txt").apply { writeText("hello") }
            assertEquals("NOT_GGUF", LocalModels.import(context, Uri.fromFile(text)))
            assertNull(LocalModels.file(LocalModels.IMPORTED_ID))

            val model = File(source, "tiny.gguf").apply { writeBytes("GGUF".toByteArray() + ByteArray(2048) { 7 }) }
            assertNull(LocalModels.import(context, Uri.fromFile(model)))
            val imported = LocalModels.file(LocalModels.IMPORTED_ID)!!
            assertEquals(2052L, imported.length())
            assertEquals(LocalModels.State.Ready(2052), LocalModels.states.value[LocalModels.IMPORTED_ID])
        } finally {
            source.deleteRecursively()
        }
    }

    @Test fun sha256MatchesAKnownDigest() {
        val file = File(dir, "abc").apply { writeText("abc") }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", LocalModels.sha256(file))
    }
}
