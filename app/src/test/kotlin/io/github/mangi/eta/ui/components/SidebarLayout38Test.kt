package io.github.mangi.eta.ui.components

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SidebarLayout38Test {
    @Test fun sixShortcutsAlwaysRevealHalfOfTheNextOneWhenScrolling() {
        for (width in 168..440) {
            val tile = paneTileWidth(width.dp, 6).value
            assertTrue(tile >= 44)
            val visible = (width + 4) / (tile + 8)
            assertEquals(width.toString(), .5f, visible - visible.toInt(), .001f)
        }
    }
    @Test fun allFitAtWideGutter() {
        assertEquals(520f, 6 * paneTileWidth(520.dp, 6).value + 5 * 8f, .01f)
    }
}
