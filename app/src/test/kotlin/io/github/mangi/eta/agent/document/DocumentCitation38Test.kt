package io.github.mangi.eta.agent.document

import android.app.Application
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DocumentCitation38Test {
    @Test fun exactAddress() {
        val path = DocumentShelf.allocate("sheet.xlsx").absolutePath
        val citation = DocumentCitation(path, DocumentSelection(sheet = "销售表 & 服务", range = "B12"))
        assertEquals(citation, DocumentCitation.parse(citation.url()))
        val page = DocumentCitation(DocumentShelf.allocate("notes.pdf").absolutePath, DocumentSelection(page = 3))
        assertEquals(page, DocumentCitation.parse(page.url()))
    }
    @Test fun ignoreOtherSchemesAndMalformedLocations() {
        val base = DocumentCitation(DocumentShelf.allocate("test.pdf").absolutePath).url().substringBefore('?')
        for (url in listOf("file:///x", "https://example.org/", "$base?page=-1", "$base?range=AB0", "$base/not-a-page", "$base?page=1&page=3"))
            assertNull(url, DocumentCitation.parse(url))
    }
}
