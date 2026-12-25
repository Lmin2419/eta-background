package io.github.mangi.eta.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class ContentMotion38Test {
    @Test fun sharedTimingsAndReducedMotionStayInSync() {
        for (reduced in listOf(false, true)) {
            val m = EtaMotion(reduced)
            assertEquals(m.short, m.inkIn<Float>().durationMillis)
            assertEquals(m.medium, m.contentIn<Int>().durationMillis)
            assertEquals(m.exitDuration(m.medium), m.contentOut<Float>().durationMillis)
            assertEquals(m.exitDuration(m.long), m.contentOut<Int>(m.long).durationMillis)
            assertEquals(if (reduced) 0 else 60, m.taskInkDelay)
            assertEquals(if (reduced) 0 else 45, m.dockInkDelay)
            assertEquals(m.duration(420), m.browserTouch(false))
            assertEquals(m.duration(580), m.browserTouch(true))
            assertEquals(m.duration(220), m.browserTrail(-1))
            assertEquals(m.duration(900), m.browserTrail(5000))
        }
    }
}
