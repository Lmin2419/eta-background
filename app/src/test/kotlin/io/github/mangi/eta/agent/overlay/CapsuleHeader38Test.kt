package io.github.mangi.eta.agent.overlay

import io.github.mangi.eta.ui.theme.EtaMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CapsuleHeader38Test {
    @Test fun primaryCopyLeadsTheTaskNameAfterTheCompactLineClears() {
        val motion = EtaMotion()
        var lastCompact = 1f
        var lastTitle = 0f
        for (step in 0..1000) {
            val growth = CapsuleGrowth.height(step / 1000f)
            val compact = CapsuleGrowth.headerOpacity(growth, expanded = false)
            val title = CapsuleGrowth.headerOpacity(growth, expanded = true)
            assertTrue(compact in 0f..lastCompact)
            assertTrue(title in lastTitle..1f)
            if (title > 0f) {
                assertEquals(0f, compact, 0f)
                assertEquals(1f, motion.capsuleLineDown(growth), 0f)
            }
            assertTrue(motion.capsuleInk(growth) <= title)
            lastCompact = compact
            lastTitle = title
        }
        // 展开截图 02 格附近，标题和步数应该已经可读，任务名才刚刚开始出现。
        assertTrue(CapsuleGrowth.headerOpacity(.57f, expanded = true) > .8f)
        assertTrue(motion.capsuleInk(.57f) < .1f)
        assertEquals(1f, CapsuleGrowth.headerOpacity(0f, expanded = false), 0f)
        assertEquals(1f, CapsuleGrowth.headerOpacity(1f, expanded = true), 0f)
    }
}
