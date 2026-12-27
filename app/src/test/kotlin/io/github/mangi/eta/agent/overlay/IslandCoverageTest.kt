package io.github.mangi.eta.agent.overlay

import android.content.res.Configuration
import android.view.Surface
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.luminance
import io.github.mangi.eta.ui.theme.darkEtaColors
import io.github.mangi.eta.ui.theme.lightEtaColors
import org.junit.Assert.*
import org.junit.Test

class IslandCoverageTest {
    @Test fun desktopYieldsBeforePhoneAttachEvenWithSilentNotificationsAndLateDestroy() {
        val old = Any()
        val phone = Any()
        val desktop = Any()
        val order = mutableListOf<String>()
        try {
            CapsuleSeat.attach(desktop) { order += "remove" }
            CapsuleSeat.claim(old)
            order += "attach"
            assertEquals(listOf("remove", "attach"), order)
            CapsuleSeat.claim(phone)
            CapsuleSeat.release(old)
            assertTrue(CapsuleSeat.occupied.value)
            CapsuleSeat.attach(old) { order += "old" }
            CapsuleSeat.attach(desktop) { order += "new" }
            CapsuleSeat.detach(old)
            CapsuleSeat.claim(phone)
            assertEquals("new", order.last())
        } finally {
            CapsuleSeat.release(old)
            CapsuleSeat.release(phone)
            CapsuleSeat.detach(desktop)
            CapsuleSeat.detach(old)
        }
        assertFalse(CapsuleSeat.occupied.value)
    }

    @Test fun allCasesKeepTheCameraAndCardOnScreen() {
        val screens = listOf(411 to 890, 320 to 854, 840 to 766, 1200 to 840)
        val day = lightEtaColors()
        val night = darkEtaColors()
        var count = 0
        for (harmony in flags) for (wide in flags) for (fullscreen in flags)
        for ((w,h) in screens) for (owner in 0..2) for (status in 0..4)
        for (expanded in flags) for (dark in flags) for (font in 1..2) {
            count++
            val width = if (wide) maxOf(w,h) else minOf(w,h)
            val height = if (wide) minOf(w,h) else maxOf(w,h)
            val orientation = if (wide) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
            val signal = DisplaySignals(width,height,Surface.ROTATION_0,orientation,width,height)
            // 岛内部固定深色，主题只切换外面的背景。
            val surrounding = if (dark) night else day
            assertEquals(night.island, surrounding.island)
            val ink = if (status == 1 || status == 4) night.attentionText else night.textPrimary
            assertTrue((ink.luminance() + .05f) / (surrounding.island.luminance() + .05f) >= 4.5f)
            val absent = signal.hide(false, harmony)
            assertEquals(harmony && wide, absent)
            if (absent || fullscreen) continue
            val plan = checkNotNull(IslandPlan.of(CameraHole(width / 2, 24, 26, 26), width, 1f, 48, harmony))
            val wing = plan.wing(if (owner == 1) font * 16 else 0, status == 1 || status == 4)
            val line = if (harmony) IntSize(plan.lineRoom, 22 * font + 16) else IntSize.Zero
            val body = IntSize(plan.cardWidth, minOf(254 * font, (height * .7f).toInt()))
            var bottom = 0f
            for (frame in 0..30) {
                val open = if (expanded) frame / 30f else 0f
                val shape = plan.shape(wing, 1f, line, 1f - open, body, open, 28f)
                assertEquals(plan.holeX.toFloat(), shape.island.center.x, .01f)
                val drop = shape.drop ?: continue
                assertTrue(drop.left + plan.windowCenterX >= 0f && drop.right + plan.windowCenterX <= width)
                assertTrue(drop.bottom + plan.top <= height)
                if (expanded && frame > 12) assertTrue(drop.bottom >= bottom - 1f)
                bottom = drop.bottom
            }
        }
        assertEquals(3840, count)
    }

    private val flags = listOf(false,true)
}
