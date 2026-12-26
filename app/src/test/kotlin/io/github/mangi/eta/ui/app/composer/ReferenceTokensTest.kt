package io.github.mangi.eta.ui.app.composer

import io.github.mangi.eta.ui.model.ComposerInlineToken
import io.github.mangi.eta.ui.model.ComposerItemPayload
import io.github.mangi.eta.ui.model.ComposerTriggerKind
import org.junit.Assert.*
import org.junit.Test

class ReferenceTokensTest {
    @Test fun metadataRoundTripsWithoutPromotingPastedTextToStructuredReferences() {
        val payloads = listOf(
            ComposerItemPayload.FileRef("测试", "fixture/demo", false),
            ComposerItemPayload.ConversationRef("conv-1234", "昨天"),
            ComposerItemPayload.McpRef("example", "演示", "show"),
            ComposerItemPayload.MindVaultRef("brief", "mem-1", "一条"),
        )
        val tokens = payloads.mapIndexed { index, payload ->
            ComposerInlineToken("ref-$index", index * 3, index * 3 + 2, "@$index", ComposerTriggerKind.AT, payload = payload)
        }
        assertEquals(tokens, ReferenceTokens.decode(ReferenceTokens.encode(tokens)))
        assertTrue(ReferenceTokens.withTypedIds("@0 @1 @2 @3", emptyList(), emptyList(), null).isEmpty())
        assertTrue(ReferenceTokens.decode("invalid").isEmpty())
    }

    @Test fun countsBeforeTheWireCodecCanDropExcessReferences() {
        val text = (1..4).joinToString(" ") { "看下＠conv-100$it" }
        val chats = ReferenceTokens.withTypedIds(text, emptyList(), emptyList(), null)
        assertEquals(4, chats.size)
        assertTrue(ReferenceTokens.withinLimit(chats.take(3)))
        assertFalse(ReferenceTokens.withinLimit(chats))
        val files = List(17) { chats.first().copy(payload = ComposerItemPayload.FileRef("f$it", "fixture/$it", false)) }
        assertTrue(ReferenceTokens.withinLimit(files.take(16)))
        assertFalse(ReferenceTokens.withinLimit(files))
        assertTrue(ReferenceTokens.withTypedIds("a@conv-1234 `@conv-2345` https://example.invalid/@conv-3456", emptyList(), emptyList(), null).isEmpty())
    }
}
