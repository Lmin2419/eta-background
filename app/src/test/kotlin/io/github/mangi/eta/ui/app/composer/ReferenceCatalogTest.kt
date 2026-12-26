package io.github.mangi.eta.ui.app.composer

import io.github.mangi.eta.agent.model.ComposerMemoryEntries
import io.github.mangi.eta.ui.model.ComposerItemPayload
import org.junit.Assert.*
import org.junit.Test
import kotlin.system.measureNanoTime

class ReferenceCatalogTest {
    @Test fun filterKeepsOrderAndMatchesIdsWithoutIo() {
        val options = (1000 downTo 1).map {
            ReferenceChoice(ReferenceKind.Conversation, "对话 $it", ComposerItemPayload.ConversationRef("conv-$it", "对话 $it"), "conv-$it")
        } + (1..2000).map {
            ReferenceChoice(ReferenceKind.File, "文件 $it", ComposerItemPayload.FileRef("文件 $it", "fixture/$it", false))
        }
        repeat(3) { ReferenceCatalog.matches(options, "测") }
        val elapsed = measureNanoTime {
            val filtered = ReferenceCatalog.matches(options, "话")
            assertEquals(1000, filtered.size)
            assertEquals("对话 1000", filtered.first().title)
        }
        println("ReferenceCatalog 3000 choices: ${elapsed / 1_000_000.0} ms")
        assertTrue(elapsed < 100_000_000L)
        assertEquals("对话 1000", ReferenceCatalog.matches(options, "conv-1000").single().title)
        assertEquals(2000, ReferenceCatalog.matches(options, "文").size)
    }

    @Test fun savedMemoryReferencesSurviveReorderingAndNeverPointAtAnotherLine() {
        val initial = ComposerMemoryEntries.from("第一条\n第二条")
        val key = initial.keys.first()
        assertEquals("第一条", ComposerMemoryEntries.from("第二条\n第一条")[key])
        assertNull(ComposerMemoryEntries.from("第二条")[key])
    }
}
