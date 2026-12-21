package io.github.mangi.eta.ui.screens.desktop

import io.github.mangi.eta.agent.remote.DesktopLinkPrefs
import io.github.mangi.eta.agent.remote.DesktopProgressSurface
import io.github.mangi.eta.agent.remote.progressSurface
import io.github.mangi.eta.agent.remote.withProgressSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 常驻通知的两档只管优先级；电脑任务的流光、悬浮胶囊、系统实况在外观页「运行提示」里选（2026122105），
 * 切换通知档位不碰它们。
 */
class DesktopNoticePresetTest {
    @Test
    fun presetsOnlyChangeThePriority() {
        val prefs = DesktopLinkPrefs(glow = true, capsule = true, fluidCloud = false, glowShape = "top_bar")
        DesktopNoticePreset.entries.forEach { preset ->
            val changed = prefs.withNoticePreset(preset)
            assertEquals(preset, changed.noticePreset)
            assertEquals(prefs.copy(ongoingLowPriority = changed.ongoingLowPriority), changed)
        }
        assertTrue(prefs.withNoticePreset(DesktopNoticePreset.Quiet).ongoingLowPriority)
        assertFalse(prefs.withNoticePreset(DesktopNoticePreset.Standard).ongoingLowPriority)
    }

    @Test
    fun progressSurfaceIsCapsuleOrSystemOrNeither_neverBoth() {
        // 默认只在通知栏；以前选过「显眼」（流体云）的人读出来是系统实况。
        assertEquals(DesktopProgressSurface.NOTIFICATION, DesktopLinkPrefs().progressSurface)
        assertEquals(DesktopProgressSurface.SYSTEM, DesktopLinkPrefs(fluidCloud = true).progressSurface)
        DesktopProgressSurface.entries.forEach { surface ->
            val prefs = DesktopLinkPrefs(capsule = true, fluidCloud = true, glow = false).withProgressSurface(surface)
            assertEquals(surface, prefs.progressSurface)
            assertFalse(prefs.capsule && prefs.fluidCloud)
            assertFalse(prefs.glow)
        }
    }
}
