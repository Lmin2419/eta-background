package io.github.mangi.eta

import io.github.mangi.eta.agent.imagegen.GeneratedImageStore
import io.github.mangi.eta.agent.phone.PhoneOperation
import io.github.mangi.eta.agent.phone.PhoneOperationFailure
import io.github.mangi.eta.agent.subagent.takeLastUtf16Safe
import io.github.mangi.eta.agent.subagent.takeUtf16Safe
import io.github.mangi.eta.ui.screens.characters.characterTextBlock
import io.github.mangi.eta.ui.screens.terminal.TerminalBottomLayout
import io.github.mangi.eta.ui.screens.terminal.TerminalFollowAction
import io.github.mangi.eta.ui.screens.terminal.resolveTerminalFollowAction
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CommercialBoundaryTest {
    @Test fun subagentClippingNeverSplitsSupplementaryCharacters() {
        val source = "甲🐾乙"
        assertEquals("甲", source.takeUtf16Safe(2))
        assertEquals("乙", source.takeLastUtf16Safe(2))
        assertEquals("甲🐾", source.takeUtf16Safe(3))
    }

    @Test fun actualGeneratedJpegWinsOverMisleadingProviderType() {
        val bytes = byteArrayOf(-1, -40, -1, -32)
        assertEquals("image/jpeg", GeneratedImageStore.normalizeMimeType("image/png", bytes))
    }

    @Test fun phoneIntegerRejectsFractionAndOverflowAtExactBoundary() {
        val data = JSONObject()
        fun read(n: Number) = PhoneOperation.integer(data.put("n", n), "n", 0, 5)
        assertEquals(5L, read(5.0))
        listOf(5.001, 6, -1).forEach {
            assertEquals("INVALID_ARGUMENT", assertThrows(PhoneOperationFailure::class.java) { read(it) }.code)
        }
    }

    @Test fun terminalOnePixelOverflowNeverStealsManualScroll() {
        val layout = TerminalBottomLayout(8, 7, 801, 800, true)
        assertEquals(TerminalFollowAction.None, resolveTerminalFollowAction(false, layout))
        assertEquals(TerminalFollowAction.ScrollBy(1), resolveTerminalFollowAction(true, layout))
        assertEquals(TerminalFollowAction.None, resolveTerminalFollowAction(true, layout.copy(viewportMeasured = false)))
    }

    @Test fun characterBlockBoundaryRoundTripsWithoutBrokenUtf16() {
        val body = "甲".repeat(2047) + "🐾尾"
        val second = characterTextBlock(body, 1)
        assertEquals("🐾尾", second)
        assertEquals(body, characterTextBlock(body, 0) + second)
    }
}
