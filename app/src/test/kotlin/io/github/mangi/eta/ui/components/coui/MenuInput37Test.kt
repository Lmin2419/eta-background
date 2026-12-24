package io.github.mangi.eta.ui.components.coui

import io.github.mangi.eta.ui.theme.EtaMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MenuInput37Test {
    @Test fun fadingOrReplacedItemsCannotCommit() {
        val motion = EtaMotion()
        for (frame in 0..100) {
            val ink = motion.panelInk(frame / 100f)
            val ready = menuInkReady(true, ink)
            assertEquals(ink >= .9f, ready)
            assertFalse(menuInkReady(false, ink))
            for (slide in listOf(false, true)) {
                assertFalse(allowMenuAction(ready, false, true, false, slide))
                assertFalse(allowMenuAction(ready, true, false, false, slide))
                assertEquals(ready, allowMenuAction(ready, true, true, false, slide))
                assertEquals(ready && !slide, allowMenuAction(ready, true, true, true, slide))
            }
        }
    }

    @Test fun reducedMotionMakesVisibleMenuImmediatelyActionable() {
        val ink = EtaMotion(reduceMotion = true).panelInk(0f)
        assertTrue(menuInkReady(true, ink))
        assertFalse(menuInkReady(false, ink))
    }
}
