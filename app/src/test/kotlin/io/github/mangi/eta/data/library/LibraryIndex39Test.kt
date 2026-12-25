package io.github.mangi.eta.data.library

import io.github.mangi.eta.agent.imagegen.GeneratedImageActivityPayload
import io.github.mangi.eta.data.db.ConversationMessageEntity
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LibraryIndex39Test {
    @get:Rule val folder = TemporaryFolder()
    private fun row(index: Int, body: String, type: String = "assistant") = ConversationMessageEntity(
        id = "message-$index", conversationId = "fixture", sortIndex = index, type = type, content = body,
    )
    private fun html(content: String) = "```html\n<html><title>Fixture</title><p>$content</p></html>\n```"

    @Test fun onlyExplicitFinishedFencesBecomeCards() {
        val svg = "~~~svg\n<svg><rect width='10' height='10'/></svg>\n~~~"
        assertEquals(listOf(LibraryKind.WEB, LibraryKind.GRAPHIC),
            LibraryMessageReader.read(row(0, html("test") + "\n\n" + svg)).map(LibraryMessageReader::kind))
        assertTrue(LibraryMessageReader.read(row(0, html("test").removeSuffix("```"))).isEmpty())
        assertTrue(LibraryMessageReader.read(row(0, html("test"), "user")).isEmpty())
        assertTrue(LibraryMessageReader.read(row(0, "<html>ordinary prose</html>")).isEmpty())
        assertTrue(LibraryMessageReader.read(row(0, html("test")).copy(renderMarkdown = false)).isEmpty())
    }

    @Test fun explicitAdjacentVersionsAreReferencesNotDuplicatedBodies() {
        val builder = ConversationLibraryBuilder("fixture", 42)
        builder.add(row(0, html("body-private-fixture")))
        builder.add(row(1, "改一下颜色", "user"))
        builder.add(row(2, html("another-private-fixture")))
        builder.add(row(3, "新文件", "user"))
        builder.add(row(4, html("third-private-fixture")))
        val entries = builder.result()
        assertEquals(listOf(2, 1), entries.map { it.versions.size })
        assertEquals(listOf("message-0", "message-2"), entries.first().versions.map { it.messageId })
        val path = File(folder.root, "index")
        val index = LibraryIndexFile(path)
        assertTrue(index.replace(entries))
        val bytes = path.readText()
        assertFalse(bytes.contains("private-fixture"))
        assertEquals(entries, index.read())
        path.writeText("broken index")
        assertTrue(index.read().isEmpty())
        assertTrue(index.replace(entries))
        assertEquals(entries, index.read())
    }

    @Test fun failedToolsAndUngroupedImagesAreNotMisidentified() {
        val payload = GeneratedImageActivityPayload(prompt = "not copied",
            images = listOf(GeneratedImageActivityPayload.GeneratedImageItem("image-id", "/fixture/a.png"))).encode()
        val tool = row(0, payload, "tool").copy(toolName = "generate_image", toolStatus = "Success")
        assertEquals(LibraryKind.IMAGE, LibraryMessageReader.read(tool).single().let(LibraryMessageReader::kind))
        assertEquals("", LibraryMessageReader.title(LibraryMessageReader.read(tool).single()))
        assertTrue(LibraryMessageReader.read(tool.copy(toolStatus = "Failed")).isEmpty())
        assertTrue(LibraryMessageReader.read(tool.copy(toolName = "read_file")).isEmpty())
    }

    @Test fun twoThousandReferencesRemainCompactAndSurviveRebuild() {
        val entries = (0 until 2000).map { LibraryEntry("fixture", LibraryKind.IMAGE, "", 42,
            listOf(LibraryReference("message-$it", it, 0))) }
        val path = File(folder.root, "index")
        val index = LibraryIndexFile(path)
        assertTrue(index.replace(entries))
        assertEquals(entries, index.read())
        assertTrue(path.length() < 1_000_000)
        assertTrue(index.replace(emptyList()))
        assertTrue(index.read().isEmpty())
    }
}
