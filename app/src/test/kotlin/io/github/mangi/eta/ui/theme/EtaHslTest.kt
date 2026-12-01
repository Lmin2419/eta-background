package io.github.mangi.eta.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

/** 纯 JVM（不走 Robolectric）：主题色派生不能碰 android.graphics。 */
class EtaHslTest {
    @Test fun roundTripsCommonColors() {
        listOf(0xFFD97757, 0xFF3482FF, 0xFF8E44AD, 0xFF006D3B, 0xFF808080, 0xFFFFFFFF, 0xFF000000, 0xFFF2B8A2).forEach { argb ->
            val color = Color(argb.toInt())
            val hsl = EtaHsl.of(color)
            assertEquals(java.lang.Long.toHexString(argb), color, EtaHsl.color(hsl[0], hsl[1], hsl[2]))
        }
    }

    @Test fun knownValues() {
        val coral = EtaHsl.of(Color(0xFFD97757))
        assertEquals(15f, coral[0], 0.6f)
        assertEquals(0.631f, coral[1], 0.01f)
        assertEquals(0.596f, coral[2], 0.01f)
        assertEquals(Color(0xFFFF0000), EtaHsl.color(0f, 1f, 0.5f))
        assertEquals(Color(0xFF00FF00), EtaHsl.color(120f, 1f, 0.5f))
        assertEquals(Color(0xFF0000FF), EtaHsl.color(240f, 1f, 0.5f))
        assertEquals(Color(0xFFFF0000), EtaHsl.color(360f, 1f, 0.5f))
    }

    @Test fun derivedColorsWorkOnThePlainJvm() {
        // 提示条按钮字、流光派生都在纯 JVM 下能算（CI 上 EtaContrastTest 就是这样跑的）。
        lightEtaColors().toastAction
        darkEtaColors().toastAction
        assertEquals(4, EtaGlowPalettes.fromSeed(Color(0xFF3482FF)).all.size)
    }
}
