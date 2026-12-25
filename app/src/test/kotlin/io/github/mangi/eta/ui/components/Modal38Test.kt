package io.github.mangi.eta.ui.components

import io.github.mangi.eta.ui.components.coui.modalFraction
import io.github.mangi.eta.ui.components.coui.modalScrim
import io.github.mangi.eta.ui.theme.darkEtaColors
import io.github.mangi.eta.ui.theme.lightEtaColors
import org.junit.Assert.*
import org.junit.Test

class Modal38Test {
    @Test fun halfDragMeansHalfDimInEitherAppearance() {
        for (colors in listOf(lightEtaColors(), darkEtaColors())) {
            for (i in 0..100) {
                val drag = i * .01f
                val dim = colors.scrim.modalScrim(modalFraction(1f, drag, 0f))
                assertEquals(colors.scrim.alpha * (1f - drag), dim.alpha, 1f / 255f)
            }
            assertEquals(0f, modalFraction(1f, 2f, 0f))
            assertEquals(.5f, modalFraction(1f, 0f, .5f))
        }
    }

    @Test fun closeOnlyAfterHalfThePanelOrAFastDownwardFling() {
        assertFalse(sheetDismiss(199f, 400, 0f))
        assertFalse(sheetDismiss(200f, 400, 600f))
        assertTrue(sheetDismiss(201f, 400, 0f))
        assertTrue(sheetDismiss(80f, 400, 601f))
        assertFalse(sheetDismiss(300f, 400, -850f))
    }
}
