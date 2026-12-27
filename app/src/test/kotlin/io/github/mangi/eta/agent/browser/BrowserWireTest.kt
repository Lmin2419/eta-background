package io.github.mangi.eta.agent.browser

import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BrowserWireTest {
    @Test fun pairedCoordinatesAndNestedFrameRefsKeepTheirMeaning() {
        val args = JSONObject().put("coordinate_x", 4)
        assertEquals("INVALID_ARGUMENT", assertThrows(BrowserFailure::class.java) { BrowserWire.targetFrom(args) }.code)
        args.put("coordinate_y", 3.5)
        assertThrows(JSONException::class.java) { BrowserWire.targetFrom(args) }
        assertEquals(3, BrowserWire.targetFrom(args.put("coordinate_y", 3)).y)
        assertEquals("a" to "b:c", BrowserWire.parseSubFrameRef(" a:b:c "))
        assertNull(BrowserWire.parseSubFrameRef(":b"))
    }

    @Test fun scriptReceiptsKeepTheOriginalErrorAndResultShapes() {
        val array = BrowserWire.decodeEvaluation(JSONObject.quote("""{"ok":true,"value":[1]}"""))
        assertEquals(1, array.getJSONArray("items").getInt(0))
        val failure = assertThrows(BrowserFailure::class.java) {
            BrowserWire.decodeEvaluation("""{"ok":false,"code":"STALE_ELEMENT"}""")
        }
        assertEquals("STALE_ELEMENT", failure.code)
        assertEquals("SCRIPT_FAILED", assertThrows(BrowserFailure::class.java) { BrowserWire.decodeEvaluation("null") }.code)
        assertTrue(BrowserWire.sameDocumentUrl("https://example.org#a", "https://example.org#b"))
        assertFalse(BrowserWire.sameDocumentUrl("https://example.org?q=a", "https://example.org?q=b"))
    }
}
