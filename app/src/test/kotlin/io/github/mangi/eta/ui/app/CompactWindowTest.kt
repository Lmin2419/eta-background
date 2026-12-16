package io.github.mangi.eta.ui.app

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.ui.components.chatInputMaxLines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** 小折叠外屏等窄窗口：界面等比缩小到按 320dp 排，输入框在矮窗口里少长几行。 */
class CompactWindowTest {
    private val platform = Density(3.25f, fontScale = 1.1f)

    @Test fun normalPhonesKeepTheirDensity() {
        assertSame(platform, compactWindowDensity(platform, (411 * 3.25f).toInt()))
        assertSame(platform, compactWindowDensity(platform, (320 * 3.25f).toInt() + 1))
        assertSame(platform, compactWindowDensity(platform, 0))
    }

    @Test fun flipCoverScreenLaysOutAt320dp() {
        // 小米 MIX Flip 外屏默认给 App 809 像素宽。
        val scaled = compactWindowDensity(platform, 809)
        assertEquals(320f, 809 / scaled.density, 0.5f)
        assertEquals(1.1f, scaled.fontScale, 0f)
    }

    @Test fun veryNarrowWindowsStopShrinkingAt70Percent() {
        val scaled = compactWindowDensity(platform, (150 * 3.25f).toInt())
        assertEquals(3.25f * 0.7f, scaled.density, 0.001f)
    }

    @Test fun inputGrowsLessInShortWindows() {
        assertEquals(8, chatInputMaxLines(800.dp, imeVisible = true))
        assertEquals(5, chatInputMaxLines(480.dp, imeVisible = false))
        assertEquals(3, chatInputMaxLines(480.dp, imeVisible = true))
    }
}
