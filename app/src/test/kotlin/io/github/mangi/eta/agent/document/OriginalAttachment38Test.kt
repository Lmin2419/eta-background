package io.github.mangi.eta.agent.document

import android.app.Application
import io.github.mangi.eta.agent.model.AgentFileReferencePromptCodec
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class OriginalAttachment38Test {
    @Test fun opaqueFormatsKeepTheirBytesAndNeverInlineThem() {
        val context = RuntimeEnvironment.getApplication()
        for (name in listOf("test.zip", "update.apk", "sample.mp3", "video.mp4", "LICENSE")) {
            val ref = DocumentShelf.allocate(name)
            assertTrue(DocumentIntake.attachmentOnly(ref.absolutePath))
            val bytes = "private-opaque-data".toByteArray()
            DocumentShelf.copy(context, ref, bytes.inputStream(), bytes.size.toLong())
            val refs = listOf(ref)
            val prompt = AgentFileReferencePromptCodec.format("check", refs)
            val request = prepareDocumentInput(context, "here", prompt, refs, false, 0)
            assertFalse(request.prompt.contains("private-opaque-data"))
            assertFalse(request.prompt.contains("\"copy_path\""))
            assertTrue(request.prompt.contains("\"preview\":false"))
            assertArrayEquals(bytes, DocumentShelf.snapshot(context, ref.absolutePath).readBytes())
            assertTrue(request.images.isEmpty())
            val copy = prepareDocumentInput(context, "here", prompt, refs, false, 0, terminalEnabled = true)
            assertTrue(copy.prompt.contains("\"copy_path\""))
        }
    }

    @Test fun terminalGrantsOriginalAlongsideExcerptOnlyInOwnerConversation() {
        val context = RuntimeEnvironment.getApplication()
        val ref = DocumentShelf.allocate("schedule.txt")
        DocumentShelf.copy(context, ref, "readable".byteInputStream(), 8)
        val original = "/storage/emulated/0/Download/schedule.txt"
        DocumentShelf.rememberSource(context, ref, original)
        val prompt = AgentFileReferencePromptCodec.format("read", listOf(ref))
        fun prepare(owner: String, tools: Boolean) = prepareDocumentInput(
            context, owner, prompt, listOf(ref), false, 0, tools,
        ).prompt.replace("\\/", "/")
        assertNull(DocumentShelf.original(context, ref.absolutePath, "here"))
        assertFalse(original in prepare("here", false))
        assertTrue(original in prepare("here", true))
        assertTrue("readable" in prepare("here", true))
        assertFalse(original in prepare("there", true))
        assertFalse("readable" in prepare("there", true))
    }
}
