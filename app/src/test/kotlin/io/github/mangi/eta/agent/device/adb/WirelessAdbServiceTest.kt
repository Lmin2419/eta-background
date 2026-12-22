package io.github.mangi.eta.agent.device.adb

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 一键授权跑到一半点「取消」：安静收尾，不能再报一条「失败」。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WirelessAdbServiceTest {
    @Before fun setup() = WirelessAdb.update { WirelessAdb.State(phase = WirelessAdb.Phase.CONNECTING) }
    @After fun reset() = WirelessAdb.update { WirelessAdb.State() }

    private fun waitForPhase(wanted: WirelessAdb.Phase) {
        val until = System.currentTimeMillis() + 5_000
        while (WirelessAdb.state.value.phase != wanted && System.currentTimeMillis() < until) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20))
            Thread.sleep(10)
        }
        assertEquals(wanted, WirelessAdb.state.value.phase)
    }

    @Test fun cancellingIsNotReportedAsAFailure() {
        val controller = Robolectric.buildService(WirelessAdbService::class.java).create()
        controller.get().startWork { awaitCancellation() }
        controller.destroy()
        waitForPhase(WirelessAdb.Phase.IDLE)
        Thread.sleep(200)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(WirelessAdb.Phase.IDLE, WirelessAdb.state.value.phase)
        assertEquals(null, WirelessAdb.state.value.problem)
    }

    /** 超时也是一种 CancellationException，但那是真的没做成，要照常报。 */
    @Test fun aTimeoutInsideTheWorkStillCountsAsAFailure() {
        val controller = Robolectric.buildService(WirelessAdbService::class.java).create()
        controller.get().startWork { withTimeout(20) { awaitCancellation() } }
        waitForPhase(WirelessAdb.Phase.FAILED)
        assertEquals(WirelessAdb.Problem.FAILED, WirelessAdb.state.value.problem)
        controller.destroy()
    }
}
