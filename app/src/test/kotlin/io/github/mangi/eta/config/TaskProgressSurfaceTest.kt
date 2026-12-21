package io.github.mangi.eta.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 31.1：运行进度显示在悬浮胶囊还是系统实况通知。 */
class TaskProgressSurfaceTest {
    @Test
    fun autoUsesTheSystemOnlyWhereItReallyShowsLiveUpdates() {
        assertFalse("小米、ColorOS 有实况：交给系统", TaskProgressSurface.AUTO.wantsCapsule(liveUpdates = true, manufacturer = "Xiaomi"))
        assertTrue("没有实况：胶囊兜底", TaskProgressSurface.AUTO.wantsCapsule(liveUpdates = false, manufacturer = "Xiaomi"))
        assertTrue("三星 Now Bar 不收第三方：胶囊", TaskProgressSurface.AUTO.wantsCapsule(liveUpdates = true, manufacturer = "samsung"))
        assertTrue(TaskProgressSurface.AUTO.wantsCapsule(liveUpdates = true, manufacturer = "SAMSUNG"))
        assertFalse(TaskProgressSurface.AUTO.wantsCapsule(liveUpdates = true, manufacturer = null))
    }

    @Test
    fun explicitChoicesIgnoreTheDevice() {
        listOf(true, false).forEach { live ->
            listOf("samsung", "Xiaomi", null).forEach { maker ->
                assertTrue(TaskProgressSurface.CAPSULE.wantsCapsule(live, maker))
                assertFalse(TaskProgressSurface.SYSTEM.wantsCapsule(live, maker))
            }
        }
    }

    @Test
    fun unknownStoredValuesFallBackToAutomatic() {
        assertEquals(TaskProgressSurface.AUTO, TaskProgressSurface.fromWireValue(null))
        assertEquals(TaskProgressSurface.AUTO, TaskProgressSurface.fromWireValue("island"))
        TaskProgressSurface.entries.forEach { assertEquals(it, TaskProgressSurface.fromWireValue(it.wireValue)) }
    }
}
