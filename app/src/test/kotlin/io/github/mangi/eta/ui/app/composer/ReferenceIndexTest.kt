package io.github.mangi.eta.ui.app.composer

import io.github.mangi.eta.ui.model.ComposerItemPayload
import org.junit.Assert.*
import org.junit.Test

class ReferenceIndexTest {
    private val items = (1..2000).map {
        ReferenceChoice(ReferenceKind.File, "文件$it", ComposerItemPayload.FileRef("文件$it", "fixture/$it", false))
    } + (1000 downTo 1).map {
        ReferenceChoice(ReferenceKind.Conversation, "对话$it", ComposerItemPayload.ConversationRef("id$it", "对话$it"), "id$it")
    }

    @Test fun previewsMatchFullSearchIncludingMoreAndKeepKeysWhenMoving() {
        val index = ReferenceIndex(items)
        for (query in listOf("", "文", "对", "文件2", "件19", "   ID4 ", "缺失")) {
            val expected = ReferenceCatalog.matches(items, query).groupBy { it.kind }
            val collapsed = index.search(query, emptySet())
            assertEquals(expected.keys.toList(), collapsed.map { it.kind })
            for ((kind, visible, more) in collapsed) {
                val matches = expected.getValue(kind)
                assertEquals(matches.take(5), visible)
                assertEquals(matches.size > 5, more)
                assertEquals(matches, index.search(query, setOf(kind)).single { it.kind == kind }.rows)
            }
        }
        val key = index.search("对", emptySet()).first().rows.first().key
        assertEquals(items[2000].key, key)
        assertNotEquals(index.search("文", emptySet()).first().rows.first().key, key)
    }

    @Test fun largeInputsStayOffUiThreadAndNoMoreAtExactlyFive() {
        val index = ReferenceIndex(items)
        assertTrue(index.immediate("对", emptySet()))
        assertFalse(index.immediate("对", setOf(ReferenceKind.Conversation)))
        assertFalse(index.immediate("长问题", emptySet()))
        assertFalse(ReferenceIndex(items + items).immediate("文", emptySet()))
        assertFalse(ReferenceIndex(listOf(items[0].copy(alias = "文".repeat(100_000)))).immediate("文", emptySet()))
        assertFalse(ReferenceIndex(items.take(5)).search("", emptySet()).single().more)
    }
}
