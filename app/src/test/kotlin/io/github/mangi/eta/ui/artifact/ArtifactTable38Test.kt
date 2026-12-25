package io.github.mangi.eta.ui.artifact

import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test

class ArtifactTable38Test {
    private fun exported(language: String, body: String): Artifact {
        val item = requireNotNull(Artifact.read(language, body, streaming = false))
        assertTrue(item.complete)
        assertEquals(body, item.body)
        assertEquals(language, item.exportKind().extension)
        val bytes = ByteArrayOutputStream()
        item.writeSource(bytes)
        assertArrayEquals(body.toByteArray(Charsets.UTF_8), bytes.toByteArray())
        return item
    }

    @Test fun tsvKeepsFirstAndLastEmptyFields() {
        val body = "\t城市\t数量\n" + "1\t上海\t3\n".repeat(7) + "2\t杭州\t"
        val item = exported("tsv", body)
        assertTrue(item.body.lines().all { it.split('\t').size == 3 })
        assertEquals("text/tab-separated-values", item.exportKind().mime)
        exported("tsv", "\n$body\n")
    }

    @Test fun csvKeepsOuterSpacesAndLineEndings() {
        val body = "  城市,数量\r\n" + "上海,3\r\n".repeat(7) + "杭州,2  "
        assertEquals("text/csv", exported("csv", body).exportKind().mime)
        exported("csv", "$body\r\n")
    }

    @Test fun revisionBodyMatchesTheCardWithoutTheClosingFenceNewline() {
        val original = "\t城市\n" + "1\t上海\n".repeat(7) + "2\t"
        val changed = original.replace("上海", "杭州")
        for (fence in listOf("```", "~~~")) {
            fun answer(id: String, text: String) = AgentMessageUi(id, "${fence}tsv\n$text\n$fence")
            val messages = listOf(answer("a", original), UserMessageUi("edit", "把上海换成杭州"), answer("b", changed))
            val versions = ArtifactHistory.groups(messages).getValue("b").items
            assertEquals(listOf(exported("tsv", original), exported("tsv", changed)), versions)
        }
    }
}
